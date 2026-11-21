package wtf.moonlight.core.test;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import wtf.moonlight.Client;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.component.GrimPlaceComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.VelocityEvent;
import wtf.moonlight.module.impl.combat.AutoGapple;
import wtf.moonlight.module.impl.combat.ArmorBreakerServerModel;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.AuraAttackGuard;
import wtf.moonlight.util.player.RotationUtil;

/** Explicit opt-in integration checks, using the real connection and its final wire trace. */
final class CombatInteractionTest {
    static final List<String> CASES = List.of("gapple-direct", "gapple-invalid", "gapple-cancelled",
        "gapple-off-aim", "gapple-buffered", "gapple-preswing-direct", "gapple-preswing-buffered",
        "gapple-normal-cancelled", "gapple-normal-buffered", "gapple-normal-replay", "gapple-aura-direct",
        "gapple-burst-valid", "gapple-burst-invalid", "gapple-burst-buffered", "gapple-burst-pass-through-invalid",
        "old-aura-off", "old-aura-on", "old-partial-cancel",
        "old-cancelled", "old-blink", "old-out-of-range", "old-nonliving", "legit-aura-on", "stack-aura-on");
    private final Minecraft mc;
    private final Consumer<String> log;
    private KillAura aura;
    private AutoGapple gapple;
    private Velocity velocity;
    private RemotePlayer target;
    private Entity fallback;
    private int allowed = Integer.MAX_VALUE, accepted, expected;
    private boolean cancelAttackEvent;
    private double factor;
    private int passed;
    private String failure;

    CombatInteractionTest(Minecraft mc, Consumer<String> log) { this.mc = mc; this.log = log; }

    void setup() {
        aura = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
        gapple = Client.INSTANCE.getModuleManager().getModule(AutoGapple.class);
        velocity = Client.INSTANCE.getModuleManager().getModule(Velocity.class);
        for (var module : Client.INSTANCE.getModuleManager().getModules()) module.setEnabled(false);
        Client.INSTANCE.getEventManager().register(this);
        var profile = new com.mojang.authlib.GameProfile(UUID.randomUUID(), "CombatProbe");
        target = new RemotePlayer(mc.level, profile);
        target.setId(-4815);
        target.setHealth(20);
        mc.level.addEntity(target);
        fallback = EntityTypes.SNOWBALL.create(mc.level, EntitySpawnReason.COMMAND);
        fallback.setId(-4816);
        mc.level.addEntity(fallback);
    }

    void run(String name) {
        failure = null;
        try {
            reset();
            expected = 0;
            if (name.startsWith("gapple-")) {
                configureAura();
                if (name.startsWith("gapple-burst-")) {
                    mc.player.getInventory().setSelectedSlot(0);
                    mc.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
                    PacketUtils.sendPacketNoEvent(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(0));
                }
                aura.clickOnly.set(false);
                target.snapTo(mc.player.getX(), mc.player.getY(), mc.player.getZ() + 2.0, 180, 0);
                // Record a complete pose before enabling the movement buffer.
                PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(mc.player.getX(), mc.player.getY(),
                    mc.player.getZ(), 0, 0, mc.player.onGround(), mc.player.horizontalCollision));
                aura.target = target;
                require(aura.canAttackTarget(target), "Aura positive control failed");
                gapple.setEnabled(true);
                gapple.alwaysAttack.set(!name.contains("buffered") && !name.contains("pass-through")
                    && !name.startsWith("gapple-normal-"));
                ((BoolValue)gapple.getValue("Send Invalid C03")).set(name.endsWith("invalid"));
                gapple.eating = true;
                clearWire();
                cancelAttackEvent = name.endsWith("cancelled");
                if (name.equals("gapple-off-aim")) {
                    PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.Rot(180, 0, true, false));
                    // 1.8.9 prepareDirectAttack: with Grim's cancelBuffer at 0 the first off-aim attack is still
                    // authorized (Grim only checks reach on it, so it settles and arms the buffer), and every later
                    // off-aim attack is held until a hit decays the buffer.
                    require(gapple.prepareDirectAttack(target), "the first frozen miss must still be authorized");
                    require(!gapple.prepareDirectAttack(target), "a repeated frozen miss was authorized");
                    clearWire();
                }
                try (var ignored = AuraAttackGuard.begin(target, aura)) {
                    if (name.startsWith("gapple-burst-")) {
                        mc.player.getInventory().setItem(2, new ItemStack(Items.GOLDEN_APPLE, 16));
                        mc.player.setHealth(6);
                        ((SliderValue)gapple.getValue("Delay")).setValue(0);
                        ((BoolValue)gapple.getValue("Debug")).set(false);
                        var frozenFeet = GrimPlaceComponent.claimedFeet();
                        boolean queuedAttack = !gapple.alwaysAttack.get() && !name.endsWith("invalid");
                        if (queuedAttack) aura.attack();
                        for (int tick = 0; tick < 32; tick++) {
                            PacketUtils.sendPacket(name.equals("gapple-burst-pass-through-invalid") && tick == 31
                                ? new ServerboundMovePlayerPacket.Pos(frozenFeet.x + 1, frozenFeet.y, frozenFeet.z, true, false)
                                : new ServerboundMovePlayerPacket.StatusOnly(true, false));
                        }
                        require((int)get(gapple, "movingPackets") == 32, "apple burst was not armed");
                        gapple.onMotion(new wtf.moonlight.events.player.MotionEvent(
                            wtf.moonlight.events.player.MotionEvent.State.PRE));
                        require((int)get(gapple, "movingPackets") == 0, "apple burst did not drain");
                        // The burst tick's own movement packet (sendPosition after MotionEvent PRE) must go out
                        // directly and refresh attackDamage with the weapon, without an extra 33rd packet.
                        PacketUtils.sendPacket(new ServerboundMovePlayerPacket.StatusOnly(true, false));
                        require((int)get(gapple, "movingPackets") == 0, "burst tick movement was queued");
                        // Switching C09 back alone leaves the attack attribute at the apple's 1.0.
                        // Read at the burst boundary, before the next ordinary tick can mask it.
                        require(ArmorBreakerServerModel.wireAttr() >= 7,
                            "post-apple attack still has apple attribute=" + ArmorBreakerServerModel.wireAttr());
                        if (name.endsWith("invalid")) {
                            require(GrimPlaceComponent.claimedFeet().distanceToSqr(frozenFeet) < 1E-8,
                                "weapon refresh moved the frozen server position");
                        }
                        if (!queuedAttack) aura.attack();
                        expected = 1;
                    } else if (name.startsWith("gapple-preswing-")) {
                        target.snapTo(mc.player.getX(), mc.player.getY(), mc.player.getZ() + 4, 180, 0);
                        aura.rotationRange.setValue(6);
                        aura.preSwingWithRotationRange.set(true);
                        set(aura, "clicks", 1);
                        mc.player.swinging = false;
                        aura.onUpdate(wtf.moonlight.events.player.UpdateEvent.INSTANCE);
                        require(aura.target == target, "pre-swing target was not selected");
                        require(queue().stream().noneMatch(p -> p instanceof ServerboundSwingPacket),
                            "out-of-reach pre-swing entered the apple queue");
                        require(!mc.player.swinging, "out-of-reach target caused a local air swing while eating");
                    } else if (name.startsWith("gapple-normal-")) {
                        mc.player.swinging = false;
                        aura.attack();
                        if (cancelAttackEvent) {
                            require(queue().isEmpty(), "cancelled normal attack left a swing in the apple queue");
                            require(!mc.player.swinging, "cancelled normal attack caused a local air swing");
                        } else {
                            require(queue().stream().filter(p -> p instanceof ServerboundAttackPacket).count() == 1,
                                "normal buffered attack missing");
                            require(queue().stream().filter(p -> p instanceof ServerboundSwingPacket).count() == 1,
                                "normal buffered swing missing");
                            if (name.equals("gapple-normal-replay")) {
                                gapple.eating = false;
                                invoke(gapple, "release");
                                require(queue().isEmpty(), "normal replay did not drain the queue");
                                expected = 1;
                            }
                        }
                    } else if (name.equals("gapple-aura-direct")) {
                        aura.attack();
                        require(queue().isEmpty(), "Aura direct attack was buffered");
                        expected = 1;
                    } else if (name.equals("gapple-buffered")) {
                        // Keep both packets in the same queue when Always Attack is off.
                        var attack = PacketUtils.attackPacket(target);
                        PacketUtils.sendPacket(attack);
                        mc.player.swing(InteractionHand.MAIN_HAND);
                        require(queue().stream().filter(p -> p instanceof ServerboundAttackPacket).count() == 1,
                            "buffered attack missing");
                        require(queue().stream().filter(p -> p instanceof ServerboundSwingPacket).count() == 1,
                            "buffered swing missing");
                    } else if (!name.equals("gapple-off-aim")) {
                        de.florianmichael.viamcp.fixes.AttackOrder.sendFixedAttackNoPacketEvent(mc.player, target);
                        expected = cancelAttackEvent ? 0 : 1;
                        require(queue().isEmpty(), "direct attack left its swing in AutoGapple's queue");
                    }
                }
                if (expected == 1 && gapple.alwaysAttack.get()) {
                    var release = new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,
                        net.minecraft.core.BlockPos.ZERO, net.minecraft.core.Direction.DOWN);
                    PacketUtils.sendPacket(release);
                    require(queue().stream().noneMatch(p -> p == release), "unblock was buffered behind its attack");
                }
                gapple.eating = false;
                queue().clear();
            } else {
                configureAura();
                aura.clickOnly.set(true); // Velocity must remain independent of Aura's activation policy.
                aura.attackRange.setValue(2);
                aura.setEnabled(!name.equals("old-aura-off"));
                aura.target = target;
                target.snapTo(mc.player.getX(), mc.player.getY(), mc.player.getZ() + 4.0, 180, 0);
                fallback.snapTo(mc.player.getX() + 1, mc.player.getY(), mc.player.getZ(), 0, 0);
                velocity.mode.setValue("Grim");
                ((ListValue)velocity.getValue("Grim Mode")).setValue("Reduce");
                ((SliderValue)velocity.getValue("Attack Distance")).setValue(6);
                ((ListValue)velocity.getValue("Reduce Strength")).setValue("Old");
                if (name.equals("old-partial-cancel")) allowed = 2;
                if (name.equals("old-cancelled")) allowed = 0;
                if (name.equals("old-blink")) BlinkComponent.blinking = true;
                if (name.equals("old-out-of-range")) target.setPos(mc.player.getX(), mc.player.getY(), mc.player.getZ() + 8);
                if (name.equals("old-nonliving")) aura.target = null;
                clearWire();
                var event = new VelocityEvent(1);
                if (name.startsWith("old-")) {
                    set(velocity, "shouldVelocity", true);
                    velocity.onVelocity(event);
                    factor = event.getReduceAmount();
                    expected = name.equals("old-partial-cancel") ? 2
                        : name.equals("old-cancelled") || name.equals("old-blink") || name.equals("old-out-of-range") ? 0 : 5;
                } else {
                    boolean stack = name.startsWith("stack");
                    ((ListValue)velocity.getValue("Reduce Strength")).setValue(stack ? "Stack" : "Legit");
                    ((BoolValue)velocity.getValue("Jump Reset")).set(false);
                    target.setPos(mc.player.getX(), mc.player.getY(), mc.player.getZ() + 2.0);
                    mc.player.wasSprinting = true;
                    mc.player.setDeltaMovement(0.5, 0.1, 0);
                    velocity.onVelocity(event);
                    invoke(velocity, "grimReduceTick");
                    factor = mc.player.getDeltaMovement().x / 0.5;
                    expected = stack ? 5 : 1;
                    require(Math.abs(mc.player.getDeltaMovement().y - 0.1) < 1E-8, "vertical velocity changed");
                }
                require(Math.abs(factor - Math.pow(0.6, expected)) < 1E-8,
                    "reduction=" + factor + " expected 0.6^" + expected);
                BlinkComponent.blinking = false;
            }
        } catch (Throwable e) {
            failure = e.toString();
        } finally {
            cancelAttackEvent = false;
            gapple.eating = false;
            queue().clear();
            gapple.setEnabled(false);
            aura.setEnabled(false);
        }
    }

    void check(String name) {
        if (failure != null) {
            log.accept("combat-interactions FAIL " + name + " " + failure);
            return;
        }
        List<String> packets = wire().stream().filter(s -> s.contains("C02 ATTACK") || s.endsWith(" C0A")).toList();
        if (packets.size() != expected * 2) {
            log.accept("combat-interactions FAIL " + name + ": incomplete attack/swing pairs " + packets);
            return;
        }
        for (int i = 0; i < packets.size(); i += 2) {
            boolean swingFirst = wtf.moonlight.util.ProtocolUtil.isOlderThanOrEqual1_8();
            if (packets.get(i).endsWith(" C0A") != swingFirst) {
                log.accept("combat-interactions FAIL " + name + ": packet order " + packets);
                return;
            }
        }
        if (name.startsWith("gapple-burst-")) {
            List<String> trace = wire();
            int apple = -1, weapon = -1, attack = -1, eatingMoves = 0, weaponMoves = 0;
            for (int i = 0; i < trace.size(); i++) {
                String packet = trace.get(i).substring(trace.get(i).indexOf(' ') + 1);
                if (packet.equals("C09 2")) apple = i;
                if (packet.equals("C09 0")) weapon = i;
                if (packet.startsWith("C02 ATTACK")) { attack = i; break; }
                if (packet.matches("C0[3-6]( .*)?")) {
                    if (weapon >= 0) weaponMoves++;
                    else if (apple >= 0) eatingMoves++;
                }
            }
            if (apple < 0 || weapon <= apple || attack <= weapon || eatingMoves != 32 || weaponMoves != 1) {
                log.accept("combat-interactions FAIL " + name + " apple updates=" + eatingMoves
                    + " weapon updates before attack=" + weaponMoves + " trace=" + trace);
                return;
            }
        }
        passed++;
        log.accept("combat-interactions PASS " + name + " attacks=" + expected
            + (name.startsWith("gapple") ? "" : " reduction=" + factor));
    }

    private void configureAura() {
        aura.weaponOnly.set(true);
        aura.clickOnly.set(false);
        aura.noInventory.set(false);
        aura.noScaffold.set(false);
        aura.noBedNuker.set(false);
        aura.throughWalls.set(false);
        aura.shieldPolicy.setValue("Attack");
        aura.filter.set("Teams", false);
        aura.autoBlock.setValue("None");
        aura.attackRange.setValue(3);
        mc.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        aura.setEnabled(true);
    }

    private void reset() {
        cancelAttackEvent = false;
        allowed = Integer.MAX_VALUE;
        accepted = 0;
        BlinkComponent.blinking = false;
        BlinkComponent.packets.clear();
        aura.setEnabled(false);
        gapple.eating = false;
        queue().clear();
        gapple.setEnabled(false);
        RotationUtil.currentRotation = null;
    }

    @EventTarget @EventPriority(-2000)
    public void onAttack(AttackEvent event) { if (cancelAttackEvent) event.setCancelled(true); }

    @EventTarget @EventPriority(1000)
    public void onPacket(PacketEvent event) {
        if (event.getState() == PacketEvent.State.OUTGOING && event.getPacket() instanceof ServerboundAttackPacket
            && accepted++ >= allowed) event.setCancelled(true);
    }

    void cleanup() {
        reset();
        Client.INSTANCE.getEventManager().unregister(this);
        target.discard();
        fallback.discard();
        log.accept("combat-interactions " + passed + "/" + CASES.size() + " passed");
    }

    @SuppressWarnings("unchecked")
    private LinkedBlockingQueue<Packet<?>> queue() { return (LinkedBlockingQueue<Packet<?>>)get(gapple, "packets"); }

    @SuppressWarnings("unchecked")
    private ArrayDeque<String> trace() { return (ArrayDeque<String>)get(null, GrimPlaceComponent.class, "wireLog"); }

    private void clearWire() { var trace = trace(); synchronized (trace) { trace.clear(); } }
    private List<String> wire() { var trace = trace(); synchronized (trace) { return new ArrayList<>(trace); } }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name); field.setAccessible(true); return field;
    }
    private static Object get(Object object, String name) { return get(object, object.getClass(), name); }
    private static Object get(Object object, Class<?> type, String name) {
        try { return field(type, name).get(object); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private static void set(Object object, String name, Object value) throws ReflectiveOperationException {
        field(object.getClass(), name).set(object, value);
    }
    private static void invoke(Object object, String name) throws ReflectiveOperationException {
        var method = object.getClass().getDeclaredMethod(name); method.setAccessible(true); method.invoke(object);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
