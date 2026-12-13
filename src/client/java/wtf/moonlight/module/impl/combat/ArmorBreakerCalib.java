package wtf.moonlight.module.impl.combat;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemArmor

/**
 * Burst 实服自校准：服务端是否真的处理了"刷新 attr 的 C03"静态看不出来（实测 ViaVersion 1.12 伪装连接下
 * 实际耗损只有计划的一半左右），所以按周期实测目标护甲耗损（S04 回显的 itemDamage），在三种打法之间选最好的：
 * <ul>
 *  <li>POSITION：每击前换 attr 源 + 原地 C04 刷新 attr（组合最多，依赖服务端处理补发的 C03）；</li>
 *  <li>FLYING：同上，但补发无位置 C03（原生 1.8 连接最省事，跨版本可能被翻译层丢掉）；</li>
 *  <li>NONE：不补发 C03，只换锋利源（attr 固定为服务端当前值，组合少但不依赖 C03 处理）。</li>
 * </ul>
 * 打法选择是 explore-then-commit：每种打法先跑 {@link #EXPLORE_CYCLES} 个周期，锁定"实际耗损/周期"最高的，
 * 每 {@link #REEXPLORE_CYCLES} 个周期重新探索（换服 / 网络变化）。
 *
 * <p>期望值按 Unbreaking 修正（ItemStack.attemptDamageItem + EnchantmentDurability.negateDamage）：
 * 护甲每点耐久被抵消的概率 = 0.4 × L/(L+1)，即保留 0.6 + 0.4/(L+1)（III 级 0.7）。</p>
 */
final class ArmorBreakerCalib {
   static final int POSITION = 0;
   static final int FLYING = 1;
   static final int NONE = 2;
   static final String[] NAMES = {"Position", "Flying", "None"};
   private static final int ARMS = 3;
   private static final int EXPLORE_CYCLES = 6;
   private static final int REEXPLORE_CYCLES = 120;

   private final int[] cycles = new int[ARMS];
   private final double[] actual = new double[ARMS];
   private final double[] expected = new double[ARMS];
   private int locked = -1;
   private int sinceLock;

  /** 当前周期（上一次 fresh 起）：打法、期望总耗损（所有护甲件之和）、基准耗损。 */
   private int curArm = -1;
   private double curExpected;
   private int curBase = -1;
   private int curPieces;
   private int curStartTick;
   private LivingEntity curTarget;

  /** 选本周期用的打法（fresh 时调用一次）。manual >= 0 = 用户手选，不探索。 */
   int choose(int manual) {
      if (manual >= 0) {
         return manual;
      }

      if (this.locked >= 0 && this.sinceLock < REEXPLORE_CYCLES) {
         return this.locked;
      }

      if (this.locked >= 0) {
  // 重新探索：清空旧统计
         this.resetStats();
      }

      int arm = 0;
      for (int i = 1; i < ARMS; i++) {
         if (this.cycles[i] < this.cycles[arm]) {
            arm = i;
         }
      }

      return arm;
   }

  /** 目标所有护甲件 itemDamage 之和；pieces 写入 curPieces 供比较换装。没有护甲返回 -1。 */
   private int armorSum(LivingEntity target) {
      int sum = 0;
      int pieces = 0;
      for (int i = 1; i <= 4; i++) {
         ItemStack armor = InventoryUtil.equipment(target, i);
         if (armor != null && armor.isDamageableItem()) {
            sum += armor.getDamageValue();
            pieces++;
         }
      }

      this.lastPieces = pieces;
      return pieces == 0 ? -1 : sum;
   }

   private int lastPieces;

  /** 每件护甲保留耐久扣减的期望系数之和（Unbreaking 修正）。 */
   static double keepSum(LivingEntity target) {
      double s = 0.0;
      for (int i = 1; i <= 4; i++) {
         ItemStack armor = InventoryUtil.equipment(target, i);
         if (armor != null && armor.isDamageableItem() && InventoryUtil.isArmor(armor)) {
            int l = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(34), armor);
            s += l <= 0 ? 1.0 : 0.6 + 0.4 / (l + 1);
         }
      }

      return s;
   }

  /**
  * 新周期开始（Burst fresh 已执行）：结算上一周期，开新周期。
  * 上一周期的 S04 回显要约 1 RTT 才到，所以结算放在本次 fresh（≥ Burst Interval 之后）——
  * 本次 fresh 的回显还没到，读数正好是"上一周期全部 + 更早"的累计。
  *
  * @param plannedPerPiece 本次 burst 计划的每件耗损（DP 结果）
  * @return 若刚好结算出一条记录且锁定了新打法，返回描述字符串（Debug 用），否则 null
  */
   String onFresh(LivingEntity target, int arm, int plannedPerPiece, int tick, int maxCycleTicks) {
      String msg = null;
      int now = this.armorSum(target);
      if (this.curArm >= 0 && target == this.curTarget && now >= 0 && this.curBase >= 0
         && this.lastPieces == this.curPieces && now >= this.curBase && tick - this.curStartTick <= maxCycleTicks) {
         msg = this.record(this.curArm, now - this.curBase, this.curExpected);
      }

      this.curArm = arm;
      this.curTarget = target;
      this.curBase = now;
      this.curPieces = this.lastPieces;
      this.curStartTick = tick;
      this.curExpected = plannedPerPiece * keepSum(target);
      return msg;
   }

  /** 同周期追加的 burst（mid）。 */
   void onMid(LivingEntity target, int plannedPerPiece) {
      if (target == this.curTarget && this.curArm >= 0) {
         this.curExpected += plannedPerPiece * keepSum(target);
      }
   }

  /** 包私有：供 bench 直接喂结果。 */
   String record(int arm, int act, double exp) {
      this.cycles[arm]++;
      this.actual[arm] += act;
      this.expected[arm] += exp;
      if (this.locked >= 0) {
         this.sinceLock++;
         return null;
      }

      for (int i = 0; i < ARMS; i++) {
         if (this.cycles[i] < EXPLORE_CYCLES) {
            return null;
         }
      }

      int best = 0;
      for (int i = 1; i < ARMS; i++) {
         if (this.actual[i] / this.cycles[i] > this.actual[best] / this.cycles[best]) {
            best = i;
         }
      }

      this.locked = best;
      this.sinceLock = 0;
      return this.summary();
   }

   String summary() {
      StringBuilder sb = new StringBuilder("AB calib");
      for (int i = 0; i < ARMS; i++) {
         sb.append(String.format(" | %s %d cyc %.2f/%.2f per cycle", NAMES[i], this.cycles[i],
            this.cycles[i] == 0 ? 0.0 : this.actual[i] / this.cycles[i], this.cycles[i] == 0 ? 0.0 : this.expected[i] / this.cycles[i]));
      }

      if (this.locked >= 0) {
         sb.append(" -> lock ").append(NAMES[this.locked]);
      }

      return sb.toString();
   }

   private void resetStats() {
      for (int i = 0; i < ARMS; i++) {
         this.cycles[i] = 0;
         this.actual[i] = 0.0;
         this.expected[i] = 0.0;
      }

      this.locked = -1;
      this.sinceLock = 0;
   }

  /** 换目标 / 脱战：只丢弃进行中的周期，打法统计保留（同一服务器上结论不变）。 */
   void dropCycle() {
      this.curArm = -1;
      this.curTarget = null;
      this.curBase = -1;
   }

  /** 模块关闭：全部清掉。 */
   void reset() {
      this.dropCycle();
      this.resetStats();
   }
}
