package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * Modern (NTE 1.0-SNAPSHOT) LookTP：按住左 Alt + 右键，传送到准星看着的方块（射线 10000 格）。
 * 路径按每 4 格一个点拆分；默认一次性连发位置包，Clientside Teleport 时改为每 tick 用移动包走一个点、
 * 本地位置锁住，走完再把本地位置放到终点。途中收到拉回即失败。
 */
@ModuleInfo(
   name = "LookTP",
   category = Categor.Misc
)
public class LookTP extends Module {
   private final BoolValue tpOnGroundPacket = new BoolValue("TP On Ground Packet", true, this);
   private final BoolValue clientsideTeleport = new BoolValue("Clientside Teleport", false, this);
   private final TimerUtil timer = new TimerUtil();
   private List<Vec3> clientsidePath;
   private int pathIndex;
   private Vec3 lockPosition;
   private Vec3 targetPosition;
   private boolean waitingForTeleport;

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.reset();
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null || !this.isMovingServerSide()) {
         return;
      }

      if (this.lockPosition != null) {
         mc.player.setDeltaMovement(Vec3.ZERO);
         mc.player.setPos(this.lockPosition);
      }

      Vec3 point = this.clientsidePath.get(this.pathIndex++);
      event.setX(point.x);
      event.setY(point.y);
      event.setZ(point.z);
      event.setOnGround(this.tpOnGroundPacket.get());
      if (this.pathIndex >= this.clientsidePath.size()) {
         this.clientsidePath = null;
         this.pathIndex = 0;
         this.waitingForTeleport = true;
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (this.waitingForTeleport) {
         if (this.targetPosition != null) {
            mc.player.setDeltaMovement(Vec3.ZERO);
            mc.player.setPos(this.targetPosition);
         }

         this.reset();
         NotificationManager.post(NotificationType.OKAY, "LookTP", "Teleported!");
         this.timer.reset();
      } else if (this.isMovingServerSide()) {
         if (this.lockPosition != null) {
            mc.player.setDeltaMovement(Vec3.ZERO);
            mc.player.setPos(this.lockPosition);
         }
      } else if (this.timer.hasTimeElapsed(200L) && Keyboard.isKeyDown(GLFW.GLFW_KEY_LEFT_ALT) && mc.options.keyUse.isDown()) {
         HitResult hit = mc.player.pick(10000.0, 0.1F, false);
         if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            Vec3 target = blockHit.getLocation();
            List<Vec3> path = computePath(mc.player.position(), target);
            if (path.isEmpty()) {
               NotificationManager.post(NotificationType.WARNING, "LookTP", "Failed to teleport");
            } else if (this.clientsideTeleport.get()) {
               this.clientsidePath = path;
               this.pathIndex = 0;
               this.lockPosition = mc.player.position();
               this.targetPosition = target;
               this.waitingForTeleport = false;
               mc.player.setDeltaMovement(Vec3.ZERO);
               NotificationManager.post(NotificationType.NOTIFY, "LookTP", "Teleporting...");
            } else {
               for (Vec3 point : path) {
                  PacketUtils.sendPacket(new ServerboundMovePlayerPacket.Pos(point.x, point.y, point.z, this.tpOnGroundPacket.get(), mc.player.horizontalCollision));
               }

               mc.player.setPos(target);
               NotificationManager.post(NotificationType.OKAY, "LookTP", "Teleported!");
            }

            this.timer.reset();
         }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (mc.player != null
         && event.getState() == PacketEvent.State.INCOMING
         && (this.isMovingServerSide() || this.waitingForTeleport)
         && event.getPacket() instanceof ClientboundPlayerPositionPacket) {
         this.reset();
         NotificationManager.post(NotificationType.WARNING, "LookTP", "Failed to teleport");
         this.timer.reset();
      }
   }

   private boolean isMovingServerSide() {
      return this.clientsidePath != null && this.pathIndex < this.clientsidePath.size();
   }

   private void reset() {
      this.clientsidePath = null;
      this.pathIndex = 0;
      this.lockPosition = null;
      this.targetPosition = null;
      this.waitingForTeleport = false;
   }

   private static List<Vec3> computePath(Vec3 from, Vec3 to) {
      List<Vec3> path = new ArrayList<>();
      if (!finite(from) || !finite(to)) {
         return path;
      }

      double distance = from.distanceTo(to);
      if (!(distance > 0.0) || !Double.isFinite(distance)) {
         return path;
      }

      int steps = Math.max(1, (int)Math.ceil(distance / 4.0));
      for (int i = 1; i <= steps; i++) {
         path.add(from.lerp(to, (double)i / steps));
      }

      return path;
   }

   private static boolean finite(Vec3 v) {
      return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
   }
}
