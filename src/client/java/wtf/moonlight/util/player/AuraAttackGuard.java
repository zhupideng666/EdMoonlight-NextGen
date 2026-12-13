package wtf.moonlight.util.player;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.util.misc.InstanceAccess;

/** Keep the origin of buffered Aura attacks without retaining sent packets or affecting manual attacks. */
public final class AuraAttackGuard implements InstanceAccess {
   private static final ReferenceQueue<Packet<?>> COLLECTED = new ReferenceQueue<>();
   private static final Map<PacketKey, Origin> ORIGINS = new HashMap<>();
   private static final ThreadLocal<Context> ACTIVE = new ThreadLocal<>();
   private static volatile DispatchPose dispatchPose;

   private record Origin(KillAura aura, long generation, int id, UUID uuid, ItemStack held) {
   }

   private record Context(KillAura aura, LivingEntity target) {
   }

   private record DispatchPose(Object connection, double x, double y, double z, float yaw, float pitch,
                               int slot, boolean position, boolean rotation) {
   }

   public static final class Scope implements AutoCloseable {
      private final Context previous;
      private Scope(Context previous) { this.previous = previous; }
      @Override public void close() {
         if (this.previous == null) ACTIVE.remove();
         else ACTIVE.set(this.previous);
      }
   }

   public static Scope begin(LivingEntity target, KillAura aura) {
      Context previous = ACTIVE.get();
      if (aura != null && aura.isEnabled()) ACTIVE.set(new Context(aura, target));
      return new Scope(previous);
   }

   public static boolean isAuraAttack(Entity target) {
      Context context = ACTIVE.get();
      return context != null && context.target == target;
   }

   public static void trackCurrent(Packet<?> packet) {
      Context context = ACTIVE.get();
      if (context != null && (packet instanceof net.minecraft.network.protocol.game.ServerboundSwingPacket
         || packet instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket attack
            && attack.entityId() == context.target.getId())) {
         track(packet, context.target, context.aura);
      }
   }

  /** Called after the final outgoing cancellation check, including each individual NoEvent replay packet. */
   public static synchronized void onDispatch(Packet<?> packet) {
      if (!(packet instanceof net.minecraft.network.protocol.game.ServerboundMovePlayerPacket)
         && !(packet instanceof net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket)) return;
      DispatchPose old = dispatchPose;
      Object connection = mc.getConnection();
      if (old == null || old.connection != connection) old = new DispatchPose(connection, 0, 0, 0, 0, 0, 0, false, false);
      double x = old.x, y = old.y, z = old.z;
      float yaw = old.yaw, pitch = old.pitch;
      int slot = old.slot;
      boolean position = old.position, rotation = old.rotation;
      if (packet instanceof net.minecraft.network.protocol.game.ServerboundMovePlayerPacket move) {
         if (move.hasPos) { x = move.x; y = move.y; z = move.z; position = true; }
         if (move.hasRot) { yaw = move.yRot; pitch = move.xRot; rotation = true; }
      } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket carried) {
         slot = carried.getSlot();
      }
      dispatchPose = new DispatchPose(connection, x, y, z, yaw, pitch, slot, position, rotation);
   }

  // Attack packets are records: equality by entity id would let a new attack reauthorize an old queued one.
   private static final class PacketKey extends WeakReference<Packet<?>> {
      private final int hash;

      PacketKey(Packet<?> packet, ReferenceQueue<Packet<?>> queue) {
         super(packet, queue);
         this.hash = System.identityHashCode(packet);
      }

      @Override
      public int hashCode() {
         return this.hash;
      }

      @Override
      public boolean equals(Object other) {
         return this == other || other instanceof PacketKey key && this.get() != null && this.get() == key.get();
      }
   }

   private AuraAttackGuard() {
   }

   public static synchronized void track(Packet<?> packet, LivingEntity target, KillAura aura) {
      expunge();
      ORIGINS.putIfAbsent(new PacketKey(packet, COLLECTED), new Origin(aura, aura.attackGeneration(), target.getId(), target.getUUID(), mc.player.getMainHandItem().copy()));
   }

   public static boolean allowReplay(Packet<?> packet) {
      if (!(packet instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket)
         && !(packet instanceof net.minecraft.network.protocol.game.ServerboundSwingPacket)) {
         return true;
      }
      Origin origin;
      synchronized (AuraAttackGuard.class) {
         expunge();
         origin = ORIGINS.get(new PacketKey(packet, null));
      }
      if (origin == null) {
         return true;
      }
      if (!mc.isSameThread() || mc.level == null || !origin.aura.isEnabled()
         || origin.generation != origin.aura.attackGeneration()) {
         return false;
      }
      Entity entity = mc.level.getEntity(origin.id);
      if (!(entity instanceof LivingEntity living) || !origin.uuid.equals(living.getUUID())
         || living != origin.aura.target || !origin.aura.canAttackTarget(living)
         || !ItemStack.isSameItemSameComponents(origin.held, mc.player.getMainHandItem())) return false;
      DispatchPose pose = dispatchPose;
      var gapple = wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.AutoGapple.class);
      if (gapple != null && gapple.isEnabled() && gapple.eating) {
  // AutoGapple holds every C03 while eating, so the dispatched pose is frozen at the start of the apple and this
  // ray only passed targets in that one direction (hits "only in front"). 1.8.9 has no such check here: while
  // eating, AutoGapple.prepareDirectAttack (Grim Reach cancelBuffer model) alone decides which hits go out.
         return true;
      }
      if (pose == null || pose.connection != mc.getConnection() || !pose.position || !pose.rotation
         || pose.slot != mc.player.getInventory().getSelectedSlot()) return false;
      var eyes = new net.minecraft.world.phys.Vec3(pose.x, pose.y + mc.player.getEyeHeight(), pose.z);
      float[] facing = {pose.yaw, pose.pitch};
  // Grim Reach checks an attack against the look of the movement packet that follows it as well as the last one
  // (vanilla attacks with the crosshair it sends next), so the rotation about to be sent is valid too.
      float[] pending = RotationUtil.currentRotation != null ? RotationUtil.currentRotation
         : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      double attackRange = origin.aura.getMaximumAttackRange();
      double wallRange = Math.min(attackRange, origin.aura.wallAttackRange.getValue());
      return CombatRaycast.hitsTarget(living, eyes, facing, attackRange, false)
         || CombatRaycast.hitsTarget(living, eyes, pending, attackRange, false)
         || origin.aura.throughWalls.get() && (CombatRaycast.hitsTarget(living, eyes, facing, wallRange, true)
            || CombatRaycast.hitsTarget(living, eyes, pending, wallRange, true));
   }

   private static void expunge() {
      PacketKey key;
      while ((key = (PacketKey)COLLECTED.poll()) != null) {
         ORIGINS.remove(key);
      }
   }
}
