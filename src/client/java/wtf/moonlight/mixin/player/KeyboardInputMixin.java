package wtf.moonlight.mixin.player;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
    /** MoveInputEvent: modules rewrite forward/strafe/jump/sneak (1.8 MovementInputFromOptions). */
    @Inject(method = "tick", at = @At("TAIL"))
    private void ed$moveInput(CallbackInfo ci) {
        Input keys = this.keyPresses;
        float forward = keys.forward() == keys.backward() ? 0.0F : keys.forward() ? 1.0F : -1.0F;
        float strafe = keys.left() == keys.right() ? 0.0F : keys.left() ? 1.0F : -1.0F;
        MoveInputEvent event = Hooks.call(new MoveInputEvent(forward, strafe, keys.jump(), keys.shift()));
        this.keyPresses = new Input(
            event.getForward() > 0.0F,
            event.getForward() < 0.0F,
            event.getStrafe() > 0.0F,
            event.getStrafe() < 0.0F,
            event.isJumping(),
            event.isSneaking(),
            keys.sprint()
        );
        this.moveVector = new Vec2(event.getStrafe(), event.getForward()).normalized();
    }
}
