package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * Prime 6.9.9 Disabler → Vulcan Checks（KqMode，完整版）：
 * Omni-Sprint：每 tick 一对 START/STOP_SPRINTING；Strafe and Jump：每 5 tick 在脚下发 STOP_DESTROY_BLOCK；
 * Auto Clicker：每 100 tick（没开界面时）发 START_DESTROY_BLOCK；
 * Scaffold：空中每 9 tick 70% 概率、地面按住潜行 20% 概率、地面没按潜行每 9 tick 发 START_SNEAKING（Vulcan 对潜行放宽搭路检测，
 * 只对 ≤1.21.5 服务端有这个包，经 ViaFabricPlus 发）；
 * Miscellaneous：进服时不发客户端品牌包（Prime 里是不发 MC|Brand，要在进服前开好）；
 * Reach：一直 Blink，每 2 tick 放一次（开着 Fly 时不 Blink）。
 * Keep Sprint 在 Prime 6.9.9 里只是个没人读的开关，不对齐。
 * <p>
 * 和 Prime 不同的默认值：Reach 默认关（一直 Blink = 自己的操作总晚一 tick）；
 * 另保留  的 Fast Use（每 7 tick 发 DROP_ITEM），默认关（原版服务端会真的丢出手里的一个物品）。
 */
public class PrimeVulcanDisabler extends Mode<Disabler> {
   private final BoolValue sprint = this.bool("Omni-Sprint", true);
   private final BoolValue autoClicker = this.bool("Auto Clicker", true);
   private final BoolValue reach = this.bool("Reach (4.5 Block)", false);
   private final BoolValue movement = this.bool("Strafe and Jump", true);
   private final BoolValue scaffold = this.bool("Scaffold", true);
   private final BoolValue misc = this.bool("Miscellaneous (Brand)", true);
   private final BoolValue fastUse = this.bool("Fast Use (drops items)", false);
   private boolean blinkOwned;

   public PrimeVulcanDisabler(String name, Disabler parent) {
      super(name, parent);
   }

   @Override
   public void onDisable() {
      this.releaseBlink();
   }

   private void releaseBlink() {
      if (this.blinkOwned) {
         this.blinkOwned = false;
         BlinkComponent.blinking = false;
         BlinkComponent.dispatch();
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (this.misc.get()
         && event.getState() == PacketEvent.State.OUTGOING
         && event.getPacket() instanceof ServerboundCustomPayloadPacket packet
         && packet.payload() instanceof BrandPayload) {
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null || mc.getConnection() == null || mc.player.tickCount < 20) {
         return;
      }

      int tick = mc.player.tickCount;
      if (this.sprint.get()) {
         PacketUtils.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
         PacketUtils.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
      }

      BlockPos feet = mc.player.blockPosition();
      if (this.movement.get() && tick % 5 == 0) {
         PacketUtils.sendPacket(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, feet, Direction.UP));
      }

      if (this.autoClicker.get() && tick % 100 == 0 && mc.gui.screen() == null) {
         PacketUtils.sendPacket(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, feet, Direction.UP));
      }

      if (this.scaffold.get()) {
         boolean onGround = mc.player.onGround();
         boolean sneakKey = mc.options.keyShift.isDown();
         if (!onGround && tick % 9 == 0 && Math.random() <= 0.7) {
            ProtocolUtil.sendLegacySneak(true);
         }

         if (onGround && sneakKey && Math.random() <= 0.2) {
            ProtocolUtil.sendLegacySneak(true);
         }

         if (onGround && !sneakKey && tick % 9 == 0) {
            ProtocolUtil.sendLegacySneak(true);
         }
      }

      if (this.fastUse.get() && tick % 7 == 0) {
         PacketUtils.sendPacket(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ITEM, BlockPos.ZERO, Direction.DOWN));
      }

      if (this.reach.get() && !this.getModule(Fly.class).isEnabled()) {
         this.blinkOwned = true;
         BlinkComponent.blinking = true;
         if (tick % 2 == 0) {
            BlinkComponent.dispatch();
         }
      } else {
         this.releaseBlink();
      }
   }
}
