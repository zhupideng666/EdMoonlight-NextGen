package de.florianmichael.viamcp.fixes;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.util.ProtocolUtil;

/**
 * 1.9+ attack cooldown. The 1.8 client emulated vanilla's Player.attackStrengthTicker here (ticker, item change reset,
 * attack_speed from ViaRewind's CooldownStorage). 26.2 is a modern client: the game keeps the ticker itself
 * ({@link Player#getAttackStrengthScale}), and ViaFabricPlus feeds it the server's attack speed. Only the 1.8 API stays.
 */
public final class CombatFix {
   // ViaFix "Attack Indicator" (26.2 draws the vanilla indicator itself; kept for the setting)
   public static boolean indicator = true;

   private CombatFix() {
   }

   /** The server has the 1.9+ attack cooldown. */
   public static boolean cooldown() {
      return ProtocolUtil.isNewerThanOrEqual1_9();
   }

   /** Player.getCurrentItemAttackStrengthDelay */
   public static float strengthDelay() {
      Player player = Minecraft.getInstance().player;
      return player == null ? 5.0F : player.getCurrentItemAttackStrengthDelay();
   }

   /** Player.getAttackStrengthScale; 1 when the server has no cooldown. */
   public static float strength(float partial) {
      Player player = Minecraft.getInstance().player;
      if (!cooldown() || player == null) {
         return 1.0F;
      }
      return player.getAttackStrengthScale(partial);
   }

   /** Player.resetAttackStrengthTicker */
   public static void reset() {
      Player player = Minecraft.getInstance().player;
      if (player != null) {
         player.resetAttackStrengthTicker();
      }
   }

   /**
    * 1.21 Player.attack -> causeExtraKnockback on the client: only a sprint hit with more than 0.9 strength on a player
    * (RemotePlayer is the only client entity whose hurt returns true) slows the attacker and stops the sprint.
    * Before 1.21 the client also counted the knockback enchantment, like 1.8.
    */
   public static boolean slowsAttacker(Player attacker, Entity target, int enchantKnockback, float strength) {
      boolean sprintKnock = attacker.isSprinting() && strength > 0.9F;
      return target instanceof RemotePlayer && (sprintKnock || ProtocolUtil.isOlderThan1_21() && enchantKnockback > 0);
   }
}
