package wtf.moonlight.module.impl.movement.noslow;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.events.player.SprintEvent;
import wtf.moonlight.module.impl.movement.NoSlowdown;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.input.Keys;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.InventoryUtil;

/**
 * 's food/offhand, bow delay and ping-timed trident NoSlow, adapted to 26.2.
 * Food keeps the original use sequence and delays inventory updates until the local
 * eat completes; bows delay a bounded subset of self updates. Tridents wait for a
 * ping, swap, and resume use only after the server confirms the new offhand item.
 *
 * <p>Unlike the source, transaction/keepalive packets are never delayed. All state
 * shared with Netty is protected by this object's monitor; packet handlers only
 * record signals or schedule cleanup. Keys, swaps and replay run on the main thread.
 */
public final class AltNoSlow extends Mode<NoSlowdown> {
    private enum Kind { NONE, FOOD, BOW, SPEAR }
    private enum Phase { NONE, ARMED, WAITING_FOR_HAND, USING }

    private static final int MAX_QUEUED_PACKETS = 256;
    private static final long ARM_TIMEOUT_NANOS = 1_500_000_000L;
    private static final long HAND_TIMEOUT_NANOS = 1_000_000_000L;
    private static final long START_GRACE_NANOS = 300_000_000L;
    private final SliderValue maxDelay = this.number("Alt Max Delay (ms)", 2500, 250, 5000, 50);
    private final ArrayDeque<Packet<?>> inbound = new ArrayDeque<>();

    private Kind kind = Kind.NONE;
    private Phase phase = Phase.NONE;
    private ClientPacketListener listener;
    private Connection connection;
    private ClientLevel world;
    private LocalPlayer player;
    private InteractionHand tridentFrom = InteractionHand.MAIN_HAND;
    private int selectedSlot;
    private long startedAt;
    private long phaseAt;
    private long generation;
    private boolean swapped;
    private boolean pingObserved;
    private boolean handObserved;
    private boolean useObserved;
    private boolean releaseObserved;
    private boolean finishScheduled;
    private boolean flushing;
    private boolean useKeyOwned;
    private boolean forwardKeyOwned;
    private boolean suppressUntilRelease;
    private int restoreForwardTicks;

    public AltNoSlow(String name, NoSlowdown parent) {
        super(name, parent);
    }

    @Override
    public synchronized void onEnable() {
        this.discardSession();
    }

    @Override
    public synchronized void onDisable() {
        if (!mc.isSameThread()) {
            mc.execute(this::disableOnMainThread);
            return;
        }
        this.disableOnMainThread();
    }

    private synchronized void disableOnMainThread() {
        this.finishSession(true, true, false);
        this.suppressUntilRelease = false;
        this.restoreKeys();
    }

    @EventTarget
    public synchronized void onWorld(WorldEvent event) {
  // Never replay an old world's inventory or send its compensating swap to a new world.
        this.discardSession();
    }

    @EventTarget
    public synchronized void onTick(PlayerTickEvent event) {
        if (event.getState() != PlayerTickEvent.State.PRE) return;
        this.recoverKeys();
        if (!this.available()) {
            this.discardSession();
            return;
        }
        if (this.phase != Phase.NONE && !this.sameSession()) {
            this.discardSession();
            return;
        }
        if (this.phase != Phase.NONE && (this.blockedByOtherAction()
                || this.player.getInventory().getSelectedSlot() != this.selectedSlot)) {
            this.finishSession(true, true, true);
            return;
        }
        long now = System.nanoTime();
        if (this.phase != Phase.NONE && now - this.startedAt >= this.delayNanos()) {
            this.finishSession(true, true, true);
            return;
        }
        if (this.phase == Phase.ARMED) {
            this.suppressUseKey();
            if (now - this.phaseAt >= ARM_TIMEOUT_NANOS) {
                this.finishSession(true, true, true);
            } else if (this.pingObserved) {
                if (!this.sendSwap()) {
                    this.finishSession(true, false, true);
                    return;
                }
                this.swapped = true;
                this.phase = Phase.WAITING_FOR_HAND;
                this.phaseAt = now;
            }
            return;
        }
        if (this.phase == Phase.WAITING_FOR_HAND) {
            this.suppressUseKey();
            if (now - this.phaseAt >= HAND_TIMEOUT_NANOS) {
                this.finishSession(true, true, true);
            } else if (this.handObserved && this.player.getItemInHand(this.tridentDestination()).getUseAnimation() == ItemUseAnimation.TRIDENT) {
                this.phase = Phase.USING;
                this.phaseAt = now;
                this.restoreUseKey();
            }
            return;
        }
        if (this.phase == Phase.USING) {
            boolean using = this.player.isUsingItem();
            if (using) this.useObserved = true;
            if (this.kind == Kind.FOOD && using && this.player.getUseItemRemainingTicks() <= 1) {
                this.forwardKeyOwned = true;
                mc.options.keyUp.setDown(false);
            }
            if (this.releaseObserved || !using && (this.useObserved || now - this.phaseAt >= START_GRACE_NANOS)) {
                this.finishSession(true, true, this.kind != Kind.BOW);
            }
            return;
        }
        if (!this.suppressUntilRelease && !this.blockedByOtherAction() && this.playerReadyToArm()) {
            this.startSession(Kind.SPEAR, Phase.ARMED);
            this.suppressUseKey();
        }
    }

    @EventTarget
    public synchronized void onSlowDown(SlowDownEvent event) {
        if (!this.available() || this.phase != Phase.USING || !this.sameSession()
                || !mc.player.isUsingItem() || this.finishScheduled
                || System.nanoTime() - this.startedAt >= this.delayNanos()) return;
        ItemStack use = mc.player.getUseItem();
        if (this.kind == Kind.FOOD && !this.enabledFood(use)
                || this.kind != Kind.FOOD && !this.enabledBow(use)) return;
        event.setForward(1.0F);
        event.setStrafe(1.0F);
        event.setSprinting(this.canSprint());
    }

    @EventTarget
    public synchronized void onSprint(SprintEvent event) {
        if (this.phase == Phase.USING && this.sameSession() && mc.player.isUsingItem() && this.canSprint()) {
            mc.player.setSprinting(true);
        }
    }

    @EventTarget
    @EventPriority(1000)
    public synchronized void onPacket(PacketEvent event) {
        if (this.flushing || event.isCancelled()) return;
        if (event.getState() == PacketEvent.State.INCOMING) {
            this.onIncoming(event);
            return;
        }
        if (!mc.isSameThread() || !this.available()) return;
        Packet<?> packet = event.getPacket();
        if (this.phase != Phase.NONE && !this.sameSession()) this.discardSession();
        if (packet instanceof ServerboundSetCarriedItemPacket
                || packet instanceof ServerboundPlayerActionPacket action
                    && action.getAction() == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
            if (this.phase != Phase.NONE) this.finishSession(true, true, true);
            return;
        }
        if (packet instanceof ServerboundPlayerActionPacket action
                && action.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
  // Let a trident's release reach the server before restoring its hand, so it can throw.
            if (this.kind == Kind.BOW) this.finishSession(true, false, false);
            else if (this.phase == Phase.USING) this.releaseObserved = true;
            return;
        }
        if (!(packet instanceof ServerboundUseItemPacket use)) return;
        if (this.phase == Phase.ARMED || this.phase == Phase.WAITING_FOR_HAND) {
            event.setCancelled(true);
            return;
        }
        if (this.phase != Phase.NONE || this.suppressUntilRelease || this.blockedByOtherAction()) return;
        ItemStack stack = mc.player.getItemInHand(use.getHand());
        if (use.getHand() == InteractionHand.MAIN_HAND && this.enabledFood(stack)
                && mc.player.getOffhandItem().isEmpty() && !this.lookingAtInteractableBlock()) {
            this.startSession(Kind.FOOD, Phase.USING);
            if (!this.sendSwap()) {
                this.finishSession(false, false, false);
                return;
            }
            this.swapped = true;
  // Reuse prediction and look from the original use, with the new server-side hand.
            event.setPacket(new ServerboundUseItemPacket(InteractionHand.OFF_HAND,
                    use.getSequence(), use.getYRot(), use.getXRot()));
        } else if (this.enabledBow(stack) && stack.getUseAnimation() != ItemUseAnimation.TRIDENT
                && !this.lookingAtInteractableBlock()) {
            this.startSession(Kind.BOW, Phase.USING);
        }
    }

    private void onIncoming(PacketEvent event) {
        if (this.phase == Phase.NONE || this.finishScheduled) return;
        if (event.getNetHandler() != null && event.getNetHandler() != this.listener) return;
        Packet<?> packet = event.getPacket();
        if (packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket) {
            this.scheduleFinish(false, false);
            return;
        }
        if (!this.sameSession()) {
            this.scheduleFinish(false, false);
            return;
        }
        if (packet instanceof ClientboundPlayerPositionPacket || packet instanceof ClientboundOpenScreenPacket) {
            this.scheduleFinish(true, true);
            return;
        }
        if (this.kind == Kind.SPEAR) {
            if (packet instanceof ClientboundPingPacket) this.pingObserved = true;
            if (this.phase == Phase.WAITING_FOR_HAND && this.isHandUpdate(packet)) this.handObserved = true;
        }
        if (!this.shouldDelay(packet)) return;
        if (this.inbound.size() >= MAX_QUEUED_PACKETS || System.nanoTime() - this.startedAt >= this.delayNanos()) {
  // A barrier in the native packet queue precedes this packet's ordinary handler.
            this.scheduleFinish(true, true);
            return;
        }
        this.inbound.addLast(packet);
        event.setCancelled(true);
    }

    private boolean shouldDelay(Packet<?> packet) {
        if (packet instanceof ClientboundSetEntityMotionPacket motion) return motion.id() == this.player.getId();
        if (this.kind == Kind.SPEAR) return false; // The hand acknowledgement must actually reach the inventory.
        if (packet instanceof ClientboundContainerSetSlotPacket slot) return slot.getContainerId() == 0;
        if (packet instanceof ClientboundContainerSetContentPacket content) return content.containerId() == 0;
        if (packet instanceof ClientboundSetPlayerInventoryPacket) return true;
        return packet instanceof ClientboundSetEquipmentPacket equipment && equipment.getEntity() == this.player.getId()
                && equipment.getSlots().stream().anyMatch(slot -> slot.getFirst() == EquipmentSlot.OFFHAND);
    }

    private boolean isHandUpdate(Packet<?> packet) {
        if (packet instanceof ClientboundContainerSetSlotPacket slot) {
            return slot.getContainerId() == 0 && (slot.getSlot() == 45 || slot.getSlot() == 36 + this.selectedSlot);
        }
        return packet instanceof ClientboundSetPlayerInventoryPacket slot && (slot.slot() == 40 || slot.slot() == this.selectedSlot)
                || packet instanceof ClientboundContainerSetContentPacket content && content.containerId() == 0;
    }

    private void scheduleFinish(boolean replay, boolean restoreHands) {
        this.finishScheduled = true;
        long expectedGeneration = this.generation;
        ClientPacketListener expectedListener = this.listener;
  // Minecraft 26.2 uses a separate FIFO for packet handlers. mc.execute has
  // no ordering relationship with it; a newer inventory/correction could
  // otherwise be applied before our older buffered updates. This local-only
  // bundle is a queue barrier, never sent or encoded on a connection.
        try {
            mc.packetProcessor().scheduleIfPossible(expectedListener, new FinishBarrier(() -> {
                synchronized (this) {
                    if (this.generation == expectedGeneration && this.listener == expectedListener) {
                        this.finishSession(replay, restoreHands, true);
                    }
                }
            }));
        } catch (RejectedExecutionException shuttingDown) {
            this.discardSession();
        }
    }

    private static final class FinishBarrier extends ClientboundBundlePacket {
        private final Runnable finish;

        private FinishBarrier(Runnable finish) {
            super(List.of());
            this.finish = finish;
        }

        @Override
        public void handle(ClientGamePacketListener listener) {
            this.finish.run();
        }
    }

    private void startSession(Kind kind, Phase phase) {
        this.listener = mc.getConnection();
        this.connection = this.listener.getConnection();
        this.world = mc.level;
        this.player = mc.player;
        if (kind == Kind.SPEAR) this.tridentFrom = mc.player.getUsedItemHand();
        this.selectedSlot = mc.player.getInventory().getSelectedSlot();
        this.kind = kind;
        this.phase = phase;
        this.startedAt = this.phaseAt = System.nanoTime();
        this.generation++;
        this.pingObserved = this.handObserved = this.useObserved = this.releaseObserved = this.finishScheduled = false;
    }

    private void finishSession(boolean replay, boolean restoreHands, boolean suppressAfter) {
        boolean same = this.sameSession();
        boolean swapBack = this.swapped && same && restoreHands && this.available();
        this.phase = Phase.NONE;
        this.kind = Kind.NONE;
        this.swapped = false;
        this.finishScheduled = false;
        this.generation++;
        this.flushing = true;
        try {
            while (!this.inbound.isEmpty()) {
                Packet<?> packet = this.inbound.removeFirst();
                if (replay && same && this.sameSession()) PacketUtils.receive(packet);
            }
        } finally {
            this.flushing = false;
            if (swapBack && this.sameSession()) this.sendSwap();
            this.clearSessionFields();
            this.suppressUntilRelease = suppressAfter && mc.gui.screen() == null && Keys.isPhysicallyDown(mc.options.keyUse);
            if (this.suppressUntilRelease) this.suppressUseKey();
            else this.restoreUseKey();
            if (this.forwardKeyOwned) this.restoreForwardTicks = 1;
        }
    }

    private void discardSession() {
        this.inbound.clear();
        this.phase = Phase.NONE;
        this.kind = Kind.NONE;
        this.swapped = false;
        this.finishScheduled = false;
        this.generation++;
        this.clearSessionFields();
        this.suppressUntilRelease = false;
        if (mc.isSameThread()) this.restoreKeys();
        else mc.execute(() -> { synchronized (this) { this.restoreKeys(); } });
    }

    private void clearSessionFields() {
        this.listener = null;
        this.connection = null;
        this.world = null;
        this.player = null;
        this.pingObserved = this.handObserved = this.useObserved = this.releaseObserved = false;
    }

    private boolean sameSession() {
        return this.connection != null && mc.getConnection() == this.listener && mc.getConnection().getConnection() == this.connection
                && mc.level == this.world && mc.player == this.player;
    }

    private boolean available() {
        return mc.player != null && mc.level != null && mc.getConnection() != null && mc.player.isAlive()
                && mc.getConnection().getConnection().isConnected() && !mc.player.isSpectator()
                && ProtocolUtil.targetVersion().newerThanOrEqualTo(ProtocolUtil.Version.v1_9);
    }

    private boolean blockedByOtherAction() {
        Scaffold scaffold = this.getModule(Scaffold.class);
        return BlinkComponent.blinking || mc.gui.screen() != null || scaffold != null && scaffold.isEnabled()
                || mc.player.getMainHandItem().is(Items.ENDER_PEARL);
    }

    private boolean playerReadyToArm() {
        return mc.player.isUsingItem() && mc.options.keyUse.isDown() && this.enabledBow(mc.player.getUseItem())
                && mc.player.getUseItem().getUseAnimation() == ItemUseAnimation.TRIDENT
                && (mc.player.getUsedItemHand() == InteractionHand.MAIN_HAND && mc.player.getOffhandItem().isEmpty()
                    || mc.player.getUsedItemHand() == InteractionHand.OFF_HAND
                        && mc.player.getMainHandItem().getItem() != mc.player.getOffhandItem().getItem())
                && !this.lookingAtInteractableBlock();
    }

    private InteractionHand tridentDestination() {
        return this.tridentFrom == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    private boolean enabledFood(ItemStack stack) {
        if (stack.isEmpty() || isStew(stack)) return false;
        if (stack.getItem() instanceof PotionItem || InventoryUtil.isPotion(stack)) return this.getParent().potionValue.get();
        return this.getParent().foodValue.get() && (stack.getUseAnimation() == ItemUseAnimation.EAT
                || stack.getUseAnimation() == ItemUseAnimation.DRINK);
    }

    private boolean enabledBow(ItemStack stack) {
        if (!this.getParent().bowValue.get() || stack.isEmpty()) return false;
        if (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack)) return false;
        ItemUseAnimation animation = stack.getUseAnimation();
        return animation == ItemUseAnimation.BOW || animation == ItemUseAnimation.CROSSBOW || animation == ItemUseAnimation.TRIDENT;
    }

    private static boolean isStew(ItemStack stack) {
        return stack.is(Items.MUSHROOM_STEW) || stack.is(Items.RABBIT_STEW)
                || stack.is(Items.BEETROOT_SOUP) || stack.is(Items.SUSPICIOUS_STEW);
    }

    private boolean lookingAtInteractableBlock() {
  // A use-on-block must keep vanilla's hand order; only plain item use is swapped.
        if (!(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit)) return false;
        BlockState state = mc.level.getBlockState(hit.getBlockPos());
        Block block = state.getBlock();
        return state.is(BlockTags.DOORS) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.BUTTONS)
                || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.ANVIL) || state.is(BlockTags.BEDS)
                || state.is(BlockTags.CAMPFIRES) || block instanceof EntityBlock
                || block == Blocks.CRAFTING_TABLE || block == Blocks.STONECUTTER
                || block == Blocks.SMITHING_TABLE || block == Blocks.CARTOGRAPHY_TABLE
                || block == Blocks.LOOM || block == Blocks.GRINDSTONE || block == Blocks.COMPOSTER;
    }

    private boolean sendSwap() {
        return PacketUtils.trySendPacket(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN), true);
    }

    private boolean canSprint() {
        return this.getParent().sprint.get() && mc.player.zza > 0.0F
                && (mc.player.getFoodData().getFoodLevel() > 6 || mc.player.getAbilities().mayfly);
    }

    private long delayNanos() {
        return this.maxDelay.getValue().longValue() * 1_000_000L;
    }

    private void suppressUseKey() {
        this.useKeyOwned = true;
        mc.options.keyUse.setDown(false);
        while (mc.options.keyUse.consumeClick()) { }
    }

    private void restoreUseKey() {
        if (!this.useKeyOwned) return;
        this.useKeyOwned = false;
        mc.options.keyUse.setDown(mc.gui.screen() == null && Keys.isPhysicallyDown(mc.options.keyUse));
    }

    private void recoverKeys() {
        if (this.suppressUntilRelease) {
            if (mc.gui.screen() == null && Keys.isPhysicallyDown(mc.options.keyUse)) this.suppressUseKey();
            else {
                this.suppressUntilRelease = false;
                this.restoreUseKey();
            }
        }
        if (this.forwardKeyOwned && this.restoreForwardTicks > 0 && --this.restoreForwardTicks == 0) {
            this.forwardKeyOwned = false;
            mc.options.keyUp.setDown(mc.gui.screen() == null && Keys.isPhysicallyDown(mc.options.keyUp));
        }
    }

    private void restoreKeys() {
        this.restoreUseKey();
        if (this.forwardKeyOwned) {
            this.forwardKeyOwned = false;
            this.restoreForwardTicks = 0;
            mc.options.keyUp.setDown(mc.gui.screen() == null && Keys.isPhysicallyDown(mc.options.keyUp));
        }
    }
}
