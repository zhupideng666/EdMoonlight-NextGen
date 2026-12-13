// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.input.Keys;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.client.KeyMapping;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.fly.Grim191181Flight;
import wtf.moonlight.module.impl.movement.fly.Grim2Flight;
import wtf.moonlight.module.impl.movement.fly.Grim3Flight;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;

@ModuleInfo(
   name = "Fly",
   category = Categor.Movement
)
public class Fly extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "Miniblox", "Grim Timer", "Cancel C08", "Grim 2", "Grim 3", "Grim 1.9-1.18.1", "CubeCraft", "CubeCraft 2", "Sentinel", "NCP (Legacy)", "Vulcan 2.7.7", "Vulcan Ghost", "Vulcan Ghost 1.8", "Vulcan Teleport 1.8", "Retro", "Grim (Edge)"}, "Vanilla", this);
   private final SliderValue moveSpeed = new SliderValue("Speed", 2.0F, 1.0F, 10.0F, 0.1F, this, () -> this.mode.is("Vanilla") || this.mode.is("Miniblox"));
   private final SliderValue upSpeed = new SliderValue("Up Speed", 2.0F, 0.1F, 5.0F, 0.1F, this, () -> this.mode.is("Vanilla") || this.mode.is("Miniblox"));
   private final SliderValue downSpeed = new SliderValue("Down Speed", 2.0F, 0.1F, 5.0F, 0.1F, this, () -> this.mode.is("Vanilla") || this.mode.is("Miniblox"));
   private final BoolValue cancelSetback = new BoolValue("Cancel Setback", false, this, () -> this.mode.is("Miniblox"));
   private final BoolValue autoResync = new BoolValue("Auto Resync", false, this, () -> this.mode.is("Miniblox"));
   private final BoolValue stop = new BoolValue("Stop", false, this, () -> this.mode.is("Miniblox"));
   private final SliderValue stopTicks = new SliderValue("Stop Ticks", 25.0F, 5.0F, 100.0F, 1.0F, this, () -> this.mode.is("Miniblox") && this.stop.get());
   private final BoolValue lockY = new BoolValue("Lock Y", true, this, () -> this.mode.is("Miniblox"));
   private final BoolValue offsetY = new BoolValue("Offset Y", true, this, () -> this.mode.is("Miniblox"));
   private final SliderValue stopY = new SliderValue("Y Offset", 0.4F, 0.0F, 1.0F, 0.05F, this, () -> this.mode.is("Miniblox") && this.offsetY.get());
   private final BoolValue slow = new BoolValue("Slow", false, this, () -> this.mode.is("Miniblox"));
   private final SliderValue slowWaitTicks = new SliderValue(
      "Slow Wait Ticks", 25.0F, 5.0F, 100.0F, 1.0F, this, () -> this.mode.is("Miniblox") && this.slow.get()
   );
   private final SliderValue slowAmount = new SliderValue("Slow Amount", 2.0F, 1.0F, 3.0F, 0.1F, this, () -> this.mode.is("Miniblox") && this.slow.get());
  // PrimeGrim 子模式（须声明在所有自有设置之后，保证设置项重名检测与 GUI 顺序）
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new Grim2Flight("Grim 2", this));
      this.riseModes.add(new Grim3Flight("Grim 3", this));
      this.riseModes.add(new Grim191181Flight("Grim 1.9-1.18.1", this));
  // Modern 1.6.3 对齐
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.CubeCraftFlight("CubeCraft", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.CubeCraft2Flight("CubeCraft 2", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.SentinelFlight("Sentinel", this));
  // Legacy Client 对齐
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.LegacyNCPFlight("NCP (Legacy)", this));
  //  (CCBlueX) Vulcan 模式
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.VulcanGlideFlight("Vulcan 2.7.7", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.VulcanGhostFlight("Vulcan Ghost", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.VulcanGhost18Flight("Vulcan Ghost 1.8", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.VulcanTeleportFlight("Vulcan Teleport 1.8", this));
  // Retro 2.7 Fly（BlocksMC / Experimental 弓 / Verus）
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.RetroFlight("Retro", this));
  // Edge 3.0.0 ShiftRecode GrimFly: ping hold until setback + START_FALL_FLYING every 2nd tick
      this.riseModes.add(new wtf.moonlight.module.impl.movement.fly.EdgeGrimFlight("Grim (Edge)", this));
   }
   private int ticksUntilStart;
   private double motionX;
   private double motionY;
   private double motionZ;
   private double posX;
   private double posY;
   private double posZ;
   private int runTick = 0;
   private int dynamicTick = 0;

   @Override
   public void onEnable() {
      this.ticksUntilStart = 0;
      if (this.mode.is("Miniblox") && this.autoResync.get()) {
         mc.player.connection.sendChat("/resync");
      }
   }

   @Override
   public void onDisable() {
      this.ticksUntilStart = 0;
  // Prime Flight.onDisable 会无条件重置 timer；这里仅对 Grim Timer 与 Prime 子模式重置，不影响其他模式
      if (this.mode.is("Grim Timer") || this.riseModes.isAnySelected()) {
         GameTimer.setSpeed(1.0F);
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.ticksUntilStart++;
      this.setTag(this.mode.getValue());
      String var2 = this.mode.getValue();
      switch (var2) {
         case "Vanilla":
            if (!mc.player.jumping) {
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
            }

            if (mc.player.jumping) {
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, this.upSpeed.getValue().floatValue(), mc.player.getDeltaMovement().z);
            }

            if (mc.player.isShiftKeyDown()) {
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -this.downSpeed.getValue(), mc.player.getDeltaMovement().z);
            }

            MovementUtil.strafe(this.moveSpeed.getValue().floatValue());
            break;
         case "Miniblox":
            if (this.offsetY.get() && mc.player.onGround()) {
               mc.player.setPos(mc.player.getX(), mc.player.getY() + this.stopY.getValue().floatValue(), mc.player.getZ());
            }

            if (this.ticksUntilStart <= this.stopTicks.getValue() && this.stop.get()) {
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
               Keys.setState(Keys.code(mc.options.keyUp), false);
               Keys.setState(Keys.code(mc.options.keyDown), false);
               Keys.setState(Keys.code(mc.options.keyLeft), false);
               Keys.setState(Keys.code(mc.options.keyRight), false);
            }

            if (this.stop.get() && this.ticksUntilStart >= this.stopTicks.getValue()) {
               if (!mc.player.jumping) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
               }

               if (!this.lockY.get() && mc.player.jumping) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, this.upSpeed.getValue().floatValue(), mc.player.getDeltaMovement().z);
               }

               if (!this.lockY.get() && mc.player.isShiftKeyDown()) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -this.downSpeed.getValue(), mc.player.getDeltaMovement().z);
               }

               if (this.lockY.get()) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
               }

               MovementUtil.setSpeed(this.moveSpeed.getValue().floatValue());
            }

            if (!this.stop.get()) {
               if (!mc.player.jumping) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
               }

               if (!this.lockY.get() && mc.player.jumping) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, this.upSpeed.getValue().floatValue(), mc.player.getDeltaMovement().z);
               }

               if (!this.lockY.get() && mc.player.isShiftKeyDown()) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -this.downSpeed.getValue(), mc.player.getDeltaMovement().z);
               }

               if (this.lockY.get()) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
               }

               MovementUtil.setSpeed(this.moveSpeed.getValue().floatValue());
            }

            if (this.slow.get() && this.ticksUntilStart >= this.slowWaitTicks.getValue()) {
               if (!mc.player.jumping) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
               }

               if (!this.lockY.get() && mc.player.jumping) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, this.upSpeed.getValue().floatValue(), mc.player.getDeltaMovement().z);
               }

               if (!this.lockY.get() && mc.player.isShiftKeyDown()) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -this.downSpeed.getValue(), mc.player.getDeltaMovement().z);
               }

               if (this.lockY.get()) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z);
               }

               MovementUtil.setSpeed(this.moveSpeed.getValue() / this.slowAmount.getValue());
            }
            break;
         case "Grim Timer":
            if (!mc.player.onGround()) {
               if (mc.player.getDeltaMovement().y < -0.01F) {
                  this.dynamicTick++;
               } else {
                  this.dynamicTick = 0;
               }

               GameTimer.setSpeed(2.35F + this.dynamicTick / 100.0F);
            } else {
               this.dynamicTick = 0;
               GameTimer.setSpeed(1.0F);
            }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (mc.player != null) {
         Packet packet = event.getPacket();
         String var3 = this.mode.getValue();
         switch (var3) {
            case "Miniblox":
               if (this.cancelSetback.get() && event.getPacket() instanceof ClientboundPlayerPositionPacket s08 && mc.player.tickCount >= 100) {
                  event.setCancelled(true);
                  PacketUtils.sendPacketNoEvent(
                     new ServerboundMovePlayerPacket.PosRot(s08.change().position().x, s08.change().position().y, s08.change().position().z, s08.change().yRot(), s08.change().xRot(), mc.player.onGround(), mc.player.horizontalCollision)
                  );
                  PacketUtils.sendPacketNoEvent(
                     new ServerboundMovePlayerPacket.PosRot(mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.yRot, mc.player.xRot, mc.player.onGround(), mc.player.horizontalCollision)
                  );
               }
            case "Cancel C08":
               if (packet instanceof ClientboundPlayerPositionPacket s08 && mc.player.zza != 0.0F) {
                  event.setCancelled(true);
                  mc.player.absSnapTo(s08.change().position().x, s08.change().position().y, s08.change().position().z, s08.change().yRot(), s08.change().xRot());
                  this.sendPacketNoEvent(
                     new ServerboundMovePlayerPacket.PosRot(s08.change().position().x, s08.change().position().y, s08.change().position().z, s08.change().yRot(), s08.change().xRot(), mc.player.onGround(), mc.player.horizontalCollision)
                  );
                  DebugUtil.sendMessage("ClientboundPlayerPositionPacket Cancelled!");
               }
         }
      }
   }
}
