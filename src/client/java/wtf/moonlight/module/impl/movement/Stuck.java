// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import net.minecraft.world.InteractionHand;

import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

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
   private final BoolValue legit = new BoolValue("Legit", false, this);
   private final BoolValue disableOnHurt = new BoolValue("Disable On Hurt", false, this);
  /**
  * Edge 3.0.0 Stuck "Infinite": every 60 held ticks send START_FALL_FLYING (no elytra), Grim answers with a
  * setback to the held position; that setback does not end Stuck, its confirm + position reply go out, and the hold
  * continues from there. Lets Stuck outlast Grim's limit on ticks without a position packet.
  */
   private final BoolValue infinite = new BoolValue("Infinite (Edge)", false, this);
   private boolean onGround = false;
   private int heldTicks;
  /** Ticks left in which an S08 counts as the answer to our START_FALL_FLYING; 0 = none expected. */
   private volatile int resyncWindow;
  /** The position reply vanilla sends after that S08 may pass the hold once. */
   public static volatile boolean allowResyncReply;

   @Override
   public void onDisable() {
      StuckComponent.resetLegit();
      StuckComponent.setStuck(false, false);
      super.onDisable();
   }

   @Override
   public void onEnable() {
      this.heldTicks = 0;
      this.resyncWindow = 0;
      allowResyncReply = false;
      StuckComponent.resetLegit();
      StuckComponent.setStuck(true, true);
   }

   public boolean isLegit() {
      return this.legit.get();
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
         if (this.resyncWindow > 0) {
  // our own resync setback: StuckComponent moves the anchor to it, the hold goes on
            this.resyncWindow = 0;
            allowResyncReply = true;
            return;
         }
         this.toggle();
         return;
      }

      if (!this.legit.get() && !StuckComponent.getStuckState()) {
         StuckComponent.setStuck(true, false);
      }

      if (this.disableOnHurt.get() && mc.player.hurtTime == 1) {
         this.getModule(Stuck.class).setEnabled(false);
      }
   }

   @EventTarget
   public void onUpdate(wtf.moonlight.events.player.UpdateEvent event) {
      if (mc.player == null || !this.infinite.get()) return;
      if (this.resyncWindow > 0) this.resyncWindow--;
      if (!StuckComponent.getStuckState()) {
         this.heldTicks = 0;
         return;
      }
      if (++this.heldTicks % 60 == 0 && this.resyncWindow == 0) {
         PacketUtils.sendPacketNoEvent(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(
            mc.player, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
         this.resyncWindow = 40;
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
