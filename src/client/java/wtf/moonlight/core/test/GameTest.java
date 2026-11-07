package wtf.moonlight.core.test;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import wtf.moonlight.Client;
import wtf.moonlight.module.Module;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Coordinator's in-game smoke test (-Dedmoonlight.gametest=killaura,scaffold,gui): creates a flat test world, runs each
 * check, writes run/edtest/result.txt and screenshots, then quits. Not active in normal runs.
 */
public final class GameTest {
    private static final String WORLD = "edtest";
    private final List<Step> steps = new ArrayList<>();
    private final File out;
    private int index;
    private int waited;
    private UUID target;
    private double scaffoldStartX;
    private final List<Module> startEnabled = new ArrayList<>();

    private record Step(String name, int maxTicks, Runnable action, BooleanSupplier done) {
    }

    public static void installIfRequested() {
        String spec = System.getProperty("edmoonlight.gametest");
        if (spec == null || spec.isBlank()) {
            return;
        }
        GameTest test = new GameTest(spec);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> test.tick(mc));
        // the test toggles modules and the client saves its configs on exit: put the user's configs back afterwards
        java.nio.file.Path configs = new File(Minecraft.getInstance().gameDirectory, "EdMoonlight-NextGen/configs").toPath();
        java.nio.file.Path backup = new File(Minecraft.getInstance().gameDirectory, "edtest/configs-backup").toPath();
        copyTree(configs, backup);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> copyTree(backup, configs), "EdMoonlight GameTest config restore"));
    }

    private static void copyTree(java.nio.file.Path from, java.nio.file.Path to) {
        if (!java.nio.file.Files.isDirectory(from)) {
            return;
        }
        try (var files = java.nio.file.Files.list(from)) {
            java.nio.file.Files.createDirectories(to);
            for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) files::iterator) {
                if (java.nio.file.Files.isRegularFile(f)) {
                    java.nio.file.Files.copy(f, to.resolve(f.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (java.io.IOException e) {
            System.err.println("[EdMoonlight] GameTest config copy failed: " + e);
        }
    }

    private GameTest(String spec) {
        Minecraft mc = Minecraft.getInstance();
        this.out = new File(mc.gameDirectory, "edtest");
        this.out.mkdirs();
        new File(this.out, "result.txt").delete();
        this.steps.add(new Step("wait-title", 2400, () -> {
        }, () -> mc.gui.overlay() == null && mc.gui.screen() != null && Client.INSTANCE.getModuleManager() != null));
        this.steps.add(new Step("join", 2400, () -> {
            // the test window is usually not focused: vanilla would open the pause menu (no key bindings while a screen is open)
            mc.options.pauseOnLostFocus = false;
            this.join(mc);
        }, () -> mc.player != null && mc.level != null && mc.gui.screen() == null));
        this.steps.add(new Step("setup", 60, () -> {
            for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                if (m.isEnabled()) {
                    this.startEnabled.add(m);
                }
            }
            this.disableAll();
            cmd("gamerule doDaylightCycle false");
            cmd("gamerule doMobSpawning false");
            cmd("time set noon");
            cmd("difficulty easy");
            cmd("gamemode survival");
            cmd("effect give @s resistance infinite 255 true");
            cmd("effect give @s saturation infinite 255 true");
        }, () -> false));
        for (String t : spec.toLowerCase().split(",")) {
            switch (t.trim()) {
                case "killaura" -> this.killAura(mc);
                case "scaffold" -> this.scaffold(mc);
                case "telly" -> this.telly(mc);
                case "tellyuser" -> {
                    this.tellyUser(mc, false);
                    this.tellyUser(mc, true);
                }
                case "gui" -> this.gui(mc);
                case "previews" -> this.previews(mc);
                case "acctop" -> this.accTop(mc);
                case "realhand" -> this.realHand(mc);
                case "camera" -> this.cameraTest(mc);
                case "inv" -> this.invTest(mc);
                case "debug" -> this.debugTest(mc);
                case "gapple" -> this.gappleTest(mc);
                case "fix" -> this.fixTest(mc);
                case "stuckmod" -> this.stuckModTest(mc);
                case "norotate" -> this.noRotateTest(mc);
                case "usermods" -> this.userModsTest(mc);
                case "grim" -> this.grimTest(mc);
                case "saving" -> this.savingShot(mc);
                case "joinview" -> this.joinViewShots(mc);
                case "notifbig" -> {
                    this.steps.add(new Step("big-window", 40, () -> {
                        org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().handle(), 2560, 1369);
                        mc.options.guiScale().set(Integer.getInteger("edmoonlight.gametest.gui", 4));
                    }, () -> false));
                    this.notifShot(mc, "Southside");
                }
                case "notif" -> {
                    this.notifShot(mc, "Southside");
                    this.notifShot(mc, "Naven");
                }
                case "stuck" -> {
                    this.stuckFreeze(mc);
                    this.stuckRescue(mc, false);
                    this.stuckRescue(mc, true);
                }
                default -> log("unknown test " + t);
            }
        }
        this.steps.add(new Step("quit", 40, () -> {
        }, () -> false));
        this.steps.add(new Step("stop", 1, mc::stop, () -> true));
    }

    private void join(Minecraft mc) {
        String server = System.getProperty("edmoonlight.gametest.server");
        if (server != null && !server.isBlank()) {
            String[] parts = server.split(",");
            if (parts.length > 1) {
                try {
                    Class<?> pv = Class.forName("com.viaversion.viaversion.api.protocol.version.ProtocolVersion");
                    Object version = pv.getMethod("getProtocol", int.class).invoke(null, Integer.parseInt(parts[1].trim()));
                    Object api = Class.forName("com.viaversion.viafabricplus.ViaFabricPlus").getMethod("api").invoke(null);
                    api.getClass().getMethod("setTargetVersion", pv).invoke(api, version);
                    log("server target " + version);
                } catch (ReflectiveOperationException e) {
                    log("set target version failed " + e);
                }
            }
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), mc,
                net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(parts[0].trim()),
                new net.minecraft.client.multiplayer.ServerData("edtest", parts[0].trim(), net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null);
            return;
        }
        if (mc.getLevelSource().levelExists(WORLD)) {
            mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.gui.setScreen(new TitleScreen()));
        } else {
            LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.EASY, false, false), true,
                WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(20261106L, false, false),
                registries -> WorldPresets.createNormalWorldDimensions(registries), new TitleScreen());
        }
    }

    // ---- KillAura: a still zombie 3 blocks away must take damage within 5 s

    private void killAura(Minecraft mc) {
        this.steps.add(new Step("ka-arena", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            cmd("tp @s 0.5 201 0.5 0 0");
            cmd("summon minecraft:zombie 0.5 201 3.5 {NoAI:1b,PersistenceRequired:1b,Health:20f,Tags:[\"edtarget\"]}");
        }, () -> false));
        this.steps.add(new Step("ka-find", 40, () -> {
        }, () -> (this.target = this.findTagged(mc)) != null));
        this.steps.add(new Step("ka-enable", 1, () -> {
            mc.player.getInventory().setSelectedSlot(0);
            this.enable("KillAura", true);
        }, () -> true));
        this.steps.add(new Step("ka-run", 100, () -> {
        }, () -> {
            LivingEntity z = this.serverEntity(mc);
            return z == null || z.getHealth() < 20.0F;
        }));
        this.steps.add(new Step("ka-check", 1, () -> {
            LivingEntity z = this.serverEntity(mc);
            boolean hit = z == null || z.getHealth() < 20.0F;
            log("KillAura " + (hit ? "PASS" : "FAIL") + ": zombie health " + (z == null ? "dead" : z.getHealth()));
            this.shot(mc, "killaura");
            this.enable("KillAura", false);
            cmd("kill @e[tag=edtarget]");
        }, () -> true));
    }

    // ---- Scaffold: walk off a 1x1 pillar edge for 3 s; must not fall and must place blocks

    private void scaffold(Minecraft mc) {
        this.steps.add(new Step("sc-arena", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("fill -20 200 -20 20 200 20 minecraft:air");
            cmd("setblock 0 200 0 minecraft:stone");
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
            cmd("item replace entity @s hotbar.1 with minecraft:oak_planks 64");
            cmd("tp @s 0.5 201 0.5 -90 80");
        }, () -> false));
        this.steps.add(new Step("sc-enable", 5, () -> {
            mc.player.getInventory().setSelectedSlot(0);
            this.scaffoldStartX = mc.player.getX();
            // Telly (the default) only places while jumping; the walk test uses Normal
            this.setMode("Scaffold", "Mode", "Normal");
            this.enable("Scaffold", true);
        }, () -> false));
        this.steps.add(new Step("sc-walk", 60, () -> {
            mc.options.keyUp.setDown(true);
            log("scaffold walk: screen=" + (mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName())
                + " overlay=" + mc.gui.overlay() + " rightClickDelay=" + mc.rightClickDelay);
            int code = wtf.moonlight.util.input.Keys.code(mc.options.keyUse);
            wtf.moonlight.util.input.Keys.click(code);
            log("keyUse key=" + mc.options.keyUse.key + " code=" + code + " click registered=" + mc.options.keyUse.consumeClick());
        }, () -> false));
        this.steps.add(new Step("sc-check", 1, () -> {
            mc.options.keyUp.setDown(false);
            int placed = 0;
            for (int x = 1; x <= 15; x++) {
                if (!mc.level.getBlockState(new BlockPos(x, 200, 0)).isAir()) {
                    placed++;
                }
            }
            double y = mc.player.getY();
            double dx = mc.player.getX() - this.scaffoldStartX;
            boolean ok = y >= 200.9 && placed >= 3;
            log("Scaffold " + (ok ? "PASS" : "FAIL") + ": y=" + String.format("%.2f", y) + " walked=" + String.format("%.2f", dx) + " blocks placed=" + placed);
            this.shot(mc, "scaffold");
            this.enable("Scaffold", false);
        }, () -> true));
    }

    // ---- Telly on flat ground: must jump while bridging
    private double tellyMaxY;

    /** The user's flow: load 维普云 (Mode Normal, Keep Y off), Scaffold on, then switch Mode to Telly while it runs. */
    private void tellyUser(Minecraft mc, boolean keepY) {
        String tag = keepY ? "tu-keepy" : "tu-cfg";
        this.steps.add(new Step(tag + "-arena", 40, () -> {
            this.disableAll();
            cmd("fill -30 195 -30 30 205 30 minecraft:air");
            cmd("fill -2 200 -2 2 200 2 minecraft:stone");
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
            cmd("tp @s 0.5 201 0.5 -90 0");
        }, () -> false));
        this.steps.add(new Step(tag + "-load", 20, () -> {
            boolean ok = Client.INSTANCE.getConfigManager().loadConfig(new wtf.moonlight.config.impl.ModuleConfig("维普云"));
            log(tag + " load 维普云=" + ok);
            this.enable("ClickGUI", false);
            mc.gui.setScreen(null);
            mc.player.getInventory().setSelectedSlot(0);
            this.enable("Scaffold", true);
        }, () -> false));
        this.steps.add(new Step(tag + "-mode", 5, () -> {
            this.setMode("Scaffold", "Mode", "Telly");
            Module sc = Client.INSTANCE.getModuleManager().getModule("Scaffold");
            for (var v : sc.getValues()) {
                if (v.getName().equals("Addons") && v instanceof wtf.moonlight.module.values.impl.MultiBoolValue mb) {
                    if (keepY) mb.set("Keep Y", true);
                    log(tag + " addons=" + mb.isEnabled() + " enabled=" + sc.isEnabled());
                }
            }
            this.tellyMaxY = mc.player.getY();
        }, () -> false));
        this.steps.add(new Step(tag + "-walk", 70, () -> {
            mc.options.keyUp.setDown(true);
            mc.options.keySprint.setDown(true);
        }, () -> {
            this.tellyMaxY = Math.max(this.tellyMaxY, mc.player.getY());
            return false;
        }));
        this.steps.add(new Step(tag + "-check", 1, () -> {
            mc.options.keyUp.setDown(false);
            mc.options.keySprint.setDown(false);
            log("TellyUser " + tag + " " + (this.tellyMaxY > 201.5 ? "JUMPED" : "NO JUMP") + ": max y=" + String.format("%.2f", this.tellyMaxY)
                + " y now=" + String.format("%.2f", mc.player.getY()) + " x=" + String.format("%.2f", mc.player.getX()));
            this.enable("Scaffold", false);
        }, () -> true));
    }

    private void telly(Minecraft mc) {
        this.steps.add(new Step("te-arena", 40, () -> {
            this.disableAll();
            cmd("fill -30 195 -30 30 205 30 minecraft:air");
            cmd("fill -2 200 -2 2 200 2 minecraft:stone");
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
            cmd("tp @s 0.5 201 0.5 -90 0");
        }, () -> false));
        this.steps.add(new Step("te-enable", 5, () -> {
            mc.player.getInventory().setSelectedSlot(0);
            this.setMode("Scaffold", "Mode", "Telly");
            for (String n : System.getProperty("edmoonlight.gametest.enable", "").split(",")) {
                if (!n.isBlank()) {
                    this.enable(n.trim(), true);
                }
            }
            this.enable("Scaffold", true);
            this.tellyMaxY = mc.player.getY();
        }, () -> false));
        this.steps.add(new Step("te-walk", 80, () -> {
            mc.options.keyUp.setDown(true);
        }, () -> {
            log("telly t y=" + String.format("%.3f", mc.player.getY()) + " dy=" + String.format("%.3f", mc.player.getDeltaMovement().y)
                + " ground=" + mc.player.onGround() + " zza=" + mc.player.zza + " sprint=" + mc.player.isSprinting()
                + " xRot=" + String.format("%.1f", mc.player.getXRot()) + " x=" + String.format("%.2f", mc.player.getX()));
            this.tellyMaxY = Math.max(this.tellyMaxY, mc.player.getY());
            return false;
        }));
        this.steps.add(new Step("te-check", 1, () -> {
            mc.options.keyUp.setDown(false);
            mc.options.keySprint.setDown(false);
            log("Telly " + (this.tellyMaxY > 201.5 ? "PASS" : "FAIL") + ": max y=" + String.format("%.2f", this.tellyMaxY));
            this.enable("Scaffold", false);
        }, () -> true));
    }

    // ---- Entering: world loading, connecting and disconnect screens on the orbit (1.8 JoinView)
    private int joinShots;
    private int joinTick;

    private void joinViewShots(Minecraft mc) {
        this.steps.add(new Step("jv-quit", 1, () -> mc.disconnectWithSavingScreen(), () -> true));
        this.steps.add(new Step("jv-title", 80, () -> {
        }, () -> mc.level == null && mc.gui.screen() instanceof wtf.moonlight.gui.main.MainMenu));
        this.steps.add(new Step("jv-join", 1, () -> {
            this.joinShots = 0;
            mc.gui.setScreen(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(mc.gui.screen()));
            wtf.moonlight.hook.Hooks.handler().menuJoin(true, "edtest", net.minecraft.client.resources.language.I18n.get("menu.singleplayer"));
            mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.gui.setScreen(new TitleScreen()));
        }, () -> true));
        this.steps.add(new Step("jv-loading", 600, () -> {
        }, () -> {
            var s = mc.gui.screen();
            this.joinTick++;
            if (s != null && this.joinShots < 6 && this.joinTick % 4 == 0) {
                if ((++this.joinShots) <= 6) {
                    log("joinview frame " + this.joinShots + " screen=" + s.getClass().getSimpleName() + " level=" + (mc.level != null)
                        + " joining=" + wtf.moonlight.gui.main.MenuSky.joining());
                    this.shot(mc, "join-" + this.joinShots + "-" + s.getClass().getSimpleName());
                }
            }
            return mc.player != null && s == null;
        }));
        this.steps.add(new Step("jv-in", 20, () -> log("joinview in world, joining=" + wtf.moonlight.gui.main.MenuSky.joining()), () -> false));
        // a connection that fails: connecting screen, then the disconnected screen
        this.steps.add(new Step("jv-quit2", 1, () -> mc.disconnectWithSavingScreen(), () -> true));
        this.steps.add(new Step("jv-title2", 80, () -> {
        }, () -> mc.level == null && mc.gui.screen() instanceof wtf.moonlight.gui.main.MainMenu));
        this.steps.add(new Step("jv-connect", 3, () -> {
            net.minecraft.client.multiplayer.ServerData data = new net.minecraft.client.multiplayer.ServerData("Test Server", "127.0.0.1:1",
                net.minecraft.client.multiplayer.ServerData.Type.OTHER);
            net.minecraft.client.gui.screens.Screen list = new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(mc.gui.screen());
            mc.gui.setScreen(list);
            wtf.moonlight.hook.Hooks.handler().menuJoin(false, data.name, data.ip);
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(list, mc, net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(data.ip),
                data, false, null);
        }, () -> false));
        this.steps.add(new Step("jv-connectshot", 1, () -> this.shot(mc, "connect-" + mc.gui.screen().getClass().getSimpleName()), () -> true));
        this.steps.add(new Step("jv-fail", 200, () -> {
        }, () -> mc.gui.screen() instanceof net.minecraft.client.gui.screens.DisconnectedScreen));
        this.steps.add(new Step("jv-failwait", 50, () -> {
        }, () -> false));
        this.steps.add(new Step("jv-failshot", 1, () -> this.shot(mc, "disconnected-" + mc.gui.screen().getClass().getSimpleName()), () -> true));
    }

    // ---- Save and quit: the "Saving world" message out of world (1.8 LoadingScreenRenderer on the orbit)
    private void savingShot(Minecraft mc) {
        this.steps.add(new Step("sv-quit", 1, () -> mc.disconnectWithSavingScreen(), () -> true));
        this.steps.add(new Step("sv-wait", 60, () -> {
        }, () -> mc.level == null && false));
        this.steps.add(new Step("sv-open", 50, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.GenericMessageScreen(net.minecraft.client.gui.Gui.SAVING_LEVEL)), () -> false));
        this.steps.add(new Step("sv-shot", 1, () -> this.shot(mc, "saving"), () -> true));
        this.steps.add(new Step("pg-open", 50, () -> {
            net.minecraft.client.gui.screens.ProgressScreen p = new net.minecraft.client.gui.screens.ProgressScreen(false);
            mc.gui.setScreen(p);
            p.progressStart(net.minecraft.network.chat.Component.literal("Loading world"));
            p.progressStage(net.minecraft.network.chat.Component.literal("Preparing spawn area"));
            p.progressStagePercentage(40);
        }, () -> false));
        this.steps.add(new Step("pg-shot", 1, () -> this.shot(mc, "progress"), () -> true));
    }

    // ---- Notifications: a module toggle on/off and a warning in one mode, screenshot while they are fully in
    private void notifShot(Minecraft mc, String mode) {
        this.steps.add(new Step("nt-" + mode, 30, () -> {
            this.disableAll();
            this.arena(mc);
            mc.gui.hud.getChat().clearMessages(false);
            cmd("tp @s 0.5 201 0.5 0 30");
            Module hud = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.NotificationHud.class);
            hud.setEnabled(true);
            this.setMode(hud.getName(), "Mode", mode);
            wtf.moonlight.gui.notification.NotificationManager.postToggle("Scaffold", true);
            wtf.moonlight.gui.notification.NotificationManager.postToggle("KillAura", false);
            wtf.moonlight.gui.notification.NotificationManager.post(wtf.moonlight.gui.notification.NotificationType.NOTIFY, "Warning", "You are using a high range, may result ban!");
        }, () -> false));
        this.steps.add(new Step("nt-shot-" + mode, 1, () -> this.shot(mc, "notif-" + mode), () -> true));
        this.steps.add(new Step("nt-clear-" + mode, 100, () -> {
        }, () -> wtf.moonlight.gui.notification.NotificationManager.notifications.isEmpty()));
    }

    // ---- Scaffold Stuck Rescue: walk off a pillar with a strong downward push; with the rescue the player is caught in the air
    private int stuckFrozen;
    private double stuckMinY;

    /** The freeze itself: playerStuckTicks > 0 must stop the player in the air (no tick, no movement). */
    private void stuckFreeze(Minecraft mc) {
        this.steps.add(new Step("fz-tp", 20, () -> {
            this.disableAll();
            cmd("fill -20 180 -20 20 210 20 minecraft:air");
            cmd("tp @s 0.5 206 0.5 0 0");
        }, () -> false));
        this.steps.add(new Step("fz-fall", 4, () -> {
        }, () -> false));
        this.steps.add(new Step("fz-hold", 10, () -> this.stuckMinY = mc.player.getY(), () -> {
            wtf.moonlight.module.impl.movement.Scaffold.playerStuckTicks = 1;
            return false;
        }));
        this.steps.add(new Step("fz-check", 1, () -> log("Freeze: y before=" + String.format("%.3f", this.stuckMinY) + " after 10 frozen ticks="
            + String.format("%.3f", mc.player.getY()) + " frozen=" + wtf.moonlight.module.impl.movement.Scaffold.frozenTicks), () -> true));
    }

    private void stuckRescue(Minecraft mc, boolean on) {
        String tag = on ? "st-on" : "st-off";
        this.steps.add(new Step(tag + "-arena", 40, () -> {
            this.disableAll();
            cmd("fill -20 180 -20 20 205 20 minecraft:air");
            cmd("setblock 0 200 0 minecraft:stone");
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
            cmd("tp @s 0.5 201 0.5 -90 80");
        }, () -> false));
        this.steps.add(new Step(tag + "-enable", 5, () -> {
            mc.player.getInventory().setSelectedSlot(0);
            this.setMode("Scaffold", "Mode", "Normal");
            Module sc = Client.INSTANCE.getModuleManager().getModule("Scaffold");
            for (var v : sc.getValues()) {
                if (v.getName().equals("Stuck Rescue") && v instanceof wtf.moonlight.module.values.impl.BoolValue b) b.set(on);
                if (v.getName().equals("Down Rescue") && v instanceof wtf.moonlight.module.values.impl.BoolValue b) b.set(false);
            }
            for (String n : new String[]{"Velocity", "AntiKB", "KeepSprint", "MoreKB", "Speed", "TargetStrafe"}) {
                if (Client.INSTANCE.getModuleManager().getModule(n) != null) this.enable(n, false);
            }
            this.enable("Scaffold", true);
            this.stuckFrozen = wtf.moonlight.module.impl.movement.Scaffold.frozenTicks;
            this.stuckMinY = 999;
        }, () -> false));
        // the pillar top is y 200; teleport 3 blocks up and one block beside it, then fall: placing has to catch the fall
        // a big knockback off the edge (Knockback Rescue path): the motion packet goes through the client like a real hit
        this.steps.add(new Step(tag + "-push", 1, () -> {
            net.minecraft.world.phys.Vec3 kb = new net.minecraft.world.phys.Vec3(1.6, 0.35, 0.0);
            wtf.moonlight.util.packet.PacketUtils.receive(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(mc.player.getId(), kb));
        }, () -> true));
        this.steps.add(new Step(tag + "-watch", 40, () -> {
        }, () -> {
            this.stuckMinY = Math.min(this.stuckMinY, mc.player.getY());
            log(tag + " t x=" + String.format("%.2f", mc.player.getX()) + " y=" + String.format("%.2f", mc.player.getY())
                + " dy=" + String.format("%.3f", mc.player.getDeltaMovement().y) + " g=" + mc.player.onGround()
                + " stuck=" + wtf.moonlight.module.impl.movement.Scaffold.playerStuckTicks + " frozen=" + wtf.moonlight.module.impl.movement.Scaffold.frozenTicks);
            return false;
        }));
        this.steps.add(new Step(tag + "-check", 1, () -> {
            int placed = 0;
            for (int x = -3; x <= 6; x++) for (int y = 190; y <= 201; y++) {
                if (!(x == 0 && y == 200) && !mc.level.getBlockState(new BlockPos(x, y, 0)).isAir()) placed++;
            }
            log("Stuck " + tag + ": min y=" + String.format("%.2f", this.stuckMinY) + " y now=" + String.format("%.2f", mc.player.getY())
                + " frozen ticks=" + (wtf.moonlight.module.impl.movement.Scaffold.frozenTicks - this.stuckFrozen) + " blocks placed=" + placed);
            this.enable("Scaffold", false);
        }, () -> true));
    }

    // ---- RealHandItemOverlay: silent switch sword -> stone; hand keeps the sword, the panel shows the stone
    private final Object spoofOwner = new Object();

    private void realHand(Minecraft mc) {
        this.steps.add(new Step("rh-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            cmd("item replace entity @s hotbar.1 with minecraft:stone 32");
            cmd("item replace entity @s hotbar.2 with minecraft:iron_pickaxe");
            cmd("tp @s 0.5 201 0.5 0 20");
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }, () -> false));
        this.steps.add(new Step("rh-spoof", 3, () -> {
            mc.gui.hud.getChat().clearMessages(false);
            mc.player.getInventory().setSelectedSlot(0);
            this.enable("RealHandItemOverlay", true);
            wtf.moonlight.component.SpoofSlotComponent.startSpoofing(this.spoofOwner, 1);
        }, () -> false));
        this.steps.add(new Step("rh-mid", 1, () -> this.shot(mc, "realhand-anim"), () -> true));
        this.steps.add(new Step("rh-wait", 30, () -> {
        }, () -> false));
        this.steps.add(new Step("rh-shot", 1, () -> {
            log("realhand selected=" + mc.player.getInventory().getSelectedSlot() + " main=" + mc.player.getMainHandItem()
                + " visual=" + wtf.moonlight.component.SpoofSlotComponent.getSpoofedStack()
                + " spoofing=" + wtf.moonlight.component.SpoofSlotComponent.isSpoofing());
            this.shot(mc, "realhand");
            Module pp = Client.INSTANCE.getModuleManager().getModule("PostProcessing");
            log("postprocessing on=" + (pp != null && pp.isEnabled()) + " bg=" + Integer.toHexString(Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Interface.class).bgColor()));
            if (pp != null) pp.setEnabled(false);
        }, () -> true));
        this.steps.add(new Step("rh-nopp", 10, () -> {
        }, () -> false));
        this.steps.add(new Step("rh-nopp-shot", 1, () -> this.shot(mc, "realhand-nopp"), () -> true));
        this.steps.add(new Step("rh-stop", 1, () -> wtf.moonlight.component.SpoofSlotComponent.stopSpoofing(this.spoofOwner), () -> true));
        this.steps.add(new Step("rh-hide", 4, () -> {
        }, () -> false));
        this.steps.add(new Step("rh-hideshot", 1, () -> this.shot(mc, "realhand-hide"), () -> true));
        this.steps.add(new Step("rh-gone", 40, () -> {
        }, () -> false));
        this.steps.add(new Step("rh-goneshot", 1, () -> this.shot(mc, "realhand-gone"), () -> true));
    }

    // ---- the user's config (configs/usercfg.json): NoSlowdown, KillAura AutoBlock, AutoGapple, ChestStealer Silent Chest View
    private void only(String... keep) {
        java.util.Set<String> k = new java.util.HashSet<>(java.util.Arrays.asList(keep));
        for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
            if (m.isEnabled() && !k.contains(m.getName()) && m.getCategory() != wtf.moonlight.module.Categor.Display
                && m.getCategory() != wtf.moonlight.module.Categor.Visual && !m.getName().equals("ClickGUI")) {
                m.setEnabled(false);
            }
        }
        for (String n : keep) {
            this.enable(n, true);
        }
    }

    private void userModsTest(Minecraft mc) {
        double[] start = new double[3];
        wtf.moonlight.module.impl.combat.KillAura[] ka = new wtf.moonlight.module.impl.combat.KillAura[1];
        this.steps.add(new Step("um-setup", 40, () -> {
            Client.INSTANCE.getConfigManager().loadConfig(new wtf.moonlight.config.impl.ModuleConfig("usercfg"));
            this.only();
            this.arena(mc);
            cmd("clear");
            cmd("gamemode survival");
            cmd("effect clear @s");
            cmd("kill @e[type=!player]");
            cmd("tp @s 0.5 201 0.5 0 0");
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            cmd("item replace entity @s hotbar.1 with minecraft:bread 16");
            cmd("item replace entity @s hotbar.2 with minecraft:golden_apple 16");
            cmd("effect give @s minecraft:hunger 3 255 true");
        }, () -> false));
        // NoSlowdown: walk while eating, off then on
        for (boolean on : new boolean[]{false, true}) {
            String tag = on ? "on" : "off";
            this.steps.add(new Step("ns-" + tag + "-prep", 20, () -> {
                this.only(on ? new String[]{"NoSlowdown"} : new String[0]);
                cmd("tp @s 0.5 201 0.5 0 0");
                mc.player.getInventory().setSelectedSlot(1);
            }, () -> false));
            this.steps.add(new Step("ns-" + tag + "-go", 8, () -> {
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), true);
            }, () -> {
                start[0] = mc.player.getZ();
                return false;
            }));
            this.steps.add(new Step("ns-" + tag + "-walk", 20, () -> {
            }, () -> false));
            this.steps.add(new Step("ns-" + tag + "-end", 1, () -> {
                log("noslow " + tag + " mode=" + Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.NoSlowdown.class).mode.getValue()
                    + " using=" + mc.player.isUsingItem() + " speed=" + String.format("%.4f", (mc.player.getZ() - start[0]) / 20.0) + "/tick");
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), false);
            }, () -> true));
        }
        // KillAura AutoBlock against a still zombie
        this.steps.add(new Step("ka-prep", 20, () -> {
            this.only("KillAura");
            ka[0] = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
            mc.player.getInventory().setSelectedSlot(0);
            cmd("tp @s 0.5 201 0.5 0 0");
            cmd("summon minecraft:zombie 0.5 201 2.5 {NoAI:1b,Health:1000f,Attributes:[{Name:\"minecraft:max_health\",Base:1000}]}");
        }, () -> false));
        this.steps.add(new Step("ka-watch", 40, () -> {
        }, () -> {
            if (mc.player.tickCount % 4 == 0) {
                net.minecraft.server.level.ServerPlayer sp = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                log("aura target=" + (ka[0].target != null) + " isBlocking=" + ka[0].isBlocking + " render=" + ka[0].renderBlocking
                    + " autoBlock=" + ka[0].autoBlock.getValue() + " via=" + ka[0].via.get() + " shouldBlock=" + (ka[0].target != null && ka[0].shouldBlock())
                    + " serverUsing=" + (sp != null && sp.isUsingItem()) + " clientUsing=" + mc.player.isUsingItem());
            }
            return false;
        }));
        this.steps.add(new Step("ka-shot", 1, () -> this.shot(mc, "user-aura-block"), () -> true));
        // AutoGapple with the user's settings
        this.steps.add(new Step("ag-prep", 20, () -> {
            cmd("kill @e[type=zombie]");
            this.only("AutoGapple");
            cmd("tp @s 0.5 201 0.5 0 0");
            mc.player.getInventory().setSelectedSlot(0);
            cmd("damage @s 12 minecraft:generic");
        }, () -> false));
        this.steps.add(new Step("ag-watch", 100, () -> {
        }, () -> {
            if (mc.player.tickCount % 10 == 0) {
                log("gapple hp=" + mc.player.getHealth() + " absorb=" + mc.player.getAbsorptionAmount() + " apples=" + mc.player.getInventory().getItem(2).getCount());
            }
            return false;
        }));
        // ChestStealer Silent Chest View, slowed down so the view is on screen
        this.steps.add(new Step("cs-prep", 20, () -> {
            this.only("ChestStealer");
            cmd("setblock 2 201 0 minecraft:chest");
            for (int i = 0; i < 10; i++) cmd("item replace block 2 201 0 container." + i + " with minecraft:diamond 3");
            cmd("tp @s 0.5 201 0.5 -90 30");
            for (wtf.moonlight.module.values.Value v : Client.INSTANCE.getModuleManager().getModule("ChestStealer").getValues()) {
                if (v.getName().equals("Delay") && v instanceof wtf.moonlight.module.values.impl.SliderValue sv) sv.setValue(200.0F);
            }
        }, () -> false));
        this.steps.add(new Step("cs-open", 6, () -> mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND,
            new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(2.0, 201.5, 0.5), net.minecraft.core.Direction.WEST, new net.minecraft.core.BlockPos(2, 201, 0), false)), () -> false));
        this.steps.add(new Step("cs-shot", 1, () -> {
            log("chestview screen=" + (mc.gui.screen() == null ? "-" : mc.gui.screen().getClass().getSimpleName()));
            this.shot(mc, "user-chest-view");
        }, () -> true));
    }

    // ---- NoRotate Packet + relative-rotation teleports (Grim setbacks): the view must not spin
    private void noRotateTest(Minecraft mc) {
        Runnable report = () -> log(String.format("norotate yaw=%.2f pitch=%.2f pos=%.2f %.2f %.2f", mc.player.getYRot(), mc.player.getXRot(), mc.player.getX(), mc.player.getY(), mc.player.getZ()));
        this.steps.add(new Step("nr-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 30 20");
        }, () -> false));
        this.steps.add(new Step("nr-on", 5, () -> {
            Module m = Client.INSTANCE.getModuleManager().getModule("NoRotate");
            ((wtf.moonlight.module.values.impl.ListValue) m.getValues().get(0)).setValue("Packet");
            this.enable("NoRotate", true);
        }, () -> false));
        this.steps.add(new Step("nr-before", 1, report, () -> true));
        for (int i = 0; i < 5; i++) {
            this.steps.add(new Step("nr-tp" + i, 6, () -> cmd("tp @s 3.5 201 0.5 ~ ~"), () -> false));
            this.steps.add(new Step("nr-rep" + i, 1, report, () -> true));
        }
        this.steps.add(new Step("nr-abs", 6, () -> cmd("tp @s 0.5 201 0.5 90 0"), () -> false));
        this.steps.add(new Step("nr-absrep", 1, report, () -> true));
    }

    // ---- Grim (local Paper + Grim + Via, joined through ViaFabricPlus): plain movement, then each movement module
    private int setbacks;
    private boolean setbackHooked;
    private int sprintFlips;
    private boolean lastSprint;

    private void grimRun(Minecraft mc, String name, String[] mods, boolean fwd, boolean left, boolean jump, boolean sprint, int ticks, Runnable extra) {
        this.steps.add(new Step(name + "-tp", 30, () -> {
            for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                if (m.isEnabled() && m.getCategory() != wtf.moonlight.module.Categor.Display && m.getCategory() != wtf.moonlight.module.Categor.Visual
                    && !m.getName().equals("ClickGUI") && !m.getName().equals("Debug")) {
                    m.setEnabled(false);
                }
            }
            for (String n : mods) {
                this.enable(n, true);
            }
            keys(mc, false, false, false, false);
            cmd("tp @s 0.5 101 0.5 0 0");
        }, () -> false));
        this.steps.add(new Step(name + "-go", ticks, () -> {
            this.setbacks = 0;
            this.sprintFlips = 0;
            log("grim START " + name + " mods=" + String.join("+", mods));
            if (extra != null) {
                extra.run();
            }
            keys(mc, fwd, left, jump, sprint);
        }, () -> {
            boolean sp = mc.player.isSprinting();
            if (sp != this.lastSprint) {
                this.sprintFlips++;
                this.lastSprint = sp;
            }
            return false;
        }));
        this.steps.add(new Step(name + "-end", 1, () -> {
            keys(mc, false, false, false, false);
            log("grim END " + name + " setbacks=" + this.setbacks + " sprintFlips=" + this.sprintFlips + " sprinting=" + mc.player.isSprinting());
        }, () -> true));
    }

    private static void keys(Minecraft mc, boolean fwd, boolean left, boolean jump, boolean sprint) {
        wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), fwd);
        wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyLeft), left);
        wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyJump), jump);
        wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keySprint), sprint);
    }

    private void grimTest(Minecraft mc) {
        this.steps.add(new Step("grim-setup", 60, () -> {
            Client.INSTANCE.getConfigManager().loadConfig(new wtf.moonlight.config.impl.ModuleConfig("usercfg"));
            if (!this.setbackHooked) {
                this.setbackHooked = true;
                Client.INSTANCE.getEventManager().register(new Object() {
                    @com.cubk.EventTarget
                    public void onPacket(wtf.moonlight.events.packet.PacketEvent e) {
                        if (e.getPacket() instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket) {
                            GameTest.this.setbacks++;
                        }
                    }
                });
            }
            cmd("gamemode survival");
            cmd("fill -30 100 -30 30 100 30 minecraft:stone");
            cmd("fill -30 101 -30 30 104 30 minecraft:air");
            cmd("fill -30 105 -30 30 108 30 minecraft:air");
            cmd("effect give @s minecraft:resistance infinite 255 true");
            cmd("effect give @s minecraft:saturation infinite 255 true");
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            cmd("item replace entity @s hotbar.1 with minecraft:bread 32");
            cmd("item replace entity @s hotbar.2 with minecraft:golden_apple 32");
        }, () -> false));
        String[] none = {};
        if (System.getProperty("edmoonlight.gametest.grimmods") == null) {
        this.grimRun(mc, "stand", none, false, false, false, false, 40, null);
        this.grimRun(mc, "walk", none, true, false, false, false, 60, null);
        this.grimRun(mc, "sprint", none, true, false, false, true, 60, null);
        this.grimRun(mc, "sprintjump", none, true, false, true, true, 80, null);
        this.grimRun(mc, "strafejump", none, true, true, true, true, 80, null);
        this.grimRun(mc, "fall", none, false, false, false, false, 60, () -> cmd("tp @s 0.5 108 0.5 0 0"));
        this.grimRun(mc, "eatwalk", none, true, false, false, false, 60, () -> {
            mc.player.getInventory().setSelectedSlot(1);
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true);
        });
        this.steps.add(new Step("eat-off", 1, () -> {
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
            mc.player.getInventory().setSelectedSlot(0);
        }, () -> true));
        }
        String only = System.getProperty("edmoonlight.gametest.grimmods", "KeepSprint,MoreKB,NoWeb,FastLadder,AntiFall,Clutch,Disabler,Velocity,TargetStrafe,InvMove");
        for (String mod : only.split(",")) {
            this.grimRun(mc, "ctrl-before-" + mod, none, true, true, true, true, 80, null);
            this.grimRun(mc, "mod-" + mod, new String[]{mod}, true, true, true, true, 80, null);
        }
        this.grimRun(mc, "mod-NoSlowdown", new String[]{"NoSlowdown"}, true, false, false, false, 60, () -> {
            mc.player.getInventory().setSelectedSlot(1);
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true);
        });
        this.steps.add(new Step("eat-off2", 1, () -> wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false), () -> true));
        this.grimRun(mc, "mod-Speed", new String[]{"Speed"}, true, false, false, true, 80, null);
    }

    // ---- Stuck module: a setback (S08) turns it off and the player is free again
    private void stuckModTest(Minecraft mc) {
        Runnable report = () -> log("stuckmod on=" + Client.INSTANCE.getModuleManager().getModule("Stuck").isEnabled()
            + " component=" + wtf.moonlight.component.StuckComponent.getStuckState()
            + String.format(" pos=%.3f %.3f %.3f yaw=%.1f", mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot()));
        this.steps.add(new Step("sm-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("gamemode survival");
            cmd("tp @s 0.5 201 0.5 0 0");
        }, () -> false));
        this.steps.add(new Step("sm-on", 10, () -> this.enable("Stuck", true), () -> false));
        this.steps.add(new Step("sm-onrep", 1, report, () -> true));
        this.steps.add(new Step("sm-tp", 10, () -> cmd("tp @s 3.5 201 0.5 90 0"), () -> false));
        this.steps.add(new Step("sm-tprep", 1, report, () -> true));
        this.steps.add(new Step("sm-walk", 20, () -> {
            mc.player.setYRot(45.0F);
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), true);
        }, () -> false));
        this.steps.add(new Step("sm-walkrep", 1, () -> {
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), false);
            report.run();
        }, () -> true));
    }

    // ---- first-person block animation (KillAura blocking) + ChestStealer Silent hides the chest screen
    private void fixTest(Minecraft mc) {
        this.steps.add(new Step("fx-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("clear");
            cmd("gamemode survival");
            cmd("tp @s 0.5 201 0.5 0 20");
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            mc.player.getInventory().setSelectedSlot(0);
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }, () -> false));
        this.steps.add(new Step("fx-plain", 1, () -> this.shot(mc, "fix-hand-plain"), () -> true));
        this.steps.add(new Step("fx-block", 10, () -> {
            wtf.moonlight.module.impl.combat.KillAura aura = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
            aura.isBlocking = true;
            aura.renderBlocking = true;
        }, () -> {
            wtf.moonlight.module.impl.combat.KillAura aura = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
            aura.isBlocking = true;
            aura.renderBlocking = true;
            return false;
        }));
        this.steps.add(new Step("fx-blockshot", 1, () -> this.shot(mc, "fix-hand-block"), () -> true));
        this.steps.add(new Step("fx-anim", 10, () -> {
            Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class).isBlocking = false;
            this.enable("Animations", true);
        }, () -> {
            Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class).isBlocking = true;
            return false;
        }));
        this.steps.add(new Step("fx-animshot", 1, () -> {
            this.shot(mc, "fix-hand-anim-block");
            Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class).isBlocking = false;
        }, () -> true));
        this.steps.add(new Step("fx-chest", 20, () -> {
            cmd("setblock 2 201 0 minecraft:chest");
            cmd("item replace block 2 201 0 container.0 with minecraft:diamond 5");
            cmd("item replace block 2 201 0 container.1 with minecraft:iron_ingot 7");
            cmd("tp @s 0.5 201 0.5 -90 30");
            wtf.moonlight.module.impl.player.ChestStealer cs = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.ChestStealer.class);
            cs.silent.set(true);
            this.enable("ChestStealer", true);
        }, () -> false));
        this.steps.add(new Step("fx-open", 3, () -> mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND,
            new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(2.0, 201.5, 0.5), net.minecraft.core.Direction.WEST, new net.minecraft.core.BlockPos(2, 201, 0), false)), () -> false));
        this.steps.add(new Step("fx-chestshot", 1, () -> {
            log("chest screen=" + (mc.gui.screen() == null ? "-" : mc.gui.screen().getClass().getSimpleName()));
            this.shot(mc, "fix-chest-silent");
        }, () -> true));
    }

    // ---- AutoGapple: progress counter while eating, standing still and in the air
    private void gappleTest(Minecraft mc) {
        wtf.moonlight.module.impl.combat.AutoGapple[] g = new wtf.moonlight.module.impl.combat.AutoGapple[1];
        Runnable watch = () -> {
            try {
                java.lang.reflect.Field f = wtf.moonlight.module.impl.combat.AutoGapple.class.getDeclaredField("movingPackets");
                f.setAccessible(true);
                java.lang.reflect.Field e = wtf.moonlight.module.impl.combat.AutoGapple.class.getDeclaredField("eating");
                e.setAccessible(true);
                java.lang.reflect.Field q = wtf.moonlight.module.impl.combat.AutoGapple.class.getDeclaredField("packets");
                q.setAccessible(true);
                log("gap t=" + mc.player.tickCount + " moving=" + f.getInt(g[0]) + " eating=" + e.getBoolean(g[0]) + " queue=" + ((java.util.Collection<?>) q.get(g[0])).size()
                    + " hp=" + mc.player.getHealth() + " y=" + String.format("%.3f", mc.player.getY()) + " yaw=" + String.format("%.1f", mc.player.getYRot()) + " ground=" + mc.player.onGround());
            } catch (ReflectiveOperationException ex) {
                log("gap reflect " + ex);
            }
        };
        this.steps.add(new Step("gap-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("clear");
            cmd("gamemode survival");
            cmd("effect clear @s");
            cmd("tp @s 0.5 201 0.5 0 20");
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            cmd("item replace entity @s hotbar.2 with minecraft:golden_apple 16");
            mc.player.getInventory().setSelectedSlot(0);
        }, () -> false));
        this.steps.add(new Step("gap-hurt", 20, () -> cmd("damage @s 12 minecraft:generic"), () -> false));
        this.steps.add(new Step("gap-on", 1, () -> {
            g[0] = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.AutoGapple.class);
            this.enable("AutoGapple", true);
        }, () -> true));
        this.steps.add(new Step("gap-stand", 80, () -> {
        }, () -> {
            watch.run();
            return false;
        }));
        this.steps.add(new Step("gap-hurt2", 20, () -> cmd("damage @s 10 minecraft:generic"), () -> false));
        this.steps.add(new Step("gap-air", 120, () -> {
            for (wtf.moonlight.module.values.Value v : g[0].getValues()) {
                if (v.getName().equals("Lag When In Air")) ((wtf.moonlight.module.values.impl.BoolValue) v).set(true);
            }
            mc.player.jumpFromGround();
        }, () -> {
            watch.run();
            if (mc.player.onGround() && mc.player.tickCount % 12 == 0) mc.player.jumpFromGround();
            return false;
        }));
    }

    // ---- Misc > Debug: every entry finds its module option, and off restores it
    private void debugTest(Minecraft mc) {
        String[][] opts = {{"AutoGapple", "Debug"}, {"ArmorBreaker", "Debug"}, {"ArmorBreaker", "Trace Log"}, {"Velocity", "Grim Debug"},
            {"InvManager", "Debug"}, {"ChestStealer", "Debug"}, {"Clutch", "Debug"}, {"AutoProjectile", "Predict Log"},
            {"Spammer", "Debug"}};
        Runnable dump = () -> {
            StringBuilder sb = new StringBuilder();
            for (String[] o : opts) {
                Module m = Client.INSTANCE.getModuleManager().getModule(o[0]);
                String val = "NOMODULE";
                if (m != null) {
                    val = "NOOPT";
                    for (wtf.moonlight.module.values.Value v : m.getValues()) {
                        if (v.getName().equals(o[1]) && v instanceof wtf.moonlight.module.values.impl.BoolValue b) val = String.valueOf(b.get());
                    }
                }
                sb.append(o[0]).append('.').append(o[1]).append('=').append(val).append(' ');
            }
            wtf.moonlight.module.impl.misc.AutoPlay ap = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.misc.AutoPlay.class);
            sb.append("AutoPlay=").append(ap.debugValue().get()).append(" scaffoldTrace=").append(wtf.moonlight.module.impl.movement.Scaffold.liveTrace);
            log("debug " + sb);
        };
        this.steps.add(new Step("dbg-setup", 20, () -> this.arena(mc), () -> false));
        this.steps.add(new Step("dbg-before", 1, dump, () -> true));
        this.steps.add(new Step("dbg-on", 5, () -> this.enable("Debug", true), () -> false));
        this.steps.add(new Step("dbg-onshot", 1, dump, () -> true));
        this.steps.add(new Step("dbg-off", 5, () -> this.enable("Debug", false), () -> false));
        this.steps.add(new Step("dbg-after", 1, dump, () -> true));
    }

    // ---- InvManager: drop junk, equip armor, sort (Debug on, [InvDbg] lines)
    private void invTest(Minecraft mc) {
        Runnable dump = () -> {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 41; i++) {
                net.minecraft.world.item.ItemStack st = mc.player.getInventory().getItem(i);
                if (!st.isEmpty()) sb.append(i).append('=').append(st.getHoverName().getString()).append('x').append(st.getCount()).append(' ');
            }
            log("inv " + sb);
        };
        this.steps.add(new Step("inv-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("clear");
            cmd("gamemode survival");
            cmd("tp @s 0.5 201 0.5 0 20");
            cmd("item replace entity @s hotbar.0 with minecraft:stone_sword");
            cmd("item replace entity @s inventory.0 with minecraft:diamond_sword");
            cmd("item replace entity @s inventory.1 with minecraft:rotten_flesh 12");
            cmd("item replace entity @s inventory.2 with minecraft:wheat_seeds 5");
            cmd("item replace entity @s inventory.3 with minecraft:iron_chestplate");
            cmd("item replace entity @s inventory.4 with minecraft:iron_helmet");
            cmd("item replace entity @s inventory.5 with minecraft:golden_apple 3");
            cmd("item replace entity @s inventory.6 with minecraft:flint 2");
        }, () -> false));
        this.steps.add(new Step("inv-before", 1, dump, () -> true));
        this.steps.add(new Step("inv-on", 120, () -> {
            Module m = Client.INSTANCE.getModuleManager().getModule("InvManager");
            for (wtf.moonlight.module.values.Value v : m.getValues()) {
                if (v.getName().equals("Debug")) ((wtf.moonlight.module.values.impl.BoolValue) v).set(true);
            }
            this.enable("InvManager", true);
        }, () -> false));
        this.steps.add(new Step("inv-after", 1, dump, () -> true));
    }

    // ---- Camera module: third person distance / animation / aspect / no fov
    private void cameraTest(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.module.impl.visual.Camera> camS = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Camera.class);
        Runnable report = () -> {
            net.minecraft.client.Camera c = mc.gameRenderer.mainCamera();
            log("camera on=" + camS.get().isEnabled() + " type=" + mc.options.getCameraType() + " detached=" + c.isDetached()
                + " dist=" + String.format("%.2f", c.position().distanceTo(mc.player.getEyePosition()))
                + " yaw=" + String.format("%.1f", c.yRot()) + " fov=" + String.format("%.1f", c.getFov()));
        };
        this.steps.add(new Step("cam-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 0 20");
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }, () -> false));
        this.steps.add(new Step("cam-off", 1, report, () -> true));
        this.steps.add(new Step("cam-on", 2, () -> {
            wtf.moonlight.module.impl.visual.Camera cam = camS.get();
            cam.setting.set("Third Person Distance", true);
            cam.cameraDistance.setValue(8.0F);
            this.enable("Camera", true);
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        }, () -> false));
        this.steps.add(new Step("cam-mid", 1, () -> { report.run(); this.shot(mc, "camera-anim"); }, () -> true));
        this.steps.add(new Step("cam-wait", 40, () -> {
        }, () -> false));
        this.steps.add(new Step("cam-back", 1, () -> { report.run(); this.shot(mc, "camera-back"); }, () -> true));
        this.steps.add(new Step("cam-front", 40, () -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT), () -> false));
        this.steps.add(new Step("cam-frontshot", 1, () -> { report.run(); this.shot(mc, "camera-front"); }, () -> true));
        this.steps.add(new Step("cam-first", 3, () -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON), () -> false));
        this.steps.add(new Step("cam-flyin", 1, report, () -> true));
        this.steps.add(new Step("cam-fov", 30, () -> {
            wtf.moonlight.module.impl.visual.Camera cam = camS.get();
            cam.noFovValue.set(true);
            cam.fovValue.setValue(0.5F);
            cam.aspectRatio.set(true);
            cam.aspectValue.setValue(3.0F);
        }, () -> false));
        this.steps.add(new Step("cam-fovshot", 1, () -> { report.run(); this.shot(mc, "camera-fov-aspect"); }, () -> true));
    }

    // ---- head-top offset over time (NameTags / ChinaHat lift above accessories)
    private void accTop(Minecraft mc) {
        this.steps.add(new Step("at-on", 60, () -> {
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 0 0");
            Client.INSTANCE.getConfigManager().loadConfig(new wtf.moonlight.config.impl.ModuleConfig("维普云"));
            this.enable("ClickGUI", false);
            mc.gui.setScreen(null);
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        }, () -> false));
        this.steps.add(new Step("at-watch", 200, () -> {
        }, () -> {
            if (mc.player.tickCount % 10 == 0) {
                log("acctop t=" + mc.player.tickCount + " extraTop=" + String.format("%.3f", wtf.moonlight.accessory.AccessoryHooks.extraTop(mc.player))
                    + " petTop=" + String.format("%.3f", wtf.moonlight.accessory.AccessoryHooks.debugPetTop()));
            }
            if (mc.player.tickCount % 100 == 0) {
                this.shot(mc, "acctop-" + mc.player.tickCount);
            }
            return false;
        }));
    }

    // ---- ClickGUI previews: one screenshot per Visual module preview
    private static final String[] PREVIEW_MODULES = {"ESP2D", "GlowESP", "NameTags", "ChinaHat", "Chams", "TargetESP", "JumpCircles",
        "Breadcrumbs", "HitParticles", "HitBubbles", "DamageParticles", "DeadEffect", "Trajectories", "ChestESP", "ItemESP",
        "EnchantGlint", "Animations", "MotionBlur", "TargetHUD"};

    private void previews(Minecraft mc) {
        // accessories + head-top visuals in third person (heights above the head, layer actually drawn)
        this.steps.add(new Step("acc-on", 160, () -> {
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 0 0");
            for (String n : new String[]{"Headwear", "Wings", "Pet", "Cape", "ChinaHat", "NameTags"}) {
                this.enable(n, true);
            }
            var mm = Client.INSTANCE.getModuleManager();
            mm.getModule(wtf.moonlight.module.impl.accessories.Headwear.class).item.select("baby_warden_hat");
            mm.getModule(wtf.moonlight.module.impl.accessories.Wings.class).item.select("steampunk");
            for (var v : mm.getModule("Pet").getValues()) {
                if (v instanceof wtf.moonlight.module.values.impl.CatalogValue c) c.select("5795");
            }
            for (var v : mm.getModule("Cape").getValues()) {
                if (v instanceof wtf.moonlight.module.values.impl.CatalogValue c) c.select("6253");
            }
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        }, () -> false));
        this.steps.add(new Step("acc-shot", 1, () -> {
            log("extraTop=" + wtf.moonlight.accessory.AccessoryHooks.extraTop(mc.player)
                + " hat=" + Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.accessories.Headwear.class).modelPath()
                + " wings=" + Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.accessories.Wings.class).modelPath());
            this.shot(mc, "accessories");
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }, () -> true));
        this.steps.add(new Step("pv-arena", 40, () -> {
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 0 0");
        }, () -> false));
        this.steps.add(new Step("pv-open", 40, () -> this.enable("ClickGUI", true), () -> false));
        for (String name : PREVIEW_MODULES) {
            this.steps.add(new Step("pv-" + name, 50, () -> {
                Module m = Client.INSTANCE.getModuleManager().getModule(name);
                if (m == null) {
                    log("preview module not found: " + name);
                    return;
                }
                Client.INSTANCE.getDropdownGUI().reveal(m);
            }, () -> false));
            this.steps.add(new Step("pv-shot-" + name, 1, () -> {
                this.shot(mc, "preview-" + name);
                var t = name.equals("GlowESP") ? wtf.moonlight.gui.click.dropdown.modules.preview.SceneComposite.lastGlow
                    : wtf.moonlight.gui.click.dropdown.modules.preview.Scene.debugTarget();
                if (t != null && (name.equals("GlowESP") || name.equals("JumpCircles"))) {
                    Screenshot.grab(this.out, "scene-" + name + ".png", t, 1, c -> {
                    });
                }
            }, () -> true));
        }
    }

    // ---- GUI: HUD in world, ClickGUI open

    private void gui(Minecraft mc) {
        this.steps.add(new Step("gui-hud", 40, () -> {
            // default HUD as a fresh install shows it (the combat tests switched everything off)
            for (Module m : this.startEnabled) {
                m.setEnabled(true);
            }
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 0 0");
        }, () -> false));
        this.steps.add(new Step("gui-hudshot", 1, () -> this.shot(mc, "hud"), () -> true));
        this.steps.add(new Step("gui-click", 40, () -> this.enable("ClickGUI", true), () -> false));
        this.steps.add(new Step("gui-clickshot", 1, () -> {
            log("ClickGUI screen: " + (mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getName()));
            this.shot(mc, "clickgui");
            mc.gui.setScreen(null);
        }, () -> true));
    }

    // ---- helpers

    private void tick(Minecraft mc) {
        if (this.index >= this.steps.size()) {
            return;
        }
        Step step = this.steps.get(this.index);
        if (this.waited == 0) {
            try {
                step.action.run();
            } catch (Throwable t) {
                log("step " + step.name + " threw " + t);
                t.printStackTrace();
            }
        }
        this.waited++;
        boolean done;
        try {
            done = this.waited > 1 && step.done.getAsBoolean();
        } catch (Throwable t) {
            done = false;
        }
        if (done || this.waited >= step.maxTicks) {
            if (!done && step.maxTicks > 1 && step.name.startsWith("wait") || !done && step.name.equals("join") || !done && step.name.equals("ka-find")) {
                log("step " + step.name + " timed out");
            }
            this.index++;
            this.waited = 0;
        }
    }

    private void arena(Minecraft mc) {
        cmd("fill -20 200 -20 20 205 20 minecraft:air");
        cmd("fill -20 200 -20 20 200 20 minecraft:stone");
    }

    private UUID findTagged(Minecraft mc) {
        ServerLevel level = mc.getSingleplayerServer() == null ? null : mc.getSingleplayerServer().overworld();
        if (level == null) {
            return null;
        }
        for (Entity e : level.getAllEntities()) {
            if (e.entityTags().contains("edtarget")) {
                return e.getUUID();
            }
        }
        return null;
    }

    private LivingEntity serverEntity(Minecraft mc) {
        if (this.target == null || mc.getSingleplayerServer() == null) {
            return null;
        }
        Entity e = mc.getSingleplayerServer().overworld().getEntity(this.target);
        return e instanceof LivingEntity l && l.isAlive() ? l : null;
    }

    private void disableAll() {
        for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
            // modules on by default stay on (SilentView Fix Aim feeds the silent rotation to the crosshair, like a fresh install)
            if (m.isEnabled() && !this.startEnabled.contains(m)) {
                m.setEnabled(false);
            }
        }
    }

    private void enable(String name, boolean on) {
        Module m = Client.INSTANCE.getModuleManager().getModule(name);
        if (m == null) {
            log("module not found: " + name);
            return;
        }
        m.setEnabled(on);
    }

    private void setMode(String module, String value, String mode) {
        Module m = Client.INSTANCE.getModuleManager().getModule(module);
        if (m == null) {
            return;
        }
        for (var v : m.getValues()) {
            if (v.getName().equals(value) && v instanceof wtf.moonlight.module.values.impl.ListValue list) {
                list.setValue(mode);
            }
        }
    }

    private void shot(Minecraft mc, String name) {
        Screenshot.grab(this.out, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> {
        });
    }

    private static void cmd(String command) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.connection.sendCommand(command);
        }
    }

    private void log(String line) {
        System.out.println("[EdTest] " + line);
        try {
            Files.writeString(new File(this.out, "result.txt").toPath(), line + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }
}
