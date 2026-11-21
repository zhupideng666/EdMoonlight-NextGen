package wtf.moonlight.mixin.combat;

import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import wtf.moonlight.module.impl.combat.CrystalOptimizer;

/** CrystalOptimizer: inside KeptCrystals.seePast, entity lookups skip kept crystals (Marlow port, MIT). */
@Mixin(Level.class)
public abstract class CrystalLevelMixin {
    @ModifyVariable(
        method = "getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",
        at = @At("HEAD"), argsOnly = true)
    private Predicate<? super Entity> ed$hideKeptCrystals(Predicate<? super Entity> predicate) {
        if (!CrystalOptimizer.seeingPast() || !((Level) (Object) this).isClientSide()) {
            return predicate;
        }
        CrystalOptimizer module = CrystalOptimizer.active();
        return module != null ? module.keptCrystals().hide(predicate) : predicate;
    }
}
