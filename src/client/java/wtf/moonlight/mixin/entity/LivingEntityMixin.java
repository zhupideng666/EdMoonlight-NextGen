package wtf.moonlight.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.core.ext.EntityExt;
import wtf.moonlight.events.misc.EntityUpdateEvent;
import wtf.moonlight.events.player.AfterJumpEvent;
import wtf.moonlight.events.player.JumpEvent;
import wtf.moonlight.events.player.MoveMathEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Unique
    private JumpEvent ed$jump;

    @Shadow public float attackAnim;
    @Shadow public float yBodyRot;

    @Shadow protected abstract float getJumpPower();

    @Unique
    private boolean ed$isLocalPlayer() {
        return (Object) this == Minecraft.getInstance().player;
    }

    @Unique
    private LivingEntity ed$self() {
        return (LivingEntity) (Object) this;
    }

    // LivingEntity overrides Entity's picking and pushing methods.
    @ModifyReturnValue(method = {"isPickable", "isPushable"}, at = @At("RETURN"))
    private boolean ed$visualInteraction(boolean original) {
        return original && !this.ed$self().ed().clientVisual;
    }

    /** Legacy FastLadder suppresses ladder friction for the local player after its dig packets. */
    @ModifyReturnValue(method = "onClimbable", at = @At("RETURN"))
    private boolean ed$fastLadder(boolean climbable) {
        return climbable && !(this.ed$isLocalPlayer() && wtf.moonlight.module.impl.movement.FastLadder.suppressesClimbing());
    }

    /** Animations swing slowdown. */
    @ModifyReturnValue(method = "getCurrentSwingDuration", at = @At("RETURN"))
    private int ed$swingDuration(int duration) {
        return Hooks.handler().swingDuration(this.ed$self(), duration);
    }

    /** JumpEvent: motion and yaw of the jump (cancel = no jump). */
    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    private void ed$jump(CallbackInfo ci) {
        this.ed$jump = null;
        if (this.ed$isLocalPlayer()) {
            JumpEvent event = Hooks.call(new JumpEvent(this.getJumpPower(), this.ed$self().getYRot()));
            if (event.isCancelled()) {
                ci.cancel();
                return;
            }
            this.ed$jump = event;
        }
    }

    @ModifyExpressionValue(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getJumpPower()F"))
    private float ed$jumpPower(float power) {
        return this.ed$jump == null ? power : this.ed$jump.getMotionY();
    }

    /** Sprint jump boost direction: event yaw; Sprint "Omni" boosts towards the movement direction. */
    @ModifyExpressionValue(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F"))
    private float ed$jumpYaw(float yaw) {
        if (this.ed$jump != null) {
            yaw = this.ed$jump.getYaw();
        }
        if ((Object) this instanceof net.minecraft.client.player.LocalPlayer player && player.edPlayer().omniSprint) {
            yaw = Hooks.handler().movementDirection(yaw);
        }
        return yaw;
    }

    @Inject(method = "jumpFromGround", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;needsSync:Z", shift = At.Shift.AFTER))
    private void ed$afterJump(CallbackInfo ci) {
        if (this.ed$jump != null) {
            this.ed$jump = null;
            Hooks.call(new AfterJumpEvent());
        }
    }

    /** MoveMathEvent: movement input used by travel (cancel = no travel this tick). */
    @WrapMethod(method = "travel")
    private void ed$travel(Vec3 input, Operation<Void> original) {
        if (this.ed$isLocalPlayer()) {
            MoveMathEvent event = Hooks.call(new MoveMathEvent((float) input.x, (float) input.z));
            if (event.isCancelled()) {
                return;
            }
            input = new Vec3(event.getStrafe(), input.y, event.getForward());
        }
        original.call(input);
    }

    /** 1.8 EntityLivingBase.onUpdate: head pitch used for rendering. */
    @Inject(method = "tick", at = @At("HEAD"))
    private void ed$headPitch(CallbackInfo ci) {
        EntityExt.Data d = this.ed$self().ed();
        d.prevRotationPitchHead = d.rotationPitchHead;
        d.rotationPitchHead = this.ed$self().getXRot();
    }

    /** SilentView Realistic: while swinging, the body turns to the client's yaw. */
    @ModifyArg(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;tickHeadTurn(F)V"))
    private float ed$swingBodyYaw(float yBodyRotT) {
        return this.attackAnim > 0.0F ? Hooks.handler().swingBodyYaw(this.ed$self(), yBodyRotT) : yBodyRotT;
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ElytraAnimationState;tick()V", shift = At.Shift.AFTER))
    private void ed$entityUpdate(CallbackInfo ci) {
        Hooks.call(new EntityUpdateEvent(this.ed$self()));
    }

    /** SilentView Render Body: the body follows the silent rotation (locked = turned straight to it). */
    @Inject(method = "tickHeadTurn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F"), cancellable = true)
    private void ed$bodyLocked(float yBodyRotT, CallbackInfo ci) {
        if (Hooks.handler().bodyLocked(this.ed$self())) {
            this.yBodyRot = Hooks.handler().bodyTurnYaw(this.ed$self(), this.ed$self().getYRot());
            ci.cancel();
        }
    }

    @ModifyExpressionValue(method = "tickHeadTurn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F"))
    private float ed$bodyTurnYaw(float yaw) {
        return Hooks.handler().bodyTurnYaw(this.ed$self(), yaw);
    }
}
