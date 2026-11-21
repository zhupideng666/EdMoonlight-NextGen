package wtf.moonlight.module.impl.combat.crystal;

import com.google.common.collect.Iterables;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;

/**
 * Crystals this client broke whose removal packet has not arrived yet. They are hidden from raycasts (only inside
 * {@link #seePast}), from the end crystal placement obstruction check and optionally from rendering, so the next
 * place / break does not wait for the server round trip. A crystal is released when the server acknowledges a later
 * block sequence, or after {@link #HIDDEN_TICKS}.
 *
 * <p>Port of Marlow's Crystal Optimizer 2.0.0 {@code KeptCrystals} (MIT, Bram / Marlow).
 */
public final class KeptCrystals {
   public static final long HIDDEN_TICKS = 30L;
   private final List<EndCrystal> kept = new ArrayList<>();
   private long lastKeptAt;
   private volatile long ticks;
   private boolean seeingPast;

   private static boolean isHidden(Entity entity, long keptSince) {
      return entity instanceof KeptCrystal crystal && crystal.ed$isKept() && crystal.ed$keptAt() - keptSince > 0L;
   }

   public boolean isHidden(Entity entity) {
      return isHidden(entity, this.ticks - HIDDEN_TICKS);
   }

   /** @return true when the crystal was not already hidden. */
   public boolean keep(EndCrystal crystal, int sequence) {
      long now = this.ticks;
      this.forgetSettled(now - HIDDEN_TICKS);
      if (isHidden(crystal, now - HIDDEN_TICKS)) {
         return false;
      }
      ((KeptCrystal) crystal).ed$keep(now, sequence);
      this.kept.add(crystal);
      this.lastKeptAt = now;
      return true;
   }

   public void ticked() {
      this.ticks++;
   }

   public void acknowledged(int sequence) {
      this.forgetSettled(this.ticks - HIDDEN_TICKS);
      this.kept.removeIf(crystal -> {
         KeptCrystal keptCrystal = (KeptCrystal) crystal;
         if (keptCrystal.ed$sequence() >= sequence) {
            return false;
         }
         keptCrystal.ed$release();
         return true;
      });
   }

   public void clear() {
      for (EndCrystal crystal : this.kept) {
         ((KeptCrystal) crystal).ed$release();
      }
      this.kept.clear();
      this.seeingPast = false;
   }

   public boolean isSeeingPast() {
      return this.seeingPast;
   }

   public <T> T seePast(Supplier<T> lookup) {
      this.seeingPast = true;
      try {
         return lookup.get();
      } finally {
         this.seeingPast = false;
      }
   }

   public Predicate<? super Entity> hide(Predicate<? super Entity> predicate) {
      long keptSince = this.ticks - HIDDEN_TICKS;
      return this.seeingPast && !this.nothingKept(keptSince) ? entity -> !isHidden(entity, keptSince) && predicate.test(entity) : predicate;
   }

   public List<Entity> withoutHidden(List<Entity> entities) {
      long keptSince = this.ticks - HIDDEN_TICKS;
      for (Entity entity : entities) {
         if (isHidden(entity, keptSince)) {
            List<Entity> shown = new ArrayList<>(entities);
            shown.removeIf(other -> isHidden(other, keptSince));
            return shown;
         }
      }
      return entities;
   }

   public Iterable<Entity> hide(Iterable<Entity> entities) {
      long keptSince = this.ticks - HIDDEN_TICKS;
      return this.nothingKept(keptSince) ? entities : Iterables.filter(entities, entity -> !isHidden(entity, keptSince));
   }

   private void forgetSettled(long keptSince) {
      this.kept.removeIf(crystal -> crystal.isRemoved() || !isHidden(crystal, keptSince));
   }

   private boolean nothingKept(long keptSince) {
      if (this.kept.isEmpty()) {
         return true;
      }
      if (this.lastKeptAt - keptSince <= 0L) {
         this.kept.clear();
         return true;
      }
      return false;
   }
}
