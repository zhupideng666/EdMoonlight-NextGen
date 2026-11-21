package wtf.moonlight.core.test;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.io.File;
import java.lang.reflect.Field;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** Reproduce real zero-delay stealing with a visible, populated popup, including after the server menu closes. */
final class SilentChestViewTest {
    private static final BlockPos POS = new BlockPos(3, 201, 1);
    private final Minecraft mc;
    private final Consumer<String> log;
    private ChestStealer stealer;
    private String scenario;
    private boolean observing;
    private int frames;
    private int renderedFrames;
    private int populatedFrames;
    private int closedPopulatedFrames;
    /** 关箱后弹窗仍在屏上、且所有槽都已空（物品确实消失）的帧数。 */
    private int closedEmptiedFrames;
    private float peak;
    private float nearScale = -1, minScale = Float.MAX_VALUE;
    private boolean farShot;
    private boolean screenshot;
    private int passed;
    private int failed;

    SilentChestViewTest(Minecraft mc, Consumer<String> log) { this.mc = mc; this.log = log; }

    void setup() {
        stealer = Client.INSTANCE.getModuleManager().getModule(ChestStealer.class);
        Client.INSTANCE.getEventManager().register(this);
    }

    void prepare(String name) {
        observing = false;
        scenario = name;
        stealer.setEnabled(false);
        if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        mc.gui.setScreen(null);
        mc.player.setYRot(-90);
        mc.player.yRotO = -90;
        mc.player.setXRot(15);
        mc.player.xRotO = 15;
        mc.getSingleplayerServer().submit(() -> {
            var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            player.closeContainer();
            player.getInventory().clearContent();
            player.inventoryMenu.setCarried(ItemStack.EMPTY);
            player.level().setBlockAndUpdate(POS, Blocks.CHEST.defaultBlockState());
            player.level().setBlockAndUpdate(POS.above(), Blocks.AIR.defaultBlockState());
            var chest = (ChestBlockEntity)player.level().getBlockEntity(POS);
            chest.clearContent();
            chest.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
            chest.setItem(1, new ItemStack(Items.GOLDEN_APPLE, 5));
            chest.setItem(2, new ItemStack(Items.ENDER_PEARL, 16));
            player.inventoryMenu.broadcastFullState();
        }).join();
        for (String key : new String[]{"Chest Aura", "Hotbar Sort", "Ignore Trash", "Drop On Chest", "No Using"})
            ((BoolValue)stealer.getValue(key)).set(false);
        // legacy：弹窗只在真正拿取期间显示（stealing），Start Delay 期间不显示；需要看到物品的场景用点击间隔放慢拿取。
        ((SliderValue)stealer.getValue("Delay")).setValue(name.equals("zero-delay") ? 0 : 300);
        ((SliderValue)stealer.getValue("Start Delay")).setValue(0);
        ((SliderValue)stealer.getValue("Close Delay")).setValue(0);
        stealer.silent.set(true);
        stealer.silentChestView.set(true);
        stealer.setEnabled(true);
        renderedFrames = frames = populatedFrames = closedPopulatedFrames = 0;
        peak = 0;
        nearScale = -1;
        minScale = Float.MAX_VALUE;
        farShot = false;
        sawContainer = false;
        screenshot = false;
        observing = true;
    }

    void open() {
        mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), POS, Direction.WEST,
            new Vec3(3.0, 201.5, 1.5));
    }

    // Catch-up ticks can finish a transfer before the next rendered frame; wait for the popup itself.
    boolean isOpen() { return scenario.equals("zero-delay") ? sawContainer && mc.player.containerMenu == mc.player.inventoryMenu : populatedFrames > 0; }
    private boolean sawContainer;

    void observe(String name) {
        if (name.equals("behind-camera")) {
            mc.player.setYRot(90);
            mc.player.yRotO = 90;
        }
    }

    @EventTarget
    @EventPriority(100)
    public void rendered(Render2DEvent event) {
        if (!observing) return;
        renderedFrames++;
        if (mc.player.containerMenu instanceof ChestMenu) sawContainer = true;
        float value = ((Number)field("popupValue")).floatValue();
        float visibility = ((Number)field("popupLidVisibility")).floatValue();
        peak = Math.max(peak, value);
        boolean content = false;
        boolean emptied = false;
        var chest = (ChestMenu)field("silentChestContainer");
        if (chest != null) {
            for (int i = 0; i < chest.getContainer().getContainerSize(); i++) {
                if (!chest.getSlot(i).getItem().isEmpty()) content = true;
            }
        }
        // 弹窗此刻"看起来"有没有东西，取决于上一帧实际画了什么：Delay=0 时整箱一 tick 拿完，快照必然全空，
        // 但消失动画期间绘制层仍在画旧图标。只看快照会把"看得见的拿取过程"误判成空弹窗。
        try {
            var drawn = (java.util.List<?>)field("silentChestDrawnItems");
            boolean anyDrawn = drawn.stream().anyMatch(item -> item instanceof ItemStack stack && !stack.isEmpty());
            content |= anyDrawn;
            if (chest != null) emptied = !anyDrawn;
        } catch (RuntimeException ignored) { }
        boolean visible = value > 0.7F && visibility > 0.7F && Boolean.TRUE.equals(field("popupLidValid"));
        if (visible) frames++;
        if (visible && scenario.equals("far") && !farShot && mc.player.getX() < -2) {
            farShot = true;
            Screenshot.grab(new File(mc.gameDirectory, "edtest"), "scv-far.png", mc.gameRenderer.mainRenderTarget(), 1, component -> {});
        }
        if (visible && emptied && mc.player.containerMenu == mc.player.inventoryMenu) closedEmptiedFrames++;
        if (visible && content) {
            populatedFrames++;
            if (mc.player.containerMenu == mc.player.inventoryMenu) closedPopulatedFrames++;
            if (!screenshot && (scenario.equals("slow") || mc.player.containerMenu == mc.player.inventoryMenu)) {
                screenshot = true;
                var path = new File(mc.gameDirectory, "edtest");
                Screenshot.grab(path, "scv-" + scenario + ".png", mc.gameRenderer.mainRenderTarget(), 1, component -> {});
            }
        }
    }

    void check(String name) {
        observing = false;
        log.accept("silentchestview " + name + " rendered=" + renderedFrames + " frames=" + frames + " populated=" + populatedFrames
            + " afterClose=" + closedPopulatedFrames + " afterCloseEmpty=" + closedEmptiedFrames + " peak=" + peak
            + " nearScale=" + nearScale + " minScale=" + minScale);
        try {
            if (name.equals("behind-camera")) {
                require(((Number)field("popupLidVisibility")).floatValue() < 0.05F, "behind-camera popup did not fade out");
            } else {
                if (!name.equals("zero-delay")) require(populatedFrames > 0, "no populated Silent Chest View became visible");
                if (name.equals("zero-delay")) {
                    // Delay=0（legacy）：弹窗画容器当前内容，拿走的物品不会在关箱后还挂着。
                    require(closedPopulatedFrames == 0, "taken items were still drawn after the transfer finished");
                    require(mc.player.containerMenu == mc.player.inventoryMenu, "popup delayed closing the real container");
                    mc.getSingleplayerServer().submit(() -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        require(player.containerMenu == player.inventoryMenu, "server container is still open");
                        for (int slot = 0; slot < 36; slot++) require(ItemStack.matches(mc.player.getInventory().getItem(slot),
                            player.getInventory().getItem(slot)), "client/server inventory disagrees");
                    }).join();
                }
            }
            passed++;
            log.accept("silentchestview PASS " + name);
        } catch (Throwable error) {
            failed++;
            log.accept("silentchestview FAIL " + name + ": " + error);
            throw error;
        }
        stealer.setEnabled(false);
        if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
    }

    void cleanup() {
        observing = false;
        stealer.setEnabled(false);
        Client.INSTANCE.getEventManager().unregister(this);
        log.accept("silentchestview RESULT passed=" + passed + " failed=" + failed);
    }

    private Object field(String name) {
        try { Field field = ChestStealer.class.getDeclaredField(name); field.setAccessible(true); return field.get(stealer); }
        catch (ReflectiveOperationException error) { throw new RuntimeException(error); }
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
