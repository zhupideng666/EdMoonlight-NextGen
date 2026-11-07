// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import net.minecraft.world.InteractionHand;

import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;

import com.cubk.EventTarget;
import org.joml.Vector2f;
import wtf.moonlight.Client;
import wtf.moonlight.component.StuckComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.packet.PacketUtils;

@ModuleInfo(
   name = "Stuck",
   category = Categor.Movement
)
public class Stuck extends Module {
   private final BoolValue disableOnHurt = new BoolValue("Disable On Hurt", false, this);
   private boolean onGround = false;
   private Vector2f rotation;

   @Override
   public void onDisable() {
      StuckComponent.setStuck(false, false);
      super.onDisable();
   }

   @Override
   public void onEnable() {
      StuckComponent.setStuck(true, true);
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      // 26.2: packets arrive on the netty thread. The setback (S08) disables this module, but the event manager may still
      // deliver this packet / the next ones to the handler; re-arming the stuck state then left the player frozen in
      // place (teleported back every tick, yaw reset by the server) with the module already off.
      if (!this.isEnabled()) {
         return;
      }

      if (event.getPacket() instanceof ClientboundPlayerPositionPacket) {
         this.toggle();
         return;
      }

      if (!StuckComponent.getStuckState()) {
         StuckComponent.setStuck(true, false);
      }

      if (this.disableOnHurt.get() && mc.player.hurtTime == 1) {
         this.getModule(Stuck.class).setEnabled(false);
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.setEnabled(false);
   }

   public static void throwPearl(Vector2f current) {
      if (Client.INSTANCE.getModuleManager().getModule(Stuck.class).isEnabled()) {
         mc.player.yRot = current.x;
         mc.player.xRot = current.y;
         float f = mc.options.sensitivity().get().floatValue() * 0.6F + 0.2F;
         float gcd = f * f * f * 1.2F;
         current.x = current.x - current.x % gcd;
         current.y = current.y - current.y % gcd;
         if (!StuckComponent.rotation.equals(current)) {
            PacketUtils.sendPacket(
               new ServerboundMovePlayerPacket.Rot(current.x, current.y, Client.INSTANCE.getModuleManager().getModule(Stuck.class).onGround, mc.player.horizontalCollision)
            );
         }

         StuckComponent.rotation = current;
         PacketUtils.sendPacket(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
      }
   }
}
