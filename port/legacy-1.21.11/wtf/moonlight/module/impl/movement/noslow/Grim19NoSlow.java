// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.noslow;
import net.minecraft.world.InteractionHand;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.ProtocolUtil;

import net.minecraft.world.item.BowItem;

import com.cubk.EventTarget;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemFood
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemPotion
// EdMoonlight-PORT: 1.8 import net.minecraft.item.ItemSword
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.module.impl.movement.NoSlowdown;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.DebugUtil;

/** RiseGrim 礼包 Grim19NoSlow，逻辑未改，仅适配 Moonlight API / ViaVersion 4.x。 */
public class Grim19NoSlow extends Mode<NoSlowdown> {
   int useTicks;

   public Grim19NoSlow(String name, NoSlowdown noSlow) {
      super(name, noSlow);
   }

   @EventTarget
   public void onPreMotion(MotionEvent event) {
      if (!event.isPre()) {
         return;
      }

      // Grim 2.3.65 PacketPlayerDigging:39-71：副手为空时只有 1.15+ 客户端版本才会把 slowedByUsingItem 置 false，
      // 1.9-1.14 下该包无效、仍会被 NoSlowA 判定，因此只在 1.15+ 发
      if (mc.player.isUsingItem() && ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_15)) {
         // EdMoonlight: 1.8 客户端经 ViaRewind 直接发 1.9+ 的包；NextGen 客户端本身就是 1.21，直接发原生包
         // 1.19+ 带 sequence 的 USE_ITEM、1.9~1.18 不带：1.21 包由 ViaFabricPlus 按服务器版本翻译
         PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(net.minecraft.world.InteractionHand.OFF_HAND));

         this.useTicks++;
      } else if (mc.player.isUsingItem() && mc.player.tickCount % 5 == 0) {
         DebugUtil.sendMessage("use 1.15+ for this bypass (Grim 2.3.65)");
      } else {
         this.useTicks = 0;
      }
   }

   @EventTarget
   public void onSlowDown(SlowDownEvent event) {
      // 版本不满足时上面的绕过包没发，去减速只会被 NoSlowA 抓，保持原版减速
      if (!ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_15)) {
         return;
      }

      if (this.getParent().foodValue.get() && mc.player.isUsingItem() && InventoryUtil.isFood(mc.player.getMainHandItem())) {
         GrimNoSlow.cancel(event);
      }

      if (this.getParent().potionValue.get() && mc.player.isUsingItem() && InventoryUtil.isPotion(mc.player.getMainHandItem())) {
         GrimNoSlow.cancel(event);
      }

      if (this.getParent().swordValue.get() && mc.player.isUsingItem() && InventoryUtil.isSword(mc.player.getMainHandItem())) {
         GrimNoSlow.cancel(event);
      }

      if (this.getParent().bowValue.get() && mc.player.isUsingItem() && mc.player.getMainHandItem().getItem() instanceof BowItem) {
         GrimNoSlow.cancel(event);
      }
   }
}
