package wtf.moonlight.module.impl.combat.crystal;

/**
 * Per-crystal state added to {@code EndCrystal} by {@code CrystalEndCrystalMixin}: a crystal we already broke but whose
 * removal the server has not confirmed yet ("kept"). Port of Marlow's Crystal Optimizer 2.0.0 (MIT).
 */
public interface KeptCrystal {
   void ed$keep(long keptAt, int sequence);

   void ed$release();

   boolean ed$isKept();

   long ed$keptAt();

   int ed$sequence();
}
