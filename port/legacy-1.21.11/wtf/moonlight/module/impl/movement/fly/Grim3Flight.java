// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.fly;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.ProtocolUtil;



import com.cubk.EventTarget;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.rise.Mode;

/** RiseGrim 礼包 Grim3Flight，逻辑未改，仅适配 Moonlight API。 */
public class Grim3Flight extends Mode<Fly> {
   private int airTicks;

   public Grim3Flight(String name, Fly flight) {
      super(name, flight);
   }

   @EventTarget
   public void onPreUpdate(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE) {
         if (!mc.player.onGround()) {
            this.airTicks++;
         } else {
            this.airTicks = 0;
         }
      }
   }

   @EventTarget
   public void onPostMotion(MotionEvent event) {
      if (event.isPost()) {
         if (!mc.player.onGround()) {
            this.sendStartFallFlying();
         }
      }
   }

   @Override
   public void onEnable() {
      this.airTicks = 0;
      super.onEnable();
   }

   @Override
   public void onDisable() {
      this.airTicks = 0;
      super.onDisable();
   }

   private void sendStartFallFlying() {
      if (ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_9)) {
         // EdMoonlight: 1.8 客户端经 ViaRewind 直接发 1.9+ 的包；NextGen 客户端本身就是 1.21，直接发原生包
         PacketUtils.sendPacketNoEvent(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(mc.player, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
      }
   }
}
