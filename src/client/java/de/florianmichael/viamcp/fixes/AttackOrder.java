package de.florianmichael.viamcp.fixes;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.hook.Hooks;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * ViaMCP's attack order fix: 1.8 servers expect the swing before the attack, newer ones after it.
 * 26.2: the target version comes from ViaFabricPlus ({@link ProtocolUtil}); without it the native order (attack, swing).
 */
public class AttackOrder {
   private static final Minecraft mc = Minecraft.getInstance();

   public static void sendConditionalSwing(HitResult mop) {
      if (mop != null && !(mop instanceof EntityHitResult)) {
         mc.player.swing(InteractionHand.MAIN_HAND);
      }
   }

   public static void sendFixedAttack(Player entityIn, Entity target) {
      if (ProtocolUtil.isOlderThanOrEqual1_8()) {
         mc.player.swing(InteractionHand.MAIN_HAND);
         mc.gameMode.attack(entityIn, target);
      } else {
         mc.gameMode.attack(entityIn, target);
         mc.player.swing(InteractionHand.MAIN_HAND);
      }
   }

   public static void sendFixedAttackNoPacketEvent(Player entityIn, Entity target) {
      if (ProtocolUtil.isOlderThanOrEqual1_8()) {
         mc.player.swing(InteractionHand.MAIN_HAND);
         attackNoPacketEvent(entityIn, target);
      } else {
         attackNoPacketEvent(entityIn, target);
         mc.player.swing(InteractionHand.MAIN_HAND);
      }
   }

   /**
    * 1.8 PlayerControllerMP.attackEntityNoPacketEvent: AttackEvent, held item sync, attack packet past PacketEvent,
    * local attack. 26.2 MultiPlayerGameMode.attack also resets the attack strength ticker; done here too.
    */
   public static void attackNoPacketEvent(Player player, Entity target) {
      if (Hooks.call(new AttackEvent(target)).isCancelled()) {
         return;
      }
      mc.gameMode.ensureHasSentCarriedItem();
      PacketUtils.sendPacketNoEvent(PacketUtils.attackPacket(target));
      if (!mc.gameMode.isSpectator()) {
         player.attack(target);
         player.resetAttackStrengthTicker();
      }
   }
}
