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
        wtf.moonlight.util.player.MovementUtil.traceInput = String.format("%+.0f/%+.0f>%+.0f/%+.0f%s%s", forward, strafe, event.getForward(), event.getStrafe(), event.isJumping() ? "J" : "", keys.sprint() ? "S" : "");
        this.keyPresses = new Input(
            event.getForward() > 0.0F,
            event.getForward() < 0.0F,
            event.getStrafe() > 0.0F,
            event.getStrafe() < 0.0F,
            event.isJumping(),
            event.isSneaking(),
            keys.sprint()
        );
  // 1.21.5+ normalizes the input vector; older clients pass the raw -1/0/1 values (diagonal W+A = (1, 1), and the
  // 0.98 and friction scaling in travel give a ~2% faster diagonal). ViaFabricPlus redirects vanilla's normalized()
  // for <= 1.21.4 targets; this rebuild has to follow the same rule, or Grim flags every diagonal move (Simulation).
        Vec2 move = new Vec2(event.getStrafe(), event.getForward());
        this.moveVector = wtf.moonlight.util.ProtocolUtil.targetVersion().olderThanOrEqualTo(wtf.moonlight.util.ProtocolUtil.Version.v1_21_4) ? move : move.normalized();
    }
}
