package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * Modern 1.8 Velocity FLAG：把发出去的移动包全部升级成带坐标的 Position 包（服务端视为
 * 客户端已确认位置，取消击退产生的偏移）；收到服务端 S08/teleport setback 时，若拉回距离
 * 小于 {@code FLAG_THRESHOLD} 格则取消该包并按客户端视角回发 PositionLook，服务端按客户端
 * 位置覆盖，击退被"旗标"掉。需要重进服务器才生效（原版提示 relog）。
 */
public class ModernFlagVelocity extends Mode<Velocity> {
  /** 原版：距离阈值 0.006（double 常量 0.006000000052154064）。 */
   private static final double FLAG_THRESHOLD = 0.006;

   public ModernFlagVelocity(String name, Velocity parent) {
      super(name, parent);
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (mc.player == null) {
         return;
      }
      if (event.getState() == PacketEvent.State.OUTGOING) {
  // 原版：出包 PlayerMovementPacket（C03 系，含 onGround-only 变体）改写成
  // PlayerPositionPacket（强制带 XYZ）。26.2 的对应物是 Pos/PosRot。
         Packet<?> packet = event.getPacket();
         if (packet instanceof ServerboundMovePlayerPacket.StatusOnly status) {
            event.setCancelled(true);
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Pos(
               mc.player.getX(), mc.player.getY(), mc.player.getZ(), status.isOnGround(),
               mc.player.horizontalCollision));
         } else if (packet instanceof ServerboundMovePlayerPacket.Rot rot
            && !(packet instanceof ServerboundMovePlayerPacket.PosRot)) {
            event.setCancelled(true);
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(
               mc.player.getX(), mc.player.getY(), mc.player.getZ(), rot.getYRot(0), rot.getXRot(0), rot.isOnGround(),
               mc.player.horizontalCollision));
         } else if (packet instanceof ServerboundMovePlayerPacket.Pos pos
            && !(packet instanceof ServerboundMovePlayerPacket.PosRot)) {
  // 已带坐标的 Pos 保持原样：不需要改写
            return;
         }
         return;
      }

  // 原版：收包 S08PacketPlayerPosLook（setback），拉回距离 < 阈值时取消并
  // 以客户端位置回发 PositionLook。26.2 的对应物是 ClientboundPlayerPositionPacket。
      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundPlayerPositionPacket s08) {
  // 26.2: change() returns PositionMoveRotation; relatives() says which axes are relative
         PositionMoveRotation abs = PositionMoveRotation.calculateAbsolute(
            PositionMoveRotation.of(mc.player), s08.change(), s08.relatives());
         double dist = Math.sqrt(
            Math.pow(abs.position().x - mc.player.getX(), 2)
               + Math.pow(abs.position().y - mc.player.getY(), 2)
               + Math.pow(abs.position().z - mc.player.getZ(), 2));
         if (dist < FLAG_THRESHOLD) {
            event.setCancelled(true);
  // 确认 teleport 序号，避免服务端一直等 confirm
            PacketUtils.sendPacketNoEvent(new ServerboundAcceptTeleportationPacket(s08.id()));
            PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(
               mc.player.getX(), mc.player.getY(), mc.player.getZ(),
               s08.change().yRot(), s08.change().xRot(), mc.player.onGround(),
               mc.player.horizontalCollision));
         }
      }
   }
}
