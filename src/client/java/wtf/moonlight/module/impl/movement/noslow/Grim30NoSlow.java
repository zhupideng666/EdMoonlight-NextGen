// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.noslow;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.world.item.BowItem;

import com.cubk.EventTarget;
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemFood
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemPotion
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemSword
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.events.player.SprintEvent;
import wtf.moonlight.module.impl.movement.NoSlowdown;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.RotationUtil;

/**
 * PrimeGrim 礼包 Grim30NoSlow，按 Grim 2.3.65 源码修正（混淆映射：pl = rotationYaw，cqL = onGroundTicks，tR = offGroundTicks）。
 * <ul>
 *  <li>NoSlowA（checks/impl/movement/NoSlowA.java:35-44）只在<b>连续两 tick</b> 偏移 &gt; 0.001 时判定。原版按 on/offGround 奇偶取消，
 *  落地/起跳那一 tick 会连续两次不减速 → 回弹；改为严格隔一 tick 取消一次。</li>
 *  <li>已删：Heypixel 吞 C0F（GrimPlayer.java:313 TransactionOrder "skipped" + 延迟补偿停摆，2.3.65 也不需要）；
 *  moveFlying(1e-4/2e-4) 推力和蛛网 strafe(0.64)（Grim 不建模，逼近 / 超过 0.001 Simulation 阈值）。</li>
 *  <li>强制疾跑加饥饿判断：饥饿值 &lt;= 6 疾跑会触发 NoSlowB（NoSlowB.java:81）。</li>
 * </ul>
 */
public class Grim30NoSlow extends Mode<NoSlowdown> {
   public int usingItemTicks;
   private boolean cancelledLast;

   public Grim30NoSlow(String name, NoSlowdown noSlow) {
      super(name, noSlow);
   }

   @EventTarget
   public void onPreUpdate(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE) {
         return;
      }

      if (mc.player.isUsingItem()
         && !mc.player.onGround()
         && !mc.options.keyRight.isDown()
         && !mc.options.keyLeft.isDown()) {
         RotationUtil.setRotation(new float[]{mc.player.yRot + 45.0F, mc.player.xRot}, MovementCorrection.SILENT);
      }

      if (mc.player.isUsingItem() && mc.player.ed().onGroundTicks > 1 && !mc.options.keyJump.isDown()) {
         if (!mc.options.keyRight.isDown()
            && !mc.options.keyLeft.isDown()
            && !(mc.player.getUseItem().getItem() instanceof BowItem)) {
            RotationUtil.setRotation(new float[]{mc.player.yRot + 45.0F, mc.player.xRot}, MovementCorrection.SILENT);
         }
      }
   }

   @EventTarget
   public void onSprint(SprintEvent event) {
      if (mc.player.isUsingItem()
         && mc.player.zza > 0.0F
         && (mc.player.getFoodData().getFoodLevel() > 6 || mc.player.getAbilities().mayfly)) {
         mc.player.setSprinting(true);
      }
   }

   @EventTarget
   public void onRightClick(RightClickEvent event) {
      if (mc.player.ed().offGroundTicks % 2 == 1 && !mc.player.onGround()) {
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onSlowDown(SlowDownEvent event) {
      if (!mc.player.isUsingItem()) {
         this.usingItemTicks = 0;
         this.cancelledLast = false;
         return;
      }

      this.usingItemTicks++;
  // 严格交替：永远不会连续两 tick 不减速
      boolean cancelThis = !this.cancelledLast && this.usingItemTicks > 1;
      this.cancelledLast = cancelThis;
      if (!cancelThis) {
         return;
      }

      if (this.getParent().foodValue.get() && InventoryUtil.isFood(mc.player.getUseItem())) {
         GrimNoSlow.cancel(event);
      }

      if (this.getParent().potionValue.get() && InventoryUtil.isPotion(mc.player.getUseItem())) {
         GrimNoSlow.cancel(event);
      }

      if (this.getParent().swordValue.get() && NoSlowdown.isSwordOrShield(mc.player.getUseItem())) {
         GrimNoSlow.cancel(event);
      }

      if (this.getParent().bowValue.get() && mc.player.getUseItem().getItem() instanceof BowItem) {
         GrimNoSlow.cancel(event);
      }
   }
}
