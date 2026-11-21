package wtf.moonlight.core.test;

import com.cubk.EventTarget;
import de.florianmichael.viamcp.fixes.AttackOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.phys.EntityHitResult;
import org.joml.Vector2f;
import wtf.moonlight.Client;
import wtf.moonlight.component.TargetComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.impl.combat.AimAssist;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.impl.visual.DeadEffect;
import wtf.moonlight.module.impl.visual.xylitol.XylitolKillEffect;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.util.ClientVisualEntities;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RaytraceUtil;

/** Opt-in real-client regression: -Dedmoonlight.gametest=visual-entities. */
public final class ClientVisualEntitiesTest {
    private int attacks, packets;

    @EventTarget
    public void onAttack(AttackEvent event) { attacks++; }

    @EventTarget
    public void onPacket(PacketEvent event) {
        if (event.getState() == PacketEvent.State.OUTGOING
            && event.getPacket() instanceof ServerboundAttackPacket) packets++;
    }

    static void run(Minecraft mc, Consumer<String> log) {
        var modules = Client.INSTANCE.getModuleManager();
        KillAura aura = modules.getModule(KillAura.class);
        AimAssist aim = modules.getModule(AimAssist.class);
        Velocity velocity = modules.getModule(Velocity.class);
        DeadEffect dead = modules.getModule(DeadEffect.class);
        MultiBoolValue targets = (MultiBoolValue)aura.getValue("Targets");
        targets.set("Animals", true);
        targets.set("Dead", true);
        aura.filter.set("Teams", false);
        var entities = new ArrayList<Entity>();
        var effect = new XylitolKillEffect();
        var listener = new ClientVisualEntitiesTest();
        Client.INSTANCE.getEventManager().register(listener);
        try {
            Squid real = new Squid(EntityTypes.SQUID, mc.level);
            real.setId(-900001); // Negative IDs must not be treated as visual effects.
            var eyes = mc.player.getEyePosition(1.0F);
            real.setPos(eyes.x, eyes.y - 0.4, eyes.z + 2.5);
            mc.level.addEntity(real);
            entities.add(real);
            Squid visual = new Squid(EntityTypes.SQUID, mc.level);
            visual.setPos(eyes.x, eyes.y - 0.4, eyes.z + 1.25);
            ClientVisualEntities.add(mc.level, visual);
            entities.add(visual);
            check(aura.isValid(real) && !aura.isValid(visual), "real/visual KillAura filtering", log);
            check(real.isPickable() && real.isPushable() && real.isAttackable()
                && !visual.isPickable() && !visual.isPushable() && !visual.isAttackable(),
                "vanilla picking, pushing and attackability", log);
            var ray = RaytraceUtil.rayCast(new Vector2f(0, 0), 4, 0, mc.player);
            check(ray instanceof EntityHitResult hit && hit.getEntity() == real,
                "ray passes through effect to real squid", log);
            var candidate = AimAssist.class.getDeclaredMethod("isCandidate", net.minecraft.world.entity.LivingEntity.class);
            candidate.setAccessible(true);
            check(!(boolean)candidate.invoke(aim, visual), "AimAssist rejects visual", log);
            var velocityCandidate = Velocity.class.getDeclaredMethod("canGrimAttack", Entity.class);
            velocityCandidate.setAccessible(true);
            check(!(boolean)velocityCandidate.invoke(velocity, visual), "Velocity rejects visual", log);

            for (int i = 0; i < 100; i++) {
                Squid extra = new Squid(EntityTypes.SQUID, mc.level);
                extra.setPos(eyes.x + (i % 10) * 0.1, eyes.y, eyes.z + (i / 10) * 0.1);
                entities.add(ClientVisualEntities.add(mc.level, extra));
            }
            var ids = new HashSet<Integer>();
            check(entities.stream().allMatch(e -> ids.add(e.getId()))
                && TargetComponent.getTargets(8).contains(real)
                && TargetComponent.getTargets(8).stream().noneMatch(ClientVisualEntities::isVisual),
                "dense effects keep unique IDs and stay out of shared targets", log);

            mc.gameMode.attack(mc.player, visual);
            PlayerUtil.attack(visual, true);
            AttackOrder.sendFixedAttack(mc.player, visual);
            AttackOrder.sendFixedAttackNoPacketEvent(mc.player, visual);
            AttackOrder.attackNoPacketEvent(mc.player, visual);
            PacketUtils.sendPacket(new ServerboundAttackPacket(visual.getId()));
            PacketUtils.sendPacketNoEvent(new ServerboundAttackPacket(visual.getId()));
            check(listener.attacks == 0 && listener.packets == 0,
                "manual/module/direct/NoEvent attacks blocked before events", log);

            effect.onUpdate("Squid (Xylitol)", false, false);
            spawn(effect, real);
            Squid first = (Squid)field(effect, "squid");
            check(first != null && ClientVisualEntities.isVisual(first) && !aura.isValid(first),
                "actual DeadEffect squid is marked", log);
            spawn(effect, real);
            Squid second = (Squid)field(effect, "squid");
            check(first.isRemoved() && second != first && second.getId() != first.getId()
                && (double)field(effect, "percent") == 0, "consecutive kills replace and restart effect", log);
            effect.onUpdate("Default", false, false);
            check(second.isRemoved() && field(effect, "squid") == null, "switch to Default cleans squid", log);
            effect.onUpdate("Squid (Xylitol)", false, false);
            spawn(effect, real);
            Squid reset = (Squid)field(effect, "squid");
            effect.reset(false);
            check(reset.isRemoved() && field(effect, "target") == null, "reset clears entities and target", log);

            dead.mode.setValue("Squid (Xylitol)");
            dead.setEnabled(true);
            XylitolKillEffect owned = (XylitolKillEffect)field(dead, "xylitol");
            dead.onUpdate(UpdateEvent.INSTANCE);
            spawn(owned, real);
            Squid disabled = (Squid)field(owned, "squid");
            dead.setEnabled(false);
            check(disabled.isRemoved(), "disabling DeadEffect removes squid", log);

            effect.onUpdate("LightningBolt (Xylitol)", false, false);
            spawn(effect, real);
            List<?> bolts = (List<?>)field(effect, "lightning");
            Entity bolt = (Entity)bolts.getFirst();
            check(ClientVisualEntities.isVisual(bolt), "lightning is marked", log);
            effect.onWorldChange();
            check(bolt.isRemoved(), "world change cleans lightning", log);
            log.accept("visual-entities 14/14 passed");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        } finally {
            dead.setEnabled(false);
            effect.onWorldChange();
            for (Entity entity : entities) ClientVisualEntities.remove(entity);
            Client.INSTANCE.getEventManager().unregister(listener);
        }
    }

    private static void spawn(XylitolKillEffect effect, Squid original) {
        Squid killed = new Squid(EntityTypes.SQUID, original.level());
        killed.setId(-900002);
        killed.setPos(original.position());
        killed.setHealth(0);
        effect.onAttack(killed);
        effect.onUpdate((String)field(effect, "activeEffect"), false, false);
    }

    private static Object field(Object object, String name) {
        try {
            var field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void check(boolean condition, String name, Consumer<String> log) {
        if (!condition) throw new IllegalStateException("visual-entities FAIL " + name);
        log.accept("visual-entities PASS " + name);
    }
}
