package wtf.moonlight.mixin.combat;

import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import wtf.moonlight.module.impl.combat.crystal.KeptCrystal;

/** CrystalOptimizer: per-crystal "kept" state (port of Marlow's EndCrystalMixin, MIT). */
@Mixin(EndCrystal.class)
public abstract class CrystalEndCrystalMixin implements KeptCrystal {
    @Unique private boolean ed$kept;
    @Unique private long ed$keptAt;
    @Unique private int ed$sequence;

    @Override
    public void ed$keep(long keptAt, int sequence) {
        this.ed$kept = true;
        this.ed$keptAt = keptAt;
        this.ed$sequence = sequence;
    }

    @Override
    public void ed$release() {
        this.ed$kept = false;
    }

    @Override
    public boolean ed$isKept() {
        return this.ed$kept;
    }

    @Override
    public long ed$keptAt() {
        return this.ed$keptAt;
    }

    @Override
    public int ed$sequence() {
        return this.ed$sequence;
    }
}
