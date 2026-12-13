package wtf.moonlight.mixin.player;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.core.ext.LocalPlayerExt;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.events.player.SprintEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin implements LocalPlayerExt {
    @Unique
    private final LocalPlayerExt.Data ed$data = new LocalPlayerExt.Data();

    @Shadow public ClientInput input;
    @Shadow public ClientPacketListener connection;
    @Shadow protected Minecraft minecraft;
    @Shadow public int sprintTriggerTime;
    @Shadow private double xLast;
    @Shadow private double yLast;
    @Shadow private double zLast;
    @Shadow private float yRotLast;
    @Shadow private float xRotLast;
    @Shadow private boolean lastOnGround;
    @Shadow private boolean lastHorizontalCollision;
    @Shadow private int positionReminder;
    @Shadow private boolean wasSprinting;
    @Shadow private Input lastSentInput;
    @Shadow private boolean autoJumpEnabled;

    @Shadow protected abstract boolean isControlledCamera();
    @Shadow protected abstract float itemUseSpeedMultiplier();

    @Override
    public LocalPlayerExt.Data edPlayer() {
        return this.ed$data;
    }

    @Unique
    private LocalPlayer ed$self() {
        return (LocalPlayer) (Object) this;
    }

  /**
  * SimulatedPlayer's ShadowPlayer is a LocalPlayer and runs aiStep for predictions (NoFall, TickBase, Scaffold...).
  * 1.8 SimulatedPlayer had its own physics and fired no events; here every module saw an extra UpdateEvent / MoveEvent
  * per predicted tick, sometimes from Netty, and changed its own state for a player that does not exist.
  */
    @Unique
    private boolean ed$isLocalPlayer() {
        return (Object) this == this.minecraft.player;
    }

  // ---- PlayerTickEvent (1.8 EntityPlayerSP.onUpdate)

  /** 1.8 EntityPlayerSP.onUpdate head: Scaffold Stuck/Down Rescue freezes the player for playerStuckTicks ticks (no tick, no C03). */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void ed$scaffoldStuck(CallbackInfo ci) {
        if (wtf.moonlight.module.impl.movement.Scaffold.playerStuckTicks > 0) {
            wtf.moonlight.module.impl.movement.Scaffold.playerStuckTicks--;
            wtf.moonlight.module.impl.movement.Scaffold.froquietTicks++;
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/TickThrottler;tick()V"), cancellable = true)
    private void ed$tickPre(CallbackInfo ci) {
        if (Hooks.call(new PlayerTickEvent(PlayerTickEvent.State.PRE)).isCancelled()) {
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;tick()V", shift = At.Shift.AFTER))
    private void ed$tickPost(CallbackInfo ci) {
        Hooks.call(new PlayerTickEvent(PlayerTickEvent.State.POST));
    }

  // ---- MotionEvent (1.8 onUpdateWalkingPlayer): modules change the sent position/rotation/ground state

    @Inject(method = "sendPosition", at = @At("HEAD"), cancellable = true)
    private void ed$sendPosition(CallbackInfo ci) {
        ci.cancel();
        LocalPlayer self = this.ed$self();
        MotionEvent motion = Hooks.call(new MotionEvent(self.getX(), self.getY(), self.getZ(), self.getYRot(), self.getXRot(), self.onGround(), MotionEvent.State.PRE));
        if (motion.isCancelled()) {
            wtf.moonlight.component.GrimPostComponent.afterMovement();
            return;
        }
  // the rotation module's rotation replaces the sent one
        float[] rotation = Hooks.handler().motionRotation(motion.getYaw(), motion.getPitch());
        float yaw = rotation[0];
        float pitch = rotation[1];
        boolean onGround = motion.isOnGround();
  // JS onPreMotion may override the sprint / sneak state sent this tick (1.8 onUpdateWalkingPlayer)
        if (motion.sneaking != null && motion.sneaking != this.lastSentInput.shift()) {
            Input keys = this.lastSentInput;
            this.lastSentInput = new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), motion.sneaking, keys.sprint());
            this.connection.send(new ServerboundPlayerInputPacket(this.lastSentInput));
        }
        boolean sprinting = motion.sprinting != null ? motion.sprinting : self.isSprinting();
        if (sprinting != this.wasSprinting) {
            this.connection.send(new ServerboundPlayerCommandPacket(self, sprinting
                ? ServerboundPlayerCommandPacket.Action.START_SPRINTING : ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
            this.wasSprinting = sprinting;
        }
        if (this.isControlledCamera()) {
            double dx = motion.getX() - this.xLast;
            double dy = motion.getY() - this.yLast;
            double dz = motion.getZ() - this.zLast;
            double dYaw = yaw - this.yRotLast;
            double dPitch = pitch - this.xRotLast;
  // ViaFabricPlus patches vanilla sendPosition, which this method replaces, so its three changes are repeated here:
  // <= 1.18 moves count from 0.03 blocks, <= 1.8 sends the reminder position every 21 ticks and an idle C03 every tick.
            wtf.moonlight.util.ProtocolUtil.Version target = wtf.moonlight.util.ProtocolUtil.targetVersion();
            boolean legacy18 = target.olderThanOrEqualTo(wtf.moonlight.util.ProtocolUtil.Version.v1_8);
  // VFP: olderThanOrEqualTo(1.18) = protocol <= 757 = older than 1.18.2 (758)
            double threshold = target.olderThan(wtf.moonlight.util.ProtocolUtil.Version.v1_18_2) ? 9.0E-4 : Mth.square(2.0E-4);
            if (!legacy18) {
                this.positionReminder++;
            }
            boolean move = Mth.lengthSquared(dx, dy, dz) > threshold || this.positionReminder >= 20;
            boolean rot = dYaw != 0.0 || dPitch != 0.0;
            float[] serverRot = wtf.moonlight.util.player.RotationUtil.serverRotation;
            if (rot && serverRot != null && serverRot.length >= 2 && serverRot[0] == yaw && serverRot[1] == pitch) {
  // the server already has this rotation from a packet sent outside this method (Scaffold rescue / OnTick
  // sendPacketNoEvent): sending it again is a duplicate look (Grim AimDuplicateLook)
                this.yRotLast = yaw;
                this.xRotLast = pitch;
                rot = false;
            }
            Vec3 position = new Vec3(motion.getX(), motion.getY(), motion.getZ());
            boolean hc = self.horizontalCollision;
            if (move && rot) {
                this.connection.send(new ServerboundMovePlayerPacket.PosRot(position, yaw, pitch, onGround, hc));
            } else if (move) {
                this.connection.send(new ServerboundMovePlayerPacket.Pos(position, onGround, hc));
            } else if (rot) {
                this.connection.send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, onGround, hc));
            } else if (legacy18 || this.lastOnGround != onGround || this.lastHorizontalCollision != hc) {
                this.connection.send(new ServerboundMovePlayerPacket.StatusOnly(onGround, hc));
            }
            if (legacy18) {
                this.positionReminder++;
            }
            if (move) {
                this.xLast = motion.getX();
                this.yLast = motion.getY();
                this.zLast = motion.getZ();
                this.positionReminder = 0;
            }
            if (rot) {
                this.yRotLast = yaw;
                this.xRotLast = pitch;
            }
  // the model's head shows the sent rotation
            Hooks.handler().localModelLook(self, yaw, pitch);
            this.lastOnGround = onGround;
            this.lastHorizontalCollision = hc;
            this.autoJumpEnabled = this.minecraft.options.autoJump().get();
        }
  // Disabler Grim Post: server packets held since the last movement are handled right after it
  // (after the last-sent fields are updated, so a held teleport is not overwritten by them)
        wtf.moonlight.component.GrimPostComponent.afterMovement();
        Hooks.call(new MotionEvent(MotionEvent.State.POST));
    }

  // ---- UpdateEvent / SlowDownEvent / SprintEvent (aiStep)

  /**
  * 1.8 EntityPlayerSP: the server never starts item use for the local player. 26.2 starts it when the server's living
  * flags say "using"; on a 1.8 server behind Via, KillAura / AutoGapple sword blocks set that flag, the client then
  * "uses" the sword and NoSlowdown etc. send their swap / use packets every tick, which breaks AutoGapple's eating.
  */
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "onSyncedDataUpdated",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;startUsingItem(Lnet/minecraft/world/InteractionHand;)V"))
    private void ed$noServerStartedUse(LocalPlayer self, net.minecraft.world.InteractionHand hand,
                                       com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
    }

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void ed$update(CallbackInfo ci) {
        this.ed$data.slowDownApplied = false;
        if (this.ed$isLocalPlayer()) {
            Hooks.call(UpdateEvent.INSTANCE);
        }
    }

  /**
  * SlowDownEvent: item-use slowdown and sprint state, applied once to the move vector after input.tick().
  * Must run before Tutorial.onInput: for <= 1.21.4 targets ViaFabricPlus calls modifyInput right AFTER Tutorial.onInput
  * (v1_21_4 MixinLocalPlayer). Hooking later let vanilla's 0.2 item slowdown run first, so NoSlowdown did nothing on
  * 1.17 and without NoSlowdown the move vector was slowed twice (0.2 * 0.2).
  */
    @Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/tutorial/Tutorial;onInput(Lnet/minecraft/client/player/ClientInput;)V"))
    private void ed$slowDown(CallbackInfo ci) {
        if (!this.ed$isLocalPlayer()) {
            return;
        }
        LocalPlayer self = this.ed$self();
  // 1.8 EntityPlayerSP: KillAura Slowdown slows like a real block (0.2) while it holds a packet-only block
        boolean auraSlow = !self.isUsingItem() && Hooks.handler().auraBlockSlow();
        if ((self.isUsingItem() || auraSlow) && !self.isPassenger()) {
            float itemSpeed = auraSlow ? 0.2F : this.itemUseSpeedMultiplier();
            SlowDownEvent event = Hooks.call(new SlowDownEvent(itemSpeed, itemSpeed, self.isSprinting()));
            Vec2 move = this.input.getMoveVector();
            this.input.moveVector = new Vec2(move.x * event.getStrafe(), move.y * event.getForward());
            this.ed$data.slowDownApplied = true;
            self.setSprinting(event.isSprinting());
            this.sprintTriggerTime = 0;
        }
    }

  /** Vanilla item-use slowdown is skipped once SlowDownEvent applied its own. */
    @ModifyExpressionValue(method = "modifyInput", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isPassenger()Z"))
    private boolean ed$skipVanillaSlowDown(boolean passenger) {
        return passenger || this.ed$data.slowDownApplied;
    }

    @Inject(method = "aiStep", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/player/Abilities;mayfly:Z", ordinal = 0))
    private void ed$sprint(CallbackInfo ci) {
        if (this.ed$isLocalPlayer()) {
            Hooks.call(new SprintEvent());
        }
    }

  // ---- Sprint "Omni": sprint without forward input and through horizontal collisions

    @ModifyExpressionValue(method = "shouldStopRunSprinting", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/ClientInput;hasForwardImpulse()Z"))
    private boolean ed$omniKeepSprint(boolean forward) {
        return forward || this.ed$data.omniSprint;
    }

    @ModifyExpressionValue(method = "shouldStopRunSprinting", at = @At(value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;horizontalCollision:Z"))
    private boolean ed$omniCollision(boolean collision) {
        return collision && !this.ed$data.omniSprint;
    }

    @ModifyExpressionValue(method = "canStartSprinting", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/ClientInput;hasForwardImpulse()Z"))
    private boolean ed$omniStartSprint(boolean forward) {
        return forward || this.ed$data.omniSprint;
    }

  // ---- MoveEvent (1.8 moveEntity)

    @WrapMethod(method = "move")
    private void ed$move(MoverType type, Vec3 delta, Operation<Void> original) {
        if (!this.ed$isLocalPlayer()) {
            original.call(type, delta);
            return;
        }
        MoveEvent event = Hooks.call(new MoveEvent(delta.x, delta.y, delta.z));
        if (event.isCancelled()) {
            return;
        }
        original.call(type, new Vec3(event.getX(), event.getY(), event.getZ()));
    }

  // ---- MouseOverEvent reach

    @ModifyExpressionValue(method = "raycastHitResult", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;entityInteractionRange()D"))
    private double ed$pickRange(double range) {
        return this.ed$data.pickRange >= 0.0 ? this.ed$data.pickRange : range;
    }
}
