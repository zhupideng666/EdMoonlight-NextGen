package wtf.moonlight.module.impl.combat;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

import wtf.moonlight.util.packet.PacketUtils;

/**
 * ArmorBreaker Burst（同 tick 多击，HvH 用；会被任何 multi-hit 检查判定）。
 *
 * <p>机制（1.8.9 源码）：服务端同一 tick 内按序处理包，目标 hurtResistantTime 不递减；
 * 免疫期内 amount &gt; lastDamage 就结算差额并扣护甲（每件 max(1,⌊差额/4⌋)）。
 * amount = attr(上一个 C03 时手持) × 暴击 + 附魔(当前手持)，所以 attr 源和锋利源可以是两把不同的武器：
 * 换 attr 源 → C03（刷新 attr）→ 换锋利源 → C02，就能打出任意 (attr, 锋利) 组合。
 * 一个周期内按升序打完所有组合，每多一级护甲每件多扣 1。</p>
 *
 * <p>只在 AttackEvent（KillAura 的 C02 之前）调用：前 n-1 击由这里直接发（C0E/C03/C02），
 * 最后一级只摆好手持和 attr，让 KillAura 自己的 C02 打出去。</p>
 */
final class ArmorBreakerBurst {
   private static final int MAX = 64;
   /** 候选：attr 源槽位、锋利源槽位（-1 = 空手）、预测结算值。 */
   private final int[] attrSlot = new int[MAX];
   private final int[] bonusSlot = new int[MAX];
   private final float[] amount = new float[MAX];
   /** 候选是否要求暴击（Vanilla 伪造下落：C04 抬 0.0625 再落回、onGround=false → 服务端 fallDistance&gt;0）。 */
   private final boolean[] critFlag = new boolean[MAX];
   /** Vanilla：每个 (attr, 锋利) 组合同时枚举暴击 / 不暴击两种，结算值个数约翻倍（暴击只乘 attr）。 */
   boolean spoofCrit;
   private int size;
   /** DP 结果：选中的候选下标（升序）。 */
   private final int[] path = new int[MAX];
   private int pathLen;
   private final int[] dpArmor = new int[MAX];
   private final int[] dpPrev = new int[MAX];
   /** 本周期最后一击的预测结算值（= 服务端 lastDamage 估计）、周期首击 tick、目标。 */
   float last;
   int freshTick = -1000;
   LivingEntity target;
   /** Debug：本次计划的命中数与预计每件护甲耗损。 */
   int plannedHits;
   int plannedArmor;

   /** 护甲每件扣减：damageEntity 收到的是差额 d；格挡时先 (1+d)/2（Player.damageEntity），再 max(1,⌊d/4⌋)。 */
   private static int armorLoss(float d, boolean blocking) {
      if (blocking) {
         d = (1.0F + d) * 0.5F;
      }

      return Math.max(1, (int)(d / 4.0F));
   }

   /**
    * 枚举 (attr 源, 锋利源) 组合并按升序挑出护甲耗损最大的子序列。
    * @param floor 新周期传 0（首击按全额），否则传 last（只有 &gt; last 的能被接受）
    * @return 计划命中数（0 = 没有能被接受的组合）
    */
   int plan(LocalPlayer player, LivingEntity target, boolean crit, boolean fresh, float floor) {
      return this.plan(player, target, crit, fresh, floor, Float.NaN);
   }

   /**
    * @param fixedAttr NaN = attr 源自由选择（每击前用 C03 刷新）；否则 = 不刷新 attr（None 打法），
    *                  所有组合都用这个物品 attr（服务端当前值），只换锋利源。attrSlot 记为 -1。
    */
   int plan(LocalPlayer player, LivingEntity target, boolean crit, boolean fresh, float floor, float fixedAttr) {
      this.size = 0;
      java.util.List<ItemStack> inv = player.getInventory().getNonEquipmentItems();
      if (!Float.isNaN(fixedAttr)) {
         float attr = ArmorBreakerServerModel.withPotions(player, fixedAttr);
         for (int b = 0; b < 36; b++) {
            if (!isWeapon(inv.get(b)) || this.seenBonus(inv, b)) {
               continue;
            }

            float v = ArmorBreakerServerModel.predictAmount(attr, crit, inv.get(b), target);
            if (v > floor && v > 0.0F && this.size < MAX) {
               this.insert(-1, b, v, crit);
            }
         }

         return this.solve(fresh, floor, target instanceof Player p && p.isBlocking());
      }

      for (int a = 0; a < 36; a++) {
         if (!isWeapon(inv.get(a)) || this.seenAttr(inv, a)) {
            continue;
         }

         float attr = ArmorBreakerServerModel.withPotions(player, ArmorBreakerLadder.itemAttr(inv.get(a)));
         for (int b = 0; b < 36; b++) {
            if (!isWeapon(inv.get(b)) || this.seenBonus(inv, b)) {
               continue;
            }

            // 先枚举不暴击：同结算值时留包更少的那个
            for (int c = 0; c < 2; c++) {
               boolean wantCrit = this.spoofCrit ? c == 1 : crit;
               if (!this.spoofCrit && c == 1) {
                  break;
               }

               float v = ArmorBreakerServerModel.predictAmount(attr, wantCrit, inv.get(b), target);
               if (v > floor && v > 0.0F && this.size < MAX) {
                  this.insert(a, b, v, wantCrit);
               }
            }
         }
      }

      return this.solve(fresh, floor, target instanceof Player p && p.isBlocking());
   }

   private static boolean isWeapon(ItemStack s) {
      return s != null && (InventoryUtil.isSword(s) || InventoryUtil.isAxe(s));
   }

   /** 前面已有 attr 相同的武器（只枚举一次）。 */
   private boolean seenAttr(java.util.List<ItemStack> inv, int a) {
      float v = ArmorBreakerLadder.itemAttr(inv.get(a));
      for (int i = 0; i < a; i++) {
         if (isWeapon(inv.get(i)) && ArmorBreakerLadder.itemAttr(inv.get(i)) == v) {
            return true;
         }
      }

      return false;
   }

   private boolean seenBonus(java.util.List<ItemStack> inv, int b) {
      float v = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), inv.get(b));
      for (int i = 0; i < b; i++) {
         if (isWeapon(inv.get(i)) && InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), inv.get(i)) == v) {
            return true;
         }
      }

      return false;
   }

   /** 按结算值升序插入，相同结算值只留一个（服务端看到的是同一个 amount，第二个必被拒）。 */
   private void insert(int a, int b, float v, boolean wantCrit) {
      int i = this.size - 1;
      while (i >= 0 && this.amount[i] > v) {
         i--;
      }

      if (i >= 0 && this.amount[i] == v) {
         return;
      }

      int at = i + 1;
      System.arraycopy(this.amount, at, this.amount, at + 1, this.size - at);
      System.arraycopy(this.attrSlot, at, this.attrSlot, at + 1, this.size - at);
      System.arraycopy(this.bonusSlot, at, this.bonusSlot, at + 1, this.size - at);
      System.arraycopy(this.critFlag, at, this.critFlag, at + 1, this.size - at);
      this.critFlag[at] = wantCrit;
      this.amount[at] = v;
      this.attrSlot[at] = a;
      this.bonusSlot[at] = b;
      this.size++;
   }

   /** O(n²) DP：dp[i] = 以 i 结尾的最大护甲耗损；同耗损取结算值大的终点（多打血）。 */
   private int solve(boolean fresh, float floor, boolean blocking) {
      this.pathLen = 0;
      if (this.size == 0) {
         return 0;
      }

      int end = -1;
      for (int i = 0; i < this.size; i++) {
         this.dpArmor[i] = armorLoss(fresh ? this.amount[i] : this.amount[i] - floor, blocking);
         this.dpPrev[i] = -1;
         for (int j = 0; j < i; j++) {
            int v = this.dpArmor[j] + armorLoss(this.amount[i] - this.amount[j], blocking);
            if (v > this.dpArmor[i]) {
               this.dpArmor[i] = v;
               this.dpPrev[i] = j;
            }
         }

         if (end < 0 || this.dpArmor[i] >= this.dpArmor[end]) {
            end = i;
         }
      }

      for (int k = end; k >= 0; k = this.dpPrev[k]) {
         this.path[this.pathLen++] = k;
      }

      // 反转成升序
      for (int l = 0, r = this.pathLen - 1; l < r; l++, r--) {
         int t = this.path[l];
         this.path[l] = this.path[r];
         this.path[r] = t;
      }

      this.plannedHits = this.pathLen;
      this.plannedArmor = this.dpArmor[end];
      return this.pathLen;
   }

   /**
    * 执行计划：前 n-1 击直接发包，最后一击只摆好 attr 与手持（KillAura 随后的 C02 打出）。
    * 武器按 ItemStack 引用跟踪（每次 mode 2 交换都会挪动槽位）。
    */
   void execute(Minecraft mc, LivingEntity target, boolean posRefresh) {
      this.execute(mc, target, posRefresh ? ArmorBreakerCalib.POSITION : ArmorBreakerCalib.FLYING);
   }

   /** @param refresh ArmorBreakerCalib.POSITION / FLYING / NONE（NONE = 计划由 fixedAttr 生成，不发 C03） */
   void execute(Minecraft mc, LivingEntity target, int refresh) {
      if (ProtocolUtil.isNewerThanOrEqual1_9()) {
         // EdMoonlight-TODO: 1.9+ 的同 tick 多击需要按新冷却与伤害结算重新设计，不发送 1.8 Burst 序列。
         return;
      }

      java.util.List<ItemStack> inv = mc.player.getInventory().getNonEquipmentItems();
      ItemStack[] attrStack = new ItemStack[this.pathLen];
      ItemStack[] bonusStack = new ItemStack[this.pathLen];
      boolean[] keepAttr = new boolean[this.pathLen];
      for (int k = 0; k < this.pathLen; k++) {
         int a = this.attrSlot[this.path[k]];
         keepAttr[k] = a < 0;
         attrStack[k] = a < 0 ? null : inv.get(a);
         bonusStack[k] = inv.get(this.bonusSlot[this.path[k]]);
      }

      boolean posRefresh = refresh == ArmorBreakerCalib.POSITION;
      for (int k = 0; k < this.pathLen; k++) {
         float wantAttr = ArmorBreakerLadder.itemAttr(attrStack[k]);
         boolean wantCrit = this.critFlag[this.path[k]];
         boolean needAttr = !keepAttr[k] && ArmorBreakerServerModel.wireAttr() != wantAttr;
         boolean needCrit = this.spoofCrit && ArmorBreakerServerModel.wireCritState() != wantCrit;
         if (needAttr || needCrit) {
            if (!keepAttr[k]) {
               hold(mc, attrStack[k]);
            }

            // Vanilla：原地 C04 同时摆暴击状态并刷新 attr；否则无位置 / 原地 C03 只刷新 attr。不经事件，NoFall/Blink 等不会改它
            if (!this.spoofCrit || !ArmorBreakerServerModel.setCritState(wantCrit)) {
               PacketUtils.sendPacketNoEvent(posRefresh ? ArmorBreakerServerModel.refreshPacket() : new ServerboundMovePlayerPacket.StatusOnly(ArmorBreakerServerModel.lastGround(), mc.player.horizontalCollision));
            }
         }

         hold(mc, bonusStack[k]);
         if (k < this.pathLen - 1) {
            PacketUtils.sendPacketNoEvent(ServerboundInteractPacket.createAttackPacket(target, mc.player.isShiftKeyDown()));
         }
      }

      this.last = this.amount[this.path[this.pathLen - 1]];
   }

   /** 把指定物品换进手里（mode 2 数字键交换，1 个 C0E）；已在手里就不发。 */
   private static void hold(Minecraft mc, ItemStack stack) {
      java.util.List<ItemStack> inv = mc.player.getInventory().getNonEquipmentItems();
      int cur = mc.player.getInventory().getSelectedSlot();
      if (inv.get(cur) == stack) {
         return;
      }

      for (int i = 0; i < 36; i++) {
         if (inv.get(i) == stack) {
            int containerSlot = i < 9 ? i + 36 : i;
            InventoryUtil.click(mc.player.inventoryMenu.containerId, containerSlot, cur, ContainerInput.SWAP);
            NewArmorBreaker.markSwapped();
            return;
         }
      }
   }

   void reset() {
      this.last = 0.0F;
      this.freshTick = -1000;
      this.target = null;
   }
}
