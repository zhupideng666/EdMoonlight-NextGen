package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.component.BadPacketsComponent;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.KeyValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.KeyUtil;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.render.ProgressBarRenderer;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(name = "Timer", category = Categor.Misc)
public class Timer extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "Balance", "Hypixel Cancel", "Edge"}, "Vanilla", this);
   public final SliderValue speed = new SliderValue("Speed", 1.0F, 0.1F, 5.0F, 0.05F, this);
   public final KeyValue chargeKey = new KeyValue("Charge Key", KeyUtil.mouseCode(3), this, () -> this.mode.is("Balance"));
   public final KeyValue releaseKey = new KeyValue("Release Key", KeyUtil.mouseCode(4), this, () -> this.mode.is("Balance") || this.mode.is("Edge"));
   public final SliderValue balanceValue = new SliderValue("Balance", 3000.0F, 0.0F, 10000.0F, 10.0F, this, () -> this.mode.is("Balance"));
   public final SliderValue prepareSpeed = new SliderValue("Prepare Speed", 0.25F, 0.1F, 1.0F, 0.05F, this, () -> this.mode.is("Balance"));
   public final BoolValue renderOtherPosition = new BoolValue("Render Other Position", true, this, () -> this.mode.is("Balance"));
   public final BoolValue disableAfterRelease = new BoolValue("Disable After Release", false, this, () -> this.mode.is("Balance"));
   public final BoolValue onlyWhenStill = new BoolValue("Only Still", false, this, () -> this.mode.is("Balance"));
  /** Edge 3.0.0 Timer: balance cap in ticks (charged passively, spent while Release Key is held at Speed). */
   public final SliderValue edgeTicks = new SliderValue("Edge Ticks", 8.0F, 1.0F, 20.0F, 1.0F, this, () -> this.mode.is("Edge"));
   private float edgeBalance;

   public boolean blinked;
   private double balance;
   private boolean speeding;
   private final Map<Integer, Vec3> playerPositions = new ConcurrentHashMap<>();
   private final ProgressBarRenderer progressBar = new ProgressBarRenderer(10);
   private final TimerUtil timerUtil = new TimerUtil();
   private final TimerUtil hypixelTimer = new TimerUtil();
   private final CopyOnWriteArrayList<Packet<?>> watchdogPackets = new CopyOnWriteArrayList<>();

   @Override
   public void onEnable() {
      this.blinked = false;
      this.balance = 0.0;
      this.edgeBalance = 0.0F;
      this.timerUtil.reset();
      this.hypixelTimer.reset();
      this.speeding = false;
      this.playerPositions.clear();

      if (this.mode.is("Balance")) {
         if (!this.chargeKey.isBound() || !this.releaseKey.isBound()) {
            DebugUtil.sendMessage("请先在 ClickGUI 里绑定 Charge Key 和 Release Key（点按键按钮，再按要用的键或鼠标键）");
            this.setEnabled(false);
            return;
         }
         this.captureCurrentPlayerPositions();
      } else if (this.mode.is("Edge") && !this.releaseKey.isBound()) {
         DebugUtil.sendMessage("请先在 ClickGUI 里绑定 Release Key（点按键按钮，再按要用的键或鼠标键）");
         this.setEnabled(false);
         return;
      }
   }

  /**
  * Edge 3.0.0 Timer, tick head: below the cap the game runs slow (0.8 standing still on ground, else 0.96)
  * and every tick adds 1 - speed to the balance; holding Release Key spends speed - 1 per tick at Speed.
  * No packets are held: the balance is real time the server has seen us run slow.
  */
   @EventTarget
   public void onTick(wtf.moonlight.events.misc.TickEvent event) {
      if (!this.mode.is("Edge")) return;
      if (mc.player == null || mc.level == null) {
         this.edgeBalance = 0.0F;
         GameTimer.setSpeed(1.0F);
         return;
      }
      float cap = this.edgeTicks.getValue();
      boolean moving = mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown();
      float boost = this.speed.getValue();
      if (this.releaseKey.isPressed() && this.edgeBalance > 0.1F) {
         if (this.edgeBalance >= boost - 1.0F) {
            GameTimer.setSpeed(boost);
            this.edgeBalance -= boost - 1.0F;
         } else {
            GameTimer.setSpeed(1.0F);
         }
      } else if (this.edgeBalance >= cap) {
         GameTimer.setSpeed(1.0F);
      } else {
         float slow = !moving && mc.player.onGround() ? 0.8F : 0.96F;
         GameTimer.setSpeed(slow);
         this.edgeBalance += 1.0F - slow;
      }
      this.edgeBalance = Math.max(0.0F, Math.min(this.edgeBalance, cap));
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (this.mode.is("Balance") && this.balance > 0.0) {
  // Mirror the source module's long server-side delay and packet groups.
         PingSpoofComponent.spoof(200000, false, true, true, false, true, true, true, true);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      this.setTag(this.mode.getValue() + " " + MathUtil.roundToHalf(this.speed.getValue()));

      switch (this.mode.getValue()) {
         case "Vanilla", "Hypixel Cancel" -> GameTimer.setSpeed(this.speed.getValue());
         case "Balance" -> {
            if (!event.isPre()) {
               return;
            }

            if (this.chargeKey.isPressed()) {
               GameTimer.setSpeed(this.prepareSpeed.getValue());
            } else if (this.balance > this.balanceValue.getValue() || this.releaseKey.isPressed()) {
               GameTimer.setSpeed(this.speed.getValue());
               this.speeding = this.balance > this.balanceValue.getValue();
            } else if (!this.speeding) {
               GameTimer.setSpeed(1.0F);
            }

            if ((this.speeding || this.releaseKey.isPressed()) && this.balance <= 50.0) {
               this.reset();
            }
         }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();

      if (event.getState() == PacketEvent.State.INCOMING) {
         if (packet instanceof ClientboundPlayerPositionPacket || mc.player != null && mc.player.isDeadOrDying()) {
            this.setEnabled(false);
            return;
         }

         if (this.mode.is("Balance")) {
            this.trackOtherPlayerPosition(packet);
         }
      }

      if (event.getState() != PacketEvent.State.OUTGOING || mc.player == null) {
         return;
      }

      if (this.mode.is("Balance") && packet instanceof ServerboundMovePlayerPacket movement) {
         if (!movement.hasPos
            && !BadPacketsComponent.bad()
            && (!this.onlyWhenStill.get() || this.isPlayerStill())) {
            event.setCancelled(true);
         }

         if (!event.isCancelled()) {
            this.balance -= 50.0;
         }

         this.balance += this.timerUtil.getTime();
         this.timerUtil.reset();
      }

      if (this.mode.is("Hypixel Cancel")) {
         if (packet instanceof ServerboundMovePlayerPacket movement && !movement.hasPos && !movement.hasRot) {
            event.setCancelled(true);
            return;
         }

         if (!this.hypixelTimer.hasTimeElapsed(200.0F * this.speed.getValue())) {
            if (packet instanceof ServerboundPongPacket || packet instanceof ServerboundKeepAlivePacket) {
               event.setCancelled(true);
               this.watchdogPackets.add(packet);
            }
         } else {
            this.flushWatchdogPackets();
         }
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.watchdogPackets.clear();
      this.hypixelTimer.reset();
      this.playerPositions.clear();
      if (this.isEnabled()) {
         this.setEnabled(false);
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      boolean show = this.mode.is("Balance");
      float threshold = this.balanceValue.getValue();
      float progress = threshold <= 0.0F ? (this.balance > 0.0 ? 1.0F : 0.0F) : (float) (this.balance / threshold);
      this.progressBar.submit("Balance", progress, null, show);
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.mode.is("Balance") || !this.renderOtherPosition.get() || this.balance <= 0.0 || mc.level == null || mc.player == null) {
         return;
      }

      for (Player player : mc.level.players()) {
         if (!(player instanceof RemotePlayer)) {
            continue;
         }

         Vec3 serverPosition = this.playerPositions.computeIfAbsent(player.getId(), ignored -> player.position());
         Vec3 offset = serverPosition.subtract(player.position());
         AABB box = player.getBoundingBox().move(offset).inflate(0.1);
         RenderUtil.drawAxisAlignedBB(box, true, 0x64FFFFFF);
      }
   }

   @Override
   public void onDisable() {
      if (this.mode.is("Balance")) {
         this.reset();
      }

      this.flushWatchdogPackets();
      this.playerPositions.clear();
      GameTimer.setSpeed(1.0F);
      super.onDisable();
   }

   private void captureCurrentPlayerPositions() {
      if (mc.level == null) {
         return;
      }

      for (Player player : mc.level.players()) {
         if (player instanceof RemotePlayer) {
            this.playerPositions.put(player.getId(), player.position());
         }
      }
   }

   private void trackOtherPlayerPosition(Packet<?> packet) {
      if (mc.level == null) {
         return;
      }

      if (packet instanceof ClientboundMoveEntityPacket movement) {
         if (movement.getEntity(mc.level) instanceof RemotePlayer player) {
            Vec3 position = this.playerPositions.computeIfAbsent(player.getId(), ignored -> player.position());
            this.playerPositions.put(player.getId(), position.add(
               movement.getXa() / 4096.0,
               movement.getYa() / 4096.0,
               movement.getZa() / 4096.0
            ));
         }
      } else if (packet instanceof ClientboundTeleportEntityPacket teleport
         && mc.level.getEntity(teleport.id()) instanceof RemotePlayer player) {
         Vec3 previous = this.playerPositions.computeIfAbsent(player.getId(), ignored -> player.position());
         Vec3 change = teleport.change().position();
         var relatives = teleport.relatives();
         Vec3 absolute = new Vec3(
            change.x + (relatives.contains(Relative.X) ? previous.x : 0.0),
            change.y + (relatives.contains(Relative.Y) ? previous.y : 0.0),
            change.z + (relatives.contains(Relative.Z) ? previous.z : 0.0)
         );
         this.playerPositions.put(player.getId(), absolute);
      }
   }

   private boolean isPlayerStill() {
      return mc.player != null
         && mc.player.getX() == mc.player.xOld
         && mc.player.getY() == mc.player.yOld
         && mc.player.getZ() == mc.player.zOld;
   }

   private void flushWatchdogPackets() {
      if (this.watchdogPackets.isEmpty()) {
         return;
      }

      this.watchdogPackets.forEach(PacketUtils::sendPacketNoEvent);
      this.watchdogPackets.clear();
   }

   private void reset() {
      this.balance = 0.0;
      this.timerUtil.reset();
      this.speeding = false;
      GameTimer.setSpeed(1.0F);
      PingSpoofComponent.dispatch();
      PingSpoofComponent.disable();
      if (this.disableAfterRelease.get()) {
         this.setEnabled(false);
      }
   }
}
