package wtf.moonlight.script.brisk;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundContainerSlotStateChangedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;

/** Vanilla packets to Brisk's stable 1.8 packet objects. */
final class BriskPackets {
   private BriskPackets() {
   }

   static Brisk.CPacket wrapSent(Packet<?> packet) {
      try {
         if (packet instanceof ServerboundSwingPacket p) {
            return new Brisk.C0A((byte)0, p);
         } else if (packet instanceof ServerboundPlayerCommandPacket p) {
            return new Brisk.C0B((byte)0, p);
         } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundPlayerInputPacket p) {
            return new Brisk.C0B((byte)0, p);
         } else if (packet instanceof ServerboundContainerClosePacket p) {
            return new Brisk.C0D((byte)0, p);
         } else if (packet instanceof ServerboundContainerClickPacket p) {
            return new Brisk.C0E((byte)0, p);
         } else if (packet instanceof ServerboundContainerSlotStateChangedPacket p) {
            return new Brisk.C0F((byte)0, p);
         } else if (packet instanceof ServerboundChatPacket p) {
            return new Brisk.C01((byte)0, p);
         } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundChatCommandPacket p) {
            return new Brisk.C01((byte)0, p);
         } else if (packet instanceof net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket p) {
            return new Brisk.C01((byte)0, p);
         } else if (packet instanceof ServerboundAttackPacket p) {
            return new Brisk.C02((byte)0, p);
         } else if (packet instanceof ServerboundInteractPacket p) {
            return new Brisk.C02((byte)0, p);
         } else if (packet instanceof ServerboundMovePlayerPacket p) {
            return new Brisk.C03((byte)0, p);
         } else if (packet instanceof ServerboundPlayerActionPacket p) {
            return new Brisk.C07((byte)0, p);
         } else if (packet instanceof ServerboundUseItemOnPacket p) {
            return new Brisk.C08((byte)0, p);
         } else if (packet instanceof ServerboundUseItemPacket p) {
            return new Brisk.C08((byte)0, p);
         } else if (packet instanceof ServerboundSetCarriedItemPacket p) {
            return new Brisk.C09((byte)0, p);
         } else if (packet instanceof ServerboundSetCreativeModeSlotPacket p) {
            return new Brisk.C10((byte)0, p);
         } else if (packet instanceof ServerboundPlayerAbilitiesPacket p) {
            return new Brisk.C13((byte)0, p);
         } else if (packet instanceof ServerboundClientCommandPacket p) {
            return new Brisk.C16((byte)0, p);
         }

         return new Brisk.CPacket(packet);
      } catch (Exception e) {
         return null;
      }
   }

   static Brisk.SPacket wrapReceived(Packet<?> packet) {
      try {
         if (packet instanceof ClientboundSystemChatPacket || packet instanceof ClientboundPlayerChatPacket || packet instanceof ClientboundDisguisedChatPacket) {
            return new Brisk.S02(packet);
         } else if (packet instanceof ClientboundSetHealthPacket p) {
            return new Brisk.S06(p);
         } else if (packet instanceof ClientboundPlayerPositionPacket p) {
            return new Brisk.S08(p);
         } else if (packet instanceof ClientboundSetHeldSlotPacket p) {
            return new Brisk.S09(p);
         } else if (packet instanceof ClientboundSetEntityMotionPacket p) {
            return new Brisk.S12(p);
         } else if (packet instanceof ClientboundBlockUpdatePacket p) {
            return new Brisk.S23(p);
         } else if (packet instanceof ClientboundBlockDestructionPacket p) {
            return new Brisk.S25(p);
         } else if (packet instanceof ClientboundExplodePacket p) {
            return new Brisk.S27(p);
         } else if (packet instanceof ClientboundSoundPacket p) {
            return new Brisk.S29(p);
         } else if (packet instanceof ClientboundLevelParticlesPacket p) {
            return new Brisk.S2A(p);
         } else if (packet instanceof ClientboundSetPlayerTeamPacket p) {
            return new Brisk.S3E(p);
         } else if (packet instanceof ClientboundSetTitleTextPacket || packet instanceof ClientboundSetSubtitleTextPacket
            || packet instanceof ClientboundSetTitlesAnimationPacket || packet instanceof ClientboundClearTitlesPacket
            || packet instanceof ClientboundSetActionBarTextPacket) {
            return new Brisk.S45(packet);
         }

         return new Brisk.SPacket(packet);
      } catch (Exception e) {
         return null;
      }
   }

   static String legacyName(Packet<?> packet) {
      if (packet instanceof ServerboundSwingPacket) return "C0APacketAnimation";
      if (packet instanceof ServerboundPlayerCommandPacket || packet instanceof net.minecraft.network.protocol.game.ServerboundPlayerInputPacket) return "C0BPacketEntityAction";
      if (packet instanceof ServerboundContainerClosePacket) return "C0DPacketCloseWindow";
      if (packet instanceof ServerboundContainerClickPacket) return "C0EPacketClickWindow";
      if (packet instanceof ServerboundContainerSlotStateChangedPacket) return "C0FPacketConfirmTransaction";
      if (packet instanceof ServerboundChatPacket || packet instanceof net.minecraft.network.protocol.game.ServerboundChatCommandPacket
         || packet instanceof net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket) return "C01PacketChatMessage";
      if (packet instanceof ServerboundAttackPacket || packet instanceof ServerboundInteractPacket) return "C02PacketUseEntity";
      if (packet instanceof ServerboundMovePlayerPacket) return "C03PacketPlayer";
      if (packet instanceof ServerboundPlayerActionPacket) return "C07PacketPlayerDigging";
      if (packet instanceof ServerboundUseItemOnPacket || packet instanceof ServerboundUseItemPacket) return "C08PacketPlayerBlockPlacement";
      if (packet instanceof ServerboundSetCarriedItemPacket) return "C09PacketHeldItemChange";
      if (packet instanceof ServerboundSetCreativeModeSlotPacket) return "C10PacketCreativeInventoryAction";
      if (packet instanceof ServerboundPlayerAbilitiesPacket) return "C13PacketPlayerAbilities";
      if (packet instanceof ServerboundClientCommandPacket) return "C16PacketClientStatus";
      if (packet instanceof ClientboundSystemChatPacket || packet instanceof ClientboundPlayerChatPacket || packet instanceof ClientboundDisguisedChatPacket) return "S02PacketChat";
      if (packet instanceof ClientboundSetHealthPacket) return "S06PacketUpdateHealth";
      if (packet instanceof ClientboundPlayerPositionPacket) return "S08PacketPlayerPosLook";
      if (packet instanceof ClientboundSetHeldSlotPacket) return "S09PacketHeldItemChange";
      if (packet instanceof ClientboundSetEntityMotionPacket) return "S12PacketEntityVelocity";
      if (packet instanceof ClientboundBlockUpdatePacket) return "S23PacketBlockChange";
      if (packet instanceof ClientboundBlockDestructionPacket) return "S25PacketBlockBreakAnim";
      if (packet instanceof ClientboundExplodePacket) return "S27PacketExplosion";
      if (packet instanceof ClientboundSoundPacket) return "S29PacketSoundEffect";
      if (packet instanceof ClientboundLevelParticlesPacket) return "S2APacketParticles";
      if (packet instanceof ClientboundSetPlayerTeamPacket) return "S3EPacketTeams";
      if (packet instanceof ClientboundSetTitleTextPacket || packet instanceof ClientboundSetSubtitleTextPacket
         || packet instanceof ClientboundSetTitlesAnimationPacket || packet instanceof ClientboundClearTitlesPacket
         || packet instanceof ClientboundSetActionBarTextPacket) return "S45PacketTitle";
      return packet.getClass().getSimpleName();
   }
}
