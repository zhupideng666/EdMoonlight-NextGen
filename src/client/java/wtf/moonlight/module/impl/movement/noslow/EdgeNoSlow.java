package wtf.moonlight.module.impl.movement.noslow;

import com.cubk.EventTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;
import wtf.moonlight.component.ServerHoldComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.RightClickEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.module.impl.movement.NoSlowdown;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * Edge 3.0.0 (ShiftRecode) NoSlow, default (non-"Old") mode.
 *
 * <ul>
 *  <li>Every use of food / drink / spear (and bow / crossbow with Bow NoSlow) starts the incoming hold
 *  ({@link ServerHoldComponent}): inventory updates, velocity and transaction pings wait while the item is used,
 *  so the server cannot confirm the client's use state; movement is not slowed and sprint stays on.</li>
 *  <li>Food / drink when the hands do not hold the same or two usable items: the main-hand UseItem is dropped,
 *  SWAP_ITEM_WITH_OFFHAND is sent and the use is sent for the other hand. The swap back goes out once the use
 *  ended and the hold is released (the server's slot updates for both swaps are held, so the client never
 *  sees the item move).</li>
 *  <li>The hold is released on RELEASE_USE_ITEM, after 32 held ticks (35 for bow / crossbow / spear; the use key
 *  is released then), when Scaffold is on, and on disable.</li>
 * </ul>
 * Right-clicking a block or entity skips the tick (no hold for block placement).
 */
public final class EdgeNoSlow extends Mode<NoSlowdown> {
    private final BoolValue bowNoSlow = this.bool("Bow NoSlow (Edge)", true);

    private volatile boolean using;
    private volatile boolean flushPending;
    private volatile boolean skipNext;
    private boolean swapPending;

    public EdgeNoSlow(String name, NoSlowdown parent) {
        super(name, parent);
    }

    @Override
    public void onEnable() {
        this.using = false;
        this.flushPending = false;
        this.skipNext = false;
        this.swapPending = false;
    }

    @Override
    public void onDisable() {
        if (this.using || this.swapPending) this.release();
        this.skipNext = false;
        this.flushPending = false;
    }

    @EventTarget
    public void onWorld(WorldEvent event) {
  // never send the compensating swap into a new world
        this.using = false;
        this.swapPending = false;
        this.flushPending = false;
        ServerHoldComponent.clear();
    }

    @EventTarget
    public void onRightClick(RightClickEvent event) {
        if (mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.MISS) this.skipNext = true;
    }

    @EventTarget
    public void onPacket(PacketEvent event) {
        if (event.getState() != PacketEvent.State.OUTGOING || mc.player == null || this.skipNext) return;
        if (event.getPacket() instanceof ServerboundPlayerActionPacket action
                && action.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM && this.using) {
            this.flushPending = true;
        } else if (event.getPacket() instanceof ServerboundUseItemPacket use) {
            ItemStack stack = mc.player.getItemInHand(use.getHand());
            if (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack) || isStew(stack)) return;
            ItemUseAnimation anim = stack.getUseAnimation();
            if (!this.handled(anim)) return;
            this.using = true;
            if (!bothHandsUsable() && (anim == ItemUseAnimation.EAT || anim == ItemUseAnimation.DRINK)) {
                event.setCancelled(true);
                sendSwap();
                this.swapPending = true;
                InteractionHand other = use.getHand() == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                PacketUtils.sendPacketNoEvent(new ServerboundUseItemPacket(other, use.getSequence(), use.getYRot(), use.getXRot()));
            }
            ServerHoldComponent.start();
        }
    }

    @EventTarget
    public void onSlowDown(SlowDownEvent event) {
        if (mc.player == null || !this.using || this.skipNext) return;
        ItemStack use = mc.player.getUseItem();
        if (isStew(use) || !this.handled(use.getUseAnimation())) return;
        event.setForward(1.0F);
        event.setStrafe(1.0F);
        event.setSprinting(true);
        mc.player.setSprinting(true);
    }

  /** Tick head (Edge StateEvent PRE), before ServerHoldComponent counts the tick. */
    @EventTarget
    public void onTick(TickEvent event) {
        if (mc.player == null) return;
        this.skipNext = false;
        Scaffold scaffold = this.getModule(Scaffold.class);
        if (this.using && scaffold != null && scaffold.isEnabled()) {
  // Edge DisableRotationEvent: Scaffold takes over, nothing may stay held
            ServerHoldComponent.releaseAll();
            this.using = false;
        }
        if (this.flushPending) {
            this.release();
            this.flushPending = false;
        }
        ItemUseAnimation anim = mc.player.getUseItem().getUseAnimation();
        int limit = anim == ItemUseAnimation.BOW || anim == ItemUseAnimation.CROSSBOW || anim == ItemUseAnimation.SPEAR ? 35 : 32;
        if (this.using && ServerHoldComponent.isActive() && ServerHoldComponent.count() >= limit) {
            this.flushPending = true;
            mc.options.keyUse.setDown(false);
        }
        if (this.swapPending && !this.using && !mc.player.isUsingItem() && !ServerHoldComponent.isActive()) {
            sendSwap();
            this.swapPending = false;
        }
    }

    private void release() {
        ServerHoldComponent.releaseAll();
        if (this.swapPending) {
            sendSwap();
            this.swapPending = false;
        }
        this.using = false;
    }

    private boolean handled(ItemUseAnimation anim) {
        return switch (anim) {
            case EAT, DRINK, SPEAR -> true;
            case BOW, CROSSBOW -> this.bowNoSlow.get();
            default -> false;
        };
    }

    private static void sendSwap() {
        PacketUtils.sendPacketNoEvent(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
    }

  /** Edge MovementMathUtils.isValid(): both hands hold the same item, or two eat/drink/bow/crossbow items. */
    private static boolean bothHandsUsable() {
        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();
        return !main.isEmpty() && !off.isEmpty()
                && (main.getItem() == off.getItem() || usable(main.getUseAnimation()) && usable(off.getUseAnimation()));
    }

    private static boolean usable(ItemUseAnimation anim) {
        return anim == ItemUseAnimation.EAT || anim == ItemUseAnimation.DRINK || anim == ItemUseAnimation.BOW || anim == ItemUseAnimation.CROSSBOW;
    }

    private static boolean isStew(ItemStack stack) {
        return stack.is(Items.MUSHROOM_STEW) || stack.is(Items.RABBIT_STEW) || stack.is(Items.BEETROOT_SOUP) || stack.is(Items.SUSPICIOUS_STEW);
    }
}
