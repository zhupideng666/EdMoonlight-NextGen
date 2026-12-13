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
      if (wtf.moonlight.util.ClientVisualEntities.isVisual(target)) return;
      if (wtf.moonlight.util.player.AuraAttackGuard.isAuraAttack(target)) {
         attack(entityIn, target, true, false);
         return;
      }
      if (ProtocolUtil.isOlderThanOrEqual1_8()) {
         mc.player.swing(InteractionHand.MAIN_HAND);
         mc.gameMode.attack(entityIn, target);
      } else {
         mc.gameMode.attack(entityIn, target);
         mc.player.swing(InteractionHand.MAIN_HAND);
      }
   }

   public static void sendFixedAttackNoPacketEvent(Player entityIn, Entity target) {
      attack(entityIn, target, true, true);
   }

  /**
  * 1.8 PlayerControllerMP.attackEntityNoPacketEvent: AttackEvent, held item sync, attack packet past PacketEvent,
  * local attack. 26.2 MultiPlayerGameMode.attack also resets the attack strength ticker; done here too.
  */
   public static void attackNoPacketEvent(Player player, Entity target) {
      attack(player, target, false, true);
   }

   private static void attack(Player player, Entity target, boolean swing, boolean noEvent) {
      if (wtf.moonlight.util.ClientVisualEntities.isVisual(target)) return;
      var aura = wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
      if (aura.isEnabled() && wtf.moonlight.util.player.AuraAttackGuard.isAuraAttack(target) && target instanceof net.minecraft.world.entity.LivingEntity living
         && !aura.canAttackTarget(living)) {
         return;
      }
  // HitFlick: turn this tick, attack next tick (it fires AttackEvent when it sends the hit)
      if (!noEvent && wtf.moonlight.module.impl.combat.HitFlick.deferAttack(target)) {
         return;
      }
      if (Hooks.call(new AttackEvent(target)).isCancelled()) {
         return;
      }
      mc.gameMode.ensureHasSentCarriedItem();
      var attack = PacketUtils.attackPacket(target);
      if (!wtf.moonlight.util.player.AuraAttackGuard.allowReplay(attack)) return;
  // Check AttackEvent and the final ray before either animation; an aborted gameMode.attack()
  // used to leave sendFixedAttack() playing a swing anyway. Keep buffered attacks paired as well.
      boolean swingFirst = ProtocolUtil.isOlderThanOrEqual1_8();
      if (swing && swingFirst) sendSwing(noEvent);
      if (noEvent) {
         if (!PacketUtils.trySendPacket(attack, true)) return;
      } else {
  // A cancelled PacketEvent may mean AutoGapple/Blink owns the packet. Its swing must
  // follow the same event path so that both are kept in the owner's queue.
         PacketUtils.sendPacket(attack);
      }
      if (swing && !swingFirst) sendSwing(noEvent);
      if (swing) mc.player.swing(InteractionHand.MAIN_HAND, false);
      if (!mc.gameMode.isSpectator()) {
         player.attack(target);
         player.resetAttackStrengthTicker();
      }
   }

   private static void sendSwing(boolean noEvent) {
      var swing = new net.minecraft.network.protocol.game.ServerboundSwingPacket(InteractionHand.MAIN_HAND);
      wtf.moonlight.util.player.AuraAttackGuard.trackCurrent(swing);
      if (noEvent) PacketUtils.sendPacketNoEvent(swing);
      else PacketUtils.sendPacket(swing);
   }
}
