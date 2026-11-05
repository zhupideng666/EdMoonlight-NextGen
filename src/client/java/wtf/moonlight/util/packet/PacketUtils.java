package wtf.moonlight.util.packet;
import net.minecraft.core.BlockPos;

import java.util.Arrays;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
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

public class PacketUtils implements InstanceAccess {
   public static void sendPacket(Packet<?> packet) {
      if (mc.getConnection() != null) mc.getConnection().send(packet);
   }

   public static void sendPacketNoEvent(Packet<?> packet) {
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
    * 对应 Rise {@code PacketUtil.receive}：把服务端包当作刚收到的包重新走一遍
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

   public static boolean isClientPacket(Packet<?> packet) {
      return Arrays.stream(NetworkAPI.serverbound).anyMatch(clazz -> clazz == packet.getClass());
   }

   public static void useItemOn(InteractionHand hand, BlockHitResult hitResult) {
      if (mc.level == null) return;
      sendLegacyRotation();
      try (var prediction = predictionHandler().startPredicting()) {
         sendPacket(new ServerboundUseItemOnPacket(hand, hitResult, prediction.currentSequence()));
      }
   }

   public static void useItem(InteractionHand hand) {
      if (mc.level == null) return;
      sendLegacyRotation();
      try (var prediction = predictionHandler().startPredicting()) {
         sendPacket(new ServerboundUseItemPacket(hand, prediction.currentSequence(), mc.player.getYRot(), mc.player.getXRot()));
      }
   }

   /** 1.8 C08PacketPlayerBlockPlacement(stack) / (pos -1, face 255): "use item" — the 1.21 packet, with a fresh sequence. */
   public static ServerboundUseItemPacket useItemPacket(InteractionHand hand) {
      try (var prediction = predictionHandler().startPredicting()) {
         return new ServerboundUseItemPacket(hand, prediction.currentSequence(), mc.player.getYRot(), mc.player.getXRot());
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

   private static void sendLegacyRotation() {
      if (ProtocolUtil.isOlderThan1_21()) {
         sendPacket(new ServerboundMovePlayerPacket.PosRot(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            mc.player.getYRot(), mc.player.getXRot(), mc.player.onGround(), mc.player.horizontalCollision));
      }
   }
}
