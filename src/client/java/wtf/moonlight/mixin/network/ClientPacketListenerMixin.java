package wtf.moonlight.mixin.network;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.core.ext.ClientPacketListenerExt;
import wtf.moonlight.events.misc.SendMessageEvent;
import wtf.moonlight.events.player.ExplosionVelocityEvent;
import wtf.moonlight.events.player.TeleportEvent;
import wtf.moonlight.events.player.VelocityEvent;
import wtf.moonlight.hook.Hooks;

import java.util.Optional;
import java.util.function.Consumer;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin implements ClientPacketListenerExt {
    @Unique
    private PositionMoveRotation ed$teleport;

    /** VelocityEvent: horizontal knockback multiplier for the local player. */
    @WrapOperation(method = "handleSetEntityMotion", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"))
    private void ed$velocity(Entity entity, Vec3 movement, Operation<Void> original, ClientboundSetEntityMotionPacket packet) {
        if (entity == Minecraft.getInstance().player) {
            double reduce = Hooks.call(new VelocityEvent(1.0)).getReduceAmount();
            movement = new Vec3(movement.x * reduce, movement.y, movement.z * reduce);
        }
        original.call(entity, movement);
    }

    /** TeleportEvent: cancel = the server teleport is ignored entirely (no accept packet); fields rewrite it. */
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isPassenger()Z"), cancellable = true)
    private void ed$teleport(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        Player player = Minecraft.getInstance().player;
        PositionMoveRotation change = packet.change();
        TeleportEvent event = Hooks.call(new TeleportEvent(
            new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(), false, false),
            change.position().x, change.position().y, change.position().z, change.yRot(), change.xRot()
        ));
        if (event.isCancelled()) {
            ci.cancel();
            return;
        }
        this.ed$teleport = new PositionMoveRotation(
            new Vec3(event.getPosX(), event.getPosY(), event.getPosZ()), change.deltaMovement(), event.getYaw(), event.getPitch()
        );
    }

    @ModifyArg(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;setValuesFromPositionPacket(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;Lnet/minecraft/world/entity/Entity;Z)Z"), index = 0)
    private PositionMoveRotation ed$teleportChange(PositionMoveRotation change) {
        PositionMoveRotation edited = this.ed$teleport;
        this.ed$teleport = null;
        return edited != null ? edited : change;
    }

    /** ExplosionVelocityEvent after the explosion knockback is applied. */
    @WrapOperation(method = "handleExplosion", at = @At(value = "INVOKE", target = "Ljava/util/Optional;ifPresent(Ljava/util/function/Consumer;)V"))
    private void ed$explosion(Optional<Vec3> knockback, Consumer<Vec3> apply, Operation<Void> original) {
        original.call(knockback, apply);
        knockback.ifPresent(k -> Hooks.call(new ExplosionVelocityEvent(k.x, k.y, k.z)));
    }

    /** SendMessageEvent: cancel = the chat line is not sent (client commands). */
    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void ed$sendChat(String content, CallbackInfo ci) {
        if (Hooks.call(new SendMessageEvent(content)).isCancelled()) {
            ci.cancel();
        }
    }

    @Override
    public void sendPacketNoEvent(Packet<?> packet) {
        Connection connection = ((ClientPacketListener) (Object) this).getConnection();
        connection.sendPacketNoEvent(packet);
    }
}
