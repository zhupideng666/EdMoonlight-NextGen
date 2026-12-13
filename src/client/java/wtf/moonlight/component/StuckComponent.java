package wtf.moonlight.component;

import com.cubk.EventTarget;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import org.joml.Vector2f;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.impl.movement.Stuck;
import wtf.moonlight.util.input.Keys;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.RotationUtil;

public final class StuckComponent implements InstanceAccess {
   private static double x;
   private static double y;
   private static double z;
   private static double motionX;
   private static double motionY;
   private static double motionZ;
   private static boolean onGround;
   public static Vector2f rotation;
   private static boolean onStuck = false;
   private static boolean stateChange = false;
   private static final long LEGIT_PAUSE_NANOS = 250_000_000L;
   private static boolean legitPaused;
   private static long lastInputNanos;
   private static float lastYaw;
   private static float lastPitch;
   private static int lastSlot;

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getPacket() instanceof ClientboundPlayerPositionPacket playerPosLook) {
         x = playerPosLook.change().position().x;
         y = playerPosLook.change().position().y;
         z = playerPosLook.change().position().z;
         setStuck(false, false);
      }

      if (event.getPacket() instanceof ClientboundSetEntityMotionPacket velocity && mc.player != null && velocity.id() == mc.player.getId()) {
         setStuck(false, true);
      }

      if (event.getState() == PacketEvent.State.OUTGOING && isPlayerAction(event.getPacket())) {
         onInput();
      }

      if (!onStuck && Stuck.allowResyncReply && event.getPacket() instanceof ServerboundMovePlayerPacket released && released.hasPosition()) {
  // the resync reply went out while the hold was briefly released
         Stuck.allowResyncReply = false;
      }

      if (onStuck || legitPaused) {
         if (isInteraction(event.getPacket()) && mc.player != null) {
  // Movement packets are cancelled while stuck, so serverRotation stays at the angle stuck began with.
  // Send the angle the player is aiming with now (module rotation if one is active, else the camera),
  // right before the interaction, so it happens where the player looks.
            float[] aim = RotationUtil.currentRotation != null
               ? RotationUtil.currentRotation
               : new float[]{mc.player.getYRot(), mc.player.getXRot()};
            float[] sent = RotationUtil.serverRotation;
            if (sent.length < 2 || sent[0] != aim[0] || sent[1] != aim[1]) {
               PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Rot(
                  aim[0], aim[1], onStuck ? onGround : mc.player.onGround(), mc.player.horizontalCollision));
            }

            rotation = new Vector2f(aim[0], aim[1]);
         }

         if (onStuck && event.getPacket() instanceof ServerboundMovePlayerPacket move) {
            if (Stuck.allowResyncReply && move.hasPosition()) {
  // Stuck Infinite: the position reply to our resync setback must reach the server
               Stuck.allowResyncReply = false;
            } else {
               event.setCancelled(true);
            }
         }
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player == null) {
         return;
      }

      Stuck module = Client.INSTANCE.getModuleManager().getModule(Stuck.class);
  // safety net: only the Stuck module holds the player; if it is off, nothing may keep teleporting the player back
      if (onStuck && !module.isEnabled()) {
         setStuck(false, false);
      }

      if (module.isEnabled()) {
         updateLegit(module);
      }

      if (onStuck) {
         mc.player.setPos(x, y, z);
         mc.player.setDeltaMovement(0.0, 0.0, 0.0);
      } else if (stateChange) {
         stateChange = false;
         mc.player.setPos(x, y, z);
         mc.player.setDeltaMovement(motionX, motionY, motionZ);
         mc.player.setYRot(mc.player.getYRot() + 0.01F);
      }
   }

  /** Called before vanilla handles a key, mouse button, scroll or camera turn. */
   public static void onInput() {
      if (mc.player == null || Client.INSTANCE.getModuleManager() == null) {
         return;
      }
      Stuck module = Client.INSTANCE.getModuleManager().getModule(Stuck.class);
      if (module == null || !module.isEnabled() || !module.isLegit()) {
         return;
      }

      lastInputNanos = System.nanoTime();
      legitPaused = true;
      if (onStuck) {
  // Restore momentum once, immediately. A deferred release would restore the old anchor next tick.
         mc.player.setDeltaMovement(motionX, motionY, motionZ);
      }
      onStuck = false;
      stateChange = false;
   }

   public static void resetLegit() {
      legitPaused = false;
      lastInputNanos = 0L;
      if (mc.player != null) {
         rememberInputState();
      }
   }

   private static void updateLegit(Stuck module) {
      if (!module.isLegit()) {
         if (legitPaused) {
            resetLegit();
            setStuck(true, true);
         }
         return;
      }

      if (lastYaw != mc.player.getYRot() || lastPitch != mc.player.getXRot()
         || lastSlot != mc.player.getInventory().getSelectedSlot() || hasHeldInput()) {
         onInput();
      }
      rememberInputState();

      if (legitPaused && System.nanoTime() - lastInputNanos < LEGIT_PAUSE_NANOS) {
         return;
      }
      legitPaused = false;
      if (!onStuck) {
  // Start a new hold where the player stopped, including the momentum to restore on the next release.
         setStuck(true, true);
      }
   }

   private static boolean hasHeldInput() {
      if (mc.isWindowActive()) {
         for (KeyMapping mapping : mc.options.keyMappings) {
  // Logical key states include toggle-sneak/sprint and module input; only physical input extends the pause.
            if (Keys.isPhysicallyDown(mapping)) {
               return true;
            }
         }
      }
      return false;
   }

   private static void rememberInputState() {
      lastYaw = mc.player.getYRot();
      lastPitch = mc.player.getXRot();
      lastSlot = mc.player.getInventory().getSelectedSlot();
   }

   public static void setStuck(boolean stuckRequire, boolean setStuckPos) {
      if (onStuck != stuckRequire && !stateChange) {
         stateChange = true;
      }

      onStuck = stuckRequire;
      if (setStuckPos) {
         x = mc.player.getX();
         y = mc.player.getY();
         z = mc.player.getZ();
         motionX = mc.player.getDeltaMovement().x;
         motionY = mc.player.getDeltaMovement().y;
         motionZ = mc.player.getDeltaMovement().z;
         onGround = mc.player.onGround();
      }
   }

   private static boolean isPlayerAction(Packet<?> packet) {
      return isInteraction(packet)
         || packet instanceof net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
         || packet instanceof net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket
         || packet instanceof net.minecraft.network.protocol.game.ServerboundContainerClickPacket
         || packet instanceof net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket
         || packet instanceof net.minecraft.network.protocol.game.ServerboundContainerClosePacket
         || packet instanceof net.minecraft.network.protocol.game.ServerboundSwingPacket;
   }

   private static boolean isInteraction(Packet<?> packet) {
      if (packet instanceof ServerboundUseItemOnPacket || packet instanceof ServerboundUseItemPacket
         || packet instanceof net.minecraft.network.protocol.game.ServerboundInteractPacket
         || packet instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket) {
         return true;
      }

      if (packet instanceof net.minecraft.network.protocol.game.ServerboundPlayerActionPacket action) {
         return switch (action.getAction()) {
            case START_DESTROY_BLOCK, ABORT_DESTROY_BLOCK, STOP_DESTROY_BLOCK -> true;
            default -> false;
         };
      }

      return false;
   }

   public static boolean getStuckState() {
      return onStuck;
   }
}
