package wtf.moonlight.module.impl.movement.noslow;

import com.cubk.EventTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.movement.NoSlowdown;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.MovementUtil;

/**
 * LiquidBounce 的 NoSlow 动作模式移植（GPLv3 源码，CCBlueX）。
 * <p>
 * LB 原版按"动作组"分树：Blocking（剑/盾格挡）、Consume（吃/喝）、Bow（弓/弩/三叉戟），
 * 每组各选一个绕过模式，倍率统一由 {@link SlowDownEvent} 取消。这里忠实照搬：
 * 组是否启用仍由父模块的 Sword/Food/Potion/Bow 开关决定，模式只负责发绕过包。
 * <ul>
 *  <li>Reuse / Switch / Interact：每 tick 松开并重新使用物品 / 切槽再切回 / 同槽 C09+USE_ITEM；
 *      Timing 支持 PreAndPost、Pre、Post（对应 LB 的 PlayerNetworkMovementTickEvent）。</li>
 *  <li>Grim 2.3.60：主手时补发副手 USE_ITEM 把检查引到副手；副手时走切槽。</li>
 *  <li>Grim 2.3.64 (1.8)：只用切槽序列（Grim #874）。</li>
 *  <li>Grim 2.3.71：隔 tick 补发 USE_ITEM（Grim #2216）。</li>
 *  <li>Intave 14.8.4（Blocking）：使用物品移动时，把 C08 方块点击再发一遍、命中点对齐方块中心。</li>
 *  <li>Consume：Jump（移动时强跳）、Release（移动时发 RELEASE_USE_ITEM）、Intave 14.8.4（Release/New）。</li>
 *  <li>No Block Interact（Hypixel 2024-05-25）：吃掉指向空气方块的 C08，防止服务端判定使用中。</li>
 * </ul>
 * LB 的 InvalidHand 未移植：它靠把 1.8 手部字节写成 -1 绕过，1.21 原生包没有这个能力。
 * LB 的地形类 NoSlow（灵魂沙/粘液/蜂蜜/细雪/流体/缓慢）需要新的移动管线钩子，本次未并入。
 */
public final class LiquidBounceNoSlow extends Mode<NoSlowdown> {
    private static final String[] BLOCKING_MODES = {
        "Off", "Reuse", "Switch", "Blink", "Interact",
        "Grim 2.3.60", "Grim 2.3.64 (Legacy)", "Grim 2.3.71", "Intave 14.8.4"
    };
    private static final String[] TIMINGS = {"PreAndPost", "Pre", "Post"};
    private static final String[] CONSUME_MODES = {
        "Off", "Grim 2.3.60", "Grim 2.3.64 (Legacy)", "Grim 2.3.71",
        "Jump", "Intave 14.8.4", "Release"
    };
    private static final String[] BOW_MODES = {"Off", "Grim 2.3.60", "Grim 2.3.64 (Legacy)", "Grim 2.3.71"};

    private final ListValue blocking = this.list("Blocking Mode", BLOCKING_MODES, "Reuse");
    private final ListValue reuseTiming = this.list("Reuse Timing Mode", TIMINGS, "PreAndPost", () -> !this.blocking.is("Reuse"));
    private final ListValue switchTiming = this.list("Switch Timing Mode", TIMINGS, "PreAndPost", () -> !this.blocking.is("Switch"));
    private final ListValue consume = this.list("Consume Mode", CONSUME_MODES, "Off");
    private final ListValue consumeIntave = this.list("Consume Intave Mode", new String[]{"Release", "New"}, "Release",
        () -> !this.consume.is("Intave 14.8.4"));
    private final ListValue bow = this.list("Bow Mode", BOW_MODES, "Off");
    private final BoolValue noBlockInteract = this.bool("No Block Interact", true);

    /** Grim 2.3.71 的 1.8 兼容需要保留"本 tick 不取消减速"的开关，移植为隔 tick 发一次 USE_ITEM。 */
    private boolean grim2371Send;
    private boolean blinkOn;

    public LiquidBounceNoSlow(String name, NoSlowdown parent) {
        super(name, parent);
    }

    @Override
    public void onEnable() {
        this.grim2371Send = false;
        this.blinkOn = false;
    }

    @Override
    public void onDisable() {
        if (this.blinkOn) {
            this.blinkOn = false;
            BlinkComponent.blinking = false;
        }
        this.grim2371Send = false;
    }

    // ---- 动作组 ----

    private boolean blockingActive() {
        if (mc.player == null || !this.getParent().swordValue.get()) {
            return false;
        }
        if (mc.player.isUsingItem() && NoSlowdown.isSwordOrShield(mc.player.getUseItem())) {
            return true;
        }
        KillAura aura = this.getModule(KillAura.class);
        return aura.isBlocking && NoSlowdown.isSwordOrShield(mc.player.getMainHandItem());
    }

    private boolean consumeActive() {
        if (mc.player == null || !mc.player.isUsingItem()) {
            return false;
        }
        ItemStack stack = mc.player.getUseItem();
        ItemUseAnimation animation = stack.getUseAnimation();
        if (animation != ItemUseAnimation.EAT && animation != ItemUseAnimation.DRINK) {
            return false;
        }
        return InventoryUtil.isFood(stack) && this.getParent().foodValue.get()
            || InventoryUtil.isPotion(stack) && this.getParent().potionValue.get();
    }

    private boolean bowActive() {
        if (mc.player == null || !mc.player.isUsingItem() || !this.getParent().bowValue.get()) {
            return false;
        }
        ItemUseAnimation animation = mc.player.getUseItem().getUseAnimation();
        return animation == ItemUseAnimation.BOW || animation == ItemUseAnimation.CROSSBOW
            || animation == ItemUseAnimation.TRIDENT;
    }

    /** 正在使用/格挡的那只手；KillAura 只发假格挡时按主手算。 */
    private InteractionHand actionHand() {
        return mc.player.isUsingItem() ? mc.player.getUsedItemHand() : InteractionHand.MAIN_HAND;
    }

    // ---- 减速 ----

    @EventTarget
    public void onSlowDown(SlowDownEvent event) {
        event.setSprinting(this.getParent().sprint.get());
        if (this.blockingActive() || this.consumeActive() || this.bowActive()) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
        }
    }

    // ---- 网络 tick（MotionEvent PRE = 移动包前，POST = 移动包后） ----

    @EventTarget
    public void onMotion(MotionEvent event) {
        if (mc.player == null) {
            return;
        }
        boolean blocking = this.blockingActive();
        boolean consume = this.consumeActive();
        boolean bow = this.bowActive();

        if (event.isPre()) {
            if (blocking) {
                this.blockingTick(event);
            }
            if (consume) {
                this.consumeTick();
            }
            if (bow && !this.bow.is("Off")) {
                this.sharedGrimTick(this.bow.getValue(), actionHand());
            }
            this.updateBlink(blocking);
        } else if (event.isPost() && blocking && !this.blocking.is("Blink")) {
            this.blockingPost();
        }
    }

    private void updateBlink(boolean blocking) {
        if (blocking && this.blocking.is("Blink")) {
            this.blinkOn = true;
            BlinkComponent.blinking = true;
        } else if (this.blinkOn) {
            this.blinkOn = false;
            BlinkComponent.blinking = false;
        }
    }

    private void blockingTick(MotionEvent event) {
        String mode = this.blocking.getValue();
        InteractionHand hand = actionHand();

        if (mode.equals("Reuse")) {
            String timing = this.reuseTiming.getValue();
            if (timing.equals("Pre")) {
                this.sendRelease();
                PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(hand));
            } else if (timing.equals("PreAndPost")) {
                this.sendRelease();
            }
        } else if (mode.equals("Switch")) {
            String timing = this.switchTiming.getValue();
            if (timing.equals("Pre")) {
                this.sendSwitchAway();
                this.sendSwitchBack();
            } else if (timing.equals("PreAndPost")) {
                this.sendSwitchAway();
            }
        } else if (mode.equals("Grim 2.3.60") || mode.equals("Grim 2.3.64 (Legacy)") || mode.equals("Grim 2.3.71")) {
            this.sharedGrimTick(mode, hand);
        }
    }

    private void blockingPost() {
        String mode = this.blocking.getValue();
        InteractionHand hand = actionHand();

        if (mode.equals("Reuse")) {
            String timing = this.reuseTiming.getValue();
            if (timing.equals("Post")) {
                this.sendRelease();
                PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(hand));
            } else if (timing.equals("PreAndPost")) {
                PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(hand));
            }
        } else if (mode.equals("Switch")) {
            String timing = this.switchTiming.getValue();
            if (timing.equals("Post")) {
                this.sendSwitchAway();
                this.sendSwitchBack();
            } else if (timing.equals("PreAndPost")) {
                this.sendSwitchBack();
                PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(hand));
            }
        } else if (mode.equals("Interact")) {
            // 同槽 C09 重置服务端的槽位缓存，再补 USE_ITEM
            PacketUtils.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
            PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(hand));
        }
    }

    private void consumeTick() {
        String mode = this.consume.getValue();
        if (mode.equals("Grim 2.3.60") || mode.equals("Grim 2.3.64 (Legacy)") || mode.equals("Grim 2.3.71")) {
            this.sharedGrimTick(mode, actionHand());
            return;
        }
        if (mode.equals("Release")) {
            if (MovementUtil.isMoving()) {
                this.sendConsumeRelease();
            }
            return;
        }
        if (mode.equals("Intave 14.8.4")) {
            if (this.consumeIntave.is("Release")) {
                this.sendConsumeRelease();
                if (mc.player.getTicksUsingItem() == 3) {
                    mc.player.releaseUsingItem();
                    this.sendConsumeRelease();
                }
            } else if (mc.player.getTicksUsingItem() <= 2 || mc.player.getUseItemRemainingTicks() == 0) {
                this.sendConsumeRelease();
            }
        }
    }

    /** Grim 2.3.60 / 2.3.64 / 2.3.71 的共用部分（LB modes/shared）。 */
    private void sharedGrimTick(String mode, InteractionHand hand) {
        if (mode.equals("Grim 2.3.60")) {
            if (hand == InteractionHand.MAIN_HAND) {
                PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.OFF_HAND));
            } else {
                this.sendSlotCycle();
            }
        } else if (mode.equals("Grim 2.3.64 (Legacy)")) {
            this.sendSlotCycle();
        } else if (mode.equals("Grim 2.3.71")) {
            this.grim2371Send = !this.grim2371Send;
            if (this.grim2371Send) {
                PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(hand));
            }
        }
    }

    private void sendRelease() {
        PacketUtils.sendPacketNoEvent(new ServerboundPlayerActionPacket(
            ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
    }

    private void sendConsumeRelease() {
        PacketUtils.sendPacketNoEvent(new ServerboundPlayerActionPacket(
            ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, mc.player.blockPosition(), Direction.UP));
    }

    private void sendSwitchAway() {
        PacketUtils.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(
            (mc.player.getInventory().getSelectedSlot() + 1) % 8));
    }

    private void sendSwitchBack() {
        PacketUtils.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
    }

    /** LB 的 1.8 切槽序列：选中槽 -> slot%8+1 -> slot%7+2 -> slot。 */
    private void sendSlotCycle() {
        int slot = mc.player.getInventory().getSelectedSlot();
        PacketUtils.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(slot % 8 + 1));
        PacketUtils.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(slot % 7 + 2));
        PacketUtils.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(slot));
    }

    // ---- Jump（Consume） ----

    @EventTarget
    public void onMoveInput(MoveInputEvent event) {
        if (this.consume.is("Jump") && this.consumeActive() && MovementUtil.isMoving()) {
            event.setJumping(true);
        }
    }

    // ---- 发包侧模式 ----

    @EventTarget
    public void onPacket(PacketEvent event) {
        if (mc.player == null || mc.level == null || event.getState() != PacketEvent.State.OUTGOING) {
            return;
        }

        if (event.getPacket() instanceof ServerboundUseItemOnPacket use) {
            if (this.noBlockInteract.get() && this.shouldCancelBlockInteract(use)) {
                event.setCancelled(true);
                return;
            }
            if (this.blockingActive() && this.blocking.is("Intave 14.8.4") && MovementUtil.isMoving()) {
                BlockPos pos = use.getHitResult().getBlockPos();
                PacketUtils.sendPacketNoEvent(PacketUtils.useItemOnPacket(
                    pos, use.getHitResult().getDirection().get3DDataValue(), 0.5F, 0.5F, 0.5F));
            }
        }
    }

    /** Hypixel NoBlockInteract：吃/喝/拉弓时点空方块的 C08 直接吞掉。 */
    private boolean shouldCancelBlockInteract(ServerboundUseItemOnPacket use) {
        if (!this.consumeActive() && !this.bowActive()) {
            return false;
        }
        if (!mc.level.getBlockState(use.getHitResult().getBlockPos()).isAir()) {
            return false;
        }
        ItemUseAnimation animation = mc.player.getItemInHand(use.getHand()).getUseAnimation();
        if (this.consumeActive()) {
            return animation == ItemUseAnimation.EAT || animation == ItemUseAnimation.DRINK;
        }
        return animation == ItemUseAnimation.BOW || animation == ItemUseAnimation.CROSSBOW
            || animation == ItemUseAnimation.TRIDENT;
    }
}
