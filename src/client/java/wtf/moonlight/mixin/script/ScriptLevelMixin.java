package wtf.moonlight.mixin.script;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.script.BriskHooks;

/** Brisk onWorldJoin(entity)：实体进入客户端世界。 */
@Mixin(ClientLevel.class)
public abstract class ScriptLevelMixin {
    @Inject(method = "addEntity", at = @At("TAIL"))
    private void ed$scriptEntityJoin(Entity entity, CallbackInfo ci) {
        BriskHooks.entityJoined(entity);
    }

}
