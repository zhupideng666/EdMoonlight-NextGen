package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import wtf.moonlight.events.misc.BlockAABBEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.misc.GameTimer;

/**
 * LiquidBounce FlyVulcan286MC18（Vulcan 2.8.6，1.8 服务端）：扣下所有拉回包，客户端与服务端失步；
 * 1.8 服务端失步期间允许加速（Timer），踩空检测的拉回会把服务端位置换到失步时的位置。
 * 脚下那格当实心方块（潜行除外），其余方块碰撞全部去掉。
 * Auto Disable：第二次之后的拉回位置变了就放行这个包并关闭。
 */
public class VulcanGhost18Flight extends Mode<Fly> {
   private final SliderValue timer = this.number("Timer", 2.5, 1.0, 2.5, 0.1);
   private final BoolValue autoDisable = this.bool("Auto Disable", false);
   private int flags;
   private Vec3 flagPos;
   private boolean timerSet;

   public VulcanGhost18Flight(String name, Fly parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.flags = 0;
      this.flagPos = null;
      this.timerSet = false;
      DebugUtil.sendMessage("Vulcan Ghost 1.8: 先走出方块边缘被拉回一次，之后可空中行走并加速");
   }

   @Override
   public void onDisable() {
      if (this.timerSet) {
         GameTimer.setSpeed(1.0F);
         this.timerSet = false;
      }
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE) {
         return;
      }

      if (this.flags > 1) {
         GameTimer.setSpeed(this.timer.getValue());
         this.timerSet = true;
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING || !(event.getPacket() instanceof ClientboundPlayerPositionPacket packet)) {
         return;
      }

      this.flags++;
      if (this.autoDisable.get()) {
         Vec3 pos = packet.change().position();
         if (this.flags == 2) {
            this.flagPos = pos;
         } else if (this.flags > 2 && !pos.equals(this.flagPos)) {
            mc.execute(() -> {
               if (this.getParent().isEnabled()) {
                  this.getParent().toggle();
               }
            });
            return;
         }
      }

      event.setCancelled(true);
   }

   @EventTarget
   public void onBlockAABB(BlockAABBEvent event) {
      if (mc.player == null) {
         return;
      }

      if (event.getBlockPos().equals(mc.player.blockPosition().below()) && !mc.player.isShiftKeyDown()) {
         event.setShape(Shapes.block());
      } else {
         event.setShape(Shapes.empty());
      }
   }
}
