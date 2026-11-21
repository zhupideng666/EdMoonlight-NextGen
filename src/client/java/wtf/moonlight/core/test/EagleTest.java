package wtf.moonlight.core.test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.module.impl.player.Eagle;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** Opt-in regression against real collision shapes and manual view preservation: -Pgametest=eagle. */
final class EagleTest {
    static final class ActiveWindow implements AutoCloseable {
        private final Minecraft mc;
        private final java.lang.reflect.Field focused;
        private final boolean original;

        ActiveWindow(Minecraft mc) {
            this.mc = mc;
            this.original = mc.isWindowActive();
            try {
                this.focused = mc.getWindow().getClass().getDeclaredField("focused");
                this.focused.setAccessible(true);
            } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
            this.set(true);
            Client.INSTANCE.getEventManager().register(this);
        }

        @com.cubk.EventTarget
        @com.cubk.EventPriority(-1000)
        public void onTick(wtf.moonlight.events.player.PlayerTickEvent event) {
            // Keep synthetic held keys usable even when the user changes OS focus during the regression.
            this.set(true);
        }

        private void set(boolean value) {
            try { this.focused.setBoolean(this.mc.getWindow(), value); }
            catch (IllegalAccessException e) { throw new RuntimeException(e); }
        }

        @Override
        public void close() {
            Client.INSTANCE.getEventManager().unregister(this);
            this.set(this.original);
        }
    }

    static void run(Minecraft mc, Consumer<String> log) {
        Eagle eagle = Client.INSTANCE.getModuleManager().getModule(Eagle.class);
        BoolValue requireUse = (BoolValue) eagle.getValue("Require Right Click");
        SliderValue ticks = (SliderValue) eagle.getValue("Min Sneak Ticks");
        boolean oldUse = requireUse.get(), use = mc.options.keyUse.isDown();
        float oldTicks = ticks.getValue();
        Vec3 position = mc.player.position(), velocity = mc.player.getDeltaMovement();
        float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
        boolean ground = mc.player.onGround();
        ItemStack main = mc.player.getMainHandItem(), off = mc.player.getOffhandItem();
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (int x = -2; x <= 3; x++) for (int z = -2; z <= 3; z++) for (int y = 199; y <= 203; y++) {
            BlockPos pos = new BlockPos(x, y, z);
            before.put(pos, mc.level.getBlockState(pos));
            mc.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 19);
        }
        try {
            requireUse.set(true);
            ticks.setValue(1);
            mc.options.keyUse.setDown(true);
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 64));
            mc.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            block(mc, 0, 0, Blocks.STONE.defaultBlockState());
            place(mc, 0.5, 201, 0.5, 90, 75, 0.15, 0);
            check(!input(eagle, -1, 0, false, false), "block center stays standing", log);
            place(mc, 0.82, 201, 0.5, 90, 75, 0.15, 0);
            check(input(eagle, -1, 0, false, false), "predicts the next standing step at the edge", log);
            block(mc, 1, 0, Blocks.STONE.defaultBlockState());
            check(!input(eagle, -1, 0, false, false), "new supporting block immediately allows standing", log);
            block(mc, 1, 0, Blocks.AIR.defaultBlockState());
            mc.options.keyUse.setDown(false);
            check(!input(eagle, -1, 0, false, false), "ordinary edge walking without use is ignored", log);
            mc.options.keyUse.setDown(true);
            mc.player.setXRot(10);
            check(!input(eagle, -1, 0, false, false), "looking ahead is ignored", log);
            mc.player.setXRot(75);
            check(!input(eagle, 1, 0, false, false), "forward walking is ignored", log);
            check(input(eagle, -1, 0, false, true), "manual crouch is preserved", log);
            check(!input(eagle, -1, 0, true, false), "intentional jump is preserved", log);
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            check(!input(eagle, -1, 0, false, false), "empty hand is ignored", log);
            mc.player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STONE, 64));
            check(input(eagle, -1, 0, false, false), "offhand building blocks are supported", log);
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 64));
            mc.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            place(mc, 1.2, 201, 0.5, 90, 75, 0, 0);
            boolean held = true;
            for (int i = 0; i < 12; i++) held &= input(eagle, -1, 0, false, false);
            check(held, "waits for support instead of releasing on a timer", log);
            place(mc, 0.95, 201, 0.5, -90, 75, 0.22, 0);
            check(input(eagle, -1, 0, false, false), "reversing keys still accounts for outward momentum", log);
            mc.player.setDeltaMovement(Vec3.ZERO);
            check(!input(eagle, -1, 0, false, false), "moving back to safety releases crouch", log);
            place(mc, 0.82, 201, 0.82, 135, 75, 0.1, 0.1);
            check(input(eagle, -1, 0, false, false), "diagonal edge is predicted", log);
            block(mc, 1, 0, Blocks.STONE.defaultBlockState());
            block(mc, 0, 1, Blocks.STONE.defaultBlockState());
            check(input(eagle, -1, 0, false, false), "L-shaped support does not hide an empty diagonal corner", log);
            block(mc, 1, 1, Blocks.STONE.defaultBlockState());
            check(!input(eagle, -1, 0, false, false), "continuous diagonal support releases crouch", log);
            place(mc, 0.5, 201, 0.5, 90, 75, 0.4, 0);
            check(!input(eagle, -1, 0, false, false), "adjacent block seams are continuous support", log);
            block(mc, 1, 0, Blocks.AIR.defaultBlockState());
            block(mc, 0, 1, Blocks.AIR.defaultBlockState());
            block(mc, 1, 1, Blocks.AIR.defaultBlockState());
            block(mc, 0, 0, Blocks.STONE_SLAB.defaultBlockState());
            place(mc, 0.82, 200.5, 0.5, 90, 75, 0.15, 0);
            check(input(eagle, -1, 0, false, false), "bottom-slab collision height is supported", log);
            block(mc, 1, 0, Blocks.STONE_SLAB.defaultBlockState());
            check(!input(eagle, -1, 0, false, false), "same-height slab bridge allows standing", log);
            block(mc, 1, 0, Blocks.AIR.defaultBlockState());
            block(mc, 0, 0, Blocks.STONE.defaultBlockState());
            boolean heldWithoutTurning = true;
            for (float viewYaw : new float[]{0, 45, 90, 135, 180, -45}) {
                place(mc, 1.22, 201, 0.5, viewYaw, 65, 0, 0);
                for (int i = 0; i < 12; i++) heldWithoutTurning &= input(eagle, -1, 0, false, false);
            }
            check(heldWithoutTurning, "edge crouch preserves manual yaw and pitch at every heading", log);
            check(eagle.getValue("Aim Assist") == null && eagle.getValue("Assist FOV") == null
                && eagle.getValue("Aim Speed") == null, "camera assistance settings are removed", log);
            eagle.onWorld(new WorldEvent(mc.level, mc.level));
            check(!input(eagle, 0, 0, false, false), "world changes clear edge state", log);
            check(mc.player.getMainHandItem().getCount() == 64 && !mc.options.keyShift.isDown(),
                "does not place blocks or latch the physical crouch key", log);
        } finally {
            eagle.onDisable();
            requireUse.set(oldUse);
            ticks.setValue(oldTicks);
            mc.options.keyUse.setDown(use);
            mc.player.setItemInHand(InteractionHand.MAIN_HAND, main);
            mc.player.setItemInHand(InteractionHand.OFF_HAND, off);
            mc.player.setPos(position);
            mc.player.setYRot(yaw);
            mc.player.setXRot(pitch);
            mc.player.setDeltaMovement(velocity);
            mc.player.setOnGround(ground);
            before.forEach((pos, state) -> mc.level.setBlock(pos, state, 19));
        }
    }

    private static void block(Minecraft mc, int x, int z, BlockState state) {
        mc.level.setBlock(new BlockPos(x, 200, z), state, 19);
    }

    private static void place(Minecraft mc, double x, double y, double z, float yaw, float pitch, double vx, double vz) {
        mc.player.setPos(x, y, z);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.setDeltaMovement(vx, 0, vz);
        mc.player.setOnGround(true);
    }

    private static boolean input(Eagle eagle, float forward, float strafe, boolean jump, boolean sneak) {
        var player = Minecraft.getInstance().player;
        float yaw = player.getYRot(), pitch = player.getXRot();
        MoveInputEvent event = new MoveInputEvent(forward, strafe, jump, sneak);
        eagle.onMoveInput(event);
        if (player.getYRot() != yaw || player.getXRot() != pitch) {
            throw new AssertionError("Eagle changed the player's view");
        }
        return event.isSneaking();
    }

    private static void check(boolean result, String name, Consumer<String> log) {
        log.accept("Eagle " + (result ? "PASS " : "FAIL ") + name);
        if (!result) throw new AssertionError(name);
    }
}
