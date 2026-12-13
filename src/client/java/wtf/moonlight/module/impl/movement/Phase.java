// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.phys.AABB;

import com.cubk.EventTarget;
import java.util.Arrays;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.events.misc.BlockAABBEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.phase.GrimPhase;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "Phase",
   category = Categor.Movement
)
public class Phase extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "Watchdog Auto", "Watchdog", "Intave", "Blink Break", "Grim"}, "Watchdog Auto", this);
   public final BoolValue Rotation = new BoolValue("Break With Rotation", false, this, () -> this.mode.is("Blink Break"));
   public final BoolValue moveFix = new BoolValue("Movement Fix", false, this, () -> this.mode.is("Blink Break") && this.Rotation.get());
  // PrimeGrim 子模式（须声明在所有自有设置之后）
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimPhase("Grim", this));
   }
   public boolean phase;
   private final TimerUtil timerUtil = new TimerUtil();
   private boolean phasing;
   private boolean canClip = false;
   private boolean breaked = false;
   private boolean startBreak = false;
   private BlockPos breakPos;

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.mode.getValue());
      if (this.mode.getValue().equals("Watchdog Auto") && this.phase && !this.timerUtil.hasTimeElapsed(4000L)) {
         PingSpoofComponent.blink();
      }

      if (this.mode.getValue().equals("Vanilla")) {
         this.phasing = false;
         double rotation = Math.toRadians(mc.player.yRot);
         double x = Math.sin(rotation);
         double z = Math.cos(rotation);
         if (mc.player.horizontalCollision) {
            mc.player.setPos(mc.player.getX() - x * 0.005, mc.player.getY(), mc.player.getZ() + z * 0.005);
            this.phasing = true;
         } else if (PlayerUtil.insideBlock()) {
            this.sendPacketNoEvent(
               new ServerboundMovePlayerPacket.Pos(mc.player.getX() - x * 1.5, mc.player.getY(), mc.player.getZ() + z * 1.5, false, mc.player.horizontalCollision)
            );
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (0.3), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (0.3));
            this.phasing = true;
         }
      }

      if (this.mode.is("Intave")) {
         mc.player.getAbilities().mayBuild = true;
         if (this.canClip) {
            mc.player.setPos(mc.player.getX(), mc.player.getY() - 0.0052, mc.player.getZ());
         }

         if (mc.player.isShiftKeyDown()) {
            double wdist = 1.0E-5;
            double sdist = -1.0E-5;
            double rotation = Math.toRadians(mc.player.yRot);
            if (mc.options.keyUp.isDown()) {
               double x = Math.sin(rotation) * 1.0E-5;
               double z = Math.cos(rotation) * 1.0E-5;
               mc.player.setPos(mc.player.getX() - x, mc.player.getY(), mc.player.getZ() + z);
            }

            if (mc.options.keyDown.isDown()) {
               double x = Math.sin(rotation) * -1.0E-5;
               double z = Math.cos(rotation) * -1.0E-5;
               mc.player.setPos(mc.player.getX() - x, mc.player.getY(), mc.player.getZ() + z);
            }

            if (mc.options.keyLeft.isDown()) {
               double x = Math.sin(rotation) * 1.0E-5;
               mc.player.setPos(mc.player.getX() + x, mc.player.getY(), mc.player.getZ());
            }

            if (mc.options.keyLeft.isDown()) {
               double x = Math.sin(rotation) * -1.0E-5;
               mc.player.setPos(mc.player.getX() + x, mc.player.getY(), mc.player.getZ());
            }
         }
      }

      if (this.mode.is("Blink Break") && (mc.player.onGround() || this.startBreak)) {
         PingSpoofComponent.blink();
  // 1.17+ sends no C03 while standing still, so nothing may be buffered yet (1.8 always had an idle C03)
         if (!this.breaked && !PingSpoofComponent.positions.isEmpty()) {
            this.startBreak = true;
            Double[] position = PingSpoofComponent.positions.get(0);
            float[] rot = RotationUtil.getRotations(position[0].floatValue(), position[1].floatValue(), position[2].floatValue());
            if (this.Rotation.get()) {
               RotationUtil.setRotation(rot, this.moveFix.get() ? MovementCorrection.SILENT : MovementCorrection.OFF, false);
            }

            this.breakPos = BlockPos.containing(position[0], position[1] - 1.0, position[2]);
            mc.gameMode.continueDestroyBlock(this.breakPos, Direction.UP);
            if (BlockPos.containing(position[0], position[1] - 1.0, position[2]).getBlock() instanceof AirBlock) {
               this.breaked = true;
            }
         }
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent e) {
      if (this.mode.is("Intave")) {
         this.canClip = mc.gameMode.destroyProgress > 0.75;
      }
   }

   @EventTarget
   public void onBlockAABB(BlockAABBEvent event) {
      if (this.mode.getValue().equals("Watchdog Auto") && this.phase && PingSpoofComponent.enabled && event.getBlock() instanceof TransparentBlock) {
         event.setCancelled(true);
      }

      if (this.mode.getValue().equals("Vanilla") && event.getBlock() instanceof AirBlock && this.phasing) {
         double x = event.getBlockPos().getX();
         double y = event.getBlockPos().getY();
         double z = event.getBlockPos().getZ();
         if (y < mc.player.getY()) {
            event.setBoundingBox(new AABB(-15.0, -1.0, -15.0, 15.0, 1.0, 15.0).move(x, y, z));
         }
      }
   }

   private boolean containsBreakPos(ClientboundSectionBlocksUpdatePacket packet) {
      boolean[] hit = new boolean[1];
      packet.runUpdates((pos, state) -> {
         if (pos.equalsBlockPos(this.breakPos)) {
            hit[0] = true;
         }
      });
      return hit[0];
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
      if (this.mode.is("Watchdog Auto") && event.getState() == PacketEvent.State.INCOMING && packet instanceof ClientboundSystemChatPacket s02PacketChat) {
         String chat = s02PacketChat.content().getString();
         switch (chat) {
            case "Cages opened! FIGHT!":
            case "§r§r§r                               §r§f§lSkyWars Duel§r":
            case "§r§eCages opened! §r§cFIGHT!§r":
               this.phase = false;
               break;
            case "The game starts in 3 seconds!":
            case "§r§e§r§eThe game starts in §r§a§r§c3§r§e seconds!§r§e§r":
            case "§r§eCages open in: §r§c3 §r§eseconds!§r":
               this.phase = true;
               this.timerUtil.reset();
         }
      }

      if (this.mode.is("Blink Break")
         && packet instanceof ClientboundSectionBlocksUpdatePacket multiBlock
         && this.containsBreakPos(multiBlock)) {
         this.toggle();
      }
   }

   @Override
   public void onDisable() {
      this.breaked = false;
      this.startBreak = false;
   }
}
