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
 * <p>等价实现, Bram / Marlow).
 */
public final class KeptCrystals {
   public static final long HIDDEN_TICKS = 30L;
   private final List<EndCrystal> kept = new ArrayList<>();
   private long lastKeptAt;
   private volatile long ticks;
   private boolean seeingPast;
   private int seePastDepth;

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
      this.lastKeptAt = 0L;
      this.seeingPast = false;
      this.seePastDepth = 0;
   }

   public boolean isSeeingPast() {
      return this.seeingPast;
   }

  /**
  * Nested seePast calls (a pick inside a pick) must not clear the flag of the outer one: the depth counts them, so
  * the extra predicate work is skipped again only after the outermost call returns.
  */
   public <T> T seePast(Supplier<T> lookup) {
      this.seeingPast = true;
      this.seePastDepth++;
      try {
         return lookup.get();
      } finally {
         if (--this.seePastDepth <= 0) {
            this.seePastDepth = 0;
            this.seeingPast = false;
         }
      }
   }

   public Predicate<? super Entity> hide(Predicate<? super Entity> predicate) {
      long keptSince = this.ticks - HIDDEN_TICKS;
      return this.seeingPast && !this.nothingKept(keptSince) ? entity -> !isHidden(entity, keptSince) && predicate.test(entity) : predicate;
   }

  /** Nothing is hidden right now: callers skip their own filtering / extra raycast entirely. */
   public boolean nothingHidden() {
      return this.nothingKept(this.ticks - HIDDEN_TICKS);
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
