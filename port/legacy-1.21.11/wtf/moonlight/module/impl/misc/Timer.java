// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import java.util.concurrent.CopyOnWriteArrayList;
import wtf.moonlight.component.BadPacketsComponent;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.render.ProgressBarRenderer;

@ModuleInfo(
   name = "Timer",
   category = Categor.Misc
)
public class Timer extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "Balance", "Hypixel Cancel"}, "Vanilla", this);
   public final SliderValue speed = new SliderValue("Speed", 1.0F, 0.1F, 5.0F, 0.05F, this);
   public final SliderValue balanceValue = new SliderValue("Balance", 3000.0F, 0.0F, 10000.0F, 10.0F, this, () -> this.mode.is("Balance"));
   public final BoolValue disableAfterRelease = new BoolValue("Disable After Release", false, this, () -> this.mode.is("Balance"));
   public final BoolValue onlyWhenStill = new BoolValue("Only Still", false, this, () -> this.mode.is("Balance"));
   public boolean blinked;
   private double balance = 0.0;
   private boolean speeding = false;
   private final ProgressBarRenderer progressBar = new ProgressBarRenderer(10);
   private final TimerUtil timerUtil = new TimerUtil();
   private final TimerUtil hypixelTimer = new TimerUtil();
   private final CopyOnWriteArrayList<Packet> watchdogC0FC00Packets = new CopyOnWriteArrayList<>();

   @Override
   public void onEnable() {
      this.blinked = false;
      this.balance = 0.0;
      this.timerUtil.reset();
      this.speeding = false;
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (this.mode.is("Balance")) {
         PingSpoofComponent.spoof(14000, false, true, true, true, true, true, true, true);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      this.setTag(this.mode.getValue() + " " + MathUtil.roundToHalf(this.speed.getValue().floatValue()));
      String var2 = this.mode.getValue();
      switch (var2) {
         case "Vanilla":
         case "Hypixel Cancel":
            GameTimer.setSpeed(this.speed.getValue());
            break;
         case "Balance":
            if (event.isPre()) {
               if (this.balance > this.balanceValue.getValue().floatValue()) {
                  GameTimer.setSpeed(this.speed.getValue());
                  this.speeding = true;
               }

               if (this.speeding && this.balance <= 0.0) {
                  this.reset();
               }
            }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundPlayerPositionPacket) {
         this.toggle();
      }

      if (this.mode.is("Balance") && packet instanceof ServerboundMovePlayerPacket c03PacketPlayer) {
         if (!c03PacketPlayer.getRotating()
            && !c03PacketPlayer.isMoving()
            && !BadPacketsComponent.bad()
            && (
               !this.onlyWhenStill.get()
                  || mc.player.getX() == mc.player.xOld
                     && mc.player.getY() == mc.player.yOld
                     && mc.player.getZ() == mc.player.zOld
            )) {
            event.setCancelled(true);
         }

         if (!event.isCancelled()) {
            this.balance -= 50.0;
         }

         this.balance = this.balance + this.timerUtil.getTime();
         this.timerUtil.reset();
      }

      if (this.mode.is("Hypixel Cancel")) {
         if (packet instanceof ServerboundMovePlayerPacket c03 && !c03.isMoving() && !c03.getRotating()) {
            event.setCancelled(true);
            return;
         }

         if (!this.hypixelTimer.hasTimeElapsed((double)(20.0F * this.speed.getValue() * 10.0F))) {
            if (packet instanceof ServerboundPongPacket || packet instanceof ServerboundKeepAlivePacket) {
               event.setCancelled(true);
               this.watchdogC0FC00Packets.add(packet);
            }
         } else if (!this.watchdogC0FC00Packets.isEmpty()) {
            this.watchdogC0FC00Packets.forEach(PacketUtils::sendPacketNoEvent);
            this.watchdogC0FC00Packets.clear();
         }
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.watchdogC0FC00Packets.clear();
      this.hypixelTimer.reset();
      this.toggle();
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      boolean show = this.mode.is("Balance");
      this.progressBar.submit("Balance", (float)(this.balance / this.balanceValue.getValue().floatValue()), null, show);
   }

   @Override
   public void onDisable() {
      if (this.mode.is("Balance")) {
         this.reset();
      }

      GameTimer.setSpeed(1.0F);
      super.onDisable();
   }

   private void reset() {
      this.balance = 0.0;
      this.timerUtil.reset();
      GameTimer.setSpeed(1.0F);
      if (this.disableAfterRelease.get()) {
         this.getModule(Timer.class).setEnabled(false);
      }
   }
}
