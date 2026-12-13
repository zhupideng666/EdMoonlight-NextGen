package wtf.moonlight.mixin.network;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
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
import wtf.moonlight.events.misc.RespawnEvent;
import wtf.moonlight.events.packet.ContainerPacketEvent;
import wtf.moonlight.events.player.ExplosionVelocityEvent;
import wtf.moonlight.events.player.TeleportEvent;
import wtf.moonlight.events.player.VelocityEvent;
import wtf.moonlight.hook.Hooks;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * 客户端 Play 监听器。
 *
 * <p>不要再拦截 {@code handleConfigurationStart} 去"等一个 legacy respawn"：26.2 的配置阶段由服务端（或
 * ViaFabricPlus 为 1.17 代理合成的配置阶段）驱动，客户端必须先清空世界并回 ack。之前在 HEAD 取消它并用
 * 200ms 定时重放，会让客户端和协议状态机脱节：重配置窗口里服务端发来的 Play 包全被挡成
 * "stale play packet"（一次换服能刷出七千多个），Via 队列回放时又对 RECIPE_BOOK_ADD 二次转换失败
 * （EncoderException），连接直接被打断，客户端停在加载地形 100%。
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin implements ClientPacketListenerExt {
  /** 新世界建好（Login 处理完）才算真正离开"重新配置中…"，这条日志用来确认换服走到哪一步。 */
    @Inject(method = "handleLogin", at = @At("TAIL"))
    private void ed$loginDone(net.minecraft.network.protocol.game.ClientboundLoginPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        wtf.moonlight.Client.LOGGER.info("[Net] login handled: level={} player={} dim={}",
            mc.level != null, mc.player != null,
            packet.commonPlayerSpawnInfo().dimension());
    }
  /** A teleport's acknowledgement must echo the corrected player, never a stale silent aim. */
    @WrapMethod(method = "handleMovePlayer")
    private void ed$serverCorrection(ClientboundPlayerPositionPacket packet, Operation<Void> original) {
        if (!Minecraft.getInstance().isSameThread()) {
            original.call(packet); // Vanilla schedules the handler on the client thread.
            return;
        }
        wtf.moonlight.util.player.RotationUtil.beginServerCorrection();
        try {
            original.call(packet);
        } finally {
            wtf.moonlight.util.player.RotationUtil.endServerCorrection();
        }
    }
    @Unique
    private PositionMoveRotation ed$teleport;

    @Unique
    private int ed$playerInventorySlots = -1;

  /** Via preserves the 45-slot legacy player inventory; native offhand inventories have at least 46 slots. */
    @Inject(method = "handleContainerContent", at = @At("TAIL"))
    private void ed$inventoryLayout(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        if (packet.containerId() == 0) {
            this.ed$playerInventorySlots = packet.items().size();
        }
        Hooks.call(new ContainerPacketEvent(packet));
    }

    @Inject(method = "handleOpenScreen", at = @At("TAIL"))
    private void ed$containerOpened(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
        Hooks.call(new ContainerPacketEvent(packet));
    }

    @Inject(method = "handleBlockEvent", at = @At("TAIL"))
    private void ed$containerBlockEvent(ClientboundBlockEventPacket packet, CallbackInfo ci) {
        Hooks.call(new ContainerPacketEvent(packet));
    }

  /** A proxy can move this same connection to a backend with a different inventory layout. */
    @Inject(method = {"handleLogin", "handleRespawn"}, at = @At("TAIL"))
    private void ed$resetInventoryLayout(CallbackInfo ci) {
        this.ed$playerInventorySlots = -1;
    }

    @Override
    public int edPlayerInventorySlots() {
        return this.ed$playerInventorySlots;
    }

  // After vanilla's thread check: packet events themselves can run on the network thread.
    @Inject(method = "handleRespawn", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/network/protocol/game/ClientboundRespawnPacket;commonPlayerSpawnInfo()Lnet/minecraft/network/protocol/game/CommonPlayerSpawnInfo;"))
    private void ed$respawn(CallbackInfo ci) {
        Hooks.call(new RespawnEvent());
    }

  /** VelocityEvent: horizontal knockback multiplier for the local player. */
    @WrapOperation(method = "handleSetEntityMotion", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"))
    private void ed$velocity(Entity entity, Vec3 movement, Operation<Void> original, ClientboundSetEntityMotionPacket packet) {
        if (entity == Minecraft.getInstance().player) {
            VelocityEvent event = Hooks.call(new VelocityEvent(1.0));
            double reduce = event.getReduceAmount();
            double boost = event.getBoostAmount();
            double y = movement.y + event.getYAddition();
            double x = movement.x * reduce;
            double z = movement.z * reduce;
            if (boost != 0.0) {
  // 沿击退方向增加水平速率（Moonlight 1.8 GrimHop 的 boostAmount）；零向量不放大
                double len = Math.sqrt(x * x + z * z);
                if (len > 1.0E-6) {
                    x += x / len * boost;
                    z += z / len * boost;
                }
            }
            movement = new Vec3(x, y, z);
        }
        original.call(entity, movement);
    }

  /** TeleportEvent: cancel = the server teleport is ignored entirely (no accept packet); fields rewrite it. */
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isPassenger()Z"), cancellable = true)
    private void ed$teleport(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        Player player = Minecraft.getInstance().player;
        PositionMoveRotation change = packet.change();
        java.util.Set<net.minecraft.world.entity.Relative> rel = packet.relatives();
  // 1.8 NetHandlerPlayClient.handlePlayerPosLook: relative fields are made absolute before TeleportEvent, so modules
  // (NoRotate: "keep my rotation") see and write absolute values. Passing the relative values (Grim's setback sends
  // yaw/pitch 0 relative) made NoRotate's current view get added a second time: yaw doubled and pitch climbed to 90
  // on every setback (head spinning down, then the huge yaw ate small mouse movements).
        double ox = rel.contains(net.minecraft.world.entity.Relative.X) ? player.getX() : 0.0;
        double oy = rel.contains(net.minecraft.world.entity.Relative.Y) ? player.getY() : 0.0;
        double oz = rel.contains(net.minecraft.world.entity.Relative.Z) ? player.getZ() : 0.0;
        float oyaw = rel.contains(net.minecraft.world.entity.Relative.Y_ROT) ? player.getYRot() : 0.0F;
        float opitch = rel.contains(net.minecraft.world.entity.Relative.X_ROT) ? player.getXRot() : 0.0F;
        TeleportEvent event = Hooks.call(new TeleportEvent(
            new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(), false, false),
            change.position().x + ox, change.position().y + oy, change.position().z + oz, change.yRot() + oyaw, change.xRot() + opitch
        ));
        if (event.isCancelled()) {
            ci.cancel();
            return;
        }
  // back to the packet's relative form; vanilla adds the current values again
        this.ed$teleport = new PositionMoveRotation(
            new Vec3(event.getPosX() - ox, event.getPosY() - oy, event.getPosZ() - oz), change.deltaMovement(), event.getYaw() - oyaw, event.getPitch() - opitch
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
