package wtf.moonlight.util.packet;
import net.minecraft.core.BlockPos;

import java.util.Arrays;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.RunningOnDifferentThreadException;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.util.NetworkAPI;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.RotationUtil;

public class PacketUtils implements InstanceAccess {
   private static final ThreadLocal<Submission> SUBMISSION = new ThreadLocal<>();

   private static final class Submission {
      final Packet<?> packet;
      boolean submitted;

      Submission(Packet<?> packet) { this.packet = packet; }
   }

  /** True only if this send passed all outgoing guards and buffers; not a remote acknowledgement. */
   public static boolean trySendPacket(Packet<?> packet, boolean noEvent) {
      Submission previous = SUBMISSION.get();
      Submission attempt = new Submission(packet);
      SUBMISSION.set(attempt);
      try {
         if (noEvent) sendPacketNoEvent(packet);
         else sendPacket(packet);
         return attempt.submitted;
      } finally {
         if (previous == null) SUBMISSION.remove();
         else SUBMISSION.set(previous);
      }
   }

   public static void onPacketSubmitted(Packet<?> packet) {
      Submission attempt = SUBMISSION.get();
      if (attempt != null && attempt.packet == packet) attempt.submitted = true;
   }

   public static void sendPacket(Packet<?> packet) {
      if (!wtf.moonlight.util.player.AuraAttackGuard.allowReplay(packet)) return;
      if (mc.getConnection() != null) mc.getConnection().send(packet);
   }

   public static void sendPacketNoEvent(Packet<?> packet) {
      if (!wtf.moonlight.util.player.AuraAttackGuard.allowReplay(packet)) return;
      if (mc.getConnection() != null) mc.getConnection().getConnection().sendPacketNoEvent(packet);
   }

   public static void queue(Packet packet) {
      if (packet == null) {
         System.out.println("Packet is null");
      } else if (isClientPacket(packet)) {
         sendPacketNoEvent(packet);
      } else {
         packet.handle(mc.getConnection().getConnection().getPacketListener());
      }
   }

  /**
  * 对应 Prime {@code PacketUtil.receive}：把服务端包当作刚收到的包重新走一遍
  * INCOMING PacketEvent（可被其他模块取消），未取消则交给 NetHandler 处理。
  */
   public static void receive(Packet<?> packet) {
      if (packet != null && mc.getConnection() != null) {
         PacketListener handler = mc.getConnection().getConnection().getPacketListener();
         PacketEvent event = new PacketEvent(packet, handler, PacketFlow.CLIENTBOUND, PacketEvent.State.INCOMING);
         Client.INSTANCE.getEventManager().call(event);
         if (!event.isCancelled()) {
            try {
               ((Packet<PacketListener>)event.getPacket()).handle(handler);
            } catch (RunningOnDifferentThreadException ignored) {
            }
         }
      }
   }

  // ---- 26.2 packet shapes (1.8 C02PacketUseEntity / C03PacketPlayer / S08 / S12 helpers) ----

  /** 1.8 new C02PacketUseEntity(entity, ATTACK): 26.2 has its own attack packet. */
   public static ServerboundAttackPacket attackPacket(Entity target) {
      ServerboundAttackPacket packet = new ServerboundAttackPacket(target.getId());
      var manager = Client.INSTANCE.getModuleManager();
      var aura = manager == null ? null : manager.getModule(wtf.moonlight.module.impl.combat.KillAura.class);
      if (aura != null && aura.isEnabled() && target instanceof net.minecraft.world.entity.LivingEntity living) {
         wtf.moonlight.util.player.AuraAttackGuard.track(packet, living, aura);
      }
      return packet;
   }

  /**
  * 1.8 new C02PacketUseEntity(entity, INTERACT): 26.2 merged INTERACT/INTERACT_AT into one packet that always
  * carries a location relative to the entity; use the point where the look ray hits the entity box
  * (vanilla does the same), the box centre when the ray misses.
  */
   public static ServerboundInteractPacket interactPacket(Entity target, boolean sneaking, InteractionHand hand) {
      Vec3 eye = mc.player.getEyePosition(1.0F);
      Vec3 look = mc.player.getViewVector(1.0F);
      net.minecraft.world.phys.AABB box = target.getBoundingBox().inflate(target.getPickRadius());
      Vec3 hit = box.clip(eye, eye.add(look.scale(8.0))).orElse(box.getCenter());
      return new ServerboundInteractPacket(target.getId(), hand, hit.subtract(target.getX(), target.getY(), target.getZ()), sneaking);
   }

  /** 1.8 C02PacketUseEntity with action ATTACK. */
   public static boolean isAttack(Packet<?> packet) {
      return packet instanceof ServerboundAttackPacket;
   }

  /** Entity id of a C02 (attack or interact), -1 for other packets. */
   public static int useEntityId(Packet<?> packet) {
      if (packet instanceof ServerboundAttackPacket attack) {
         return attack.entityId();
      }
      if (packet instanceof ServerboundInteractPacket interact) {
         return interact.entityId();
      }
      return -1;
   }

  /** 1.8 C02PacketUseEntity: attack or interact. */
   public static boolean isUseEntity(Packet<?> packet) {
      return packet instanceof ServerboundAttackPacket || packet instanceof ServerboundInteractPacket;
   }

   public static boolean isClientPacket(Packet<?> packet) {
  // 26.2: every packet knows its direction (NetworkAPI.serverbound is a fixed list that misses new packets such as ServerboundAttackPacket)
      return packet.type().flow() == PacketFlow.SERVERBOUND;
   }


   public static void useItemOn(InteractionHand hand, BlockHitResult hitResult) {
      if (mc.level == null) return;
      sendLegacyRotation(rotationSnapshot());
      try (var prediction = predictionHandler().startPredicting()) {
         sendPacket(new ServerboundUseItemOnPacket(hand, hitResult, prediction.currentSequence()));
      }
   }

   public static void useItem(InteractionHand hand) {
      if (mc.level == null) return;
      float[] rotation = rotationSnapshot();
      sendLegacyRotation(rotation);
      try (var prediction = predictionHandler().startPredicting()) {
         sendPacket(new ServerboundUseItemPacket(hand, prediction.currentSequence(), rotation[0], rotation[1]));
      }
   }

  /** 1.8 C08PacketPlayerBlockPlacement(stack) / (pos -1, face 255): "use item" — the 1.21 packet, with a fresh sequence. */
   public static ServerboundUseItemPacket useItemPacket(InteractionHand hand) {
      float[] rotation = rotationSnapshot();
      try (var prediction = predictionHandler().startPredicting()) {
         return new ServerboundUseItemPacket(hand, prediction.currentSequence(), rotation[0], rotation[1]);
      }
   }

  /** 1.8 C08PacketPlayerBlockPlacement(pos, face, stack, hitX, hitY, hitZ): place against a block face (hit vector relative to the block). */
   public static ServerboundUseItemOnPacket useItemOnPacket(net.minecraft.core.BlockPos pos, int face, float hitX, float hitY, float hitZ) {
      net.minecraft.core.Direction direction = net.minecraft.core.Direction.from3DDataValue(face);
      BlockHitResult hit = new BlockHitResult(new net.minecraft.world.phys.Vec3(pos.getX() + hitX, pos.getY() + hitY, pos.getZ() + hitZ), direction, pos, false);
      try (var prediction = predictionHandler().startPredicting()) {
         return new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, prediction.currentSequence());
      }
   }

   public static void useItemNoEvent(InteractionHand hand) {
      if (mc.level == null) return;
      sendPacketNoEvent(useItemPacket(hand));
   }

   private static net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler predictionHandler() {
      try {
         java.lang.reflect.Method method = net.minecraft.client.multiplayer.ClientLevel.class.getDeclaredMethod("getBlockStatePredictionHandler");
         method.setAccessible(true);
         return (net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler)method.invoke(mc.level);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException("Cannot access block prediction handler", e);
      }
   }

   private static float[] rotationSnapshot() {
      float[] rotation = RotationUtil.currentRotation;
      return rotation != null ? rotation.clone() : new float[]{mc.player.getYRot(), mc.player.getXRot()};
   }

   private static void sendLegacyRotation(float[] rotation) {
      if (ProtocolUtil.isOlderThan1_21()) {
         sendPacket(new ServerboundMovePlayerPacket.PosRot(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            rotation[0], rotation[1], mc.player.onGround(), mc.player.horizontalCollision));
      }
   }
}
