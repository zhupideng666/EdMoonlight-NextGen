package wtf.moonlight.core.test;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.packet.ContainerPacketEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** Opt-in integration regressions against real client/server menus, never enabled in normal gameplay. */
final class ChestStealerTest {
    static final List<String> CASES = List.of("normal", "partial-full", "manual-full", "sync-burst",
        "double", "adjacent-single", "blocked-double", "destroy-tool-loss", "paused-using", "make-room-visible",
        "stack-merge", "partial-merge", "silent-cursor", "distance-delay", "shift-double", "visible", "bounce", "shift-mode", "humanize", "projectiles");
    private static final BlockPos POS = new BlockPos(2, 201, 0);
    private static final BlockPos PARTNER = POS.east();
    private final Minecraft mc;
    private final Consumer<String> log;
    private final List<String> trace = new ArrayList<>();
    private ChestStealer stealer;
    private String current;
    private String failure;
    private int opens;
    private boolean bounceArmed;
    private boolean bounced;
    private int bounceClicks;
    private final List<Integer> clicks = new ArrayList<>();
    private final List<ContainerInput> clickTypes = new ArrayList<>();
    private final List<Long> clickTimes = new ArrayList<>();
    private int pong;
    private int passed;
    private int failed;
    private final Object spoofOwner = new Object();

    ChestStealerTest(Minecraft mc, Consumer<String> log) { this.mc = mc; this.log = log; }

    void setup() {
        require(mc.getSingleplayerServer() != null, "cheststealer needs an integrated test world");
        stealer = Client.INSTANCE.getModuleManager().getModule(ChestStealer.class);
        Client.INSTANCE.getEventManager().register(this);
    }

    void prepare(String name) {
        current = name;
        failure = null;
        stealer.setEnabled(false);
        SpoofSlotComponent.stopSpoofing(spoofOwner);
        if (mc.player.containerMenu instanceof ChestMenu && !mc.player.containerMenu.getCarried().isEmpty())
            mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, 0, 0, ContainerInput.PICKUP, mc.player);
        if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        bool("Chest Aura", false);
        bool("Ignore Trash", false);
        bool("Make Room", false);
        bool("Hotbar Sort", false);
        bool("Drop On Chest", false);
        bool("Wait Confirm", true);
        bool("No Using", false);
        bool("Detect Other Opened", false);
        bool("Distance Delay", false);
        bool("Nearest First", false);
        bool("Shift Double Click", false);
        bool("Humanize", false);
        ((ListValue)stealer.getValue("Click Mode")).setValue(name.equals("bounce") ? "Pickup" : name.equals("shift-mode") || name.equals("humanize") ? "Shift" : "Auto");
        clickTypes.clear();
        clickTimes.clear();
        clicks.clear();
        bounceArmed = false;
        bounced = false;
        bounceClicks = 0;
        stealer.silent.set(name.equals("silent-cursor"));
        stealer.titleCheck.set(true);
        slider("Delay", 0);
        slider("Start Delay", 1000);
        slider("Close Delay", 0);
        ((ListValue)stealer.getValue("Chest Aura Mode")).setValue("Open");
        mc.getSingleplayerServer().submit(() -> {
            var player = serverPlayer();
            player.closeContainer();
            player.getInventory().clearContent();
            player.inventoryMenu.setCarried(ItemStack.EMPTY);
            var level = player.level();
            for (var item : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(-4, 200, -4, 6, 206, 4))) item.discard();
            for (var pos : List.of(POS, PARTNER, POS.above(), PARTNER.above())) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            var state = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
            level.setBlockAndUpdate(POS, state);
            if (name.equals("double") || name.equals("blocked-double")) {
                level.setBlockAndUpdate(PARTNER, state.setValue(ChestBlock.TYPE, ChestType.RIGHT));
                level.setBlockAndUpdate(POS, state.setValue(ChestBlock.TYPE, ChestType.LEFT));
                if (name.equals("blocked-double")) level.setBlockAndUpdate(PARTNER.above(), Blocks.STONE.defaultBlockState());
            } else if (name.equals("adjacent-single")) {
                level.setBlockAndUpdate(PARTNER, state);
            }
            var chest = (ChestBlockEntity)level.getBlockEntity(POS);
            chest.clearContent();
            if (name.equals("partial-full") || name.equals("manual-full") || name.equals("make-room-visible")) {
                for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
                if (name.equals("partial-full")) player.getInventory().setItem(0, new ItemStack(Items.STONE, 60));
                chest.setItem(0, new ItemStack(name.equals("partial-full") ? Items.STONE : Items.DIAMOND, 10));
                if (name.equals("make-room-visible")) {
                    player.getInventory().setItem(4, new ItemStack(Items.STICK, 6));
                    chest.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
                }
            } else if (name.equals("stack-merge")) {
                // 背包里已有 20 个金苹果，箱子另有 10 + 4；背包其余全空。
                // 旧逻辑（preferEmpty）优先塞空格，两组各自落到空格里，30 个苹果散成三堆；正确行为是全部并进那一堆。
                player.getInventory().setItem(9, new ItemStack(Items.GOLDEN_APPLE, 20));
                chest.setItem(0, new ItemStack(Items.GOLDEN_APPLE, 10));
                chest.setItem(1, new ItemStack(Items.GOLDEN_APPLE, 4));
            } else if (name.equals("partial-merge")) {
                // 背包 14 颗珍珠，箱子 3 颗：原版 shift 点击结果是 16 + 1；旧逻辑放不下整组就放空格，得到 14 + 3。
                player.getInventory().setItem(9, new ItemStack(Items.ENDER_PEARL, 14));
                chest.setItem(0, new ItemStack(Items.ENDER_PEARL, 3));
            } else if (name.equals("projectiles")) {
                chest.setItem(0, new ItemStack(Items.SNOWBALL, 8));
                chest.setItem(1, new ItemStack(Items.EGG, 4));
                chest.setItem(2, new ItemStack(Items.DIAMOND_SWORD));
            } else if (name.equals("humanize")) {
                Item[] items = {Items.DIAMOND, Items.IRON_INGOT, Items.GOLD_INGOT, Items.EMERALD, Items.ENDER_PEARL,
                    Items.GOLDEN_APPLE, Items.ARROW, Items.COOKED_BEEF, Items.DIAMOND_SWORD, Items.BOW};
                for (int i = 0; i < items.length; i++) chest.setItem(i * 2, new ItemStack(items[i], items[i].getDefaultMaxStackSize() == 1 ? 1 : 5));
            } else if (name.equals("shift-double")) {
                for (int slot : new int[]{0, 5, 9, 20, 26}) chest.setItem(slot, new ItemStack(Items.DIAMOND, 8));
                chest.setItem(3, new ItemStack(Items.DIAMOND_SWORD));
            } else if (name.equals("destroy-tool-loss")) {
                player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_AXE));
                player.getInventory().setItem(4, new ItemStack(Items.STICK));
            } else {
                chest.setItem(0, new ItemStack(Items.GOLDEN_APPLE, 3));
                chest.setItem(1, new ItemStack(Items.GOLDEN_APPLE, 2));
                chest.setItem(2, new ItemStack(Items.ENDER_PEARL, 16));
                chest.setItem(3, new ItemStack(Items.DIAMOND_SWORD));
                if (name.equals("paused-using")) player.getInventory().setItem(0, new ItemStack(Items.BOW));
            }
            player.inventoryMenu.broadcastFullState();
        }).join();
        opens = 0;
        pong = 0;
        trace.clear();
        stealer.setEnabled(true);
    }

    void open(String name) {
        if (name.equals("blocked-double") || name.equals("destroy-tool-loss")) return;
        mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), POS, Direction.UP,
            new Vec3(POS.getX() + 0.5, POS.getY() + 0.875, POS.getZ() + 0.5));
    }

    boolean isOpen(String name) {
        return name.equals("blocked-double") || name.equals("destroy-tool-loss") || mc.player.containerMenu instanceof ChestMenu;
    }

    void exercise(String name) {
        try {
            exercise0(name);
        } catch (Throwable error) {
            // 夹具本身失败要算测试失败，不能只在日志里留一行 "step threw" 然后在 check 里照样 PASS。
            failure = "exercise failed: " + error;
            throw error;
        }
    }

    private void exercise0(String name) {
        if (name.equals("blocked-double")) {
            require(stealer.getNearestChestPos() == null, "a blocked joined half was selected for opening");
            return;
        }
        if (name.equals("destroy-tool-loss")) {
            mc.player.getInventory().setSelectedSlot(4);
            bool("Chest Aura", true);
            bool("Auto Tool", true);
            bool("Switch Back", true);
            bool("Spoof Item", true);
            ((ListValue)stealer.getValue("Chest Aura Mode")).setValue("Destroy");
            stealer.onUpdate(UpdateEvent.INSTANCE);
            require(mc.player.getInventory().getSelectedSlot() == 0 && SpoofSlotComponent.isSpoofing(), "tool selection positive control failed");
            mc.player.getInventory().setItem(0, ItemStack.EMPTY);
            mc.getSingleplayerServer().submit(() -> serverPlayer().getInventory().setItem(0, ItemStack.EMPTY)).join();
            stealer.onUpdate(UpdateEvent.INSTANCE);
            require(mc.player.getInventory().getSelectedSlot() >= 0 && mc.player.getInventory().getSelectedSlot() < 9,
                "losing the last tool selected invalid hotbar index");
            stealer.setEnabled(false);
            require(mc.player.getInventory().getSelectedSlot() == 4 && !SpoofSlotComponent.isSpoofing(), "disable did not restore the held slot/spoof owner");
            return;
        }
        require(mc.player.containerMenu instanceof ChestMenu, "fixture did not open chest");
        slider("Start Delay", 0);
        if (name.equals("manual-full")) {
            mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, 0, 0, ContainerInput.PICKUP, mc.player);
        } else if (name.equals("silent-cursor")) {
            // Silent：没有容器界面，光标上却有东西（服务器重发/被拒点击留下）。以前当成玩家手动拿的，箱子既不拿也不关。
            mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, 0, 0, ContainerInput.PICKUP, mc.player);
            require(!mc.player.containerMenu.getCarried().isEmpty(), "cursor fixture failed");
        } else if (name.equals("paused-using")) {
            bool("No Using", true);
            mc.player.getInventory().setSelectedSlot(0);
            mc.player.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
            require(mc.player.isUsingItem(), "bow pause positive control failed");
            try {
                var time = ChestStealer.class.getDeclaredField("lastProgressTime");
                time.setAccessible(true);
                time.setLong(stealer, System.currentTimeMillis() - 10000L);
            } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
            stealer.onMotion(new wtf.moonlight.events.player.MotionEvent(wtf.moonlight.events.player.MotionEvent.State.PRE));
            mc.player.stopUsingItem();
        } else if (name.equals("make-room-visible")) {
            bool("Make Room", true);
            mc.player.getInventory().setSelectedSlot(4);
            SpoofSlotComponent.startSpoofing(spoofOwner, 0);
        } else if (name.equals("sync-burst")) {
            mc.getSingleplayerServer().submit(() -> {
                var player = serverPlayer();
                var menu = player.containerMenu;
                var items = menu.getItems().stream().map(ItemStack::copy).toList();
                player.connection.send(new ClientboundContainerSetContentPacket(menu.containerId, 32767, items, menu.getCarried().copy()));
                player.connection.send(new ClientboundPingPacket(0x40000000 | menu.containerId << 16));
                player.connection.send(new ClientboundContainerSetContentPacket(menu.containerId, 0, items, menu.getCarried().copy()));
                menu.broadcastFullState();
            }).join();
        }
        if (name.equals("double")) bool("Chest Aura", true);
        if (name.equals("projectiles")) {
            // InvManager 开着且 Keep Projectiles：雪球/鸡蛋不是垃圾，Ignore Trash 下也要拿
            var inv = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.InvManager.class);
            ((BoolValue)inv.getValue("Keep Projectiles")).set(true);
            ((BoolValue)inv.getValue("No Action")).set(true);
            inv.setEnabled(true);
            bool("Ignore Trash", true);
        }
        if (name.equals("humanize")) {
            bool("Humanize", true);
            slider("Delay", 80);
            slider("Delay Jitter", 60);
            slider("Pause Chance", 30);
            slider("Order Noise", 30);
        }
        if (name.equals("bounce")) {
            // Normal 模式：服务器丢掉第一次"放下"点击，把物品弹回光标（模拟实服首个物品跑到鼠标上）
            require(stealer.mode.is("Normal"), "mode is not Normal");
            bounceArmed = true;
            slider("Delay", 100);
        }
        if (name.equals("visible")) {
            slider("Delay", 100);
            require(stealer.mode.is("Normal"), "mode is not Normal");
            require(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>,
                "Normal mode opened no chest screen: " + mc.gui.screen());
        }
        if (name.equals("distance-delay")) {
            bool("Distance Delay", true);
            bool("Nearest First", true);
            slider("Min Per Slot", 10);
            slider("Max Per Slot", 30);
        } else if (name.equals("shift-double")) {
            slider("Delay", 150);
            bool("Shift Double Click", true);
            try {
                // 整合服是原生连接：shift 点击不会被拒，等同于探测过"不需要 shift pacing"。
                var f = ChestStealer.class.getDeclaredField("shiftResyncUnsupported");
                f.setAccessible(true);
                f.setBoolean(stealer, true);
            } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        }
    }

    void check(String name) {
        try {
            require(failure == null, failure);
            if (name.equals("manual-full")) {
                require(mc.player.containerMenu instanceof ChestMenu, "automatically closed a chest with a manual cursor");
                require(mc.player.containerMenu.getCarried().is(Items.DIAMOND)
                    && mc.player.containerMenu.getCarried().getCount() == 10, "manual cursor changed");
                mc.getSingleplayerServer().submit(() -> {
                    var player = serverPlayer();
                    require(player.containerMenu instanceof ChestMenu && player.containerMenu.getCarried().is(Items.DIAMOND)
                        && player.containerMenu.getCarried().getCount() == 10, "server lost manual cursor or closed container");
                    for (var entity : player.level().getAllEntities()) require(!(entity instanceof net.minecraft.world.entity.item.ItemEntity item)
                        || !item.getItem().is(Items.DIAMOND), "manual cursor was dropped into world");
                }).join();
            } else if (name.equals("partial-full")) {
                require(count(Items.STONE) == 36 * 64, "partial merge failed with a full inventory");
                mc.getSingleplayerServer().submit(() -> {
                    var chest = (ChestBlockEntity)serverPlayer().level().getBlockEntity(POS);
                    require(chest.getItem(0).is(Items.STONE) && chest.getItem(0).getCount() == 6, "unmerged remainder was lost");
                }).join();
            } else if (name.equals("make-room-visible")) {
                require(mc.player.getInventory().getItem(4).is(Items.STICK) && mc.player.getInventory().getItem(4).getCount() == 6,
                    "Make Room discarded the player's visible held stack during spoof");
                require(count(Items.DIAMOND_SWORD) == 0, "fixture had room despite full protected inventory");
                mc.getSingleplayerServer().submit(() -> require(((ChestBlockEntity)serverPlayer().level().getBlockEntity(POS))
                    .getItem(0).is(Items.DIAMOND_SWORD), "wanted item was removed despite no room")).join();
            } else if (name.equals("stack-merge")) {
                require(count(Items.GOLDEN_APPLE) == 34, "lost apples: " + count(Items.GOLDEN_APPLE) + "/34");
                // 核心断言：30 个苹果必须并进原来那一堆，不能散成多堆。背包里 20 个那格满了以后剩 14 个，
                // 允许再占一格，但绝不允许出现"每拿一次就多一堆"。
                int stacks = 0;
                for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).is(Items.GOLDEN_APPLE)) stacks++;
                require(stacks <= 2, "apples were not merged, split into " + stacks + " stacks");
                require(mc.player.containerMenu == mc.player.inventoryMenu, "finished chest did not close");
            } else if (name.equals("partial-merge")) {
                require(count(Items.ENDER_PEARL) == 17, "lost pearls: " + count(Items.ENDER_PEARL) + "/17");
                require(mc.player.getInventory().getItem(9).getCount() == 16,
                    "partial stack not filled first: slot 9 has " + mc.player.getInventory().getItem(9).getCount());
                require(mc.player.containerMenu == mc.player.inventoryMenu, "finished chest did not close");
            } else if (name.equals("projectiles")) {
                Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.InvManager.class).setEnabled(false);
                require(count(Items.SNOWBALL) == 8 && count(Items.EGG) == 4, "projectiles left in chest: snowball=" + count(Items.SNOWBALL) + " egg=" + count(Items.EGG));
                require(mc.player.containerMenu == mc.player.inventoryMenu, "finished chest did not close");
            } else if (name.equals("humanize")) {
                require(count(Items.DIAMOND) == 5 && count(Items.BOW) == 1 && count(Items.COOKED_BEEF) == 5, "humanize missed items");
                require(clickTypes.stream().allMatch(t -> t == ContainerInput.QUICK_MOVE), "non shift click in Shift mode: " + clickTypes);
                java.util.Set<Long> gaps = new java.util.TreeSet<>();
                for (int i = 1; i < clickTimes.size(); i++) gaps.add((clickTimes.get(i) - clickTimes.get(i - 1)) / 50L);
                log.accept("cheststealer humanize gaps (ticks) " + gaps + " clicks=" + clickTimes.size());
                require(gaps.size() >= 3, "humanized delays look constant: " + gaps);
                require(mc.player.containerMenu == mc.player.inventoryMenu, "finished chest did not close");
            } else if (name.equals("shift-double")) {
                require(count(Items.DIAMOND) == 40 && count(Items.DIAMOND_SWORD) == 1, "missed items: diamonds=" + count(Items.DIAMOND));
                int maxBurst = 0;
                java.util.Map<Integer, Integer> perTick = new java.util.HashMap<>();
                for (int t : clicks) maxBurst = Math.max(maxBurst, perTick.merge(t, 1, Integer::sum));
                // 第二下：同格再 shift 一次 + 其余 4 格 = 同一 tick 5 个点击
                require(maxBurst >= 5, "no double click burst, clicks per tick " + perTick);
                require(mc.player.containerMenu == mc.player.inventoryMenu, "finished chest did not close");
            } else if (!name.equals("blocked-double") && !name.equals("destroy-tool-loss")) {
                if (name.equals("bounce")) require(bounced, "fixture never dropped a place click");
                if (name.equals("normal")) {
                    // Delay 0 + Auto：4 组物品必须在同一两 tick 内拿完，不能每个都等一次往返
                    int span = clicks.isEmpty() ? 0 : java.util.Collections.max(clicks) - java.util.Collections.min(clicks);
                    log.accept("cheststealer normal click span " + span + " ticks, " + clicks.size() + " clicks");
                    require(span <= 2, "Delay 0 still paced the clicks over " + span + " ticks");
                }
                if (name.equals("shift-mode")) require(!clickTypes.isEmpty() && clickTypes.stream().allMatch(t -> t == ContainerInput.QUICK_MOVE),
                    "Shift mode sent non shift clicks: " + clickTypes);
                require(count(Items.GOLDEN_APPLE) == 5 && count(Items.ENDER_PEARL) == 16 && count(Items.DIAMOND_SWORD) == 1,
                    "missed repeated stacks, merge, pearls or sword");
                require(mc.player.containerMenu == mc.player.inventoryMenu, "finished chest did not close");
                if (name.equals("sync-burst")) {
                    int first = trace.indexOf("sync:32767"), ping = trace.indexOf("ping"), last = trace.indexOf("sync:0");
                    require(first >= 0 && ping > first && last > ping, "applied packet order lost: " + trace);
                }
                if (name.equals("double")) require(opens == 1 && ChestStealer.getOpenedChest().containsAll(List.of(POS, PARTNER)),
                    "double chest reopened through its other half opens=" + opens);
                if (name.equals("adjacent-single")) require(!ChestStealer.getOpenedChest().contains(PARTNER), "adjacent single chest was incorrectly marked");
            }
            if (!name.equals("destroy-tool-loss")) mc.getSingleplayerServer().submit(() -> {
                var inv = serverPlayer().getInventory();
                for (int i = 0; i < 36; i++) require(ItemStack.matches(mc.player.getInventory().getItem(i), inv.getItem(i)),
                    "client/server disagree at inventory slot " + i);
            }).join();
            passed++;
            log.accept("cheststealer PASS " + name);
        } catch (Throwable e) {
            failed++;
            log.accept("cheststealer FAIL " + name + ": " + e);
            throw e;
        }
    }

    @EventTarget
    public void applied(ContainerPacketEvent event) {
        if (event.packet() instanceof ClientboundContainerSetContentPacket content
            && mc.player != null && content.containerId() != 0 && mc.player.containerMenu.containerId == content.containerId()) {
            if (!mc.isSameThread() || mc.player.containerMenu.getStateId() != content.stateId()) failure = "container callback ran before vanilla applied the content";
            if ("sync-burst".equals(current)) trace.add("sync:" + content.stateId());
        } else if (event.packet() instanceof ClientboundPingPacket ping && ChestStealer.isViaRejectPing(ping.getId())) {
            if (!mc.isSameThread() || pong != ping.getId()) failure = "rejection was handled before Pong";
            if ("sync-burst".equals(current)) trace.add("ping");
        }
    }

    @EventTarget
    public void outgoing(PacketEvent event) {
        if (event.getState() != PacketEvent.State.OUTGOING) return;
        if (event.getPacket() instanceof ServerboundUseItemOnPacket) opens++;
        if (event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundContainerClickPacket && mc.level != null) {
            clicks.add((int)mc.level.getGameTime());
            var click = (net.minecraft.network.protocol.game.ServerboundContainerClickPacket)event.getPacket();
            if (click.containerId() != 0) {
                clickTypes.add(click.containerInput());
                clickTimes.add(System.currentTimeMillis());
            }
            if (bounceArmed && ++bounceClicks == 2) {
                // 第二个点击 = 第一次拿起后的放下：服务器没收到，物品还在它那边的光标上，随后整窗重发纠正客户端
                bounceArmed = false;
                bounced = true;
                event.setCancelled(true);
                mc.getSingleplayerServer().execute(() -> serverPlayer().containerMenu.broadcastFullState());
            }
        }
        if (event.getPacket() instanceof ServerboundPongPacket packet) pong = packet.getId();
    }

    void cleanup() {
        stealer.setEnabled(false);
        SpoofSlotComponent.stopSpoofing(spoofOwner);
        if (mc.player.containerMenu instanceof ChestMenu && !mc.player.containerMenu.getCarried().isEmpty())
            mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, 0, 0, ContainerInput.PICKUP, mc.player);
        if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        Client.INSTANCE.getEventManager().unregister(this);
        log.accept("cheststealer RESULT passed=" + passed + " failed=" + failed);
    }

    private ServerPlayer serverPlayer() { return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()); }
    private void bool(String name, boolean value) { ((BoolValue)stealer.getValue(name)).set(value); }
    private void slider(String name, float value) { ((SliderValue)stealer.getValue(name)).setValue(value); }
    private int count(Item item) {
        int result = 0;
        for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).is(item)) result += mc.player.getInventory().getItem(i).getCount();
        return result;
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
