package wtf.moonlight.script.raven;

import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C01PacketChatMessage;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.network.play.client.C0BPacketEntityAction;
import net.minecraft.network.play.client.C0DPacketCloseWindow;
import net.minecraft.network.play.client.C0EPacketClickWindow;
import net.minecraft.network.play.client.C0FPacketConfirmTransaction;
import net.minecraft.network.play.client.C10PacketCreativeInventoryAction;
import net.minecraft.network.play.client.C13PacketPlayerAbilities;
import net.minecraft.network.play.client.C16PacketClientStatus;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S09PacketHeldItemChange;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S23PacketBlockChange;
import net.minecraft.network.play.server.S25PacketBlockBreakAnim;
import net.minecraft.network.play.server.S27PacketExplosion;
import net.minecraft.network.play.server.S29PacketSoundEffect;
import net.minecraft.network.play.server.S2APacketParticles;
import net.minecraft.network.play.server.S3EPacketTeams;
import net.minecraft.network.play.server.S45PacketTitle;

/** 原版包 → Raven 的包对象（onPacketSent / onPacketReceived 的参数；OpenB4 ScriptPackets 的移植，加了 S02 / S25 / S45）。 */
final class RavenPackets {
   private RavenPackets() {
   }

   @SuppressWarnings({"rawtypes", "unchecked"})
   static Raven.CPacket wrapSent(Packet packet) {
      try {
         if (packet instanceof C0APacketAnimation p) {
            return new Raven.C0A((byte)0, p);
         } else if (packet instanceof C0BPacketEntityAction p) {
            return new Raven.C0B((byte)0, p);
         } else if (packet instanceof C0DPacketCloseWindow p) {
            return new Raven.C0D((byte)0, p);
         } else if (packet instanceof C0EPacketClickWindow p) {
            return new Raven.C0E((byte)0, p);
         } else if (packet instanceof C0FPacketConfirmTransaction p) {
            return new Raven.C0F((byte)0, p);
         } else if (packet instanceof C01PacketChatMessage p) {
            return new Raven.C01((byte)0, p);
         } else if (packet instanceof C02PacketUseEntity p) {
            return new Raven.C02((byte)0, p);
         } else if (packet instanceof C03PacketPlayer p) {
            return new Raven.C03((byte)0, p);
         } else if (packet instanceof C07PacketPlayerDigging p) {
            return new Raven.C07((byte)0, p);
         } else if (packet instanceof C08PacketPlayerBlockPlacement p) {
            return new Raven.C08((byte)0, p);
         } else if (packet instanceof C09PacketHeldItemChange p) {
            return new Raven.C09((byte)0, p);
         } else if (packet instanceof C10PacketCreativeInventoryAction p) {
            return new Raven.C10((byte)0, p);
         } else if (packet instanceof C13PacketPlayerAbilities p) {
            return new Raven.C13((byte)0, p);
         } else if (packet instanceof C16PacketClientStatus p) {
            return new Raven.C16((byte)0, p);
         }

         return new Raven.CPacket(packet);
      } catch (Exception e) {
         return null;
      }
   }

   @SuppressWarnings({"rawtypes", "unchecked"})
   static Raven.SPacket wrapReceived(Packet packet) {
      try {
         if (packet instanceof S02PacketChat p) {
            return new Raven.S02(p);
         } else if (packet instanceof S06PacketUpdateHealth p) {
            return new Raven.S06(p);
         } else if (packet instanceof S08PacketPlayerPosLook p) {
            return new Raven.S08(p);
         } else if (packet instanceof S09PacketHeldItemChange p) {
            return new Raven.S09(p);
         } else if (packet instanceof S12PacketEntityVelocity p) {
            return new Raven.S12(p);
         } else if (packet instanceof S23PacketBlockChange p) {
            return new Raven.S23(p);
         } else if (packet instanceof S25PacketBlockBreakAnim p) {
            return new Raven.S25(p);
         } else if (packet instanceof S27PacketExplosion p) {
            return new Raven.S27(p);
         } else if (packet instanceof S29PacketSoundEffect p) {
            return new Raven.S29(p);
         } else if (packet instanceof S2APacketParticles p) {
            return new Raven.S2A(p);
         } else if (packet instanceof S3EPacketTeams p) {
            return new Raven.S3E(p);
         } else if (packet instanceof S45PacketTitle p) {
            return new Raven.S45(p);
         }

         return new Raven.SPacket(packet);
      } catch (Exception e) {
         return null;
      }
   }
}
