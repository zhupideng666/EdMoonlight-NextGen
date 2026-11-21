package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.shapes.Shapes;
import wtf.moonlight.events.misc.BlockAABBEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * LiquidBounce FlyVulcan286（Vulcan 2.8.6，1.13+ 服务端）：幽灵方块飞行。
 * 开启时发一个 Y-0.1 的位置包让服务端拉回，扣下第一个拉回包不处理（客户端与服务端位置失步）；
 * 脚下那格当实心方块（潜行除外），其余方块碰撞全部去掉，于是可以在空中走。
 * 按右键结束：放出扣下的拉回包，落地前锁住水平移动。第二次被拉回自动关闭。
 */
public class VulcanGhostFlight extends Mode<Fly> {
   private ClientboundPlayerPositionPacket held;
   private int flags;
   private boolean waiting;

   public VulcanGhostFlight(String name, Fly parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.held = null;
      this.waiting = false;
      this.flags = 0;
      if (mc.player == null) {
         return;
      }

      DebugUtil.sendMessage("Vulcan Ghost: 走到方块边缘外即可空中行走，按右键结束");
      PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(
         mc.player.getX(), mc.player.getY() - 0.1, mc.player.getZ(),
         mc.player.getYRot(), mc.player.getXRot(), mc.player.onGround(), mc.player.horizontalCollision
      ));
   }

   @Override
   public void onDisable() {
      this.release();
   }

   private void release() {
      ClientboundPlayerPositionPacket packet = this.held;
      this.held = null;
      if (packet != null) {
         mc.execute(() -> PacketUtils.receive(packet));
      }
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE && mc.options.keyUse.isDown()) {
         this.release();
         this.waiting = true;
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      if (this.waiting && !mc.level.getBlockState(mc.player.blockPosition().below()).isAir()) {
         event.setX(0.0);
         event.setZ(0.0);
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING && event.getPacket() instanceof ClientboundPlayerPositionPacket packet) {
         if (++this.flags == 1) {
            this.held = packet;
            event.setCancelled(true);
         } else {
            mc.execute(() -> {
               if (this.getParent().isEnabled()) {
                  this.getParent().toggle();
               }
            });
         }
      }
   }

   @EventTarget
   public void onBlockAABB(BlockAABBEvent event) {
      if (mc.player == null) {
         return;
      }

      if (event.getBlockPos().equals(mc.player.blockPosition().below()) && !mc.player.isShiftKeyDown()) {
         event.setShape(Shapes.block());
      } else if (!this.waiting) {
         event.setShape(Shapes.empty());
      }
   }
}
