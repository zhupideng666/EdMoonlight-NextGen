package wtf.moonlight.mixin.combat;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.EndCrystalItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import wtf.moonlight.module.impl.combat.CrystalOptimizer;

/** CrystalOptimizer: a kept crystal does not block the client-side placement check (Marlow port, MIT). */
@Mixin(EndCrystalItem.class)
public abstract class CrystalEndCrystalItemMixin {
    @ModifyVariable(method = "useOn", at = @At("STORE"), ordinal = 0)
    private List<Entity> ed$skipHiddenCrystals(List<Entity> obstructing) {
        // the integrated server runs this too: only the client copy may ignore kept crystals
        if (!obstructing.isEmpty() && obstructing.get(0).level().isClientSide()) {
            CrystalOptimizer module = CrystalOptimizer.active();
            if (module != null) {
                return module.keptCrystals().withoutHidden(obstructing);
            }
        }
        return obstructing;
    }
}
