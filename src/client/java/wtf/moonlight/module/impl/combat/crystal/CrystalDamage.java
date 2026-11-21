package wtf.moonlight.module.impl.combat.crystal;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/** Whether a hit with the main hand item breaks an end crystal (weakness can cancel it). Port of Marlow's AttackDamage. */
public final class CrystalDamage {
   private static final int STRENGTH_ENDING_TICKS = 30;

   private CrystalDamage() {
   }

   public static boolean breaksCrystal(LocalPlayer player) {
      double damage = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
      damage += weaponDamage(player.getMainHandItem());
      MobEffectInstance strength = player.getEffect(MobEffects.STRENGTH);
      if (strength != null && (strength.getDuration() < 0 || strength.getDuration() > STRENGTH_ENDING_TICKS)) {
         damage += 3.0 * (strength.getAmplifier() + 1);
      }
      MobEffectInstance weakness = player.getEffect(MobEffects.WEAKNESS);
      if (weakness != null) {
         damage -= 4.0 * (weakness.getAmplifier() + 1);
      }
      return damage > 0.0;
   }

   private static double weaponDamage(ItemStack item) {
      if (item.isEmpty()) {
         return 0.0;
      }
      double[] sum = new double[]{0.0};
      item.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
         if (Attributes.ATTACK_DAMAGE.equals(attribute)) {
            sum[0] += modifier.amount();
         }
      });
      return sum[0];
   }
}
