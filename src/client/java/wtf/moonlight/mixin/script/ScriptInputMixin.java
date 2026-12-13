package wtf.moonlight.mixin.script;

import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.script.BriskHooks;

/** Brisk onPostPlayerInput：移动输入算完之后（KeyboardInputMixin 改完 MoveInputEvent 之后）。 */
@Mixin(value = KeyboardInput.class, priority = 1100)
public abstract class ScriptInputMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void ed$scriptPostInput(CallbackInfo ci) {
        BriskHooks.postPlayerInput();
    }
}
