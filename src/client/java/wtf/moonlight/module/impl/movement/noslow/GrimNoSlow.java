// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.noslow;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.item.BowItem;

import com.cubk.EventTarget;
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemFood
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemPotion
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemSword
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.module.impl.movement.NoSlowdown;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * PrimeGrim 礼包 GrimNoSlow，逻辑未改，仅适配 Moonlight API。
 * 混淆映射：l = ServerboundSetCarriedItemPacket，SlotComponent.bQ() = 服务端真实槽位（SpoofSlotComponent.getRealSlot）。
 * Moonlight 的 SlowDownEvent 不读取取消标记，Prime 的“取消减速”等价为把前进/横移倍率设为 1。
 */
public class GrimNoSlow extends Mode<NoSlowdown> {
   public GrimNoSlow(String name, NoSlowdown noSlow) {
      super(name, noSlow);
   }

   @EventTarget
   public void onPreMotion(MotionEvent event) {
      if (event.isPre()) {
         this.applyFood();
         this.applyPotion();
         this.applySword();
         this.applyBow();
      }
   }

   @EventTarget
   public void onSlowDown(SlowDownEvent event) {
      if (this.getParent().foodValue.get() && mc.player.isUsingItem() && InventoryUtil.isFood(mc.player.getUseItem())) {
         cancel(event);
      }

      if (this.getParent().potionValue.get() && mc.player.isUsingItem() && InventoryUtil.isPotion(mc.player.getUseItem())) {
         cancel(event);
      }

      if (this.getParent().swordValue.get() && mc.player.isUsingItem() && NoSlowdown.isSwordOrShield(mc.player.getUseItem())) {
         cancel(event);
      }

      if (this.getParent().bowValue.get() && mc.player.isUsingItem() && mc.player.getUseItem().getItem() instanceof BowItem) {
         cancel(event);
      }
   }

   static void cancel(SlowDownEvent event) {
      event.setForward(1.0F);
      event.setStrafe(1.0F);
   }

   private void applyFood() {
      if (this.getParent().foodValue.get() && mc.player.isUsingItem() && InventoryUtil.isFood(mc.player.getUseItem())) {
         this.sendSlotSwap();
      }
   }

   private void applyPotion() {
      if (this.getParent().potionValue.get() && mc.player.isUsingItem() && InventoryUtil.isPotion(mc.player.getUseItem())) {
         this.sendSlotSwap();
      }
   }

   private void applySword() {
      if (this.getParent().swordValue.get() && mc.player.isUsingItem() && NoSlowdown.isSwordOrShield(mc.player.getUseItem())) {
         this.sendSlotSwap();
      }
   }

   private void applyBow() {
      if (this.getParent().bowValue.get() && mc.player.isUsingItem() && mc.player.getUseItem().getItem() instanceof BowItem) {
         this.sendSlotSwap();
      }
   }

   private void sendSlotSwap() {
      PacketUtils.sendPacket(new ServerboundSetCarriedItemPacket(SpoofSlotComponent.getRealSlot() % 8 + 1));
      PacketUtils.sendPacket(new ServerboundSetCarriedItemPacket(SpoofSlotComponent.getRealSlot()));
   }
}
