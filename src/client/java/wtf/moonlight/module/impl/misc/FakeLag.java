// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.util.ArrayList;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "FakeLag",
   category = Categor.Misc
)
public class FakeLag extends Module {
   public final BoolValue combat = new BoolValue("Combat", false, this);
   public final BoolValue onlyMove = new BoolValue("Only Move", false, this);
   private final SliderValue startDelay = new SliderValue("Start Delay", 300.0F, 0.0F, 1000.0F, 1.0F, this);
   private final SliderValue lagDuration = new SliderValue("Lag Packets", 600.0F, 0.0F, 1000.0F, 1.0F, this);
   public int sentC03Packets = 0;
   private boolean shouldBlockPackets;
   private final TimerUtil delayTimer = new TimerUtil();
   private final ArrayList<Packet<?>> packets = new ArrayList<>();

   @Override
   public void onEnable() {
      this.shouldBlockPackets = false;
      super.onEnable();
   }

   @Override
   public void onPreDisable() {
      this.resetPackets();
      super.onPreDisable();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      int count = 0;

      for (Packet<?> p : this.packets) {
         if (p instanceof ServerboundMovePlayerPacket) {
            count++;
         }
      }

      this.sentC03Packets = count;
      if (this.combat.get()) {
         if (count > this.lagDuration.getValue() || this.getModule(Scaffold.class).isEnabled()) {
            this.shouldBlockPackets = false;
         }
      } else if (count <= this.lagDuration.getValue() && !this.getModule(Scaffold.class).isEnabled()) {
         this.shouldBlockPackets = true;
      } else {
         this.shouldBlockPackets = false;
         this.resetPackets();
      }

      if (!(count <= this.lagDuration.getValue()) || this.getModule(Scaffold.class).isEnabled()) {
         this.shouldBlockPackets = false;
         this.resetPackets();
      } else if (!this.combat.get()) {
         this.shouldBlockPackets = true;
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
      if (this.combat.get()) {
         if (wtf.moonlight.util.packet.PacketUtils.isUseEntity(packet)) {
            this.shouldBlockPackets = false;
            this.resetPackets();
         } else if (packet instanceof ServerboundMovePlayerPacket
            && this.getModule(KillAura.class).isEnabled()
            && this.getModule(KillAura.class).target != null
            && this.getModule(KillAura.class).target instanceof Player player) {
            Vec3 positionEyes = mc.player.getEyePosition(1.0F);
            Vec3 positionEyesServer = new Vec3(mc.player.xLast, mc.player.yLast, mc.player.zLast).add(0.0, mc.player.getEyeHeight(), 0.0);
            Vec3 bestHitVec = RotationUtil.getBestHitVec(player);
            if (!this.shouldBlockPackets
               && player.hurtTime < 3
               && positionEyes.distanceTo(bestHitVec) > 2.9
               && positionEyes.distanceTo(bestHitVec) < 3.3
               && positionEyes.distanceTo(bestHitVec) < positionEyesServer.distanceTo(bestHitVec)) {
               this.shouldBlockPackets = true;
            }
         }
      }

      if (mc.level != null && this.shouldBlockPackets && this.delayTimer.reached(this.startDelay.getValue().longValue())) {
         if (this.onlyMove.get()) {
            if (packet instanceof ServerboundMovePlayerPacket && !this.packets.contains(packet)) {
               this.packets.add(packet);
               event.setCancelled(true);
            }
         } else if (!this.packets.contains(packet)) {
            this.packets.add(packet);
            event.setCancelled(true);
         }
      }
   }

   private void resetPackets() {
      if (mc.player != null) {
         if (!this.packets.isEmpty()) {
            this.packets.forEach(packet -> mc.getConnection().sendPacketNoEvent(packet));
            this.packets.clear();
         }
      } else {
         this.packets.clear();
      }
   }
}
