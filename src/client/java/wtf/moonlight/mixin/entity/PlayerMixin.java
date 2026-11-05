package wtf.moonlight.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.events.player.KeepSprintEvent;
import wtf.moonlight.events.player.SafeWalkEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @Unique
    private boolean ed$safeWalk;
    @Unique
    private boolean ed$slowAfterAttack = true;

    @Unique
    private boolean ed$isLocalPlayer() {
        return (Object) this == Minecraft.getInstance().player;
    }

    /** SafeWalkEvent (fired every move like the 1.8 client; cancelled = stay on the edge like sneaking). */
    @Inject(method = "maybeBackOffFromEdge", at = @At("HEAD"))
    private void ed$safeWalkEvent(Vec3 delta, MoverType moverType, CallbackInfoReturnable<Vec3> cir) {
        this.ed$safeWalk = this.ed$isLocalPlayer() && Hooks.call(new SafeWalkEvent()).isCancelled();
    }

    @ModifyExpressionValue(method = "maybeBackOffFromEdge", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isStayingOnGroundSurface()Z"))
    private boolean ed$safeWalk(boolean staying) {
        return staying || this.ed$safeWalk;
    }

    /** KeepSprintEvent: cancelled = no 0.6 slowdown / sprint stop after a knockback hit (26.2 moved it into causeExtraKnockback). */
    @WrapWithCondition(method = "causeExtraKnockback", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private boolean ed$keepSprintMotion(Player self, Vec3 motion) {
        this.ed$slowAfterAttack = !this.ed$isLocalPlayer() || !Hooks.call(new KeepSprintEvent()).isCancelled();
        return this.ed$slowAfterAttack;
    }

    @WrapWithCondition(method = "causeExtraKnockback", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setSprinting(Z)V"))
    private boolean ed$keepSprint(Player self, boolean sprinting) {
        boolean slow = this.ed$slowAfterAttack;
        this.ed$slowAfterAttack = true;
        return slow;
    }
}
