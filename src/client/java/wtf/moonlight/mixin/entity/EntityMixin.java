package wtf.moonlight.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.core.ext.EntityExt;
import wtf.moonlight.events.player.LookEvent;
import wtf.moonlight.events.player.PostStepEvent;
import wtf.moonlight.events.player.PostStrafeEvent;
import wtf.moonlight.events.player.PreStepEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(Entity.class)
public abstract class EntityMixin implements EntityExt {
    @Unique
    private final EntityExt.Data ed$data = new EntityExt.Data();
    @Unique
    private float ed$stepHeight;

    @Shadow public double xOld;
    @Shadow public double yOld;
    @Shadow public double zOld;
    @Shadow public float yRotO;
    @Shadow public float xRotO;

    @Shadow public abstract boolean onGround();
    @Shadow public abstract float getYRot();
    @Shadow public abstract float getXRot();
    @Shadow public abstract Vec3 getDeltaMovement();
    @Shadow public abstract void setDeltaMovement(Vec3 deltaMovement);
    @Shadow public abstract Vec3 getViewVector(float a);
    @Shadow public abstract Vec3 calculateViewVector(float xRot, float yRot);
    @Shadow protected static Vec3 getInputVector(Vec3 input, float speed, float yRot) {
        throw new AssertionError();
    }

    @Override
    public EntityExt.Data ed() {
        return this.ed$data;
    }

    @ModifyReturnValue(method = {"isPickable", "isPushable", "isAttackable"}, at = @At("RETURN"))
    private boolean ed$visualInteraction(boolean original) {
        return original && !this.ed$data.clientVisual;
    }

    @Unique
    private boolean ed$isLocalPlayer() {
        return (Object) this == Minecraft.getInstance().player;
    }

  /** 1.8 counted these before each entity update. */
    @Inject(method = "tick", at = @At("HEAD"))
    private void ed$countTicks(CallbackInfo ci) {
        EntityExt.Data d = this.ed$data;
        d.ticksSinceVelocity++;
        d.ticksSincePlayerVelocity++;
        d.ticksSinceTeleport++;
        if (this.onGround()) {
            d.offGroundTicks = 0;
            d.onGroundTicks++;
        } else {
            d.onGroundTicks = 0;
            d.offGroundTicks++;
        }
    }

  /** 1.8 lastLastTickPos (position two ticks ago). */
    @Inject(method = "setOldPosAndRot()V", at = @At("HEAD"))
    private void ed$lastLastTickPos(CallbackInfo ci) {
        this.ed$data.lastLastTickPosX = this.xOld;
        this.ed$data.lastLastTickPosY = this.yOld;
        this.ed$data.lastLastTickPosZ = this.zOld;
    }

  /** PreStepEvent: the step-up height used for the step attempt (the "can step" check keeps the vanilla value). */
    @ModifyExpressionValue(method = "collide", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;maxUpStep()F", ordinal = 1))
    private float ed$preStep(float stepHeight) {
        if (this.ed$isLocalPlayer()) {
            stepHeight = (float) Hooks.call(new PreStepEvent(stepHeight)).getHeight();
        }
        this.ed$stepHeight = stepHeight;
        return stepHeight;
    }

    @ModifyExpressionValue(method = "collide", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;maxUpStep()F", ordinal = 2))
    private float ed$preStepCandidates(float stepHeight) {
        return this.ed$stepHeight;
    }

  /** PostStepEvent: fired with the climbed height when a step-up movement is chosen. */
    @ModifyExpressionValue(method = "collide", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;subtract(DDD)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 ed$postStep(Vec3 stepped) {
        if (this.ed$isLocalPlayer()) {
            Hooks.call(new PostStepEvent((float) stepped.y));
        }
        return stepped;
    }

  /** StrafeEvent / PostStrafeEvent (1.8 moveFlying). */
    @Inject(method = "moveRelative", at = @At("HEAD"), cancellable = true)
    private void ed$strafe(float speed, Vec3 input, CallbackInfo ci) {
        if (!this.ed$isLocalPlayer()) {
            return;
        }
        ci.cancel();
        StrafeEvent event = Hooks.call(new StrafeEvent((float) input.x, (float) input.z, speed, this.getYRot()));
        if (event.isCancelled()) {
            return;
        }
        Vec3 delta = getInputVector(new Vec3(event.getStrafe(), input.y, event.getForward()), event.getFriction(), event.getYaw());
        Hooks.call(new PostStrafeEvent());
        this.setDeltaMovement(this.getDeltaMovement().add(delta));
    }

  /** LookEvent: rotations modules look along the silent rotation. */
    @Inject(method = "getViewVector", at = @At("HEAD"), cancellable = true)
    private void ed$look(float a, CallbackInfoReturnable<Vec3> cir) {
        if (!this.ed$isLocalPlayer()) {
            return;
        }
        LookEvent event = Hooks.call(new LookEvent(this.getYRot(), this.getXRot(), this.yRotO, this.xRotO));
        if (a == 1.0F) {
            cir.setReturnValue(this.calculateViewVector(event.pitch, event.yaw));
        } else {
            float pitch = event.prevPitch + (event.pitch - event.prevPitch) * a;
            float yaw = event.prevYaw + (event.yaw - event.prevYaw) * a;
            cir.setReturnValue(this.calculateViewVector(pitch, yaw));
        }
    }

    @Inject(method = "getLookAngle", at = @At("HEAD"), cancellable = true)
    private void ed$lookAngle(CallbackInfoReturnable<Vec3> cir) {
        if (this.ed$isLocalPlayer()) {
            cir.setReturnValue(this.getViewVector(1.0F));
        }
    }
}
