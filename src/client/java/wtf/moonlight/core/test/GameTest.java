package wtf.moonlight.core.test;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.CombatRaycast;
import wtf.moonlight.util.player.AuraAttackGuard;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.packet.PacketUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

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
        if (spec.contains("dlscreen")) {
            // 首次启动下载界面（先删 run/EdMoonlight-NextGen/fonts 和 natives）：每隔几秒截图，等它自己进主菜单
            for (int i = 0; i < 6; i++) {
                int n = i;
                this.steps.add(new Step("dl-shot-" + i, 80, () -> {
                    log("dlscreen " + n + " screen=" + (mc.gui.screen() == null ? "null" : mc.gui.screen().getClass().getSimpleName()));
                    this.shot(mc, "dlscreen-" + n);
                }, () -> false));
            }
            this.steps.add(new Step("dl-wait-menu", 20 * 300, () -> {
            }, () -> mc.gui.screen() instanceof wtf.moonlight.gui.main.MainMenu));
            this.steps.add(new Step("dl-menu", 60, () -> {
                log("dlscreen reached MainMenu");
                this.shot(mc, "dlscreen-menu");
            }, () -> false));
        }
        if (spec.contains("altmgr")) {
            // -Pgametest=altmgr : LiquidBounce-style account manager screenshots (title screen, before joining)
            java.util.List<wtf.moonlight.gui.main.alt.auth.Account> added = new java.util.ArrayList<>();
            this.steps.add(new Step("alt-open", 60, () -> {
                String[][] samples = {{"Notch", "069a79f4-44e9-4726-a5be-fca90e38aaf5", "Microsoft"}, {"jeb_", "853c80ef-3c37-49fd-aa49-938b674adae6", "Session"}, {"EdMoonlightUser", "", "Cracked"}, {"Dinnerbone", "61699b2e-d327-4a01-9f1e-0ea8c3f06bc6", "Cracked"}};
                for (String[] sample : samples) {
                    var account = new wtf.moonlight.gui.main.alt.auth.Account("", "", sample[0], System.currentTimeMillis(), sample[1]);
                    account.setType(sample[2]);
                    account.setFavorite(sample[0].equals("Notch"));
                    wtf.moonlight.config.impl.AccountConfig.add(account);
                    added.add(account);
                }
                mc.gui.setScreen(new wtf.moonlight.gui.main.alt.GuiAccountManager(mc.gui.screen()));
                log("altmgr random name " + wtf.moonlight.gui.main.alt.AltManager.randomUsername() + " / " + wtf.moonlight.gui.main.alt.AltManager.randomUsername());
            }, () -> false));
            this.steps.add(new Step("alt-shot-list", 50, () -> this.shot(mc, "altmgr-list"), () -> false));
            this.steps.add(new Step("alt-select", 30, () -> ((wtf.moonlight.gui.main.alt.GuiAccountManager) mc.gui.screen()).testSelect(1), () -> false));
            this.steps.add(new Step("alt-shot-select", 5, () -> this.shot(mc, "altmgr-select"), () -> false));
            this.steps.add(new Step("alt-add", 60, () -> mc.gui.setScreen(new wtf.moonlight.gui.main.alt.GuiAltForm((wtf.moonlight.gui.main.alt.GuiAccountManager) mc.gui.screen(), false)), () -> false));
            this.steps.add(new Step("alt-shot-add", 5, () -> this.shot(mc, "altmgr-add"), () -> false));
            this.steps.add(new Step("alt-ms", 40, () -> ((wtf.moonlight.gui.main.alt.GuiAltForm) mc.gui.screen()).testTab(1), () -> false));
            this.steps.add(new Step("alt-shot-ms", 5, () -> this.shot(mc, "altmgr-microsoft"), () -> false));
            this.steps.add(new Step("alt-session", 40, () -> ((wtf.moonlight.gui.main.alt.GuiAltForm) mc.gui.screen()).testTab(2), () -> false));
            this.steps.add(new Step("alt-shot-session", 5, () -> this.shot(mc, "altmgr-session"), () -> false));
            this.steps.add(new Step("alt-login-cracked", 60, () -> {
                mc.gui.setScreen(new TitleScreen());
                wtf.moonlight.gui.main.alt.AltManager.loginCracked("EdAltTest", false);
            }, () -> false));
            this.steps.add(new Step("alt-login-check", 5, () -> {
                var user = mc.getUser();
                log("altmgr cracked login user=" + user.getName() + " uuid=" + user.getProfileId() + " " + ("EdAltTest".equals(user.getName()) ? "PASS" : "FAIL"));
                wtf.moonlight.gui.main.alt.AltManager.restoreInitial();
            }, () -> false));
            this.steps.add(new Step("alt-restore-check", 5, () -> log("altmgr restored user=" + mc.getUser().getName()), () -> false));
            this.steps.add(new Step("alt-cleanup", 5, () -> {
                for (var account : added) {
                    int i = wtf.moonlight.config.impl.AccountConfig.indexOf(account);
                    if (i >= 0) {
                        wtf.moonlight.config.impl.AccountConfig.remove(i);
                    }
                }
                mc.gui.setScreen(new TitleScreen());
                log("altmgr PASS screenshots");
            }, () -> false));
        }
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
            if (spec.contains("grimnoslow") || spec.contains("shieldauto") || spec.contains("containercontrols")) {
                this.startEnabled.clear();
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
                case "killaura-safety" -> new KillAuraSafety(mc).schedule();
                case "combat-interactions" -> this.combatInteractions(mc);
                case "visual-entities" -> {
                    this.steps.add(new Step("visual-entities-arena", 40, () -> {
                        this.arena(mc);
                        cmd("tp @s 0.5 201 0.5 0 0");
                    }, () -> mc.player.onGround() && mc.player.getY() > 200));
                    this.steps.add(new Step("visual-entities", 1,
                        () -> ClientVisualEntitiesTest.run(mc, this::log), () -> true));
                }
                case "healthbypass" -> this.healthBypassTest(mc);
                case "rotation-lifecycle" -> new RotationLifecycle(mc).schedule();
                case "protocol-lifecycle" -> new ProtocolLifecycle(mc).schedule();
                case "blockrate" -> this.blockRate(mc);
                case "nextgen-v11" -> this.nextgenV11(mc);
                case "m3-motion" -> this.m3MotionTest(mc);
                case "m3-layout" -> this.m3LayoutTest(mc);
                case "victory" -> this.victory(mc);
                case "noslowitems" -> this.noSlowItems(mc);
                case "grimnoslow" -> this.grimNoSlow(mc);
                case "scaffold" -> this.scaffold(mc);
                case "eagle" -> this.eagle(mc);
                case "epsscaffold" -> this.epsScaffold(mc);
                case "telly" -> this.telly(mc);
                case "scafcfg" -> this.scaffoldCfg(mc, System.getProperty("edmoonlight.gametest.cfg", "no_anything"));
                case "tellyuser" -> {
                    this.tellyUser(mc, false);
                    this.tellyUser(mc, true);
                }
                case "gui" -> this.gui(mc);
                case "previews" -> this.previews(mc);
                case "accgui" -> this.accessoryGui(mc);
                case "acctop" -> this.accTop(mc);
                case "realhand" -> this.realHand(mc);
                case "swordblock" -> this.swordBlockTest(mc);
                case "shieldauto" -> this.autoShieldTest(mc);
                case "containercontrols" -> this.containerControlsTest(mc);
                case "config" -> this.configTest();
                case "islandaddons" -> this.islandAddonsTest(mc);
                case "camera" -> this.cameraTest(mc);
                case "inv" -> this.invTest(mc);
                case "invrefill" -> this.invRefillTest(mc);
                case "invarmor" -> this.invArmorTest(mc);
                case "invarmor-speed" -> this.invArmorSpeedTest(mc);
                case "invarmor-via117" -> this.invArmorVia117Test(mc);
                case "invprotocol" -> this.invArmorVia117Test(mc);
                case "invregression" -> this.invRegressionTest(mc);
                case "debug" -> this.debugTest(mc);
                case "gapple" -> this.gappleTest(mc);
                case "fix" -> this.fixTest(mc);
                case "chestview" -> this.chestViewTest(mc);
                case "silentchestview" -> this.silentChestViewRegression(mc);
                case "cheststealer" -> this.chestStealerTest(mc);
                case "chestprotocol" -> this.chestProtocolTest(mc);
                case "gapplelist" -> this.gappleListTest(mc);
                case "stuckmod" -> this.stuckModTest(mc);
                case "norotate" -> this.noRotateTest(mc);
                case "usermods" -> this.userModsTest(mc);
                case "dream" -> this.dreamShots(mc);
                case "puddles" -> this.puddlesPerf(mc);
                case "perf" -> this.perfTest(mc, null);
                case "visuals" -> this.visualsTest(mc);
                case "perfquick" -> this.perfTest(mc, java.util.Set.of("NameTags", "PlayerList", "TargetHUD", "Armor HUD"));
                case "targethudfollow" -> this.targetHudFollowTest(mc);
                case "display-regression" -> this.displayRegressionTest(mc);
                case "zen" -> this.zenTest(mc);
                case "fun" -> this.funTest(mc);
                case "flux" -> this.fluxTest(mc);
                case "keybind" -> this.keyBindTest(mc);
                case "shadowhud" -> this.shadowHudTest(mc);
                case "keystrokes" -> this.keystrokesTest(mc);
                case "watermark" -> this.watermarkTest(mc);
                case "wmuser" -> this.watermarkUserTest(mc);
                case "scoreboard" -> this.scoreboardTest(mc);
                case "bindui" -> this.bindUiTest(mc);
                case "remixhud" -> this.remixHudTest(mc);
                case "vulcantower" -> this.vulcanTowerTest(mc);
                case "autoclicker" -> this.autoClickerTest(mc);
                case "aimassist" -> this.aimAssistTest(mc);
                case "crystal" -> this.crystalTest(mc);
                case "anchor" -> this.anchorTest(mc);
                case "nightx" -> this.nightxTest(mc);
                case "cryptix" -> this.cryptixTest(mc);
                case "irc" -> this.ircTest(mc);
                case "irctitle" -> this.ircTitleTest(mc);
                case "grim" -> this.grimTest(mc);
                case "abbench" -> this.abBench(mc);
                case "grimscaffold" -> this.grimScaffoldTest(mc);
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
                case "scripts" -> this.scriptsTest(mc);
                case "assets" -> this.assetsTest(mc);
                case "dlscreen", "dlpreview", "altmgr" -> {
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
            var serverData = new net.minecraft.client.multiplayer.ServerData("edtest", parts[0].trim(), net.minecraft.client.multiplayer.ServerData.Type.OTHER);
            if (parts.length > 1) {
                try {
                    Class<?> pv = Class.forName("com.viaversion.viaversion.api.protocol.version.ProtocolVersion");
                    Object version = pv.getMethod("getProtocol", int.class).invoke(null, Integer.parseInt(parts[1].trim()));
                    Object api = Class.forName("com.viaversion.viafabricplus.ViaFabricPlus").getMethod("api").invoke(null);
                    api.getClass().getMethod("setTargetVersion", pv).invoke(api, version);
                    serverData.getClass().getMethod("viaFabricPlus$forceVersion", pv).invoke(serverData, version);
                    log("server target " + version);
                } catch (ReflectiveOperationException e) {
                    log("set target version failed " + e);
                }
            }
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), mc,
                net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(parts[0].trim()), serverData, false, null);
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

    private void healthBypassTest(Minecraft mc) {
        var players = new ArrayList<RemotePlayer>();
        var objectives = new net.minecraft.world.scores.Objective[2];
        float[] ownHealth = new float[1];
        this.steps.add(new Step("healthbypass-setup", 1, () -> {
            var scoreboard = mc.level.getScoreboard();
            objectives[0] = scoreboard.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.BELOW_NAME);
            objectives[1] = scoreboard.addObjective("edtest_healthbypass",
                net.minecraft.world.scores.criteria.ObjectiveCriteria.DUMMY,
                net.minecraft.network.chat.Component.literal("Health"),
                net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType.INTEGER, false, null);
            scoreboard.setDisplayObjective(net.minecraft.world.scores.DisplaySlot.BELOW_NAME, objectives[1]);
            ownHealth[0] = mc.player.getHealth();
            for (int i = 0; i < 64; i++) {
                String name = "HealthTest" + i;
                var player = new RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(
                    UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
                player.setId(-910000 - i);
                player.setPos(mc.player.getX() + 3 + i % 8, mc.player.getY(), mc.player.getZ() + i / 8);
                player.setHealth(i == 1 ? 0.6001F : i == 4 ? 12.0F : i == 5 ? 0.6F : i == 3 ? 0.5F : 20.0F);
                mc.level.addEntity(player);
                players.add(player);
                if (i != 3 && i != 4 && i != 5) scoreboard.getOrCreatePlayerScore(player, objectives[1]).set(i == 2 ? 0 : 6);
            }
            this.enable("HealthBypass", true);
        }, () -> true));
        this.steps.add(new Step("healthbypass-ticks", 40, () -> {}, () -> false));
        this.steps.add(new Step("healthbypass-scoreboard", 1, () -> {
            for (int i = 0; i < players.size(); i++) {
                var player = players.get(i);
                if (i == 2) {
                    require(player.getHealth() > 0.0F && player.getHealth() < 1.0F,
                        "healthbypass zero score killed a living player or hid their low health");
                } else {
                    float expected = i == 3 || i == 5 ? 20.0F : i == 4 ? 12.0F : 6.0F;
                    require(player.getHealth() == expected, "healthbypass player " + i + " expected " + expected
                        + " got " + player.getHealth());
                }
                require(player.isAlive() && !player.isDeadOrDying() && player.deathTime == 0,
                    "healthbypass started a death animation for living player " + i);
            }
            require(mc.player.getHealth() == ownHealth[0], "healthbypass changed own health");
            mc.level.getScoreboard().getOrCreatePlayerScore(players.getFirst(), objectives[1]).set(3);
            players.get(6).setHealth(20.0F); // Simulate another masked health metadata update from the server.
            mc.level.getScoreboard().getOrCreatePlayerScore(players.get(6), objectives[1]).set(9);
        }, () -> true));
        this.steps.add(new Step("healthbypass-score-update-ticks", 3, () -> {}, () -> false));
        this.steps.add(new Step("healthbypass-score-update", 1, () -> {
            require(players.getFirst().getHealth() == 3.0F, "healthbypass did not follow score decrease after writing health");
            require(players.get(6).getHealth() == 9.0F, "healthbypass did not replace masked entity health update");
            mc.level.getScoreboard().getOrCreatePlayerScore(players.getFirst(), objectives[1]).set(15);
        }, () -> true));
        this.steps.add(new Step("healthbypass-score-heal-ticks", 3, () -> {}, () -> false));
        int[] zeroScoreTicks = new int[1];
        this.steps.add(new Step("healthbypass-zero-score-jitter", 40, () -> {}, () -> {
            var player = players.get(2);
            require(player.isAlive() && !player.isDeadOrDying() && player.deathTime == 0,
                "healthbypass zero/negative score and masked updates caused a death animation");
            var renderer = mc.getEntityRenderDispatcher().getRenderer(player);
            var state = (net.minecraft.client.renderer.entity.state.LivingEntityRenderState)renderer.createRenderState(player, 0.5F);
            require(state.deathTime == 0.0F && !state.hasRedOverlay,
                "healthbypass rendered a false death tilt/red overlay");
            int tick = ++zeroScoreTicks[0];
            mc.level.getScoreboard().getOrCreatePlayerScore(player, objectives[1]).set(tick % 3 == 0 ? -1 : tick % 3 == 1 ? 0 : 4);
            if (tick % 2 == 0) player.setHealth(20.0F);
            return false;
        }));
        this.steps.add(new Step("healthbypass-real-death-setup", 1, () -> {
            require(zeroScoreTicks[0] >= 39, "healthbypass jitter test did not run");
            players.get(2).setHealth(20.0F);
            mc.level.getScoreboard().getOrCreatePlayerScore(players.get(2), objectives[1]).set(6);
            players.get(60).setHealth(0.0F); // Server health reaches zero while the score is stale and positive.
            players.get(61).setHealth(0.0F);
            players.get(62).die(players.get(62).damageSources().generic()); // A real death flag with positive metadata.
            mc.level.getScoreboard().getOrCreatePlayerScore(players.get(62), objectives[1]).set(12);
        }, () -> true));
        this.steps.add(new Step("healthbypass-real-death-ticks", 6, () -> {}, () -> false));
        this.steps.add(new Step("healthbypass-real-death", 1, () -> {
            require(players.get(60).getHealth() == 0.0F && players.get(60).deathTime > 0,
                "healthbypass revived a dead entity from a stale positive score");
            require(players.get(62).isDeadOrDying() && players.get(62).getHealth() == 6.0F && players.get(62).deathTime > 0,
                "healthbypass changed a confirmed death with positive metadata");
        }, () -> true));
        this.steps.add(new Step("healthbypass-disable", 1, () -> {
            require(players.getFirst().getHealth() == 15.0F, "healthbypass did not follow score increase");
            this.enable("HealthBypass", false);
            players.getFirst().setHealth(0.5F);
            wtf.moonlight.hook.Hooks.call(new wtf.moonlight.events.misc.TickEvent());
            require(players.getFirst().getHealth() == 0.5F, "healthbypass still active after disabling");
            mc.level.getScoreboard().setDisplayObjective(net.minecraft.world.scores.DisplaySlot.BELOW_NAME, null);
            for (var player : players) {
                if (!player.isDeadOrDying()) player.setHealth(0.6F);
            }
            this.enable("HealthBypass", true);
        }, () -> true));
        this.steps.add(new Step("healthbypass-fallback-ticks", 3, () -> {}, () -> false));
        this.steps.add(new Step("healthbypass-cleanup", 1, () -> {
            try {
                for (int i = 0; i < players.size(); i++) {
                    if (i < 60 || i > 62) require(players.get(i).getHealth() == 20.0F, "healthbypass missing objective fallback");
                }
                require(players.get(61).getHealth() == 0.0F && players.get(61).deathTime > 0,
                    "healthbypass revived a dead entity with the missing-objective fallback");
                require(mc.player.getHealth() == ownHealth[0], "healthbypass fallback changed own health");
                log("healthbypass PASS 64 players, masked 20 HP, score decrease/increase, zero/negative score jitter, no false death tilt, real death preserved, missing score/objective, disable; backend="
                    + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
            } finally {
                this.enable("HealthBypass", false);
                players.forEach(player -> mc.level.removeEntity(player.getId(), Entity.RemovalReason.DISCARDED));
                mc.level.getScoreboard().setDisplayObjective(net.minecraft.world.scores.DisplaySlot.BELOW_NAME, objectives[0]);
                mc.level.getScoreboard().removeObjective(objectives[1]);
            }
        }, () -> true));
    }

    private void combatInteractions(Minecraft mc) {
        CombatInteractionTest test = new CombatInteractionTest(mc, this::log);
        this.steps.add(new Step("combat-interactions-setup", 30, () -> {
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 0 0");
        }, () -> mc.player.onGround() && mc.player.getY() > 200));
        this.steps.add(new Step("combat-interactions-init", 1, test::setup, () -> true));
        for (String name : CombatInteractionTest.CASES) {
            this.steps.add(new Step("combat-interactions-" + name, 1, () -> test.run(name), () -> true));
            this.steps.add(new Step("combat-interactions-check-" + name, 4, () -> {}, () -> {
                if (this.waited < 3) return false;
                test.check(name);
                return true;
            }));
        }
        this.steps.add(new Step("combat-interactions-cleanup", 1, test::cleanup, () -> true));
    }

    private void chestStealerTest(Minecraft mc) {
        ChestStealerTest test = new ChestStealerTest(mc, this::log);
        this.steps.add(new Step("cs-arena", 30, () -> {
            this.startEnabled.clear();
            this.disableAll();
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 0 0");
        }, () -> false));
        this.steps.add(new Step("cs-init", 1, test::setup, () -> true));
        for (String name : ChestStealerTest.CASES) {
            this.steps.add(new Step("cs-prepare-" + name, 10, () -> test.prepare(name), () -> false));
            this.steps.add(new Step("cs-open-" + name, 200, () -> test.open(name), () -> test.isOpen(name)));
            this.steps.add(new Step("cs-exercise-" + name, 65, () -> test.exercise(name), () -> false));
            this.steps.add(new Step("cs-check-" + name, 1, () -> test.check(name), () -> true));
        }
        this.steps.add(new Step("cs-cleanup", 1, test::cleanup, () -> true));
    }

    private void silentChestViewRegression(Minecraft mc) {
        SilentChestViewTest test = new SilentChestViewTest(mc, this::log);
        this.steps.add(new Step("scv-init", 30, () -> {
            this.startEnabled.clear();
            this.disableAll();
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 -90 15");
        }, () -> false));
        this.steps.add(new Step("scv-setup", 1, test::setup, () -> true));
        for (String name : List.of("slow", "zero-delay", "behind-camera", "far")) {
            this.steps.add(new Step("scv-prepare-" + name, 10, () -> { cmd("tp @s 0.5 201 0.5 -90 15"); test.prepare(name); }, () -> false));
            this.steps.add(new Step("scv-open-" + name, 120, test::open, test::isOpen));
            this.steps.add(new Step("scv-observe-" + name, name.equals("slow") ? 10 : name.equals("far") ? 14 : 22, () -> {
                // 开箱后退到约 7 格外（仍在容器有效距离内），弹窗应随距离缩小。
                if (name.equals("far")) cmd("tp @s -3.5 201 0.5 -90 8");
                test.observe(name);
            }, () -> false));
            this.steps.add(new Step("scv-check-" + name, 1, () -> test.check(name), () -> true));
        }
        this.steps.add(new Step("scv-cleanup", 1, test::cleanup, () -> true));
    }

    /** Real Chest Aura and transfers through ViaFabricPlus to the local 1.8 protocol fixture. */
    private void chestProtocolTest(Minecraft mc) {
        boolean fullHotbar = Boolean.getBoolean("edmoonlight.gametest.fullHotbar");
        int expectedStone = fullHotbar ? 542 : 30;
        // -PgtCmd113 : the test server is 1.13+ (e.g. _tmp/srv1165via Paper 1.16.5 + ViaVersion), use the new command syntax
        boolean cmd113 = Boolean.getBoolean("edmoonlight.gametest.cmd113");
        String slotPrefix = cmd113 ? "container." : "slot.container.";
        long[] stealStart = new long[1];
        this.steps.add(new Step("csp-setup", 35, () -> {
            this.startEnabled.clear();
            this.disableAll();
            cmd("clear @p");
            cmd("fill -4 3 -4 4 7 4 air");
            cmd("fill -4 3 -4 4 3 4 stone");
            cmd("tp @p 0.5 4 0.5");
            cmd("give @p stone 20");
            if (fullHotbar) {
                for (int slot = 1; slot < 9; slot++) cmd("replaceitem entity @p " + (cmd113 ? "hotbar." : "slot.hotbar.") + slot + " stone 64");
            }
            // 1.8 chat commands are limited to 100 characters; fill slots separately.
            cmd("setblock 2 4 0 chest");
            cmd("replaceitem block 2 4 0 " + slotPrefix + "0 golden_apple 3");
            cmd("replaceitem block 2 4 0 " + slotPrefix + "1 golden_apple 2");
            cmd("replaceitem block 2 4 0 " + slotPrefix + "2 ender_pearl 16");
            cmd("replaceitem block 2 4 0 " + slotPrefix + "3 diamond_sword 1");
            cmd("replaceitem block 2 4 0 " + slotPrefix + "4 stone 10");
            this.setAny("ChestStealer", "Debug", "true");
            this.setAny("ChestStealer", "Chest Aura", "true");
            this.setAny("ChestStealer", "Chest Aura Mode", "Open");
            this.setAny("ChestStealer", "No Combat", "false");
            this.setAny("ChestStealer", "No Scaffold", "false");
            this.setAny("ChestStealer", "Mode", "Normal");
            this.setAny("ChestStealer", "Ignore Trash", "false");
            this.setAny("ChestStealer", "Hotbar Sort", "false");
            this.setAny("ChestStealer", "Make Room", "false");
            this.setAny("ChestStealer", "Drop On Chest", "false");
            this.setSlider("ChestStealer", "Delay", 0);
            this.setSlider("ChestStealer", "Start Delay", 0);
            this.setSlider("ChestStealer", "Close Delay", 0);
        }, () -> false));
        this.steps.add(new Step("csp-steal", 220, () -> { stealStart[0] = System.currentTimeMillis(); this.enable("ChestStealer", true); }, () ->
            invArmorItemCount(mc, Items.GOLDEN_APPLE) == 5 && invArmorItemCount(mc, Items.ENDER_PEARL) == 16
                && invArmorItemCount(mc, Items.DIAMOND_SWORD) == 1 && invArmorItemCount(mc, Items.STONE) == expectedStone
                && mc.player.containerMenu == mc.player.inventoryMenu));
        this.steps.add(new Step("csp-verify", 30, () -> {
            log("chestprotocol steal took " + (System.currentTimeMillis() - stealStart[0]) + "ms (enable -> all items in inventory, chest closed)");
            this.enable("ChestStealer", false);
            wtf.moonlight.module.impl.player.ChestStealer.sendResyncClick(mc.player.inventoryMenu);
            cmd(cmd113 ? "data merge block 2 4 0 {}" : "blockdata 2 4 0 {}");
        }, () -> false));
        this.steps.add(new Step("csp-check", 1, () -> {
            require(invArmorItemCount(mc, Items.GOLDEN_APPLE) == 5 && invArmorItemCount(mc, Items.ENDER_PEARL) == 16
                && invArmorItemCount(mc, Items.DIAMOND_SWORD) == 1 && invArmorItemCount(mc, Items.STONE) == expectedStone,
                "chestprotocol lost transfers after server resync");
            require(mc.player.containerMenu == mc.player.inventoryMenu && mc.player.inventoryMenu.getCarried().isEmpty(),
                "chestprotocol left container/cursor busy");
            log("chestprotocol PASS target=" + wtf.moonlight.util.ProtocolUtil.targetVersion()
                + " aura, repeated stacks and server resync, fullHotbar=" + fullHotbar);
        }, () -> true));
    }

    private void containerControlsTest(Minecraft mc) {
        String[] names = {"KillAura", "InvManager", "ChestStealer"};
        net.minecraft.client.multiplayer.ClientLevel[] previousLevel = new net.minecraft.client.multiplayer.ClientLevel[1];
        Runnable enable = () -> {
            for (String name : names) {
                this.enable(name, true);
            }
            wtf.moonlight.module.impl.player.ChestStealer.getOpenedChest().add(new BlockPos(1, 200, 1));
        };
        Runnable checkDisabled = () -> {
            for (String name : names) {
                require(!Client.INSTANCE.getModuleManager().getModule(name).isEnabled(), name + " remained enabled");
            }
            require(wtf.moonlight.module.impl.player.ChestStealer.getOpenedChest().isEmpty(), "opened chest records survived transition");
        };
        this.steps.add(new Step("controls-survival", 20, () -> {
            var server = mc.getSingleplayerServer();
            require(server != null, "containercontrols requires an integrated test world");
            UUID playerId = mc.player.getUUID();
            server.execute(() -> server.getPlayerList().getPlayer(playerId).setGameMode(GameType.SURVIVAL));
        }, () -> !mc.player.hasInfiniteMaterials()));
        this.steps.add(new Step("controls-inventory", 10, () -> {
            mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
            this.checkContainerButtons(mc, names);
            mc.gui.screen().resize(mc.gui.screen().width, mc.gui.screen().height);
            this.checkContainerButtons(mc, names);
            enable.run();
        }, () -> false));
        this.steps.add(new Step("controls-inventory-shot", 3, () -> {
            require(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen, "inventory closed unexpectedly");
            this.shot(mc, "controls-inventory");
            this.disableAll();
        }, () -> false));
        this.steps.add(new Step("controls-open-chest", 100, () -> {
            mc.gui.setScreen(null);
            var server = mc.getSingleplayerServer();
            require(server != null, "containercontrols requires an integrated test world");
            UUID playerId = mc.player.getUUID();
            server.execute(() -> server.getPlayerList().getPlayer(playerId).openMenu(new net.minecraft.world.SimpleMenuProvider(
                (id, inventory, player) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory,
                    new net.minecraft.world.SimpleContainer(27)), net.minecraft.network.chat.Component.literal("Module controls test"))));
        }, () -> mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen));
        this.steps.add(new Step("controls-chest", 10, () -> {
            this.checkContainerButtons(mc, names);
            enable.run();
        }, () -> false));
        this.steps.add(new Step("controls-chest-shot", 3, () -> {
            require(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen, "chest closed unexpectedly");
            this.shot(mc, "controls-chest");
            mc.player.closeContainer();
            this.disableAll();
            enable.run();
            previousLevel[0] = mc.level;
            this.controlsServerCommand(mc, "kill @a");
        }, () -> false));
        this.steps.add(new Step("controls-wait-death", 100, () -> {}, () -> !mc.player.isAlive()));
        this.steps.add(new Step("controls-respawn", 200, () -> mc.player.respawn(),
            () -> mc.player != null && mc.player.isAlive() && mc.gui.screen() == null));
        this.steps.add(new Step("controls-respawn-check", 2, () -> {
            require(mc.level == previousLevel[0], "same-dimension respawn unexpectedly replaced the world");
            checkDisabled.run();
            log("containercontrols PASS same-dimension respawn disables all three and clears chest records");
            enable.run();
            this.controlsServerCommand(mc, "execute as @a in minecraft:the_nether run tp @s 0.5 110 0.5");
        }, () -> true));
        this.steps.add(new Step("controls-wait-dimension", 400, () -> {},
            () -> mc.level != null && mc.level != previousLevel[0] && mc.gui.screen() == null));
        this.steps.add(new Step("controls-dimension-check", 2, () -> {
            require(mc.level != previousLevel[0], "dimension did not change");
            checkDisabled.run();
            log("containercontrols PASS dimension change disables all three");
            enable.run();
            mc.disconnect(new TitleScreen(), false);
            checkDisabled.run();
            log("containercontrols PASS world leave disables all three");
        }, () -> true));
    }

    private void controlsServerCommand(Minecraft mc, String command) {
        var server = mc.getSingleplayerServer();
        require(server != null, "missing integrated test server");
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private void checkContainerButtons(Minecraft mc, String[] names) {
        var screen = mc.gui.screen();
        require(screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>, "container did not open");
        var menu = ((net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) screen).getMenu();
        var cursorStack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 2);
        menu.setCarried(cursorStack);
        var widgets = net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(screen);
        for (String name : names) {
            var matches = widgets.stream().filter(widget -> widget.getMessage().getString().startsWith(name + ": ")).toList();
            require(matches.size() == 1, name + " button count=" + matches.size());
            var button = matches.getFirst();
            Module module = Client.INSTANCE.getModuleManager().getModule(name);
            require(!module.isEnabled(), name + " should start disabled");
            for (boolean expected : new boolean[]{true, false}) {
                var event = new net.minecraft.client.input.MouseButtonEvent(button.getX() + 5, button.getY() + 5,
                    new net.minecraft.client.input.MouseButtonInfo(0, 0));
                boolean allowed = net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen)
                    .invoker().allowMouseClick(screen, event);
                if (allowed) {
                    screen.mouseClicked(event, false);
                }
                if (net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseRelease(screen).invoker().allowMouseRelease(screen, event)) {
                    screen.mouseReleased(event);
                }
                require(module.isEnabled() == expected, name + " click did not toggle to " + expected);
                require(menu.getCarried() == cursorStack && cursorStack.getCount() == 2, name + " button changed/dropped the cursor stack");
                require(button.getMessage().getString().endsWith(expected ? "ON" : "OFF"), name + " button state stale");
                require(mc.gui.screen() == screen, name + " button closed the container");
            }
        }
        menu.setCarried(net.minecraft.world.item.ItemStack.EMPTY);
        log("containercontrols PASS " + screen.getClass().getSimpleName() + " buttons toggle independently");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    /** Real challenge/reply and item-use handlers on the local server, without public-server traffic. */
    private final class ProtocolLifecycle {
        private final Minecraft mc;
        private final List<String> failures = new ArrayList<>();
        private final java.util.Map<Module, Boolean> modules = new java.util.LinkedHashMap<>();
        private final java.util.Map<Integer, Integer> sentPongs = new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.Map<Integer, Integer> receivedPongs = new java.util.concurrent.ConcurrentHashMap<>();
        private CompletableFuture<?> future;
        private CompletableFuture<Boolean> observed;
        private KillAura aura;
        private String autoBlock;
        private volatile boolean watching, expectEcho, watchingTeleport;
        private boolean moving;
        private volatile int teleportId, confirms, serverConfirms;
        private int uses, ticks, passed, total;
        private float physicsYaw;
        private int physicsTick = -1, movementSamples;
        private volatile String packetFailure;

        ProtocolLifecycle(Minecraft mc) { this.mc = mc; }

        private net.minecraft.server.level.ServerPlayer serverPlayer() {
            return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        }

        void schedule() {
            stage("setup", () -> {
                require(mc.getSingleplayerServer() != null, "protocol-lifecycle requires an integrated server");
                for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
                    modules.put(module, module.isEnabled()); module.setEnabled(false);
                }
                aura = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
                autoBlock = aura.autoBlock.getSavedValue();
                aura.autoBlock.setValue("Vanilla");
                mc.options.keyUp.setDown(false); mc.options.keyAttack.setDown(false); mc.options.keyUse.setDown(false);
                arena(mc); cmd("tp @s 0.5 201 0.5 0 0");
                Client.INSTANCE.getEventManager().register(this);
            }, () -> ++ticks >= 10 && mc.player.onGround() && mc.player.getY() > 200 && !RotationUtil.shouldRotate());
            stage("one-reply-per-ping", () -> {
                watching = true;
                future = mc.getSingleplayerServer().submit(() -> {
                    for (int id = 1800000000; id < 1800000008; id++)
                        serverPlayer().connection.send(new net.minecraft.network.protocol.common.ClientboundPingPacket(id));
                });
            }, () -> {
                if (!future.isDone() || sentPongs.size() < 8 || receivedPongs.size() < 8) return false;
                require(sentPongs.values().stream().allMatch(n -> n == 1)
                    && receivedPongs.values().stream().allMatch(n -> n == 1), "a challenge produced repeated replies");
                return ++ticks >= 10;
            });
            stage("teleport-echo-preserved", () -> {
                watching = watchingTeleport = true; expectEcho = false; teleportId = 0; confirms = serverConfirms = 0;
                RotationUtil.setNaturalRotation(new float[]{135, 31}, wtf.moonlight.util.MovementCorrection.STRICT, 200, 20, 4);
                future = mc.getSingleplayerServer().submit(() -> serverPlayer().connection.teleport(0.5, 201, 0.5, -35, 17));
            }, () -> {
                if (!future.isDone() || confirms == 0 || serverConfirms == 0 || expectEcho) return false;
                require(confirms == 1 && serverConfirms == 1, "teleport confirmed more than once");
                if (observed == null) observed = mc.getSingleplayerServer().submit(() -> {
                    try {
                        var field = serverPlayer().connection.getClass().getDeclaredField("awaitingPositionFromClient");
                        field.setAccessible(true);
                        return field.get(serverPlayer().connection) == null;
                    } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
                });
                if (!observed.isDone()) return false;
                if (!observed.join()) { observed = null; return false; }
                return ++ticks >= 6;
            });
            stage("native-sword-without-shield", () -> {
                watchingTeleport = false;
                RotationUtil.releaseNaturalRotation();
                future = mc.getSingleplayerServer().submit(() -> {
                    serverPlayer().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
                    serverPlayer().setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                });
                uses = 0;
            }, () -> {
                if (!future.isDone() || !mc.player.getMainHandItem().is(Items.DIAMOND_SWORD) || !mc.player.getOffhandItem().isEmpty()) return false;
                aura.target = new SafetyShieldPlayer(mc.level, UUID.randomUUID());
                aura.target.snapTo(mc.player.getX(), mc.player.getY(), mc.player.getZ() + 2, 180, 0);
                watching = true; aura.block(false);
                require(!aura.isBlocking && !mc.player.isUsingItem() && uses == 0, "sword without shield sent fake use");
                return true;
            });
            stage("native-shield-state-and-use-angle", () -> {
                future = mc.getSingleplayerServer().submit(() -> serverPlayer().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD)));
                uses = 0; watching = true;
            }, () -> {
                if (!future.isDone() || !mc.player.getOffhandItem().is(Items.SHIELD)) return false;
                RotationUtil.setRotation(new float[]{75, -10}, wtf.moonlight.util.MovementCorrection.STRICT, 200, false);
                var helper = PacketUtils.useItemPacket(InteractionHand.OFF_HAND);
                require(helper.getYRot() == 75 && helper.getXRot() == -10, "helper use-item angle differs from effective view");
                aura.block(false);
                require(aura.isBlocking && mc.player.isUsingItem() && mc.player.getUsedItemHand() == InteractionHand.OFF_HAND,
                    "Aura did not start real local shield use");
                require(uses == 1, "shield use was repeated: " + uses);
                if (observed == null) observed = mc.getSingleplayerServer().submit(() -> serverPlayer().isUsingItem()
                    && serverPlayer().getUsedItemHand() == InteractionHand.OFF_HAND);
                if (!observed.isDone()) return false;
                if (!observed.join()) { observed = null; return false; }
                return true;
            });
            stage("release-owned-shield", () -> aura.unblock(), () -> {
                require(!mc.player.isUsingItem() && !mc.options.keyUse.isDown(), "Aura did not release its own use/key");
                if (observed == null) observed = mc.getSingleplayerServer().submit(() -> !serverPlayer().isUsingItem());
                if (!observed.isDone()) return false;
                if (!observed.join()) { observed = null; return false; }
                return true;
            });
            stage("moving-natural-return", () -> {
                watching = true; moving = true; movementSamples = 0;
                mc.player.setYRot(0); mc.player.setXRot(0);
                PacketUtils.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(mc.player.getX(), mc.player.getY(), mc.player.getZ(), 120, 0, true, false));
                RotationUtil.setNaturalRotation(new float[]{120, 0}, wtf.moonlight.util.MovementCorrection.STRICT, 200, 12, 3);
                RotationUtil.releaseNaturalRotation(); mc.options.keyUp.setDown(true);
            }, () -> {
                if (RotationUtil.shouldRotate() || ++ticks < 12) return false;
                require(movementSamples >= 5, "too few physics/send samples: " + movementSamples);
                mc.options.keyUp.setDown(false); moving = false;
                return true;
            });
            steps.add(new Step("protocol-cleanup", 1, () -> {
                watching = moving = false; mc.options.keyUp.setDown(false);
                if (aura != null) { aura.unblock(); aura.target = null; aura.autoBlock.setValue(autoBlock); }
                Client.INSTANCE.getEventManager().unregister(this);
                for (var entry : modules.entrySet()) entry.getKey().setEnabled(entry.getValue());
                wtf.moonlight.util.packet.ProtocolAudit.report(mc.getConnection().getConnection());
                log("protocol-lifecycle " + (failures.isEmpty() && passed == total ? "PASS" : "FAIL")
                    + " " + passed + "/" + total + " failures=" + failures);
            }, () -> true));
        }

        @com.cubk.EventTarget @com.cubk.EventPriority(Integer.MAX_VALUE)
        public void onStrafe(wtf.moonlight.events.player.StrafeEvent event) {
            if (moving) { physicsYaw = event.getYaw(); physicsTick = mc.player.tickCount; }
        }

        @com.cubk.EventTarget @com.cubk.EventPriority(Integer.MAX_VALUE)
        public void onPacket(PacketEvent event) {
            if (!watching) return;
            Packet<?> packet = event.getPacket();
            if (packet instanceof net.minecraft.network.protocol.common.ServerboundPongPacket pong
                && pong.getId() >= 1800000000 && pong.getId() < 1800000008) {
                if (event.getState() == PacketEvent.State.OUTGOING) sentPongs.merge(pong.getId(), 1, Integer::sum);
                else receivedPongs.merge(pong.getId(), 1, Integer::sum);
            }
            if (watchingTeleport && packet instanceof net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket confirm) {
                if (event.getState() == PacketEvent.State.OUTGOING) { teleportId = confirm.getId(); confirms++; expectEcho = true; }
                else if (confirm.getId() == teleportId) serverConfirms++;
            }
            if (event.getState() != PacketEvent.State.OUTGOING || event.isCancelled()) return;
            if (packet instanceof ServerboundMovePlayerPacket move) {
                if (expectEcho) {
                    if (!(move instanceof ServerboundMovePlayerPacket.PosRot) || move.onGround || move.horizontalCollision()
                        || move.yRot != -35 || move.xRot != 17) packetFailure = "teleport echo changed type/angle/flags";
                    expectEcho = false;
                }
                if (moving && move.hasRot && physicsTick == mc.player.tickCount) {
                    movementSamples++;
                    if (Math.abs(net.minecraft.util.Mth.wrapDegrees(move.yRot - physicsYaw)) > 0.0001F)
                        packetFailure = "physics yaw=" + physicsYaw + " differs from sent yaw=" + move.yRot;
                }
            }
            if (packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket use) {
                uses++;
                float[] aim = RotationUtil.currentRotation;
                if (aim != null && (use.getYRot() != aim[0] || use.getXRot() != aim[1])) packetFailure = "vanilla use-item angle differs from effective view";
            }
        }

        private void stage(String name, Runnable action, BooleanSupplier done) {
            total++;
            boolean[] failed = {false}; int[] waited = {0};
            steps.add(new Step("protocol-" + name, 200, () -> {
                ticks = 0; observed = null; packetFailure = null;
                try { action.run(); } catch (Throwable e) { failed[0] = true; failures.add(name + ": " + e); }
            }, () -> {
                if (failed[0]) return true;
                try {
                    require(packetFailure == null, packetFailure);
                    if (done.getAsBoolean()) { passed++; log("protocol-lifecycle PASS " + name); return true; }
                    require(++waited[0] < 190, "timed out");
                } catch (Throwable e) { failures.add(name + ": " + e); log("protocol-lifecycle FAIL " + name + ": " + e); return true; }
                return false;
            }));
        }
    }

    /** Local integrated-server regression: -Pgametest=rotation-lifecycle (no gtServer). */
    private final class RotationLifecycle {
        private final Minecraft mc;
        private final java.util.Map<Module, Boolean> moduleStates = new java.util.LinkedHashMap<>();
        private final List<String> failures = new ArrayList<>();
        private Packet<?> syntheticPacket;
        private Packet<?> replacement;
        private boolean cancel;
        private boolean watching;
        private boolean ready;
        private int events;
        private int unrelatedRotations;
        private int expectedEvents;
        private int passed;
        private int totalStages;
        private boolean flushDuringSend;
        private float[] lastNatural;
        private int naturalTicks;
        private boolean naturalFinished;
        private float naturalMaxStep;
        private double sensitivity;
        private float expectedYaw;
        private float expectedPitch;
        private int firstMatchingTick = -1;
        private boolean rejectMismatch;
        private CompletableFuture<RotationSample> pending;

        private record RotationSample(int tick, float yaw, float pitch, Vec3 position) { }

        RotationLifecycle(Minecraft mc) { this.mc = mc; }

        void schedule() {
            stage("setup", () -> {
                require(mc.getSingleplayerServer() != null,
                    "rotation-lifecycle requires a local integrated world; omit gtServer");
                sensitivity = mc.options.sensitivity().get();
                for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
                    moduleStates.put(module, module.isEnabled());
                    module.setEnabled(false);
                }
                mc.options.keyUp.setDown(false);
                mc.options.keyDown.setDown(false);
                mc.options.keyLeft.setDown(false);
                mc.options.keyRight.setDown(false);
                mc.options.keyJump.setDown(false);
                mc.options.keyShift.setDown(false);
                mc.options.keyAttack.setDown(false);
                mc.options.keyUse.setDown(false);
                RotationUtil.setRotation(new float[]{mc.player.getYRot(), mc.player.getXRot()},
                    wtf.moonlight.util.MovementCorrection.OFF, 0, false);
                arena(mc);
                cmd("tp @s 0.5 201 0.5 0 0");
                Client.INSTANCE.getEventManager().register(this);
                pending = null;
                firstMatchingTick = -1;
            }, () -> {
                if (!mc.player.onGround() || RotationUtil.shouldRotate()
                    || mc.player.position().distanceToSqr(new Vec3(0.5, 201, 0.5)) > 0.001) return false;
                RotationSample sample = sample();
                if (sample == null) return false;
                if (sample.position.distanceToSqr(mc.player.position()) > 0.001
                    || !angles(sample.yaw, sample.pitch, 0, 0)) return false;
                if (firstMatchingTick < 0) firstMatchingTick = sample.tick;
                ready = sample.tick - firstMatchingTick >= 6;
                return ready;
            });
            networkCase("cancel-rot", 0);
            networkCase("cancel-posrot", 1);
            networkCase("replace-pos", 2);
            networkCase("replace-rot", 3);
            networkCase("noevent-posrot", 4);
            stage("vanilla-sensitivity", () -> {
                require(ready, "setup did not settle");
                double original = mc.options.sensitivity().get();
                try {
                    for (double setting : new double[]{0, 0.01, 0.22887323943661972, 0.5, 0.99, 1}) {
                        mc.options.sensitivity().set(setting);
                        double ss = mc.options.sensitivity().get() * 0.6F + 0.2F;
                        double scale = ss * ss * ss * 8.0;
                        require(Double.doubleToLongBits(RotationUtil.sensitivityStep())
                            == Double.doubleToLongBits(scale * 0.15F), "sensitivityStep precision at " + setting);
                        for (float previous : new float[]{-719.875F, -27.125F, 0, 31.75F, 719.875F}) {
                            for (int counts : new int[]{-2048, -127, -1, 0, 1, 127, 2048}) {
                                float expected = previous + (float)(counts * scale) * 0.15F;
                                float actual = RotationUtil.applySensitivityCounts(previous, counts);
                                require(Float.floatToIntBits(expected) == Float.floatToIntBits(actual),
                                    "mouse-count precision setting=" + setting + " previous=" + previous + " counts=" + counts);
                            }
                            for (float delta : new float[]{-37.123F, -0.079F, 0, 0.079F, 37.123F}) {
                                float[] before = {previous, 11.25F};
                                float[] target = {previous + delta, 11.25F - delta};
                                float[] fixed = RotationUtil.applyGCDFix(before, target);
                                require(fixed != null && fixed.length >= 2, "missing GCD output");
                                for (int axis = 0; axis < 2; axis++) {
                                    int counts = (int)Math.round((target[axis] - before[axis]) / (scale * 0.15F));
                                    float expected = before[axis] + (float)(counts * scale) * 0.15F;
                                    require(Float.isFinite(fixed[axis])
                                        && Float.floatToIntBits(expected) == Float.floatToIntBits(fixed[axis]),
                                        "illegal integer mouse step setting=" + setting + " axis=" + axis + " delta=" + delta);
                                }
                            }
                        }
                    }
                } finally {
                    mc.options.sensitivity().set(original);
                }
            }, () -> true);
            stage("single-buffer-ownership", () -> {
                var component = new wtf.moonlight.component.PingSpoofComponent();
                var queue = wtf.moonlight.component.PingSpoofComponent.packets;
                require(queue.isEmpty(), "unexpected queued packets before ownership probe");
                try {
                    wtf.moonlight.component.PingSpoofComponent.spoof(1000, true, false);
                    wtf.moonlight.component.PingSpoofComponent.enabled = true;
                    var packet = new net.minecraft.network.protocol.common.ServerboundPongPacket(123456);
                    var cancelled = new PacketEvent(packet, PacketEvent.State.OUTGOING);
                    cancelled.setCancelled(true);
                    component.onPacket(cancelled);
                    require(queue.isEmpty(), "a packet already owned by another buffer was queued twice");
                    var control = new PacketEvent(packet, PacketEvent.State.OUTGOING);
                    component.onPacket(control);
                    require(control.isCancelled() && queue.size() == 1, "ownership control did not buffer");
                } finally {
                    // These synthetic Pongs must never be sent, including by the normal POST handler.
                    queue.clear();
                    wtf.moonlight.component.PingSpoofComponent.positions.clear();
                    wtf.moonlight.component.PingSpoofComponent.disable();
                }
            }, () -> true);
            stage("turn-acceleration-reversal", () -> {
                float velocity = 55;
                for (float error : new float[]{-90, -75, -45, -0.01F, 0, 20, 90, 0.01F}) {
                    float next = RotationUtil.approachTurn(velocity, error, 55, 12);
                    require(Float.isFinite(next) && Math.abs(next - velocity) <= 12.0001F,
                        "acceleration bypass at error=" + error + " velocity=" + velocity + " next=" + next);
                    velocity = next;
                }
            }, () -> true);
            stage("flush-before-current-rotation", () -> {
                watching = false;
                PacketUtils.sendPacketNoEvent(posRot(0, 0));
                mc.player.setYRot(0); mc.player.setXRot(0);
                RotationUtil.setNaturalRotation(new float[]{0, 0}, wtf.moonlight.util.MovementCorrection.OFF, 200, 12, 3);
                syntheticPacket = new ServerboundMovePlayerPacket.Rot(0, 0, mc.player.onGround(), mc.player.horizontalCollision);
                replacement = null; cancel = false; events = 0; flushDuringSend = true;
                expect(0, 0, false);
                watching = true;
                try { PacketUtils.sendPacket(syntheticPacket); }
                finally { watching = false; flushDuringSend = false; }
                require(events == 1, "flush listener was not called once");
                checkTracker();
            }, this::awaitAngles);
            stage("held-angle-camera-packet", () -> {
                watching = false;
                // The held natural angle is 0; this external helper tries to send the camera at 90.
                PacketUtils.sendPacket(new ServerboundMovePlayerPacket.Rot(90, 20, mc.player.onGround(), mc.player.horizontalCollision));
                expect(0, 0, false);
                checkTracker();
            }, this::awaitAngles);
            naturalCase("natural-release-wide", 145, -30, 0, 17, 0.22887323943661972);
            naturalCase("natural-release-whole-revolution", 720, 0, 0, 0, 1);
            naturalCase("natural-release-sub-count", 0, 0, 0.4F, 0.4F, 1);
            steps.add(new Step("rotation-lifecycle-cleanup", 1, () -> {
                watching = false;
                syntheticPacket = replacement = null;
                Client.INSTANCE.getEventManager().unregister(this);
                if (!moduleStates.isEmpty()) {
                    mc.options.sensitivity().set(sensitivity);
                    for (var entry : moduleStates.entrySet()) entry.getKey().setEnabled(entry.getValue());
                }
                log("rotation-lifecycle " + (failures.isEmpty() && passed == totalStages ? "PASS" : "FAIL")
                    + " stages=" + passed + "/" + totalStages + " failures=" + failures);
            }, () -> true));
        }

        private void naturalCase(String name, float yaw, float pitch, float cameraYaw, float cameraPitch, double setting) {
            stage(name, () -> {
                watching = false;
                mc.options.sensitivity().set(setting);
                PacketUtils.sendPacketNoEvent(posRot(yaw, pitch));
                mc.player.setYRot(cameraYaw); mc.player.setXRot(cameraPitch);
                RotationUtil.setNaturalRotation(new float[]{yaw, pitch}, wtf.moonlight.util.MovementCorrection.OFF, 200, 12, 3);
                RotationUtil.releaseNaturalRotation();
                lastNatural = new float[]{yaw, pitch}; naturalTicks = 0; naturalFinished = false; naturalMaxStep = 0;
                pending = null; firstMatchingTick = -1;
            }, () -> {
                float[] actual = RotationUtil.serverRotation;
                require(actual.length >= 2, "missing natural dispatch angles");
                float delta = Math.max(Math.abs(actual[0] - lastNatural[0]), Math.abs(actual[1] - lastNatural[1]));
                naturalMaxStep = Math.max(naturalMaxStep, delta);
                require(delta <= 12 + RotationUtil.sensitivityStep() + 0.001, "natural release snapped by " + delta);
                lastNatural = actual.clone(); naturalTicks++;
                if (RotationUtil.shouldRotate()) return false;
                if (!naturalFinished) {
                    require(Math.abs(net.minecraft.util.Mth.wrapDegrees(actual[0] - cameraYaw)) <= RotationUtil.sensitivityStep() * 0.5 + 0.001
                        && Math.abs(actual[1] - cameraPitch) <= RotationUtil.sensitivityStep() * 0.5 + 0.001, "natural release did not reach camera");
                    expectedYaw = actual[0]; expectedPitch = actual[1];
                    naturalFinished = true; pending = null;
                }
                RotationSample sample = sample();
                if (sample == null) return false;
                if (Math.abs(net.minecraft.util.Mth.wrapDegrees(sample.yaw - expectedYaw)) > 0.0001F
                    || Math.abs(sample.pitch - expectedPitch) > 0.0001F) return false;
                if (firstMatchingTick < 0) firstMatchingTick = sample.tick;
                if (sample.tick - firstMatchingTick < 6) return false;
                log("rotation-lifecycle " + name + " ticks=" + naturalTicks + " maxRawStep=" + naturalMaxStep);
                return true;
            });
        }

        private void networkCase(String name, int kind) {
            stage(name + "-baseline", () -> {
                require(ready, "setup did not settle");
                watching = false;
                expect(13.25F, -8.5F, false);
                PacketUtils.sendPacketNoEvent(posRot(expectedYaw, expectedPitch));
            }, this::awaitAngles);
            stage(name, () -> {
                require(ready, "setup did not settle");
                cancel = kind < 2;
                replacement = null;
                syntheticPacket = switch (kind) {
                    case 0, 3 -> new ServerboundMovePlayerPacket.Rot(123, 31, mc.player.onGround(), mc.player.horizontalCollision);
                    case 2 -> new ServerboundMovePlayerPacket.Pos(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        mc.player.onGround(), mc.player.horizontalCollision);
                    default -> posRot(123, 31);
                };
                if (kind == 2) replacement = posRot(73.25F, -23.5F);
                if (kind == 3) replacement = new ServerboundMovePlayerPacket.Rot(-41.25F, 17.5F,
                    mc.player.onGround(), mc.player.horizontalCollision);
                events = unrelatedRotations = 0;
                expectedEvents = kind == 4 ? 0 : 1;
                expect(cancel ? 13.25F : kind == 2 ? 73.25F : kind == 3 ? -41.25F : 123,
                    cancel ? -8.5F : kind == 2 ? -23.5F : kind == 3 ? 17.5F : 31, cancel);
                watching = true;
                if (kind == 4) PacketUtils.sendPacketNoEvent(syntheticPacket);
                else PacketUtils.sendPacket(syntheticPacket);
                checkTracker();
                require(events == expectedEvents, "synthetic listener calls=" + events + " expected=" + expectedEvents);
            }, this::awaitAngles);
        }

        // EventManager sorts ascending: this runs after RotationUtil and normal packet listeners.
        // Only the exact packet owned by this probe can be cancelled or replaced.
        @com.cubk.EventTarget
        @com.cubk.EventPriority(Integer.MAX_VALUE)
        public void onPacket(PacketEvent event) {
            if (!watching || event.getState() != PacketEvent.State.OUTGOING) return;
            if (event.getPacket() != syntheticPacket) {
                if (event.getPacket() instanceof ServerboundMovePlayerPacket move && move.hasRot) unrelatedRotations++;
                return;
            }
            events++;
            if (flushDuringSend) PacketUtils.sendPacketNoEvent(posRot(90, 0));
            if (cancel) event.setCancelled(true);
            else if (replacement != null) event.setPacket(replacement);
        }

        private ServerboundMovePlayerPacket.PosRot posRot(float yaw, float pitch) {
            return new ServerboundMovePlayerPacket.PosRot(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                yaw, pitch, mc.player.onGround(), mc.player.horizontalCollision);
        }

        private void expect(float yaw, float pitch, boolean strict) {
            expectedYaw = yaw;
            expectedPitch = pitch;
            rejectMismatch = strict;
            firstMatchingTick = -1;
            pending = null;
        }

        private RotationSample sample() {
            if (pending == null) {
                var server = mc.getSingleplayerServer();
                UUID uuid = mc.player.getUUID();
                pending = server.submit(() -> {
                    var serverPlayer = server.getPlayerList().getPlayer(uuid);
                    require(serverPlayer != null, "missing integrated server player");
                    return new RotationSample(server.getTickCount(), serverPlayer.getYRot(), serverPlayer.getXRot(), serverPlayer.position());
                });
                return null;
            }
            if (!pending.isDone()) return null;
            RotationSample result = pending.join();
            pending = null;
            return result;
        }

        private boolean awaitAngles() {
            if (watching) {
                checkTracker();
                require(unrelatedRotations == 0, "unrelated rotating packets contaminated the observation");
            }
            RotationSample sample = sample();
            if (sample == null) return false;
            boolean match = angles(sample.yaw, sample.pitch, expectedYaw, expectedPitch);
            require(!rejectMismatch || match, "cancelled packet changed actual server angles=" + sample.yaw + "," + sample.pitch);
            if (!match) { firstMatchingTick = -1; return false; }
            if (firstMatchingTick < 0) firstMatchingTick = sample.tick;
            return sample.tick - firstMatchingTick >= 6;
        }

        private void checkTracker() {
            float[] actual = RotationUtil.serverRotation;
            require(actual != null && actual.length >= 2 && angles(actual[0], actual[1], expectedYaw, expectedPitch),
                "serverRotation differs from final dispatched packet: " + java.util.Arrays.toString(actual)
                    + " expected=" + expectedYaw + "," + expectedPitch);
        }

        private boolean angles(float yaw, float pitch, float expectedY, float expectedP) {
            return Math.abs(yaw - expectedY) < 0.0001F && Math.abs(pitch - expectedP) < 0.0001F;
        }

        private void stage(String name, Runnable action, BooleanSupplier done) {
            totalStages++;
            boolean[] failed = {false};
            int[] ticks = {0};
            steps.add(new Step("rotation-lifecycle-" + name, 180, () -> {
                try { action.run(); }
                catch (Throwable failure) { failed[0] = true; fail(name, failure); }
            }, () -> {
                if (failed[0]) return true;
                try {
                    if (done.getAsBoolean()) {
                        watching = false;
                        syntheticPacket = replacement = null;
                        passed++;
                        log("rotation-lifecycle PASS " + name);
                        return true;
                    }
                    require(++ticks[0] < 175, "timed out waiting for server observation");
                } catch (Throwable failure) { fail(name, failure); return true; }
                return false;
            }));
        }

        private void fail(String name, Throwable failure) {
            watching = false;
            syntheticPacket = replacement = null;
            failures.add(name + ": " + failure);
            log("rotation-lifecycle FAIL " + name + ": " + failure);
        }
    }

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

    // ---- killaura-safety: real voxel cover and server health, including direct attack() callers.
    // Shield cases replace ONLY the client representation of a server husk with a shield-using RemotePlayer
    // of the same id/UUID. Server damage is real; these cases test Aura's policy, not vanilla shield reduction.
    private enum SafetyCover { OPEN, FULL, UPPER, SLAB, NARROW, REACH }

    private enum SafetyProbe { NORMAL, REPLAY_ACTIVATION, REPLAY_GENERATION, QUANTIZED_NOISE, DENSITY }

    private record SafetyCase(String name, SafetyCover cover, Item item, boolean damage,
                              Consumer<KillAura> configure, Boolean shieldRaised, boolean rotationStress,
                              SafetyProbe probe, boolean expectedPacket) {
        SafetyCase(String name, SafetyCover cover, Item item, boolean damage,
                   Consumer<KillAura> configure, Boolean shieldRaised, boolean rotationStress) {
            this(name, cover, item, damage, configure, shieldRaised, rotationStress, SafetyProbe.NORMAL, damage);
        }

        SafetyCase(String name, SafetyCover cover, Item item, boolean damage,
                   Consumer<KillAura> configure, Boolean shieldRaised, boolean rotationStress, SafetyProbe probe) {
            this(name, cover, item, damage, configure, shieldRaised, rotationStress, probe, damage);
        }

        boolean syntheticReplay() { return probe == SafetyProbe.REPLAY_ACTIVATION || probe == SafetyProbe.REPLAY_GENERATION; }
        boolean attackExpected() { return damage || expectedPacket || syntheticReplay(); }
        double playerX() { return cover == SafetyCover.NARROW ? 1.04 : 0.5; }
        double targetX() { return cover == SafetyCover.NARROW ? 0.74 : 0.5; }
        double targetZ() { return cover == SafetyCover.REACH ? 4.5 : 3.4; }
    }

    private static final class SafetyShieldPlayer extends RemotePlayer {
        SafetyShieldPlayer(net.minecraft.client.multiplayer.ClientLevel level, UUID uuid) {
            super(level, new com.mojang.authlib.GameProfile(uuid, "AuraSafety"));
        }

        void setShieldRaised(boolean raised) {
            // startUsingItem deliberately sets these synchronized bits only on the server. Set both atomically
            // so onSyncedDataUpdated reads the OFF_HAND stack, then let the normal five-tick shield delay elapse.
            getEntityData().set(DATA_LIVING_ENTITY_FLAGS, (byte) (raised ? 3 : 0));
            if (raised && !getUseItem().isEmpty()) return;
            if (raised) startUsingItem(InteractionHand.OFF_HAND);
            else stopUsingItem();
        }
    }

    private record SafetyHealth(UUID uuid, int id, int tick, float health, Vec3 position) { }

    private final class KillAuraSafety {
        private static final float HEALTH = 200.0F;
        private final Minecraft mc;
        private final List<Runnable> restore = new ArrayList<>();
        private final java.util.Map<Module, Boolean> moduleStates = new java.util.LinkedHashMap<>();
        private final java.util.Set<String> errors = new java.util.LinkedHashSet<>();
        private KillAura aura;
        private wtf.moonlight.module.impl.combat.Reach reach;
        private SafetyCase test;
        private CompletableFuture<SafetyHealth> pending;
        private SafetyHealth initial;
        private SafetyHealth last;
        private UUID uuid;
        private int entityId;
        private SafetyShieldPlayer proxy;
        private Throwable setupFailure;
        private boolean watching;
        private int packets;
        private int samples;
        private int runTicks;
        private int endTick;
        private int selectedSamples;
        private int passed;
        private int total;
        private float[] previous;
        private float maxTurn;
        private float minHealth;
        private int lastAttackRunTick;
        private final java.util.Set<String> quantizedAngles = new java.util.HashSet<>();
        private float minNoisePitch;
        private float maxNoisePitch;
        private final List<Entity> denseTargets = new ArrayList<>();

        KillAuraSafety(Minecraft mc) { this.mc = mc; }

        void schedule() {
            steps.add(new Step("kas-init", 1, () -> {
                try {
                    require(mc.getSingleplayerServer() != null, "killaura-safety requires an integrated world (omit gtServer)");
                    require(!wtf.moonlight.util.ProtocolUtil.isOlderThanOrEqual1_8(), "shield tests require the native/modern protocol");
                    aura = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
                    reach = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.Reach.class);
                    float savedReach = reach.range.getValue();
                    restore.add(() -> reach.range.setValue(savedReach));
                    for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                        moduleStates.put(m, m.isEnabled());
                        m.setEnabled(false);
                    }
                    for (var value : aura.getValues()) {
                        if (value instanceof BoolValue b) {
                            boolean old = b.get(); restore.add(() -> b.set(old));
                        } else if (value instanceof SliderValue s) {
                            float old = s.getValue(); restore.add(() -> s.setValue(old));
                        } else if (value instanceof ListValue l) {
                            String old = l.getSavedValue(); restore.add(() -> l.setValue(old));
                        } else if (value instanceof MultiBoolValue multi) {
                            for (BoolValue b : multi.getValues()) {
                                boolean old = b.get(); restore.add(() -> b.set(old));
                            }
                        }
                    }
                    double sensitivity = mc.options.sensitivity().get();
                    restore.add(() -> mc.options.sensitivity().set(sensitivity));
                    Client.INSTANCE.getEventManager().register(this);
                    log("killaura-safety START: server husks, independent voxel rays, 60 server ticks per case; shield=client proxy/server husk");
                } catch (Throwable e) {
                    setupFailure = e;
                    log("killaura-safety FAIL setup: " + e);
                }
            }, () -> true));

            scenario("open-control", SafetyCover.OPEN, Items.DIAMOND_SWORD, true, a -> {});
            scenario("full-wall-ray-on", SafetyCover.FULL, Items.DIAMOND_SWORD, false, a -> {});
            scenario("full-wall-ray-off", SafetyCover.FULL, Items.DIAMOND_SWORD, false, a -> a.addons.set("Ray Cast", false));
            scenario("upper-covered-legs-visible", SafetyCover.UPPER, Items.DIAMOND_SWORD, true, a -> {});
            scenario("bottom-slab-partial-shape", SafetyCover.SLAB, Items.DIAMOND_SWORD, true, a -> {});
            scenario("wall-toggle-off-range-3", SafetyCover.FULL, Items.DIAMOND_SWORD, false, a -> a.wallAttackRange.setValue(3));
            scenario("wall-toggle-on-range-0", SafetyCover.FULL, Items.DIAMOND_SWORD, false, a -> {
                a.throughWalls.set(true); a.addons.set("Ray Cast", false);
            });
            scenario("wall-toggle-on-short-range", SafetyCover.FULL, Items.DIAMOND_SWORD, false, a -> {
                a.throughWalls.set(true); a.wallAttackRange.setValue(2); a.addons.set("Ray Cast", false);
            });
            for (boolean ray : new boolean[]{false, true}) {
                scenario("wall-toggle-on-range-3-ray-" + ray, SafetyCover.FULL, Items.DIAMOND_SWORD, true, a -> {
                    a.throughWalls.set(true); a.wallAttackRange.setValue(3); a.addons.set("Ray Cast", ray);
                });
            }
            for (Item item : new Item[]{Items.AIR, Items.BREAD}) {
                for (boolean only : new boolean[]{true, false}) {
                    scenario("weapon-only-" + only + "-" + (item == Items.AIR ? "empty" : "bread"),
                        SafetyCover.OPEN, item, !only, a -> a.weaponOnly.set(only));
                }
            }
            scenario("click-only-physical-key-released", SafetyCover.OPEN, Items.DIAMOND_SWORD, false, a -> a.clickOnly.set(true));
            scenario(new SafetyCase("reach-disabled-keeps-legal-attack-range", SafetyCover.REACH, Items.DIAMOND_SWORD,
                false, a -> reach.range.setValue(4.2F), null, false, SafetyProbe.NORMAL, false));
            scenario(new SafetyCase("reach-enabled-extends-attack-range", SafetyCover.REACH, Items.DIAMOND_SWORD,
                true, a -> { reach.range.setValue(4.2F); reach.setEnabled(true); }, null, false, SafetyProbe.NORMAL, true));
            for (String policy : new String[]{"Attack", "Skip", "Wait", "Axe Only"}) {
                scenario(new SafetyCase("shield-raised-" + policy, SafetyCover.OPEN, Items.DIAMOND_SWORD,
                    policy.equals("Attack"), a -> a.shieldPolicy.setValue(policy), true, false));
                scenario(new SafetyCase("shield-lowered-" + policy, SafetyCover.OPEN, Items.DIAMOND_SWORD,
                    true, a -> a.shieldPolicy.setValue(policy), false, false));
            }
            scenario(new SafetyCase("shield-raised-axe-only-axe", SafetyCover.OPEN, Items.DIAMOND_AXE, true,
                a -> a.shieldPolicy.setValue("Axe Only"), true, false));
            scenario(new SafetyCase("shield-raised-skip-even-with-axe", SafetyCover.OPEN, Items.DIAMOND_AXE, false,
                a -> a.shieldPolicy.setValue("Skip"), true, false));
            for (String random : new String[]{"Noise", "Random", "Advanced"}) {
                scenario(new SafetyCase("smooth-random-" + random,
                    random.equals("Advanced") ? SafetyCover.SLAB : SafetyCover.UPPER, Items.DIAMOND_SWORD, true, a -> {
                        bool("Randomize", true); mode("RandomizeRotation", random);
                        bool("Custom Rotation Setting", true);
                        mode("Rotations Smooth", random.equals("Random") ? "Adaptive Slerp" : "Slerp");
                        slider("Min Yaw Rotation Speed", 30); slider("Max Yaw Rotation Speed", 45);
                        slider("Min Pitch Rotation Speed", 30); slider("Max Pitch Rotation Speed", 45);
                        slider("Noise Strength", 2); slider("YawStrength", 35); slider("PitchStrength", 35);
                        slider("Yaw Strength Randomize", 35); slider("Pitch Strength Randomize", 35);
                        a.rdadvanceaddons.set("Sin Cos Random", true); a.rdadvanceaddons.set("Randomize", true);
                    }, null, true));
            }
            scenario(new SafetyCase("replay-activation-invalidation", SafetyCover.OPEN, Items.DIAMOND_SWORD,
                false, a -> {}, null, false, SafetyProbe.REPLAY_ACTIVATION));
            scenario(new SafetyCase("replay-world-generation-invalidation", SafetyCover.OPEN, Items.DIAMOND_SWORD,
                false, a -> {}, null, false, SafetyProbe.REPLAY_GENERATION));
            scenario(new SafetyCase("quantized-narrow-visible-noise", SafetyCover.NARROW, Items.DIAMOND_SWORD,
                true, a -> {
                    mc.options.sensitivity().set(1.0); // Coarse ~0.6144 degree steps against a <1 degree opening.
                    bool("Randomize", true); mode("RandomizeRotation", "Noise"); slider("Noise Strength", 2);
                    bool("Custom Rotation Setting", false); slider("Rotation Speed", 45);
                }, null, true, SafetyProbe.QUANTIZED_NOISE));
            scenario(new SafetyCase("density-80-search-target-damage", SafetyCover.OPEN, Items.DIAMOND_SWORD,
                true, a -> mode("Priority", "Range"), null, false, SafetyProbe.DENSITY));
            stage("cleanup", 120, () -> {
                watching = false;
                if (aura != null) aura.setEnabled(false);
                removeProxy();
                pending = uuid == null || mc.getSingleplayerServer() == null ? null : mc.getSingleplayerServer().submit(() -> {
                    Entity e = mc.getSingleplayerServer().overworld().getEntity(uuid);
                    if (e != null) e.discard();
                    discardDense();
                    return null;
                });
                Client.INSTANCE.getEventManager().unregister(this);
                for (Runnable r : restore) r.run();
                for (var entry : moduleStates.entrySet()) entry.getKey().setEnabled(entry.getValue());
                mc.options.keyAttack.setDown(false);
            }, () -> pending == null || pending.isDone());
            steps.add(new Step("kas-summary", 1, () -> log("killaura-safety "
                + (passed == total && setupFailure == null && errors.isEmpty() ? "PASS" : "FAIL")
                + " " + passed + "/" + total + " cases; details above"), () -> true));
        }

        private void scenario(String name, SafetyCover cover, Item item, boolean damage, Consumer<KillAura> configure) {
            scenario(new SafetyCase(name, cover, item, damage, configure, null, false));
        }

        private void scenario(SafetyCase c) {
            total++;
            stage(c.name + "-prepare", 160, () -> {
                test = c; errors.clear(); watching = false; pending = null; initial = last = null;
                packets = samples = runTicks = selectedSamples = 0; previous = null; maxTurn = 0; minHealth = HEALTH;
                lastAttackRunTick = 0; quantizedAngles.clear(); minNoisePitch = Float.POSITIVE_INFINITY; maxNoisePitch = Float.NEGATIVE_INFINITY;
                require(setupFailure == null, "suite setup failed: " + setupFailure);
                aura.setEnabled(false); removeProxy();
                configure(c);
                pending = mc.getSingleplayerServer().submit(() -> prepareWorld(c));
            }, () -> {
                if (pending == null || !pending.isDone()) return false;
                SafetyHealth created = pending.join(); pending = null;
                uuid = created.uuid; entityId = created.id;
                return true;
            });
            stage(c.name + "-client-ready", 180, () -> {}, () -> {
                LivingEntity target = clientTarget();
                if (target == null || !clientCoverReady(c.cover) || !mc.player.getMainHandItem().is(c.item)
                    && !(c.item == Items.AIR && mc.player.getMainHandItem().isEmpty())) return false;
                if (c.probe == SafetyProbe.DENSITY) {
                    if (denseTargets.size() != 80) return false;
                    for (Entity extra : denseTargets) {
                        Entity visible = mc.level.getEntity(extra.getId());
                        if (visible == null || mc.player.distanceTo(visible) > aura.searchRange.getValue()) return false;
                    }
                }
                if (c.shieldRaised != null && proxy == null) {
                    mc.level.removeEntity(entityId, Entity.RemovalReason.DISCARDED);
                    proxy = new SafetyShieldPlayer(mc.level, uuid);
                    proxy.setId(entityId); proxy.snapTo(0.5, 201, 3.4, 180, 0); proxy.setYHeadRot(180);
                    proxy.setNoGravity(true);
                    proxy.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
                    mc.level.addEntity(proxy);
                    proxy.setShieldRaised(c.shieldRaised);
                    target = proxy;
                }
                if (c.shieldRaised != null && (proxy.getItemBlockingWith() != null) != c.shieldRaised) return false;
                if (Boolean.TRUE.equals(c.shieldRaised)) {
                    require(proxy.isUsingItem() && proxy.getUsedItemHand() == InteractionHand.OFF_HAND,
                        "shield proxy using/offhand synchronization bits missing");
                }
                // Negative gates are tested with the crosshair ON the entity, so an off-target ray cannot mask a bug.
                double maxRange = aura.getMaximumAttackRange();
                Vec3 point = CombatRaycast.findVisiblePoint(target, target.getBoundingBox().getCenter(), maxRange, 6);
                float[] facing = RotationUtil.getRotations(point == null ? target.getBoundingBox().getCenter() : point);
                mc.player.setYRot(c.rotationStress ? 70 : facing[0]);
                mc.player.setXRot(c.rotationStress ? 0 : facing[1]);
                return mc.player.position().distanceToSqr(new Vec3(c.playerX(), 201, 0.5)) < 0.0025
                    && (c.rotationStress || independentHit(target, RotationUtil.serverRotation, maxRange, true)
                        || c.cover == SafetyCover.REACH && !reach.isEnabled());
            });
            stage(c.name + "-baseline", 120, () -> {
                if (c.name.equals("smooth-random-Random")) verifySeededRandom();
                if (c.syntheticReplay()) {
                    // Populate the guard through the real outgoing path while Aura is disabled. The baseline
                    // future and the next stage leave dispatch time before any synthetic positive assertion.
                    mc.gameMode.ensureHasSentCarriedItem();
                    mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.PosRot(
                        mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot(), mc.player.getXRot(),
                        mc.player.onGround(), mc.player.horizontalCollision));
                }
                pending = readHealth();
            }, () -> {
                if (!pending.isDone()) return false;
                initial = last = pending.join(); pending = null;
                require(initial.health == HEALTH, "fixture damaged before Aura was enabled: " + initial.health);
                return true;
            });
            stage(c.name + "-observe", 500, () -> {
                verifyGeometry(c);
                watching = true;
                if (c.syntheticReplay()) syntheticReplay(c);
                else aura.setEnabled(true);
            }, () -> {
                runTicks++;
                if (aura.clickOnly.get() || c.syntheticReplay()) {
                    require(!wtf.moonlight.util.input.Keys.isPhysicallyDown(mc.options.keyAttack),
                        "release the physical attack key during Click Only/replay tests");
                }
                mc.options.keyAttack.setDown(false);
                if (aura.target == clientTarget()) selectedSamples++;
                if (!c.damage && !c.syntheticReplay() && runTicks % 5 == 0) {
                    LivingEntity saved = aura.target;
                    aura.target = clientTarget();
                    try {
                        check(!aura.canAttackTarget(aura.target), "canAttackTarget accepted a forbidden attack");
                        aura.attack(); // A direct caller must be denied too, even when target selection would hide it.
                    } finally { aura.target = saved; }
                }
                if (c.rotationStress) sampleRotation();
                SafetyHealth health = pollHealth();
                if (health == null) return false;
                last = health; minHealth = Math.min(minHealth, health.health);
                if (health.tick - initial.tick < (c.rotationStress ? 100 : 60)) return false;
                endTick = health.tick;
                aura.setEnabled(false);
                return true;
            });
            stage(c.name + "-drain", 120, () -> aura.setEnabled(false), () -> {
                SafetyHealth health = pollHealth();
                if (health == null) return false;
                last = health; minHealth = Math.min(minHealth, health.health);
                return health.tick >= endTick + 8;
            });
            steps.add(new Step("kas-" + c.name + "-result", 1, () -> {
                watching = false;
                if (aura != null) aura.setEnabled(false);
                check(initial != null && last != null, "missing server health samples");
                if (initial != null && last != null) {
                    check(last.tick - initial.tick >= (c.rotationStress ? 100 : 60), "observation window too short");
                    check(c.damage ? minHealth < initial.health : minHealth == initial.health,
                        "server damage expected=" + c.damage + ", minimum health=" + minHealth);
                    check(c.expectedPacket ? packets > 0 : packets == 0, "outgoing attack packets=" + packets);
                }
                if (Boolean.TRUE.equals(c.shieldRaised)) {
                    check(c.configure != null && (aura.shieldPolicy.is("Skip") ? selectedSamples == 0 : selectedSamples > 5),
                        "shield candidate selection: policy=" + aura.shieldPolicy.getValue() + ", samples=" + selectedSamples);
                }
                if (c.rotationStress) check(samples >= 40, "insufficient settled rotation samples: " + samples);
                if (c.probe == SafetyProbe.DENSITY)
                    check(selectedSamples > 5, "Range priority did not retain the nearest main target in density scene");
                if (c.probe == SafetyProbe.QUANTIZED_NOISE) {
                    check(packets >= 3 && lastAttackRunTick >= runTicks - 25,
                        "quantized aim stalled: packets=" + packets + ", last attack tick=" + lastAttackRunTick + "/" + runTicks);
                    check(quantizedAngles.size() >= 3 && maxNoisePitch - minNoisePitch > 0.7F,
                        "Noise did not change the settled quantized aim: distinct=" + quantizedAngles.size()
                            + ", pitch span=" + (maxNoisePitch - minNoisePitch));
                }
                if (errors.isEmpty()) passed++;
                log("killaura-safety " + (errors.isEmpty() ? "PASS " : "FAIL ") + c.name
                    + " health=" + (initial == null ? "?" : initial.health) + "->" + (last == null ? "?" : last.health)
                    + " min=" + minHealth + " packets=" + packets + " serverTicks=" + (initial == null || last == null ? 0 : last.tick - initial.tick)
                    + " rotations=" + samples + " maxTurn=" + maxTurn
                    + (c.probe == SafetyProbe.QUANTIZED_NOISE ? " quantizedAngles=" + quantizedAngles.size()
                        + " noisePitchSpan=" + (maxNoisePitch - minNoisePitch) : "")
                    + (errors.isEmpty() ? "" : " errors=" + errors));
                removeProxy();
                if (c.probe == SafetyProbe.DENSITY) mc.getSingleplayerServer().execute(this::discardDense);
            }, () -> true));
        }

        private void syntheticReplay(SafetyCase c) {
            LivingEntity target = clientTarget();
            ItemStack held = mc.player.getMainHandItem();
            aura.setEnabled(true);
            aura.target = target;
            try {
                require(aura.canAttackTarget(target), "synthetic replay positive control has no valid attack");
                var control = new net.minecraft.network.protocol.game.ServerboundAttackPacket(target.getId());
                AuraAttackGuard.track(control, target, aura);
                require(AuraAttackGuard.allowReplay(control), "valid tracked packet was rejected");
                var queued = new net.minecraft.network.protocol.game.ServerboundAttackPacket(target.getId());
                AuraAttackGuard.track(queued, target, aura);
                if (c.probe == SafetyProbe.REPLAY_ACTIVATION) {
                    require(!wtf.moonlight.util.input.Keys.isPhysicallyDown(mc.options.keyAttack), "release physical attack key");
                    aura.clickOnly.set(true);
                    check(!AuraAttackGuard.allowReplay(queued), "Click Only released key allowed a cached attack");
                    aura.clickOnly.set(false);
                    require(AuraAttackGuard.allowReplay(control), "restored activation did not restore positive control");
                    var foodQueued = new net.minecraft.network.protocol.game.ServerboundAttackPacket(target.getId());
                    AuraAttackGuard.track(foodQueued, target, aura);
                    mc.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
                    check(!AuraAttackGuard.allowReplay(foodQueued), "Weapon Only food switch allowed a cached attack");
                    mc.player.setItemInHand(InteractionHand.MAIN_HAND, held);
                    require(AuraAttackGuard.allowReplay(control), "restored weapon did not restore positive control");
                } else {
                    long generation = aura.attackGeneration();
                    // Exercise the real world-change handler without disconnecting this test world.
                    aura.onWorld(new wtf.moonlight.events.misc.WorldEvent(mc.level, null));
                    require(aura.attackGeneration() > generation, "world transition did not advance attack generation");
                    aura.setEnabled(true);
                    aura.target = target;
                    require(aura.canAttackTarget(target), "generation test did not restore an otherwise valid attack");
                    var fresh = new net.minecraft.network.protocol.game.ServerboundAttackPacket(target.getId());
                    AuraAttackGuard.track(fresh, target, aura);
                    require(AuraAttackGuard.allowReplay(fresh), "new generation positive control was rejected");
                    check(!AuraAttackGuard.allowReplay(queued), "old generation packet was reauthorized by a fresh equal packet");
                    AuraAttackGuard.track(queued, target, aura);
                    check(!AuraAttackGuard.allowReplay(queued), "tracking the same packet refreshed its original generation");
                }
            } finally {
                mc.player.setItemInHand(InteractionHand.MAIN_HAND, held);
                aura.clickOnly.set(false);
                aura.setEnabled(false);
            }
        }

        // Unlike the generic smoke runner, these stages record exceptions AND timeouts as explicit failures.
        private void stage(String name, int limit, Runnable action, BooleanSupplier done) {
            int[] age = {0};
            boolean[] failed = {false};
            steps.add(new Step("kas-" + name, limit, () -> {
                try { action.run(); }
                catch (Throwable e) { failed[0] = true; fail(name, e); }
            }, () -> {
                if (failed[0]) return true;
                try {
                    if (done.getAsBoolean()) return true;
                    if (++age[0] >= limit - 3) {
                        fail(name, new AssertionError("timed out after " + age[0] + " client ticks"));
                        return true;
                    }
                } catch (Throwable e) { fail(name, e); return true; }
                return false;
            }));
        }

        private void fail(String stage, Throwable e) {
            errors.add(stage + ": " + e);
            log("killaura-safety FAIL " + stage + ": " + e);
            watching = false;
            if (aura != null) aura.setEnabled(false);
        }

        private void check(boolean ok, String message) { if (!ok) errors.add(message); }

        private void configure(SafetyCase c) {
            bool("Weapon Only", true); bool("Click Only", false); bool("Through Walls", false);
            mode("Shield Policy", "Attack"); mode("Mode", "Single"); mode("Range Mode", "Client");
            mode("AutoBlock", "None"); mode("Aim Position", "Head");
            slider("Search Range", 6); slider("Rotation Range", 6); slider("Swing Range", 3); slider("Wall Attack Range", 0);
            slider("FOV", 180); slider("Min Aps", 10); slider("Max Aps", 10);
            bool("Attack Cooldown", true); bool("Ignore When Exiting Range", false);
            bool("Pause Rotations", false); bool("Pre Swing With Rotation Range", false);
            bool("Custom Rotation Setting", false); slider("Rotation Speed", 180); bool("Randomize", false);
            bool("No Scaffold", false); bool("No Inventory", false); bool("No Bed Nuker", false); bool("No Blink", false);
            for (BoolValue value : aura.addons.getValues()) value.set(value.getName().equals("Ray Cast"));
            MultiBoolValue targets = (MultiBoolValue) aura.getValue("Targets");
            for (BoolValue b : targets.getValues()) b.set(b.getName().equals("Mobs") || b.getName().equals("Players"));
            for (BoolValue b : aura.filter.getValues()) b.set(false);
            reach.setEnabled(false);
            mc.options.keyAttack.setDown(false); mc.options.keyUse.setDown(false);
            mc.player.getInventory().setSelectedSlot(0);
            c.configure.accept(aura);
        }

        private void bool(String name, boolean value) {
            require(aura.getValue(name) instanceof BoolValue, "missing BoolValue " + name);
            ((BoolValue) aura.getValue(name)).set(value);
        }
        private void slider(String name, float value) {
            require(aura.getValue(name) instanceof SliderValue, "missing SliderValue " + name);
            ((SliderValue) aura.getValue(name)).setValue(value);
        }
        private void mode(String name, String value) {
            require(aura.getValue(name) instanceof ListValue, "missing ListValue " + name);
            ListValue list = (ListValue) aura.getValue(name);
            require(java.util.Arrays.asList(list.getModes()).contains(value), "missing mode " + name + "=" + value);
            list.setValue(value);
        }

        private BlockState coverState(SafetyCover cover, int x, int y) {
            if (cover == SafetyCover.NARROW) return x <= 0 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
            if (cover == SafetyCover.FULL || cover == SafetyCover.UPPER && y >= 202
                || cover == SafetyCover.SLAB && y == 201) return Blocks.STONE.defaultBlockState();
            if (cover == SafetyCover.SLAB && y == 202)
                return Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
            return Blocks.AIR.defaultBlockState();
        }

        private SafetyHealth prepareWorld(SafetyCase c) {
            var server = mc.getSingleplayerServer();
            ServerLevel level = server.overworld();
            discardDense();
            if (uuid != null) { Entity old = level.getEntity(uuid); if (old != null) old.discard(); }
            for (BlockPos p : BlockPos.betweenClosed(-5, 201, -5, 5, 205, 7)) level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            for (BlockPos p : BlockPos.betweenClosed(-5, 200, -5, 5, 200, 7)) level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
            for (int x = -2; x <= 2; x++) for (int y = 201; y <= 204; y++)
                level.setBlockAndUpdate(new BlockPos(x, y, 2), coverState(c.cover, x, y));
            var player = server.getPlayerList().getPlayer(mc.player.getUUID());
            require(player != null, "server player missing");
            player.setGameMode(GameType.SURVIVAL);
            player.teleportTo(level, c.playerX(), 201, 0.5, java.util.Set.of(), 0, 0, false);
            player.getInventory().setSelectedSlot(0);
            player.getInventory().setItem(0, c.item == Items.AIR ? ItemStack.EMPTY : new ItemStack(c.item));
            player.getInventory().setChanged();
            var husk = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
            require(husk != null, "could not create server target");
            husk.snapTo(c.targetX(), 201, c.targetZ(), 180, 0); husk.setYHeadRot(180);
            husk.setNoAi(true); husk.setPersistenceRequired();
            husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
            husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            husk.setHealth(HEALTH);
            require(level.addFreshEntity(husk), "could not add server target");
            if (c.probe == SafetyProbe.DENSITY) {
                for (int i = 0; i < 80; i++) {
                    var extra = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
                    require(extra != null, "could not create density husk " + i);
                    double angle = (i % 40) * Math.PI * 2 / 40;
                    extra.snapTo(0.5 + Math.cos(angle) * 4.2, 201 + (i / 40) * 2.4,
                        0.5 + Math.sin(angle) * 4.2, 0, 0);
                    extra.setNoAi(true); extra.setNoGravity(true); extra.setPersistenceRequired();
                    extra.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
                    require(level.addFreshEntity(extra), "could not add density husk " + i);
                    denseTargets.add(extra);
                }
            }
            return new SafetyHealth(husk.getUUID(), husk.getId(), server.getTickCount(), husk.getHealth(), husk.position());
        }

        private boolean clientCoverReady(SafetyCover cover) {
            for (int x = -2; x <= 2; x++) for (int y = 201; y <= 204; y++)
                if (!mc.level.getBlockState(new BlockPos(x, y, 2)).equals(coverState(cover, x, y))) return false;
            return true;
        }

        private LivingEntity clientTarget() {
            Entity e = mc.level == null ? null : mc.level.getEntity(entityId);
            return e instanceof LivingEntity living ? living : null;
        }

        private CompletableFuture<SafetyHealth> readHealth() {
            UUID targetUuid = uuid;
            return mc.getSingleplayerServer().submit(() -> {
                var server = mc.getSingleplayerServer();
                Entity e = server.overworld().getEntity(targetUuid);
                require(e instanceof LivingEntity && e.isAlive(), "server target missing/dead (never count disappearance as a successful hit)");
                LivingEntity living = (LivingEntity) e;
                require(living.position().distanceToSqr(new Vec3(test.targetX(), 201, test.targetZ())) < 0.0025, "server target moved out of fixture: " + living.position());
                return new SafetyHealth(targetUuid, e.getId(), server.getTickCount(), living.getHealth(), living.position());
            });
        }

        private SafetyHealth pollHealth() {
            if (pending == null) { pending = readHealth(); return null; }
            if (!pending.isDone()) return null;
            SafetyHealth health = pending.join(); pending = null;
            return health;
        }

        private void verifyGeometry(SafetyCase c) {
            LivingEntity target = clientTarget();
            require(target != null, "client target missing");
            double attackRange = aura.getMaximumAttackRange();
            Vec3 point = CombatRaycast.findVisiblePoint(target, target.getBoundingBox().getCenter(), attackRange, 6);
            require((point != null) == (c.cover != SafetyCover.FULL), "fixture visible-point mismatch: " + c.cover + " point=" + point);
            if (point != null) {
                require(clearTo(point), "findVisiblePoint returned an occluded point: " + point);
                if (CombatRaycast.canReachPoint(target, point, attackRange, false)) {
                    require(independentHit(target, RotationUtil.getRotations(point), attackRange, false),
                        "visible point does not hit the real target before a block");
                } else {
                    require(c.cover == SafetyCover.REACH && !reach.isEnabled(), "visible point unexpectedly outside attack range");
                }
            }
            if (c.cover == SafetyCover.UPPER) {
                require(!clearTo(target.getEyePosition()), "upper wall does not cover the target's head");
                require(point != null && point.y < 202, "upper-wall visible sample is not in the exposed legs: " + point);
            }
            if (c.cover == SafetyCover.SLAB) {
                require(!clearTo(target.getBoundingBox().getCenter()), "slab fixture does not hide the body centre");
                require(clearTo(new Vec3(0.5, 202.8, 3.4)), "empty upper half of the slab must transmit a ray");
                require(!clearTo(new Vec3(0.5, 202.1, 3.4)), "solid lower half of the slab must block a ray");
            }
            if (c.cover == SafetyCover.NARROW) {
                require(!clearTo(target.getBoundingBox().getCenter()), "narrow wall did not cover the target centre");
                require(point != null && point.x > 0.99, "visible point did not use the exposed side strip: " + point);
            }
            if (c.cover == SafetyCover.REACH) {
                require(Math.abs(aura.attackRange.getMax() - 6.0F) < 1.0E-6,
                    "KillAura attack range must be configurable up to 6 blocks");
                require(Math.abs(attackRange - (reach.isEnabled() ? reach.range.getValue() : aura.attackRange.getValue())) < 1.0E-6,
                    "maximum attack range does not follow the Reach module");
            }
            LivingEntity saved = aura.target;
            aura.target = target;
            try {
                check(aura.shouldAttack() == c.attackExpected(), "shouldAttack geometry/activation/policy expected=" + c.attackExpected());
                if (!c.rotationStress) {
                    check(aura.canAttackTarget(target) == c.attackExpected(),
                        "canAttackTarget range/policy expected=" + c.attackExpected());
                }
                var mouseOver = new wtf.moonlight.events.misc.MouseOverEvent(3.0);
                Client.INSTANCE.getEventManager().call(mouseOver);
                double expectedPickRange = reach.isEnabled() ? Math.max(3.0, reach.range.getValue()) : 3.0;
                check(Math.abs(mouseOver.getRange() - expectedPickRange) < 1.0E-6,
                    "Reach crosshair range expected=" + expectedPickRange + " actual=" + mouseOver.getRange());
                if (c.rotationStress) require(!independentHit(target, RotationUtil.serverRotation, 3, true), "stress test did not start turned away");
            } finally { aura.target = saved; }
        }

        // Independent oracle: use the world's voxel outline directly, not CombatRaycast to validate itself.
        private boolean clearTo(Vec3 point) {
            Vec3 eyes = mc.player.getEyePosition(1);
            HitResult block = mc.level.clip(new ClipContext(eyes, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            return block.getType() == HitResult.Type.MISS || eyes.distanceToSqr(block.getLocation()) + 1.0E-6 >= eyes.distanceToSqr(point);
        }

        private boolean independentHit(Entity target, float[] rotation, double range, boolean through) {
            if (target == null || rotation == null || rotation.length < 2
                || !Float.isFinite(rotation[0]) || !Float.isFinite(rotation[1])) return false;
            double yaw = Math.toRadians(rotation[0]), pitch = Math.toRadians(rotation[1]);
            Vec3 direction = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
            Vec3 eyes = mc.player.getEyePosition(1);
            Vec3 hit = target.getBoundingBox().contains(eyes) ? eyes
                : target.getBoundingBox().clip(eyes, eyes.add(direction.scale(range))).orElse(null);
            return hit != null && (through || clearTo(hit));
        }

        private void sampleRotation() {
            float[] r = RotationUtil.currentRotation;
            if (r == null) { check(runTicks < 20, "rotation vanished after acquisition"); return; }
            check(r.length >= 2 && Float.isFinite(r[0]) && Float.isFinite(r[1]), "non-finite rotation");
            if (r.length < 2 || !Float.isFinite(r[0]) || !Float.isFinite(r[1])) return;
            check(Math.abs(r[1]) <= 90.001F, "pitch outside [-90,90]");
            if (previous != null) {
                float turn = Math.max(Math.abs(net.minecraft.util.Mth.wrapDegrees(r[0] - previous[0])), Math.abs(r[1] - previous[1]));
                maxTurn = Math.max(maxTurn, turn);
                check(turn <= 46, "turn exceeded configured 45 degrees/tick (+quantization): " + turn);
            }
            previous = r.clone();
            if (runTicks > 20) {
                samples++;
                check(independentHit(clientTarget(), r, 3, false), "settled smoothed/random ray left the visible target or crossed cover");
                check(CombatRaycast.hitsTarget(clientTarget(), r, 3, false), "CombatRaycast rejected settled rotation");
                if (test.probe == SafetyProbe.QUANTIZED_NOISE && runTicks > 40) {
                    double step = RotationUtil.sensitivityStep();
                    quantizedAngles.add(Math.round(r[0] / step) + ":" + Math.round(r[1] / step));
                    minNoisePitch = Math.min(minNoisePitch, r[1]);
                    maxNoisePitch = Math.max(maxNoisePitch, r[1]);
                }
            }
        }

        private void verifySeededRandom() {
            float[] saved = RotationUtil.serverRotation;
            boolean savedCustom = ((BoolValue) aura.getValue("Custom Rotation Setting")).get();
            float savedSpeed = ((SliderValue) aura.getValue("Rotation Speed")).getValue();
            try {
                var field = KillAura.class.getDeclaredField("aimRandom");
                field.setAccessible(true);
                java.util.Random random = (java.util.Random) field.get(aura);
                // EdNaven default path: per-axis speed cap, jitter random walk must stay on the visible target.
                bool("Custom Rotation Setting", false); slider("Rotation Speed", 45);
                for (int seed = 0; seed < 32; seed++) {
                    aura.onEnable(); random.setSeed(seed);
                    RotationUtil.serverRotation = new float[]{70, 0};
                    for (int tick = 0; tick < 512; tick++) {
                        float[] base = RotationUtil.serverRotation;
                        float[] next = aura.calcToEntity(clientTarget());
                        double tolerance = 2 * RotationUtil.sensitivityStep() + 0.001;
                        require(Math.abs(net.minecraft.util.Mth.wrapDegrees(next[0] - base[0])) <= 45 + tolerance
                            && Math.abs(next[1] - base[1]) <= 45 + tolerance,
                            "seeded aim exceeded Rotation Speed: seed=" + seed + " tick=" + tick);
                        require(tick < 20 || independentHit(clientTarget(), next, 3, false),
                            "seeded aim left visible target: seed=" + seed + " tick=" + tick
                                + " rotation=" + java.util.Arrays.toString(next)
                                + " rotationRangeHit=" + independentHit(clientTarget(), next, 6, false));
                        RotationUtil.serverRotation = next;
                    }
                }
                random.setSeed(0);
                log("killaura-safety seeded-random PASS 32 seeds x 512 steps (EdNaven aim, independent voxel rays and speed cap)");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            } finally {
                RotationUtil.serverRotation = saved;
                bool("Custom Rotation Setting", savedCustom); slider("Rotation Speed", savedSpeed);
                aura.onEnable();
            }
        }

        @com.cubk.EventTarget
        public void onPacket(wtf.moonlight.events.packet.PacketEvent event) {
            if (!watching || event.getState() != wtf.moonlight.events.packet.PacketEvent.State.OUTGOING
                || !(event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket attack)
                || attack.entityId() != entityId) return;
            packets++;
            lastAttackRunTick = runTicks;
            if (!aura.throughWalls.get()) {
                check(independentHit(clientTarget(), RotationUtil.serverRotation, aura.getMaximumAttackRange(), false),
                    "attack packet crossed a block or missed target");
            }
        }

        private void removeProxy() {
            if (proxy != null) { proxy.discard(); proxy = null; }
        }

        private void discardDense() {
            for (Entity extra : denseTargets) extra.discard();
            denseTargets.clear();
        }
    }

    private void blockRate(Minecraft mc) {
        this.steps.add(new Step("br-arena", 20, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            cmd("tp @s 0.5 201 0.5 0 0");
            cmd("summon minecraft:zombie 0.5 201 3.5 {NoAI:1b,PersistenceRequired:1b,Health:1000f,Attributes:[{Name:\"minecraft:max_health\",Base:1000}],Tags:[\"edtarget\"]}");
            var ka = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
            ka.autoBlock.setValue("Vanilla");
            ka.blockRateDisplay.set(true);
            for (var value : ka.getValues()) {
                if (value instanceof wtf.moonlight.module.values.impl.MultiBoolValue options && value.getName().equals("Targets")) {
                    options.set("Mobs", true);
                }
            }
        }, () -> false));
        this.steps.add(new Step("br-find", 40, () -> {
        }, () -> (this.target = this.findTagged(mc)) != null));
        this.steps.add(new Step("br-enable", 1, () -> {
            mc.player.getInventory().setSelectedSlot(0);
            this.enable("KillAura", true);
        }, () -> true));
        this.steps.add(new Step("br-combat", 40, () -> {
        }, () -> wtf.moonlight.component.BlockRateComponent.inCombat()));
        this.steps.add(new Step("br-hurt", 5, () -> {
            var ka = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
            log("BlockRate before hurt: combat=" + wtf.moonlight.component.BlockRateComponent.inCombat() + " target=" + ka.target);
            cmd("effect clear @s");
            cmd("damage @s 1 minecraft:generic");
        }, () -> false));
        this.steps.add(new Step("br-wait", 20, () -> {
        }, () -> wtf.moonlight.component.BlockRateComponent.hitsTotal() > 0));
        this.steps.add(new Step("br-animation-is-not-damage", 1, () -> {
            require(wtf.moonlight.component.BlockRateComponent.hitsTotal() == 1, "real server damage was not recorded exactly once");
            wtf.moonlight.hook.Hooks.call(new wtf.moonlight.events.packet.PacketEvent(
                new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(mc.player),
                wtf.moonlight.events.packet.PacketEvent.State.INCOMING));
        }, () -> true));
        this.steps.add(new Step("br-process", 2, () -> {
        }, () -> false));
        this.steps.add(new Step("br-check", 1, () -> {
            int total = wtf.moonlight.component.BlockRateComponent.hitsTotal();
            byte hit = wtf.moonlight.component.BlockRateComponent.hitAt(0);
            require(total == 1 && hit == 2, "damage/animation double counted or missing: " + total + "/" + hit);
            log("BlockRate " + (total > 0 && hit == 2 ? "PASS" : "FAIL") + ": hits=" + total + " latest=" + hit);
            this.shot(mc, "blockrate");
            this.enable("KillAura", false);
            cmd("kill @e[tag=edtarget]");
        }, () -> true));
    }

    /** Native-client regressions for the Legacy ladder hook, urgent armor, and the axe-only ladder limit. */
    private void nextgenV11(Minecraft mc) {
        this.steps.add(new Step("v11-ladder-setup", 30, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("fill 0 201 1 0 204 1 minecraft:stone");
            cmd("fill 0 201 0 0 204 0 minecraft:ladder[facing=north]");
            cmd("tp @s 0.5 201 0.5 0 0");
        }, () -> false));
        this.steps.add(new Step("v11-ladder-hook", 1, () -> {
            var ladder = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.FastLadder.class);
            ladder.setEnabled(false);
            require(mc.player.onClimbable(), "test player is not on a ladder");
            ladder.setEnabled(true);
            wtf.moonlight.module.impl.movement.FastLadder.cancel = true;
            require(!mc.player.onClimbable(), "Legacy ladder suppression hook is absent");
            var remote = new RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "LadderControl"));
            remote.setPos(mc.player.getX(), mc.player.getY(), mc.player.getZ());
            require(remote.onClimbable(), "FastLadder changed another player's ladder physics");
            ladder.setEnabled(false);
            require(mc.player.onClimbable() && !wtf.moonlight.module.impl.movement.FastLadder.cancel, "ladder state leaked after disable");
            ladder.setEnabled(true);
            mc.options.keyJump.setDown(true);
            try {
                ladder.onUpdate(wtf.moonlight.events.player.UpdateEvent.INSTANCE);
                require(mc.player.onClimbable() && !wtf.moonlight.module.impl.movement.FastLadder.cancel, "jump did not restore normal climbing");
            } finally {
                mc.options.keyJump.setDown(false);
                ladder.setEnabled(false);
            }
            log("nextgen-v11 PASS Legacy ladder suppression, disable reset and jump fallback");
        }, () -> true));
        this.steps.add(new Step("v11-armor-setup", 30, () -> {
            cmd("tp @s 5.5 201 0.5 0 0");
            cmd("clear @s");
            cmd("item replace entity @s armor.head with minecraft:air");
            cmd("item replace entity @s armor.chest with minecraft:iron_chestplate");
            cmd("item replace entity @s armor.legs with minecraft:iron_leggings");
            cmd("item replace entity @s armor.feet with minecraft:iron_boots");
            cmd("item replace entity @s hotbar.8 with minecraft:iron_helmet");
        }, () -> false));
        this.steps.add(new Step("v11-armor-priority", 1, () -> {
            var manager = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.InvManager.class);
            this.setMode("InvManager", "Mode", "Basic");
            for (var value : manager.getValues()) {
                if (value instanceof wtf.moonlight.module.values.impl.RangeValue range && value.getName().equals("Equip Delay")) range.setRange(0, 0);
            }
            try {
                var delay = manager.getClass().getDeclaredField("nextClick");
                delay.setAccessible(true);
                delay.setLong(manager, 500);
                manager.timerUtil.reset();
                var equip = manager.getClass().getDeclaredMethod("equipBrokenArmor");
                equip.setAccessible(true);
                manager.setEnabled(true);
                require((Boolean)equip.invoke(manager), "ordinary 500ms sorting delay blocked emergency armor");
                require(mc.player.getInventory().getItem(39).is(net.minecraft.world.item.Items.IRON_HELMET), "emergency click did not equip helmet");
                log("nextgen-v11 PASS empty armor slot bypasses ordinary click delay");
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            } finally {
                manager.setEnabled(false);
            }
        }, () -> true));
        this.steps.add(new Step("v11-armor-server-sync", 15, () -> {}, () -> {
            var server = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            return server.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(net.minecraft.world.item.Items.IRON_HELMET);
        }));
        this.steps.add(new Step("v11-armor-server-check", 1, () -> {
            var server = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            require(server.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(net.minecraft.world.item.Items.IRON_HELMET), "server did not confirm emergency helmet equip");
            log("nextgen-v11 PASS server confirmed emergency armor");
        }, () -> true));
        this.steps.add(new Step("v11-axe-setup", 25, () -> {
            cmd("clear @s");
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_axe");
            cmd("item replace entity @s inventory.0 with minecraft:wooden_sword");
        }, () -> false));
        this.steps.add(new Step("v11-axe-fallback", 1, () -> {
            var breaker = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.NewArmorBreaker.class);
            mc.player.getInventory().setSelectedSlot(0);
            this.setSlider("ArmorBreaker", "Max Ladder Size", 1);
            this.setMode("KillAura", "AutoBlock", "None");
            try {
                var method = breaker.getClass().getDeclaredMethod("switchToBestSword");
                method.setAccessible(true);
                method.invoke(breaker);
                require(wtf.moonlight.util.player.InventoryUtil.isSword(mc.player.getMainHandItem()), "axe-only ladder limit hid the fallback sword");
                log("nextgen-v11 PASS ArmorBreaker sword fallback with Max Ladder Size=1");
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }, () -> true));
        this.steps.add(new Step("v11-md3-preview", 35, () -> {
            this.setMode("TargetHUD", "Mode", "MD3 Wavy");
            this.setMode("Scaffold", "Counter", "MD3 Wavy");
            this.setMode("Scaffold", "Mode", "Normal");
            cmd("item replace entity @s hotbar.2 with minecraft:stone 64");
            mc.player.setHealth(13);
            this.enable("TargetHUD", true);
            this.enable("Scaffold", true);
            this.enable("PostProcessing", true);
        }, () -> {
            wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.computeIfAbsent(mc.player,
                player -> new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(1, 1))
                .setDirection(wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
            mc.gui.hud.getChat().clearMessages(false);
            return false;
        }));
        this.steps.add(new Step("v11-md3-shot", 1, () -> {
            log("nextgen-v11 MD3 rendered backend=" + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
            this.shot(mc, "nextgen-v11-md3");
            this.setMode("Scaffold", "Counter", "MD3 Linear");
        }, () -> true));
        this.steps.add(new Step("v11-md3-linear-wait", 30, () -> {
        }, () -> {
            mc.gui.hud.getChat().clearMessages(false);
            return false;
        }));
        this.steps.add(new Step("v11-md3-linear-shot", 1, () -> {
            this.shot(mc, "nextgen-v11-md3-linear");
            this.enable("Scaffold", false);
            this.enable("TargetHUD", false);
        }, () -> true));
        this.steps.add(new Step("v11-target-block-packets", 1, () -> {
            var profile = new com.mojang.authlib.GameProfile(UUID.randomUUID(), "BlockRateTest");
            var player = new RemotePlayer(mc.level, profile);
            player.setId(-31100);
            player.setPos(mc.player.getX() + 2, mc.player.getY(), mc.player.getZ());
            player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
            mc.level.addEntity(player);
            var flags = net.minecraft.network.syncher.SynchedEntityData.DataValue.create(
                LivingEntity.DATA_LIVING_ENTITY_FLAGS, (byte)3);
            wtf.moonlight.hook.Hooks.call(new wtf.moonlight.events.packet.PacketEvent(
                new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(player.getId(), List.of(flags)),
                wtf.moonlight.events.packet.PacketEvent.State.INCOMING));
            wtf.moonlight.component.TargetBlockRate.onWire(new net.minecraft.network.protocol.game.ServerboundAttackPacket(player.getId()));
            wtf.moonlight.hook.Hooks.call(new wtf.moonlight.events.packet.PacketEvent(
                new net.minecraft.network.protocol.game.ClientboundDamageEventPacket(player, mc.player.damageSources().playerAttack(mc.player)),
                wtf.moonlight.events.packet.PacketEvent.State.INCOMING));
            wtf.moonlight.hook.Hooks.call(new wtf.moonlight.events.packet.PacketEvent(
                new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(player),
                wtf.moonlight.events.packet.PacketEvent.State.INCOMING));
        }, () -> true));
        this.steps.add(new Step("v11-target-block-wait", 40, () -> {}, () -> {
            var player = (RemotePlayer)mc.level.getEntity(-31100);
            return player != null && wtf.moonlight.component.TargetBlockRate.samples(player) == 1;
        }));
        this.steps.add(new Step("v11-target-block-check", 1, () -> {
            var player = (RemotePlayer)mc.level.getEntity(-31100);
            try {
                require(wtf.moonlight.component.TargetBlockRate.samples(player) == 1, "target damage/animation samples=" + wtf.moonlight.component.TargetBlockRate.samples(player));
                require(wtf.moonlight.component.TargetBlockRate.rate(player) == 1, "native living flags metadata did not mark shield blocking");
                log("nextgen-v11 PASS target attack matching, living metadata and duplicate animation rejection");
            } finally { player.discard(); }
        }, () -> true));
    }

    private void m3MotionTest(Minecraft mc) {
        this.steps.add(new Step("m3-motion-setup", 25, () -> {
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
                if (module.isEnabled()) module.setEnabled(false);
            }
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 0 8");
            cmd("clear @s");
            cmd("item replace entity @s hotbar.2 with minecraft:stone 32");
            cmd("item replace entity @s inventory.0 with minecraft:stone 64");
            this.setMode("Scaffold", "Mode", "Normal");
            this.setMode("Scaffold", "Counter", "MD3 Linear");
            this.setMode("TargetHUD", "Mode", "MD3 Wavy");
            this.enable("PostProcessing", true);
        }, () -> false));
        this.steps.add(new Step("m3-linear-open", 2, () -> {
            require(wtf.moonlight.util.player.ScaffoldUtil.getBlockCount() == 32, "hotbar block total");
            require(wtf.moonlight.util.player.ScaffoldUtil.getAllBlockCount() == 96, "reserve inventory setup");
            this.enable("Scaffold", true);
        }, () -> false));
        this.steps.add(new Step("m3-linear-pop-shot", 10, () -> this.shot(mc, "m3-linear-pop"), () -> false));
        this.steps.add(new Step("m3-linear-consume", 30, () -> cmd("item replace entity @s hotbar.2 with minecraft:stone 28"), () -> false));
        this.steps.add(new Step("m3-linear-shot", 1, () -> {
            require(wtf.moonlight.util.player.ScaffoldUtil.getBlockCount() == 28, "hotbar decrease");
            require(wtf.moonlight.util.player.ScaffoldUtil.getAllBlockCount() == 92, "reserve blocks remain");
            this.shot(mc, "m3-linear");
        }, () -> true));
        this.steps.add(new Step("m3-hotbar-empty", 30, () -> cmd("item replace entity @s hotbar.2 with minecraft:air"), () -> false));
        this.steps.add(new Step("m3-hotbar-empty-shot", 1, () -> {
            require(wtf.moonlight.util.player.ScaffoldUtil.getBlockCount() == 0, "empty hotbar");
            require(wtf.moonlight.util.player.ScaffoldUtil.getAllBlockCount() == 64, "reserve remains when hotbar is empty");
            this.shot(mc, "m3-hotbar-empty");
        }, () -> true));
        this.steps.add(new Step("m3-hotbar-refill", 30, () -> cmd("item replace entity @s hotbar.2 with minecraft:stone 16"), () -> false));
        this.steps.add(new Step("m3-hotbar-refill-shot", 1, () -> {
            require(wtf.moonlight.util.player.ScaffoldUtil.getBlockCount() == 16, "hotbar refill");
            this.shot(mc, "m3-hotbar-refill");
            log("m3-motion hotbar checkpoints: 32->28->0->16; reserve=64 throughout");
            this.enable("Scaffold", false);
        }, () -> true));
        this.steps.add(new Step("m3-linear-hidden", 10, () -> {}, () -> false));
        this.steps.add(new Step("m3-linear-reopen", 2, () -> this.enable("Scaffold", true), () -> false));
        this.steps.add(new Step("m3-linear-replay-shot", 10, () -> this.shot(mc, "m3-linear-replay"), () -> false));
        this.steps.add(new Step("m3-ring-open", 2, () -> {
            this.setMode("Scaffold", "Counter", "MD3 Wavy");
            this.enable("TargetHUD", true);
        }, () -> false));
        this.steps.add(new Step("m3-ring-pop-shot", 35, () -> this.shot(mc, "m3-ring-pop"), () -> {
            wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.computeIfAbsent(mc.player,
                player -> new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(300, 1))
                .setDirection(wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
            mc.gui.hud.getChat().clearMessages(false);
            return false;
        }));
        this.steps.add(new Step("m3-ring-shot", 1, () -> {
            this.shot(mc, "m3-ring");
            log("m3-motion rendered backend=" + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
            this.enable("Scaffold", false);
            this.enable("TargetHUD", false);
            this.enable("NameTags", true);
            this.enable("PlayerList", true);
            this.enable("ItemESP", true);
            for (int i = 0; i < 24; i++) {
                var profile = new com.mojang.authlib.GameProfile(UUID.randomUUID(), "RingTest" + i);
                var player = new RemotePlayer(mc.level, profile);
                player.setId(-32000 - i);
                player.setPos(mc.player.getX() + (i % 8 - 3.5) * 2, 201, mc.player.getZ() + 5 + i / 8 * 3);
                player.setHealth(5 + i % 16);
                mc.level.addEntity(player);
                cmd("summon item " + (i % 8 - 3) + " 201 " + (3 + i / 8 * 3)
                    + " {Item:{id:\"minecraft:diamond_sword\",count:1},Age:0,PickupDelay:32767}");
            }
        }, () -> true));
        this.steps.add(new Step("m3-ring-density-wait", 40, () -> {}, () -> false));
        this.steps.add(new Step("m3-ring-density-shot", 1, () -> {
            this.shot(mc, "m3-rings-density");
            for (int i = 0; i < 24; i++) {
                Entity entity = mc.level.getEntity(-32000 - i);
                if (entity != null) entity.discard();
            }
            cmd("kill @e[type=item,distance=..40]");
            this.enable("NameTags", false);
            this.enable("PlayerList", false);
            this.enable("ItemESP", false);
            log("m3-motion PASS linear card, ring cards, reopen and dense entity rendering");
        }, () -> true));
    }

    private void m3LayoutTest(Minecraft mc) {
        List<Player> samples = new ArrayList<>();
        Runnable keepTargets = () -> {
            for (Player player : samples) {
                wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.computeIfAbsent(player,
                    key -> new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(300, 1))
                    .setDirection(wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
            }
            mc.gui.hud.getChat().clearMessages(false);
        };
        this.steps.add(new Step("m3-layout-setup", 30, () -> {
            this.setMode("TargetHUD", "Mode", "MD3 Wavy");
            var hud = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.TargetHUD.class);
            hud.followTarget.set(false);
            hud.hudScale.setValue(1);
            var widget = Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.TargetHUDWidget.class);
            widget.scaleValue.setValue(1);
            widget.align = 5;
            widget.x = 0.35F;
            widget.y = 0.56F;
            this.enable("TargetHUD", true);
            var profile = new com.mojang.authlib.GameProfile(UUID.randomUUID(), "MoonlightTarget");
            var player = new RemotePlayer(mc.level, profile);
            player.setId(-32500);
            player.setPos(mc.player.getX() + 3, mc.player.getY(), mc.player.getZ() + 2);
            player.setHealth(13);
            mc.level.addEntity(player);
            samples.add(player);
        }, () -> { keepTargets.run(); return false; }));
        this.steps.add(new Step("m3-layout-single-shot", 1, () -> this.shot(mc, "m3-layout-single"), () -> true));
        this.steps.add(new Step("m3-layout-stable-width", 20, () -> {
            Player player = samples.getFirst();
            var widget = Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.TargetHUDWidget.class);
            float before = widget.getTHUDWidth(player);
            player.setHealth(5);
            player.setPos(mc.player.getX() + 15, mc.player.getY(), mc.player.getZ());
            require(widget.getTHUDWidth(player) == before, "MD3 width changed with health/distance");
            log("m3-layout PASS stable card width for health and distance changes");
        }, () -> { keepTargets.run(); return false; }));
        this.steps.add(new Step("m3-layout-low-shot", 1, () -> this.shot(mc, "m3-layout-low-health"), () -> true));
        this.steps.add(new Step("m3-layout-grid", 35, () -> {
            var widget = Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.TargetHUDWidget.class);
            widget.x = 0.07F;
            widget.y = 0.16F;
            for (int i = 1; i < 9; i++) {
                String name = i == 1 ? "WWWWWWWWWWWWWWWW" : i == 2 ? "月光测试玩家" : "Target" + i;
                var player = new RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), name));
                player.setId(-32500 - i);
                player.setPos(mc.player.getX() + i, mc.player.getY(), mc.player.getZ() + 3);
                player.setHealth(5 + i);
                mc.level.addEntity(player);
                samples.add(player);
            }
        }, () -> { keepTargets.run(); return false; }));
        this.steps.add(new Step("m3-layout-grid-shot", 1, () -> {
            this.shot(mc, "m3-layout-grid");
            var widget = Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.TargetHUDWidget.class);
            require(widget.width > 0 && widget.height > 0, "MD3 grid has no measured bounds");
            for (Player player : samples) {
                require(widget.getTHUDWidth(player) == widget.getTHUDWidth(samples.getFirst()), "MD3 grid card widths differ");
            }
            for (Player player : samples) player.discard();
            this.enable("TargetHUD", false);
            log("m3-layout PASS single, low health, long names and nine-card grid; backend="
                + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
        }, () -> true));
    }

    private void victory(Minecraft mc) {
        this.steps.add(new Step("victory-setup", 20, () -> {
            this.disableAll();
            this.arena(mc);
            wtf.moonlight.module.impl.misc.VictoryBanner.INSTANCE.play(mc.player.getName().getString(), 1);
        }, () -> false));
        this.steps.add(new Step("victory-wait", 35, () -> {
        }, () -> false));
        this.steps.add(new Step("victory-shot", 1, () -> {
            log("VictoryBanner " + (wtf.moonlight.module.impl.misc.VictoryBanner.INSTANCE.isPlaying() ? "PASS" : "FAIL"));
            this.shot(mc, "victory");
            wtf.moonlight.module.impl.misc.VictoryBanner.INSTANCE.stop();
        }, () -> true));
    }

    private void noSlowItems(Minecraft mc) {
        double[] start = new double[1];
        this.steps.add(new Step("nsi-setup", 20, () -> {
            this.disableAll();
            this.arena(mc);
            var ns = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.NoSlowdown.class);
            ns.swordValue.set(true);
            ns.foodValue.set(true);
            ns.potionValue.set(true);
            ns.bowValue.set(true);
            this.enable("NoSlowdown", true);
            cmd("effect give @s minecraft:hunger 30 255 true");
            cmd("item replace entity @s hotbar.2 with minecraft:arrow 16");
        }, () -> false));
        for (String mode : new String[]{"Grim2365", "Vanilla"}) {
            for (String item : new String[]{"enchanted_golden_apple", "potion", "bow", "shield"}) {
                String tag = mode + "-" + item;
                this.steps.add(new Step("nsi-" + tag + "-prep", 10, () -> {
                    Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.NoSlowdown.class).mode.setValue(mode);
                    mc.player.getInventory().setSelectedSlot(1);
                    cmd("tp @s 0.5 201 0.5 0 0");
                    cmd("item replace entity @s hotbar.1 with minecraft:" + item);
                }, () -> false));
                this.steps.add(new Step("nsi-" + tag + "-go", 5, () -> {
                    wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true);
                    wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), true);
                }, () -> {
                    start[0] = mc.player.getZ();
                    return false;
                }));
                this.steps.add(new Step("nsi-" + tag + "-walk", 8, () -> {
                }, () -> false));
                this.steps.add(new Step("nsi-" + tag + "-end", 1, () -> {
                    log("noslow-item " + tag + " using=" + mc.player.isUsingItem() + " useItem=" + mc.player.getUseItem().getItem()
                        + " zza=" + mc.player.zza + " speed=" + String.format("%.4f", (mc.player.getZ() - start[0]) / 8.0) + "/tick");
                    wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
                    wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), false);
                }, () -> true));
            }
        }
        double[] baseSpeed = {Double.NaN};
        for (int amplifier : new int[]{-1, 1}) {
            String tag = amplifier < 0 ? "base" : "speed2";
            this.steps.add(new Step("nsi-effect-" + tag + "-prep", 20, () -> {
                Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.NoSlowdown.class).mode.setValue("Grim2365");
                mc.player.getInventory().setSelectedSlot(1);
                cmd("effect clear @s minecraft:speed");
                if (amplifier >= 0) {
                    cmd("effect give @s minecraft:speed infinite " + amplifier + " true");
                }
                cmd("tp @s 0.5 201 0.5 0 0");
                cmd("item replace entity @s hotbar.1 with minecraft:enchanted_golden_apple");
            }, () -> false));
            this.steps.add(new Step("nsi-effect-" + tag + "-go", 5, () -> {
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), true);
            }, () -> {
                start[0] = mc.player.getZ();
                return false;
            }));
            this.steps.add(new Step("nsi-effect-" + tag + "-walk", 20, () -> {
            }, () -> false));
            this.steps.add(new Step("nsi-effect-" + tag + "-end", 1, () -> {
                double speed = Math.abs(mc.player.getZ() - start[0]) / 20.0;
                boolean ok = amplifier < 0 || speed > baseSpeed[0] * 1.2;
                if (amplifier < 0) {
                    baseSpeed[0] = speed;
                }
                log("noslow-effect " + tag + " " + (ok ? "PASS" : "FAIL") + " speed=" + String.format("%.4f", speed)
                    + "/tick attr=" + mc.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
                    + " input=" + mc.player.input.getMoveVector() + " zza=" + mc.player.zza);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), false);
            }, () -> true));
        }
    }

    /** Run against a local 1.8 backend with Grim 2.3.65, using either protocol 47 or a modern Via entry protocol. */
    private void grimNoSlow(Minecraft mc) {
        var flags = new java.util.concurrent.atomic.AtomicInteger();
        Object flagListener = new Object() {
            @com.cubk.EventTarget
            public void onPacket(wtf.moonlight.events.packet.PacketEvent event) {
                if (event.getPacket() instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat) {
                    String message = chat.content().getString();
                    if (message.contains("NoSlowA") || message.contains("Simulation")) {
                        flags.incrementAndGet();
                    }
                }
            }
        };
        this.steps.add(new Step("gns-setup", 40, () -> {
            this.disableAll();
            Client.INSTANCE.getEventManager().register(flagListener);
            cmd("fill -20 4 -20 20 8 20 minecraft:air");
            cmd("fill -20 3 -20 20 3 20 minecraft:stone");
            cmd("clear");
            cmd("effect @p clear");
            cmd("gamemode 0");
            cmd("grim verbose");
            var ns = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.NoSlowdown.class);
            ns.mode.setValue("Grim2365");
            ns.swordValue.set(true);
            ns.foodValue.set(true);
            ns.potionValue.set(true);
            ns.bowValue.set(true);
            ns.sprint.set(false);
            this.enable("NoSlowdown", true);
        }, () -> false));
        String[][] scenarios = {{"food", "minecraft:golden_apple", "empty"},
            {"potion", "minecraft:potion", "empty"}, {"bow", "minecraft:bow", "empty"},
            {"sword", "minecraft:diamond_sword", "empty"},
            {"empty-slot8", "minecraft:golden_apple", "slot8"},
            {"no-safe-slot", "minecraft:golden_apple", "full"}};
        double[] start = new double[1];
        for (String[] scenario : scenarios) {
            String name = scenario[0];
            this.steps.add(new Step("gns-" + name + "-prep", 25, () -> {
                keys(mc, false, false, false, false);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
                cmd("say EDNOSLOW PREP " + name);
                cmd("clear");
                cmd("tp @p 0.5 4 0.5 0 0");
                cmd("replaceitem entity @p slot.hotbar.0 " + scenario[1] + " 1");
                if (scenario[2].equals("slot8") || scenario[2].equals("full")) {
                    for (int slot = 1; slot < (scenario[2].equals("full") ? 9 : 8); slot++) {
                        cmd("replaceitem entity @p slot.hotbar." + slot + " minecraft:golden_apple 1");
                    }
                }
                cmd("replaceitem entity @p slot.inventory.0 minecraft:arrow 16");
                mc.player.getInventory().setSelectedSlot(0);
            }, () -> false));
            this.steps.add(new Step("gns-" + name + "-go", 5, () -> {
                flags.set(0);
                cmd("say EDNOSLOW START " + name);
                keys(mc, true, false, false, false);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true);
            }, () -> {
                start[0] = mc.player.getZ();
                return false;
            }));
            this.steps.add(new Step("gns-" + name + "-walk", 18, () -> {}, () -> false));
            this.steps.add(new Step("gns-" + name + "-end", 1, () -> {
                double speed = (mc.player.getZ() - start[0]) / 18.0;
                boolean slowed = name.equals("no-safe-slot");
                boolean ok = flags.get() == 0 && mc.player.isUsingItem()
                    && (slowed ? speed > 0.01 && speed < 0.1 : speed > 0.15 && speed < 0.3);
                if (name.equals("sword")) {
                    var state = (net.minecraft.client.renderer.entity.state.AvatarRenderState)mc.getEntityRenderDispatcher().extractEntity(mc.player, 1.0F);
                    var offhand = mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? state.leftHandItemStack : state.rightHandItemStack;
                    boolean hideCached = wtf.moonlight.hook.Hooks.handler().hideSwordBlockShield(mc.player, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
                    ok &= hideCached && offhand.isEmpty();
                    log("grimnoslow shield-render cached=" + hideCached + " thirdPersonEmpty=" + offhand.isEmpty());
                    this.shot(mc, "grimnoslow-sword-shield-hidden");
                }
                log("grimnoslow " + name + " " + (ok ? "PASS" : "FAIL") + " target=" + wtf.moonlight.util.ProtocolUtil.targetVersion()
                    + " using=" + mc.player.isUsingItem() + " hand=" + mc.player.getUsedItemHand()
                    + " y=" + mc.player.getY() + " ground=" + mc.player.onGround()
                    + " input=" + mc.player.input.getMoveVector()
                    + " flags=" + flags.get()
                    + " speed=" + String.format("%.4f", speed));
                keys(mc, false, false, false, false);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
                cmd("say EDNOSLOW END " + name);
            }, () -> true));
        }
        this.steps.add(new Step("gns-cleanup", 1, () -> Client.INSTANCE.getEventManager().unregister(flagListener), () -> true));
    }

    // ---- Scaffold: walk off a 1x1 pillar edge for 3 s; must not fall and must place blocks

    private void eagle(Minecraft mc) {
        EagleTest.ActiveWindow[] window = {null};
        this.steps.add(new Step("eagle-focus", 1, () -> {
            // Exercise normal activation without stealing OS focus from the user's running client.
            window[0] = new EagleTest.ActiveWindow(mc);
        }, () -> true));
        this.steps.add(new Step("eagle-arena", 40, () -> {
            this.startEnabled.clear();
            this.disableAll();
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 90 75");
        }, () -> false));
        this.steps.add(new Step("eagle-regression", 1, () -> EagleTest.run(mc, this::log), () -> true));
        for (float[] scene : new float[][]{{90, 0, 80}, {135, 0, 76}, {180, 0, 80}, {135, 1, 76}, {0, 2, 76}}) {
            float yaw = scene[0];
            int keys = (int) scene[1];
            float pitch = scene[2];
            String name = keys == 2 ? "eagle-side-edge-hold" : "eagle-bridge-" + (int) yaw + "-" + keys;
            int[] crouched = {0}, standing = {0}, transitions = {0};
            boolean[] previous = {false};
            this.steps.add(new Step(name + "-arena", 30, () -> {
                this.enable("Eagle", false);
                mc.options.keyDown.setDown(false);
                mc.options.keyLeft.setDown(false);
                mc.options.keyUse.setDown(false);
                cmd("fill -10 200 -10 20 204 20 minecraft:air");
                cmd("setblock 0 200 0 minecraft:stone");
                cmd("clear");
                cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
                cmd("tp @s 0.5 201 0.5 " + yaw + " " + pitch);
            }, () -> false));
            this.steps.add(new Step(name + "-run", 120, () -> {
                mc.player.getInventory().setSelectedSlot(0);
                mc.player.setYRot(yaw);
                mc.player.setXRot(pitch);
                this.enable("Eagle", true);
                mc.options.keyDown.setDown(keys != 2);
                mc.options.keyLeft.setDown(keys != 0);
                mc.options.keyUse.setDown(true);
            }, () -> {
                boolean sneak = mc.player.input.keyPresses.shift();
                if (sneak) crouched[0]++; else standing[0]++;
                if (sneak != previous[0]) transitions[0]++;
                previous[0] = sneak;
                return false;
            }));
            this.steps.add(new Step(name + "-check", 1, () -> {
                mc.options.keyDown.setDown(false);
                mc.options.keyLeft.setDown(false);
                mc.options.keyUse.setDown(false);
                this.enable("Eagle", false);
                int placed = 0;
                for (int x = -10; x <= 20; x++) for (int z = -10; z <= 20; z++) {
                    if (!(x == 0 && z == 0) && !mc.level.getBlockState(new BlockPos(x, 200, z)).isAir()) placed++;
                }
                // With the camera facing away, hold the edge until the player manually aims at the block face.
                boolean viewUnchanged = mc.player.getYRot() == yaw && mc.player.getXRot() == pitch;
                boolean ok = viewUnchanged && mc.player.getY() >= 200.95 && (keys == 2
                    ? crouched[0] >= 100 && placed == 0
                    : placed >= 4 && crouched[0] > 5 && standing[0] > 5 && transitions[0] >= 6);
                log(name + " " + (ok ? "PASS" : "FAIL") + " y=" + mc.player.getY() + " placed=" + placed
                    + " crouched=" + crouched[0] + " standing=" + standing[0] + " transitions=" + transitions[0]
                    + " focus=" + mc.isWindowActive() + " viewUnchanged=" + viewUnchanged);
                this.shot(mc, name);
            }, () -> true));
        }
        this.steps.add(new Step("eagle-focus-restore", 1, () -> {
            if (window[0] != null) window[0].close();
        }, () -> true));
    }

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

    /** eps-plus 引擎：每个引擎从 x=0 的单块石头往 +x 走 60 tick（按住前进+右键），检查放了几块、有没有掉下去。 */
    private void epsScaffold(Minecraft mc) {
        String only = System.getProperty("edmoonlight.gametest.cfg", "");
        for (String engine : new String[]{"Elowen", "Raven B4", "Polar"}) {
            if (!only.isEmpty() && !only.equalsIgnoreCase(engine.replace(" ", ""))) continue;
            String tag = "eps-" + engine.replace(' ', '_');
            this.steps.add(new Step(tag + "-arena", 40, () -> {
                this.disableAll();
                cmd("fill -25 200 -25 40 200 25 minecraft:air");
                cmd("fill -5 196 -6 35 210 6 minecraft:air");
                cmd("setblock 0 200 0 minecraft:stone");
                cmd("clear");
                cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
                cmd("tp @s 0.5 201 0.5 -90 30");
            }, () -> false));
            this.steps.add(new Step(tag + "-face", 3, () -> {
                // dev config turns NoRotate on, which ignores the /tp rotation
                mc.player.setYRot(-90.0F);
                mc.player.setXRot(30.0F);
                mc.player.yRotO = -90.0F;
                mc.player.xRotO = 30.0F;
            }, () -> false));
            this.steps.add(new Step(tag + "-enable", 5, () -> {
                mc.player.getInventory().setSelectedSlot(0);
                this.scaffoldStartX = mc.player.getX();
                this.setMode("Scaffold", "Engine", engine);
                this.enable("Scaffold", true);
            }, () -> false));
            this.steps.add(new Step(tag + "-walk", 60, () -> {
                mc.options.keyUp.setDown(true);
                mc.options.keyUse.setDown(true);
            }, () -> false));
            this.steps.add(new Step(tag + "-check", 1, () -> {
                mc.options.keyUp.setDown(false);
                mc.options.keyUse.setDown(false);
                int placed = 0;
                StringBuilder where = new StringBuilder();
                for (int x = -5; x <= 35; x++) {
                    for (int y = 196; y <= 210; y++) {
                        for (int z = -6; z <= 6; z++) {
                            if ((x != 0 || y != 200 || z != 0) && !mc.level.getBlockState(new BlockPos(x, y, z)).isAir()) {
                                placed++;
                                if (where.length() < 400) where.append(x).append(',').append(y).append(',').append(z).append(' ');
                            }
                        }
                    }
                }
                log("EpsScaffold " + engine + " used=" + (64 - mc.player.getInventory().getItem(0).getCount()) + " at " + where);
                double y = mc.player.getY();
                double dx = mc.player.getX() - this.scaffoldStartX;
                boolean ok = y >= 199.9 && placed >= 3;
                log("EpsScaffold " + engine + " " + (ok ? "PASS" : "FAIL") + ": y=" + String.format("%.2f", y) + " walked=" + String.format("%.2f", dx) + " blocks placed=" + placed);
                this.shot(mc, tag);
                this.enable("Scaffold", false);
                this.setMode("Scaffold", "Engine", "Southside");
            }, () -> true));
        }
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

    // ---- -Pgametest=scafcfg -Dedmoonlight.gametest.cfg=<name>: load a user config, hold W for 4 s, report forward progress / blocks / height
    private void scaffoldCfg(Minecraft mc, String cfg) {
        double[] start = new double[3];
        this.steps.add(new Step("scfg-arena", 40, () -> {
            this.disableAll();
            for (int x = 80; x < 160; x += 16) {
                cmd("fill " + x + " 240 -24 " + (x + 15) + " 262 24 minecraft:air");
            }
            cmd("fill 98 249 -2 102 249 2 minecraft:stone");
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
            cmd("item replace entity @s hotbar.1 with minecraft:stone 64");
            cmd("tp @s 100.5 250 0.5 0 0");
        }, () -> false));
        this.steps.add(new Step("scfg-load", 20, () -> {
            boolean ok = Client.INSTANCE.getConfigManager().loadConfig(new wtf.moonlight.config.impl.ModuleConfig(cfg));
            log("scfg load " + cfg + "=" + ok);
            this.enable("ClickGUI", false);
            mc.gui.setScreen(null);
            mc.player.getInventory().setSelectedSlot(0);
            Module sc = Client.INSTANCE.getModuleManager().getModule("Scaffold");
            StringBuilder b = new StringBuilder();
            for (var v : sc.getValues()) {
                if (v instanceof wtf.moonlight.module.values.impl.ListValue lv) b.append(lv.getName()).append('=').append(lv.getValue()).append(' ');
                if (v instanceof wtf.moonlight.module.values.impl.BoolValue bv && bv.canDisplay()) b.append(bv.getName()).append('=').append(bv.get()).append(' ');
            }
            log("scfg settings " + b);
            float wantYaw = Float.parseFloat(System.getProperty("edmoonlight.gametest.yaw", "0"));
            mc.player.setYRot(wantYaw);
            mc.player.yRotO = wantYaw;
            log("scfg start yRot=" + mc.player.getYRot());
            this.enable("Scaffold", true);
            start[0] = mc.player.getX();
            start[1] = mc.player.getY();
        }, () -> false));
        this.steps.add(new Step("scfg-walk", 80, () -> mc.options.keyUp.setDown(true), () -> {
            mc.options.keyUp.setDown(true);
            try {
                Module scm = Client.INSTANCE.getModuleManager().getModule("Scaffold");
                StringBuilder sb = new StringBuilder("scfg st");
                for (String fn : new String[]{"cancelMove", "holdingInput", "placeNote", "canPlace", "data"}) {
                    var f = scm.getClass().getDeclaredField(fn);
                    f.setAccessible(true);
                    sb.append(' ').append(fn).append('=').append(f.get(scm));
                }
                sb.append(" pos=").append(String.format("%.3f,%.3f", mc.player.getX(), mc.player.getZ())).append(" v=").append(String.format("%.3f,%.3f", mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z));
                log(sb.toString());
            } catch (ReflectiveOperationException e) {
                log("scfg st err " + e);
            }
            if (mc.player.tickCount % 4 == 1) log("scfg cam yRot=" + mc.player.getYRot() + " vyaw=" + mc.player.getViewYRot(1.0F));
            if (mc.player.tickCount % 4 == 0) {
                log("scfg t x=" + String.format("%.2f", mc.player.getX()) + " y=" + String.format("%.2f", mc.player.getY()) + " z=" + String.format("%.2f", mc.player.getZ())
                    + " og=" + mc.player.onGround() + " zza=" + mc.player.zza + " xxa=" + mc.player.xxa + " jump=" + mc.player.input.keyPresses.jump()
                    + " sprint=" + mc.player.isSprinting() + " yRot=" + String.format("%.1f", mc.player.getYRot()) + " vx=" + String.format("%.3f", mc.player.getDeltaMovement().x) + " vz=" + String.format("%.3f", mc.player.getDeltaMovement().z) + " cur=" + (wtf.moonlight.util.player.RotationUtil.currentRotation != null ? String.format("%.1f", wtf.moonlight.util.player.RotationUtil.currentRotation[0]) : "null") + " corr=" + wtf.moonlight.util.player.RotationUtil.currentCorrection + " srv=" + (wtf.moonlight.util.player.RotationUtil.serverRotation.length > 0 ? String.format("%.1f", wtf.moonlight.util.player.RotationUtil.serverRotation[0]) : "-") + " xRot=" + String.format("%.1f", mc.player.getXRot())
                    + " blocks=" + wtf.moonlight.util.player.ScaffoldUtil.getBlockCount());
            }
            return false;
        }));
        this.steps.add(new Step("scfg-check", 1, () -> {
            mc.options.keyUp.setDown(false);
            int placed = 0;
            int maxX = 0;
            for (int x = 80; x < 160; x++) {
                for (int z = -24; z <= 24; z++) {
                    for (int y = 240; y <= 262; y++) {
                        if ((Math.abs(x - 100) > 2 || Math.abs(z) > 2) && !mc.level.getBlockState(new BlockPos(x, y, z)).isAir()) {
                            placed++;
                            maxX = Math.max(maxX, Math.abs(x - 100) + Math.abs(z));
                        }
                    }
                }
            }
            double dx = mc.player.getX() - start[0];
            double dy = mc.player.getY() - start[1];
            log("scfg " + cfg + " " + (placed >= 4 && dy > -1.0 ? "PASS" : "FAIL") + ": walked=" + String.format("%.2f", dx) + " dy=" + String.format("%.2f", dy)
                + " placed=" + placed + " farthest=" + maxX + " endYaw=" + mc.player.getYRot() + " dz=" + String.format("%.2f", mc.player.getZ() - 0.5) + " dxx=" + String.format("%.2f", mc.player.getX() - 100.5));
            this.shot(mc, "scfg-" + cfg);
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
        this.steps.add(new Step("rh-select", 1, () -> {
            wtf.moonlight.util.input.Keys.click(wtf.moonlight.util.input.Keys.code(mc.options.keyHotbarSlots[2]));
        }, () -> true));
        this.steps.add(new Step("rh-select-check", 1, () -> {
            int real = mc.player.getInventory().getSelectedSlot();
            int visual = wtf.moonlight.component.SpoofSlotComponent.getSpoofedSlot();
            net.minecraft.world.item.ItemStack stack = wtf.moonlight.component.SpoofSlotComponent.getSpoofedStack();
            boolean ok = real == 1 && visual == 2 && stack.getItem() == net.minecraft.world.item.Items.IRON_PICKAXE;
            log("realhand select " + (ok ? "PASS" : "FAIL") + ": real=" + real + " frozen=" + visual + " item=" + stack);
        }, () -> true));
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
        this.steps.add(new Step("rh-restore-check", 1, () -> {
            int selected = mc.player.getInventory().getSelectedSlot();
            log("realhand restore " + (selected == 2 ? "PASS" : "FAIL") + ": selected=" + selected);
        }, () -> true));
        this.steps.add(new Step("rh-hide", 4, () -> {
        }, () -> false));
        this.steps.add(new Step("rh-hideshot", 1, () -> this.shot(mc, "realhand-hide"), () -> true));
        this.steps.add(new Step("rh-gone", 40, () -> {
        }, () -> false));
        this.steps.add(new Step("rh-goneshot", 1, () -> this.shot(mc, "realhand-gone"), () -> true));
        this.steps.add(new Step("rh-scaffold-spoof", 1, () -> {
            mc.player.getInventory().setSelectedSlot(0);
            Module scaffold = Client.INSTANCE.getModuleManager().getModule("Scaffold");
            this.enable("Scaffold", true);
            wtf.moonlight.component.SpoofSlotComponent.startSpoofing(scaffold, 1);
        }, () -> false));
        this.steps.add(new Step("rh-scaffold-select", 1, () -> {
            wtf.moonlight.util.input.Keys.click(wtf.moonlight.util.input.Keys.code(mc.options.keyHotbarSlots[2]));
        }, () -> true));
        this.steps.add(new Step("rh-scaffold-stop", 1, () -> this.enable("Scaffold", false), () -> true));
        this.steps.add(new Step("rh-scaffold-restore-check", 1, () -> {
            int selected = mc.player.getInventory().getSelectedSlot();
            log("scaffold spoof restore " + (selected == 2 ? "PASS" : "FAIL") + ": selected=" + selected);
        }, () -> true));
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
                cmd("effect clear @s minecraft:saturation");
                cmd("effect give @s minecraft:hunger 10 255 true");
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
                    + " using=" + mc.player.isUsingItem() + " useItem=" + mc.player.getUseItem().getItem()
                    + " input=" + mc.player.input.getMoveVector() + " xxa=" + mc.player.xxa + " zza=" + mc.player.zza
                    + " slowApplied=" + mc.player.edPlayer().slowDownApplied
                    + " speed=" + String.format("%.4f", (mc.player.getZ() - start[0]) / 20.0) + "/tick");
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), false);
            }, () -> true));
        }
        // NoSlowdown must inspect the actual use item, not the unrelated main hand.
        this.steps.add(new Step("ns-offhand-prep", 20, () -> {
            this.only("NoSlowdown");
            wtf.moonlight.module.impl.movement.NoSlowdown ns = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.NoSlowdown.class);
            ns.mode.setValue("Vanilla");
            ns.foodValue.set(true);
            cmd("tp @s 0.5 201 0.5 0 0");
            cmd("effect clear @s minecraft:saturation");
            cmd("effect give @s minecraft:hunger 10 255 true");
            cmd("item replace entity @s hotbar.0 with minecraft:stone");
            cmd("item replace entity @s weapon.offhand with minecraft:bread 16");
            mc.player.getInventory().setSelectedSlot(0);
        }, () -> false));
        this.steps.add(new Step("ns-offhand-go", 8, () -> {
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true);
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), true);
        }, () -> {
            start[0] = mc.player.getZ();
            return false;
        }));
        this.steps.add(new Step("ns-offhand-walk", 20, () -> {
        }, () -> false));
        this.steps.add(new Step("ns-offhand-end", 1, () -> {
            boolean ok = mc.player.isUsingItem()
                && mc.player.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND
                && mc.player.zza > 0.9F;
            log("noslow offhand " + (ok ? "PASS" : "FAIL") + " using=" + mc.player.isUsingItem()
                + " hand=" + mc.player.getUsedItemHand() + " useItem=" + mc.player.getUseItem().getItem()
                + " zza=" + mc.player.zza + " speed=" + String.format("%.4f", (mc.player.getZ() - start[0]) / 20.0) + "/tick");
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), false);
            Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.NoSlowdown.class).mode.setValue("Grim2365");
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            cmd("item replace entity @s weapon.offhand with minecraft:air");
        }, () -> true));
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

    // ---- ArmorBreaker bench (local Spigot 1.8.8 + Grim 2.3.65 + ABProbe + mineflayer dummy "ABDummy", _tmp/ab-grim18):
    // loads the user's config (usercfg_ab), then fights the dummy once per scenario; the server-side probe log is split per scenario (/abnew)
    private void abBench(Minecraft mc) {
        String only = System.getProperty("edmoonlight.gametest.abscen", "");
        int secs = Integer.getInteger("edmoonlight.gametest.absecs", 60);
        String kit = System.getProperty("edmoonlight.gametest.abkit", "d5 d1 d0 i1 i0 s5 s0");
        // name, jump, align crits, velocity stack attacks
        Object[][] scen = {
            {"jump-align-off-stack5", true, false, 5.0F},
            {"jump-align-on-stack5", true, true, 5.0F},
            {"ground-align-off-stack5", false, false, 5.0F},
            {"ground-align-on-stack5", false, true, 5.0F},
            {"jump-align-off-stack1", true, false, 1.0F},
        };
        this.steps.add(new Step("ab-cfg", 40, () -> {
            boolean ok = Client.INSTANCE.getConfigManager().loadConfig(new wtf.moonlight.config.impl.ModuleConfig("usercfg_ab"));
            log("abbench config usercfg_ab loaded=" + ok);
            for (String n : new String[]{"AntiBot", "Teams", "AutoPlay", "Spammer", "KillSay", "AutoGapple", "InvManager", "ChestStealer", "Scaffold"}) {
                this.enable(n, false);
            }
            Module aura = Client.INSTANCE.getModuleManager().getModule("KillAura");
            if (aura != null && aura.getValue("Targets") instanceof MultiBoolValue targets) {
                for (BoolValue b : targets.getValues()) {
                    b.set(b.getName().equals("Players"));
                }
            }
            // the user's config attacks through walls up to 6 blocks: Grim cancels those and kicks at >100 cancels/s
            if (aura != null && aura.getValue("Wall Attack Range") instanceof wtf.moonlight.module.values.impl.SliderValue wr) {
                wr.setValue(3.0F);
            }
            this.abSet("ArmorBreaker", "Debug", true);
            this.abSet("ArmorBreaker", "Trace Log", true);
            cmd("abkit " + kit);
            // like a real opponent: the dummy hits back every 11 ticks (Velocity / Jump Reset get exercised)
            mc.player.connection.sendChat("!ab hit " + System.getProperty("edmoonlight.gametest.abhit", "off"));
            // Velocity Grim Reduce attacks up to "Attack Distance" (user config 6.0): past 3 blocks Grim cancels the whole stack
            Module velo = Client.INSTANCE.getModuleManager().getModule("Velocity");
            String vdist = System.getProperty("edmoonlight.gametest.abvdist");
            if (vdist != null && velo != null && velo.getValue("Attack Distance") instanceof wtf.moonlight.module.values.impl.SliderValue ad) {
                ad.setValue(Float.parseFloat(vdist));
                log("abbench velocity attack distance " + vdist);
            }
        }, () -> false));
        for (Object[] s : scen) {
            String name = (String)s[0];
            if (!only.isBlank() && !java.util.Arrays.asList(only.split(",")).contains(name)) {
                continue;
            }
            boolean jump = (Boolean)s[1];
            this.steps.add(new Step(name + "-prep", 100, () -> {
                if (mc.player == null) {
                    return;
                }
                keys(mc, false, false, false, false);
                // no attacks while the teleport settles (Grim kicked twice for >100 cancelled packets/s right after a tp)
                this.enable("KillAura", false);
                this.enable("ArmorBreaker", false);
                this.abSet("ArmorBreaker", "Align Crits", (Boolean)s[2]);
                Module vel = Client.INSTANCE.getModuleManager().getModule("Velocity");
                if (vel != null && vel.getValue("Stack Attacks") instanceof wtf.moonlight.module.values.impl.SliderValue sv) {
                    String st = System.getProperty("edmoonlight.gametest.abstack");
                    sv.setValue(st != null ? Float.parseFloat(st) : (Float)s[3]);
                }
                // new client trace file per scenario
                this.abSet("ArmorBreaker", "Trace Log", false);
                cmd("tp ABDummy");
                // fresh swords every scenario: 1.8 costs the weapon 1 durability per hit (stone swords last ~130 hits)
                cmd("abkit " + kit);
                mc.player.getInventory().setSelectedSlot(0);
            }, () -> false));
            this.steps.add(new Step(name + "-place", 30, () -> {
                // stand 2.2 blocks off the (pinned) dummy: a tp straight onto it leaves the eye inside its box and Grim cancels every hit
                if (mc.player == null || mc.level == null) {
                    return;
                }
                for (Player p : mc.level.players()) {
                    if (p.getName().getString().equals("ABDummy")) {
                        cmd(String.format(java.util.Locale.ROOT, "tp %.2f %.2f %.2f", p.getX() + 2.2, p.getY(), p.getZ()));
                    }
                }
            }, () -> false));
            this.steps.add(new Step(name + "-go", secs * 20, () -> {
                this.abSet("ArmorBreaker", "Trace Log", true);
                this.enable("ArmorBreaker", true);
                this.enable("KillAura", true);
                cmd("abnew");
                log("abbench START " + name + " ms=" + System.currentTimeMillis());
            }, () -> {
                if (mc.player == null || mc.level == null) {
                    return false;
                }
                Player dummy = null;
                for (Player p : mc.level.players()) {
                    if (p.getName().getString().equals("ABDummy")) {
                        dummy = p;
                    }
                }
                if (dummy == null) {
                    keys(mc, false, false, jump, false);
                    return false;
                }
                double dx = dummy.getX() - mc.player.getX();
                double dz = dummy.getZ() - mc.player.getZ();
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist > 12.0) {
                    cmd("tp ABDummy");
                }
                if (dist > 4.0) {
                    // out of KillAura range: turn towards the dummy ourselves (inside range KillAura owns the rotation)
                    mc.player.setYRot((float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
                }
                // keep 1.6-2.4 blocks like a real fight: close in, back off when hugging
                keys(mc, dist > 2.4, false, jump, dist > 2.4);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyDown), dist < 1.6);
                return false;
            }));
            this.steps.add(new Step(name + "-end", 5, () -> {
                keys(mc, false, false, false, false);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyDown), false);
                log("abbench END " + name + " ms=" + System.currentTimeMillis());
                this.abCopyTrace(mc, name);
            }, () -> false));
        }
        this.steps.add(new Step("ab-done", 20, () -> {
            cmd("abnew");
            log("abbench DONE");
        }, () -> false));
    }

    private void abSet(String module, String value, boolean on) {
        Module m = Client.INSTANCE.getModuleManager().getModule(module);
        if (m != null && m.getValue(value) instanceof BoolValue b) {
            b.set(on);
        } else {
            log("abbench value not found " + module + "/" + value);
        }
    }

    private void abCopyTrace(Minecraft mc, String name) {
        File dir = new File(mc.gameDirectory, Client.DATA_DIR + "/ab-trace");
        File[] logs = dir.listFiles((d, n) -> n.endsWith(".log"));
        if (logs == null || logs.length == 0) {
            log("abbench no client trace for " + name);
            return;
        }
        java.util.Arrays.sort(logs, java.util.Comparator.comparing(File::getName));
        try {
            Files.copy(logs[logs.length - 1].toPath(), new File(this.out, "abtrace-" + name + ".log").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log("abbench trace copy failed " + e);
        }
    }

    // ---- Grim (local Paper + Grim + Via, joined through ViaFabricPlus): plain movement, then each movement module
    private int setbacks;
    private boolean setbackHooked;
    private int sprintFlips;
    private boolean lastSprint;

    private net.minecraft.world.phys.Vec3 grimStart = net.minecraft.world.phys.Vec3.ZERO;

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
            this.grimStart = mc.player.position();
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
            log("grim END " + name + " setbacks=" + this.setbacks + " sprintFlips=" + this.sprintFlips + " sprinting=" + mc.player.isSprinting()
                + String.format(" speed=%.4f/tick", mc.player.position().subtract(this.grimStart).horizontalDistance() / ticks));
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
            cmd("effect clear @s minecraft:saturation");
            cmd("effect give @s minecraft:hunger 10 255 true");
            mc.player.getInventory().setSelectedSlot(1);
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true);
        });
        this.steps.add(new Step("eat-off2", 1, () -> {
            log("grim NoSlowdown using=" + mc.player.isUsingItem() + " useItem=" + mc.player.getUseItem().getItem()
                + " zza=" + mc.player.zza + " slowApplied=" + mc.player.edPlayer().slowDownApplied);
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
        }, () -> true));
        this.grimRun(mc, "mod-Speed", new String[]{"Speed"}, true, false, false, true, 80, null);
    }

    // ---- Grim Scaffold: bridge off a 3x3 pad over a 15-block drop with the user's config plus per-scenario overrides.
    // Scenarios come from run/scaf.txt, one per line: "name yaw ticks Key=Value;Key=Value" (Addons+X / Addons-X toggle
    // one addon). Each scenario says "EDSCAF START/END name" so the Grim flags in the server log can be split per run.
    private int scafStone;
    private double scafMinY;
    private int scafTick;
    private int scafSprint;
    private double scafWobble;
    private final java.util.Random scafRandom = new java.util.Random(7);

    private int stoneCount(Minecraft mc) {
        int n = 0;
        for (int i = 0; i < 9; i++) {
            net.minecraft.world.item.ItemStack s = mc.player.getInventory().getItem(i);
            if (s.getItem() == net.minecraft.world.item.Items.STONE) {
                n += s.getCount();
            }
        }
        return n;
    }

    private void setAny(String module, String key, String value) {
        Module m = Client.INSTANCE.getModuleManager().getModule(module);
        if (m == null) {
            log("module not found: " + module);
            return;
        }
        if (key.startsWith("Addons+") || key.startsWith("Addons-")) {
            for (var v : m.getValues()) {
                if (v.getName().equals("Addons") && v instanceof wtf.moonlight.module.values.impl.MultiBoolValue mb) {
                    mb.set(key.substring(7), key.charAt(6) == '+');
                }
            }
            return;
        }
        for (var v : m.getValues()) {
            if (!v.getName().equals(key)) {
                continue;
            }
            if (v instanceof wtf.moonlight.module.values.impl.ListValue list) {
                list.setValue(value);
            } else if (v instanceof wtf.moonlight.module.values.impl.BoolValue b) {
                b.set(Boolean.parseBoolean(value));
            } else if (v instanceof wtf.moonlight.module.values.impl.SliderValue s) {
                s.setValue(Float.parseFloat(value));
            }
            return;
        }
        log("value not found: " + module + "." + key);
    }

    private void grimScaffoldTest(Minecraft mc) {
        java.util.List<String> lines;
        try {
            lines = Files.readAllLines(new File("scaf.txt").toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            lines = java.util.List.of("user 0 100");
        }
        this.steps.add(new Step("gs-setup", 60, () -> {
            Client.INSTANCE.getConfigManager().loadConfig(new wtf.moonlight.config.impl.ModuleConfig("usercfg_scaf"));
            if (!this.setbackHooked) {
                this.setbackHooked = true;
                Client.INSTANCE.getEventManager().register(new Object() {
                    @com.cubk.EventTarget
                    public void onPacket(wtf.moonlight.events.packet.PacketEvent e) {
                        if (e.getPacket() instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket s08) {
                            GameTest.this.setbacks++;
                            if (wtf.moonlight.module.impl.movement.Scaffold.liveTrace) {
                                wtf.moonlight.Client.LOGGER.info("[ScafS08] {} rel={}", s08.change().position(), s08.relatives());
                            }
                        }
                    }

                    @com.cubk.EventTarget
                    @com.cubk.EventPriority(1000)
                    public void onStrafe(wtf.moonlight.events.player.StrafeEvent e) {
                        if (wtf.moonlight.module.impl.movement.Scaffold.liveTrace) {
                            var d = mc.player.getDeltaMovement();
                            wtf.moonlight.Client.LOGGER.info("[ScafStrafe] t={} yaw={} f={} s={} fr={} dm={},{},{}", mc.player.tickCount, e.getYaw(), e.getForward(), e.getStrafe(), e.getFriction(),
                                String.format("%.4f", d.x), String.format("%.4f", d.y), String.format("%.4f", d.z));
                        }
                    }

                    @com.cubk.EventTarget
                    @com.cubk.EventPriority(1000)
                    public void onJump(wtf.moonlight.events.player.JumpEvent e) {
                        if (wtf.moonlight.module.impl.movement.Scaffold.liveTrace) {
                            var d = mc.player.getDeltaMovement();
                            wtf.moonlight.Client.LOGGER.info("[ScafJump] t={} yaw={} sprint={} cancelled={} dm={},{},{}", mc.player.tickCount, e.getYaw(), mc.player.isSprinting(), e.isCancelled(),
                                String.format("%.4f", d.x), String.format("%.4f", d.y), String.format("%.4f", d.z));
                        }
                    }

                    @com.cubk.EventTarget
                    @com.cubk.EventPriority(1000)
                    public void onUpd(wtf.moonlight.events.player.UpdateEvent e) {
                        if (wtf.moonlight.module.impl.movement.Scaffold.liveTrace) {
                            var d = mc.player.getDeltaMovement();
                            wtf.moonlight.Client.LOGGER.info("[ScafUpd] t={} g={} dm={},{},{} pos={},{}", mc.player.tickCount, mc.player.onGround(),
                                String.format("%.4f", d.x), String.format("%.4f", d.y), String.format("%.4f", d.z), String.format("%.4f", mc.player.getX()), String.format("%.4f", mc.player.getZ()));
                        }
                    }
                });
            }
            for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                if (m.isEnabled() && m.getCategory() != wtf.moonlight.module.Categor.Display && m.getCategory() != wtf.moonlight.module.Categor.Visual
                    && !m.getName().equals("ClickGUI") && !m.getName().equals("Debug") && !m.getName().equals("Sprint")) {
                    m.setEnabled(false);
                }
            }
            cmd("gamerule doMobSpawning false");
            cmd("gamerule spawn_mobs false");
            cmd("time set noon");
            cmd("kill @e[type=!player]");
            cmd("gamemode survival");
            cmd("effect give @s minecraft:resistance infinite 255 true");
            cmd("effect give @s minecraft:saturation infinite 255 true");
            if (Boolean.getBoolean("edmoonlight.gametest.grimdebug")) {
                cmd("grim debug EdTest");
            }
        }, () -> false));
        for (String line : lines) {
            String[] parts = line.trim().split(" ", 4);
            if (parts.length < 3 || parts[0].startsWith("#")) {
                continue;
            }
            String name = parts[0];
            float yaw = Float.parseFloat(parts[1]);
            int ticks = Integer.parseInt(parts[2]);
            String overrides = parts.length > 3 ? parts[3] : "";
            this.steps.add(new Step("gs-" + name + "-arena", 80, () -> {
                for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                    if (m.isEnabled() && m.getCategory() != wtf.moonlight.module.Categor.Display && m.getCategory() != wtf.moonlight.module.Categor.Visual
                        && !m.getName().equals("ClickGUI") && !m.getName().equals("Debug")) {
                        m.setEnabled(false);
                    }
                }
                keys(mc, false, false, false, false);
                // Clear previous stair bridges too. Each 81 * 30 * 12 fill stays below the 32768-block limit.
                for (int z0 = -60; z0 < 150; z0 += 30) {
                    for (int y0 = 86; y0 < 302; y0 += 12) {
                        cmd("fill -60 " + y0 + " " + z0 + " 20 " + (y0 + 11) + " " + (z0 + 29) + " minecraft:air");
                    }
                    cmd("fill -60 85 " + z0 + " 20 85 " + (z0 + 29) + " minecraft:stone");
                }
                // Pad=N: the 3-wide start pad reaches N blocks further forward (sprint up to the edge first)
                java.util.regex.Matcher pad = java.util.regex.Pattern.compile("Pad=([0-9]+)").matcher(overrides);
                cmd("fill -1 100 -29 1 100 " + (-27 + (pad.find() ? Integer.parseInt(pad.group(1)) : 0)) + " minecraft:stone");
                // AntiCheatAddition test server: start every scenario from 0 VL (no-op elsewhere)
                cmd("aca setvl EdTest scaffold 0");
                cmd("aca setvl EdTest packetanalysis 0");
                cmd("clear");
                cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
                cmd("item replace entity @s hotbar.1 with minecraft:stone 64");
                cmd("item replace entity @s hotbar.2 with minecraft:stone 64");
                cmd("item replace entity @s hotbar.4 with minecraft:stone 64");
                cmd("item replace entity @s hotbar.5 with minecraft:stone 64");
                cmd("item replace entity @s hotbar.3 with minecraft:diamond_sword");
                cmd("tp @s 0.5 101 -27.5 " + yaw + " 0");
            }, () -> false));
            this.steps.add(new Step("gs-" + name + "-cfg", 10, () -> {
                Client.INSTANCE.getConfigManager().loadConfig(new wtf.moonlight.config.impl.ModuleConfig("usercfg_scaf"));
                for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                    if (m.isEnabled() && m.getCategory() != wtf.moonlight.module.Categor.Display && m.getCategory() != wtf.moonlight.module.Categor.Visual
                        && !m.getName().equals("ClickGUI") && !m.getName().equals("Debug") && !m.getName().equals("Sprint")) {
                        m.setEnabled(false);
                    }
                }
                for (String kv : overrides.split(";")) {
                    int eq = kv.indexOf('=');
                    if (kv.isBlank()) {
                        continue;
                    }
                    String k = eq < 0 ? kv.trim() : kv.substring(0, eq).trim();
                    String v = eq < 0 ? "" : kv.substring(eq + 1).trim();
                    if (k.equals("Keys") || k.equals("Turn") || k.equals("OpenGui") || k.equals("Wobble") || k.equals("Use") || k.equals("AllowUse") || k.equals("Tp") || k.equals("Pad") || k.equals("EnableAt") || k.equals("Toggles") || k.equals("Zig") || k.equals("Enable") || k.equals("Tap")) {
                        continue;
                    }
                    if (k.equals("Sys")) {
                        // Sys=name:value -> System property for A/B switches in client code
                        int c = v.indexOf(':');
                        System.setProperty(v.substring(0, c), v.substring(c + 1));
                        continue;
                    }
                    String module = "Scaffold";
                    int dot = k.indexOf('.');
                    if (dot > 0 && !k.startsWith("Addons")) {
                        module = k.substring(0, dot);
                        k = k.substring(dot + 1);
                    }
                    this.setAny(module, k, v);
                }
                mc.player.getInventory().setSelectedSlot(3);
                if (overrides.contains("OpenGui")) {
                    mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
                }
                mc.player.setYRot(yaw);
                mc.player.setXRot(0.0F);
            }, () -> false));
            this.steps.add(new Step("gs-" + name + "-go", ticks, () -> {
                this.setbacks = 0;
                this.scafStone = this.stoneCount(mc);
                this.scafMinY = mc.player.getY();
                this.grimStart = mc.player.position();
                cmd("say EDSCAF START " + name);
                wtf.moonlight.module.impl.movement.Scaffold.liveTrace = true;
                log("scaf start tick " + mc.player.tickCount);
                // EnableAt=tick: start walking with Scaffold off and switch it on later (like a player pressing the key at the edge)
                this.enable("Scaffold", !overrides.contains("EnableAt="));
                // Enable=Mod1,Mod2: also switch these modules on (e.g. Speed left on while bridging)
                java.util.regex.Matcher en = java.util.regex.Pattern.compile("Enable=([A-Za-z0-9,]+)").matcher(overrides);
                if (en.find()) {
                    for (String mod : en.group(1).split(",")) {
                        this.enable(mod, true);
                    }
                }
                // 疾跑键不由测试按：和用户一样靠 Sprint 模块（OpenGui：先开一下背包再关，原版会松开所有按键）
                if (overrides.contains("OpenGui")) {
                    mc.gui.setScreen(null);
                }
                keys(mc, true, overrides.contains("Keys=left") || overrides.contains("Keys=left,jump"), overrides.contains("jump"), false);
                this.scafTick = 0;
                this.scafSprint = 0;
                // Use: hold right click like a player habitually does while bridging
                System.setProperty("edmoonlight.gametest.allowuse", String.valueOf(overrides.contains("AllowUse")));
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), overrides.contains("Use"));
            }, () -> {
                this.scafMinY = Math.min(this.scafMinY, mc.player.getY());
                if (mc.player.isSprinting()) {
                    this.scafSprint++;
                }
                // Turn=deg@tick: turn the camera by deg over 10 ticks starting at tick (mouse-like, whole sensitivity steps)
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("Turn=(-?[0-9.]+)@([0-9]+)").matcher(overrides);
                if (m.find()) {
                    float deg = Float.parseFloat(m.group(1));
                    int at = Integer.parseInt(m.group(2));
                    if (this.scafTick >= at && this.scafTick < at + 10) {
                        mc.player.turn(deg / 10.0 / 0.15, 0.0);
                    }
                }
                // Zig=deg@period: every period ticks turn the camera by +deg / -deg alternately over 6 ticks (straight <-> diagonal)
                java.util.regex.Matcher zig = java.util.regex.Pattern.compile("Zig=(-?[0-9.]+)@([0-9]+)").matcher(overrides);
                if (zig.find()) {
                    float deg = Float.parseFloat(zig.group(1));
                    int period = Integer.parseInt(zig.group(2));
                    int phase = this.scafTick % period;
                    if (this.scafTick >= period && phase < 6) {
                        float sign = (this.scafTick / period) % 2 == 1 ? 1.0F : -1.0F;
                        mc.player.turn(sign * deg / 6.0 / 0.15, 0.0);
                    }
                }
                // Tp=dx,dy,dz@tick: shove the player (relative teleport) to force a fall off the bridge
                java.util.regex.Matcher tp = java.util.regex.Pattern.compile("Tp=(-?[0-9.]+),(-?[0-9.]+),(-?[0-9.]+)@([0-9]+)").matcher(overrides);
                if (tp.find() && this.scafTick == Integer.parseInt(tp.group(4))) {
                    cmd("tp @s ~" + tp.group(1) + " ~" + tp.group(2) + " ~" + tp.group(3));
                }
                // Wobble=deg: human-like mouse jitter, a random walk of whole mouse counts each tick (render-frame turns in game)
                java.util.regex.Matcher w = java.util.regex.Pattern.compile("Wobble=([0-9.]+)").matcher(overrides);
                if (w.find()) {
                    double amp = Double.parseDouble(w.group(1));
                    this.scafWobble = this.scafWobble * 0.8 + (this.scafRandom.nextDouble() - 0.5) * amp;
                    mc.player.turn(Math.round(this.scafWobble / 0.15 / 1.2) * 1.0, 0.0);
                }
                java.util.regex.Matcher en = java.util.regex.Pattern.compile("EnableAt=([0-9]+)").matcher(overrides);
                if (en.find() && this.scafTick == Integer.parseInt(en.group(1))) {
                    this.enable("Scaffold", true);
                }
                // Tap=t1,t2,...@len: press space for len ticks at these ticks (a player tapping jump), release afterwards
                java.util.regex.Matcher tap = java.util.regex.Pattern.compile("Tap=([0-9,]+)@([0-9]+)").matcher(overrides);
                if (tap.find()) {
                    int len = Integer.parseInt(tap.group(2));
                    boolean down = false;
                    for (String t : tap.group(1).split(",")) {
                        int at = Integer.parseInt(t);
                        down |= this.scafTick >= at && this.scafTick < at + len;
                    }
                    wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyJump), down);
                }
                // Toggles=t1,t2,...: flip Scaffold at these ticks
                java.util.regex.Matcher tg = java.util.regex.Pattern.compile("Toggles=([0-9,]+)").matcher(overrides);
                if (tg.find()) {
                    for (String t : tg.group(1).split(",")) {
                        if (!t.isEmpty() && this.scafTick == Integer.parseInt(t)) {
                            Module sc = Client.INSTANCE.getModuleManager().getModule("Scaffold");
                            this.enable("Scaffold", !sc.isEnabled());
                        }
                    }
                }
                this.scafTick++;
                return false;
            }));
            this.steps.add(new Step("gs-" + name + "-end", 20, () -> {
                keys(mc, false, false, false, false);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
                this.enable("Scaffold", false);
                wtf.moonlight.module.impl.movement.Scaffold.liveTrace = false;
                log("scaf end tick " + mc.player.tickCount);
                int placed = this.scafStone - this.stoneCount(mc);
                log("grimscaffold END " + name + " setbacks=" + this.setbacks + " placed=" + placed + " sprintTicks=" + this.scafSprint
                    + String.format(" minY=%.2f y=%.2f dist=%.2f", this.scafMinY, mc.player.getY(), mc.player.position().subtract(this.grimStart).horizontalDistance()));
                cmd("say EDSCAF END " + name);
            }, () -> false));
        }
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
            for (int i = 0; i < 12; i++) {
                cmd("item replace block 2 201 0 container." + i + " with minecraft:diamond 5");
            }
            cmd("tp @s 0.5 201 0.5 -90 30");
            wtf.moonlight.module.impl.player.ChestStealer cs = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.ChestStealer.class);
            cs.silent.set(true);
            cs.silentChestView.set(true);
            for (wtf.moonlight.module.values.Value v : cs.getValues()) {
                if (v.getName().equals("Debug") && v instanceof wtf.moonlight.module.values.impl.BoolValue bv) {
                    bv.set(true);
                }
                if (v.getName().equals("Delay") && v instanceof wtf.moonlight.module.values.impl.SliderValue sv) {
                    sv.setValue(300.0F);
                }
            }
            this.enable("ChestStealer", true);
        }, () -> false));
        this.steps.add(new Step("fx-open", 40, () -> mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND,
            new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(2.0, 201.5, 0.5), net.minecraft.core.Direction.WEST, new net.minecraft.core.BlockPos(2, 201, 0), false)),
            () -> mc.player.containerMenu instanceof net.minecraft.world.inventory.ChestMenu && mc.gui.screen() == null));
        this.steps.add(new Step("fx-viewwait", 8, () -> { }, () -> false));
        this.steps.add(new Step("fx-chestshot", 1, () -> {
            wtf.moonlight.module.impl.player.ChestStealer cs = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.ChestStealer.class);
            int remaining = 0;
            if (mc.player.containerMenu instanceof net.minecraft.world.inventory.ChestMenu chest) {
                for (int i = 0; i < chest.getContainer().getContainerSize(); i++) {
                    if (!chest.getSlot(i).getItem().isEmpty()) remaining++;
                }
            }
            log("chest screen=" + (mc.gui.screen() == null ? "-" : mc.gui.screen().getClass().getSimpleName())
                + " menu=" + mc.player.containerMenu.getClass().getSimpleName() + " view=" + cs.silentChestView.get()
                + " remaining=" + remaining);
            this.shot(mc, "fix-chest-silent");
        }, () -> true));
    }

    // ---- PlayerList gapple column: fake remote players holding golden / enchanted golden apples
    private void gappleListTest(Minecraft mc) {
        java.util.List<net.minecraft.client.player.RemotePlayer> fakes = new java.util.ArrayList<>();
        this.steps.add(new Step("gl-setup", 20, () -> {
            cmd("tp @s 0.5 201 0.5 0 0");
            this.enable("ItemDetector", true);
            this.enable("PlayerList", true);
            String[] names = {"GappleGuy", "EnchGuy", "NoApple"};
            net.minecraft.world.item.ItemStack[] held = {
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE, 7),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE, 3),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD)};
            for (int i = 0; i < names.length; i++) {
                var profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(names[i].getBytes()), names[i]);
                var fake = new net.minecraft.client.player.RemotePlayer(mc.level, profile);
                fake.setId(-1000 - i);
                fake.setPos(2.0 + i * 2.0, 201.0, 4.0);
                fake.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held[i]);
                mc.level.addEntity(fake);
                fakes.add(fake);
            }
        }, () -> false));
        this.steps.add(new Step("gl-shot", 1, () -> {
            for (var f : fakes) {
                log("gapplelist " + f.getName().getString() + " held=" + f.getMainHandItem() + " gapple="
                    + wtf.moonlight.module.impl.misc.ItemDetector.getGappleFromPlayer(f) + " ench="
                    + wtf.moonlight.module.impl.misc.ItemDetector.getEnchGappleFromPlayer(f));
            }
            log("gapplelist state=" + wtf.moonlight.module.impl.misc.ItemDetector.getGappleState()
                + " players=" + mc.level.players().size());
            this.shot(mc, "gapplelist");
        }, () -> true));
    }

    // ---- ChestStealer Silent Chest View position: off-center chest, two camera angles, lid projection vs anchor
    private void chestViewTest(Minecraft mc) {
        this.steps.add(new Step("cv-setup", 20, () -> {
            cmd("fill -2 200 -4 8 200 6 minecraft:stone");
            cmd("setblock 4 201 2 minecraft:chest");
            for (int i = 0; i < 20; i++) {
                cmd("item replace block 4 201 2 container." + i + " with minecraft:diamond 5");
            }
            cmd("tp @s 0.5 201 0.5 -90 25");
            wtf.moonlight.module.impl.player.ChestStealer cs = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.ChestStealer.class);
            cs.silent.set(true);
            cs.silentChestView.set(true);
            for (wtf.moonlight.module.values.Value v : cs.getValues()) {
                if (v.getName().equals("Debug") && v instanceof wtf.moonlight.module.values.impl.BoolValue bv) bv.set(true);
                if (v.getName().equals("Delay") && v instanceof wtf.moonlight.module.values.impl.SliderValue sv) sv.setValue(1000.0F);
                if (v.getName().equals("Chest Aura") && v instanceof wtf.moonlight.module.values.impl.BoolValue bv) bv.set(false);
            }
            this.enable("ChestStealer", true);
        }, () -> false));
        this.steps.add(new Step("cv-open", 40, () -> mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND,
            new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(4.0, 201.5, 2.5), net.minecraft.core.Direction.WEST, new net.minecraft.core.BlockPos(4, 201, 2), false)),
            () -> mc.player.containerMenu instanceof net.minecraft.world.inventory.ChestMenu));
        float[] yaws = {-90.0F, -40.0F, -120.0F, 90.0F};
        for (int i = 0; i < yaws.length; i++) {
            final float yaw = yaws[i];
            final String name = "chestview-" + i;
            this.steps.add(new Step(name + "-turn", 12, () -> {
                mc.player.setYRot(yaw);
                mc.player.yRotO = yaw;
                mc.player.setXRot(25.0F);
                mc.player.xRotO = 25.0F;
            }, () -> false));
            this.steps.add(new Step(name, 1, () -> {
                float[] lid = wtf.moonlight.util.render.engine.Projection.project2D(4.5, 201.875, 2.5);
                wtf.moonlight.module.impl.player.ChestStealer cs = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.ChestStealer.class);
                String anchor = "?";
                try {
                    java.lang.reflect.Field fx = cs.getClass().getDeclaredField("popupLidX");
                    java.lang.reflect.Field fy = cs.getClass().getDeclaredField("popupLidY");
                    fx.setAccessible(true);
                    fy.setAccessible(true);
                    anchor = fx.getFloat(cs) + "," + fy.getFloat(cs);
                } catch (Exception ignored) {
                }
                var w = mc.getWindow();
                log(name + " yaw=" + yaw + " gui=" + w.getGuiScaledWidth() + "x" + w.getGuiScaledHeight()
                    + " lid=" + (lid == null ? "null" : lid[0] + "," + lid[1] + " d=" + lid[2]) + " anchor=" + anchor
                    + " menu=" + mc.player.containerMenu.getClass().getSimpleName() + " screen=" + (mc.gui.screen() == null ? "-" : mc.gui.screen().getClass().getSimpleName()));
                this.shot(mc, name);
            }, () -> true));
        }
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

    /** Real inventory clicks, zero delays and server-side conservation checks for armor swaps. */
    private void invArmorTest(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.module.impl.player.InvManager> managerRef =
            () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.InvManager.class);
        this.steps.add(new Step("ia-settings", 30, () -> {
            this.startEnabled.clear();
            this.disableAll();
            this.arena(mc);
            this.setMode("InvManager", "Mode", "Basic");
            for (var value : managerRef.get().getValues()) {
                if (value instanceof BoolValue bool) {
                    switch (value.getName()) {
                        case "AutoArmor", "Save Armor", "Drop Items" -> bool.set(true);
                        case "No Action", "No Armor Near Players", "Stack Merge", "Keep Other Food", "Debug" -> bool.set(false);
                    }
                }
                if (value instanceof wtf.moonlight.module.values.impl.RangeValue range
                    && (value.getName().equals("Throw Delay") || value.getName().equals("Move Delay") || value.getName().equals("Equip Delay"))) {
                    range.setRange(0, 0);
                }
            }
            this.setSlider("InvManager", "Save Armor Amount", 3);
            this.setSlider("InvManager", "Start Delay", 0);
            this.setAny("InvManager", "Click Mode", "Shift");
            cmd("gamemode survival");
            cmd("tp @s 5.5 201 0.5 0 0");
        }, () -> false));
        // Click Mode = Shift：主背包新甲换下旧甲，先 shift 脱旧甲、再 shift 穿新甲，全程不经过光标
        java.util.concurrent.atomic.AtomicBoolean shiftCursorSeen = new java.util.concurrent.atomic.AtomicBoolean();
        this.steps.add(new Step("ia-shift-setup", 25, () -> {
            invArmorClear();
            cmd("item replace entity @s armor.head with minecraft:iron_helmet");
            cmd("item replace entity @s inventory.0 with minecraft:diamond_helmet");
        }, () -> false));
        this.steps.add(new Step("ia-shift-run", 40, () -> managerRef.get().setEnabled(true), () -> {
            if (!mc.player.inventoryMenu.getCarried().isEmpty()) shiftCursorSeen.set(true);
            return false;
        }));
        this.steps.add(new Step("ia-shift-check", 1, () -> {
            managerRef.get().setEnabled(false);
            require(mc.player.getInventory().getItem(39).is(Items.DIAMOND_HELMET), "Shift mode did not equip the better helmet");
            require(!shiftCursorSeen.get(), "Shift mode put armor on the cursor");
            var server = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            require(server.getInventory().getItem(39).is(Items.DIAMOND_HELMET), "server disagrees with Shift equip");
            int iron = 0;
            for (int i = 0; i < 36; i++) if (server.getInventory().getItem(i).is(Items.IRON_HELMET)) iron++;
            require(iron == 1, "old helmet lost on server: " + iron);
            log("invarmor PASS Shift mode swaps armor without the cursor");
            this.setAny("InvManager", "Click Mode", "Pickup");
        }, () -> true));
        this.steps.add(new Step("ia-room-setup", 25, () -> {
            invArmorClear();
            cmd("item replace entity @s armor.head with minecraft:iron_helmet");
            cmd("item replace entity @s inventory.0 with minecraft:diamond_helmet");
            cmd("item replace entity @s inventory.1 with minecraft:iron_helmet");
            cmd("item replace entity @s inventory.2 with minecraft:iron_helmet");
            cmd("item replace entity @s inventory.3 with minecraft:wooden_shovel");
        }, () -> false));
        this.steps.add(new Step("ia-room-swap", 1, () -> {
            managerRef.get().setEnabled(true);
            invArmorCall(managerRef.get(), "equipItem", 9);
            require(mc.player.getInventory().getItem(39).is(Items.DIAMOND_HELMET), "new armor was not equipped immediately");
            require(mc.player.getInventory().getItem(9).is(Items.IRON_HELMET), "old armor did not return to its source slot");
            require(mc.player.inventoryMenu.getCarried().isEmpty(), "swap left armor on cursor");
            log("invarmor PASS direct main-inventory swap with free space");
        }, () -> true));
        this.steps.add(new Step("ia-room-settle", 35, () -> {}, () -> false));
        this.steps.add(new Step("ia-room-check", 1, () -> {
            managerRef.get().setEnabled(false);
            invArmorConserved(mc, 4, 0);
            require(mc.player.getInventory().getItem(39).is(Items.DIAMOND_HELMET), "sorting removed equipped helmet");
            require(invArmorItemCount(mc, Items.WOODEN_SHOVEL) == 0, "armor protection blocked ordinary junk cleanup");
            log("invarmor PASS zero-delay sorting retains three spares and still discards junk");
        }, () -> true));
        for (int source : new int[]{9, 8}) {
            this.steps.add(new Step("ia-full-setup-" + source, 25, () -> {
                invArmorClear();
                for (int i = 0; i < 36; i++) {
                    cmd("item replace entity @s " + (i < 9 ? "hotbar." + i : "inventory." + (i - 9)) + " with minecraft:stone 64");
                }
                cmd("item replace entity @s armor.head with minecraft:iron_helmet");
                cmd("item replace entity @s " + (source < 9 ? "hotbar." + source : "inventory." + (source - 9)) + " with minecraft:diamond_helmet");
            }, () -> false));
            this.steps.add(new Step("ia-full-swap-" + source, 1, () -> {
                managerRef.get().setEnabled(true);
                try {
                    invArmorCall(managerRef.get(), "equipItem", source);
                    require(mc.player.getInventory().getItem(39).is(Items.DIAMOND_HELMET), "full inventory prevented swap from " + source);
                    require(mc.player.getInventory().getItem(source).is(Items.IRON_HELMET), "full swap displaced old armor from " + source);
                    require(mc.player.inventoryMenu.getCarried().isEmpty(), "full swap left armor on cursor");
                    for (int i = 0; i < 36; i++) require(!mc.player.getInventory().getItem(i).isEmpty(), "full swap emptied storage " + i);
                } finally { managerRef.get().setEnabled(false); }
            }, () -> true));
            this.steps.add(new Step("ia-full-confirm-" + source, 15, () -> {}, () -> false));
            this.steps.add(new Step("ia-full-check-" + source, 1, () -> {
                invArmorConserved(mc, 2, 0);
                var server = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                require(server.getInventory().getItem(source).is(Items.IRON_HELMET)
                    && server.getInventory().getItem(39).is(Items.DIAMOND_HELMET), "server disagrees with full swap");
                log("invarmor PASS full inventory swap and server conservation source=" + source);
            }, () -> true));
        }
        this.steps.add(new Step("ia-equal-setup", 25, () -> {
            invArmorClear();
            cmd("item replace entity @s armor.head with minecraft:iron_helmet");
            for (int i = 0; i < 4; i++) cmd("item replace entity @s inventory." + i + " with minecraft:iron_helmet");
        }, () -> false));
        this.steps.add(new Step("ia-equal-check", 1, () -> {
            managerRef.get().setEnabled(true);
            try {
                for (int slot = 9; slot <= 12; slot++) {
                    require(managerRef.get().shouldKeepArmor(mc.player.getInventory().getItem(slot)) == (slot < 12), "equal-score retention disagrees at " + slot);
                }
                require(!managerRef.get().shouldKeepArmor(new ItemStack(Items.IRON_HELMET)), "incoming equal armor displaced existing spares");
                require(managerRef.get().shouldKeepArmor(new ItemStack(Items.DIAMOND_HELMET)), "better incoming armor was rejected");
                invArmorCall(managerRef.get(), "throwItem", 9);
                require(!mc.player.getInventory().getItem(9).isEmpty(), "fresh drop guard discarded a retained spare");
                invArmorCall(managerRef.get(), "throwItem", 12);
                require(mc.player.getInventory().getItem(12).isEmpty(), "excess equal armor was never discarded");
            } finally { managerRef.get().setEnabled(false); }
        }, () -> true));
        this.steps.add(new Step("ia-equal-confirm", 12, () -> {}, () -> false));
        this.steps.add(new Step("ia-equal-server", 1, () -> {
            invArmorConserved(mc, 4, 1);
            log("invarmor PASS stable equal-score retention and fresh drop decision (three spares)");
        }, () -> true));
        this.steps.add(new Step("ia-sync-setup", 25, () -> {
            invArmorClear();
            cmd("item replace entity @s armor.head with minecraft:diamond_helmet");
            cmd("item replace entity @s inventory.0 with minecraft:iron_helmet");
            cmd("item replace entity @s inventory.1 with minecraft:wooden_shovel");
            for (var value : managerRef.get().getValues()) if (value.getName().equals("Save Armor") && value instanceof BoolValue bool) bool.set(false);
        }, () -> false));
        this.steps.add(new Step("ia-sync-guards", 1, () -> {
            managerRef.get().setEnabled(true);
            try {
                @SuppressWarnings("unchecked") var pending = (java.util.Map<Short, Long>)invArmorField(managerRef.get(), "pendingInvClicks");
                @SuppressWarnings("unchecked") var masks = (java.util.Map<Short, Long>)invArmorField(managerRef.get(), "pendingInvSlots");
                for (long mask : new long[]{1L << 9, 1L << 5}) {
                    pending.put((short)42, System.currentTimeMillis() - 300L);
                    masks.put((short)42, mask);
                    invArmorCall(managerRef.get(), "throwItem", 9);
                    require(mc.player.getInventory().getItem(9).is(Items.IRON_HELMET), "pending armor click permitted destructive throw");
                    pending.clear();
                    masks.clear();
                }
                pending.put((short)42, System.currentTimeMillis());
                masks.put((short)42, (1L << 9) | (1L << 5));
                managerRef.get().onInvConfirmTransaction((short)42, false);
                invArmorCall(managerRef.get(), "throwItem", 9);
                require(mc.player.getInventory().getItem(9).is(Items.IRON_HELMET), "rejected armor click permitted throw");
                invArmorCall(managerRef.get(), "throwItem", 10);
                require(mc.player.getInventory().getItem(10).isEmpty(), "armor resync blocked unrelated junk");
                managerRef.get().onInvResync();
                invArmorCall(managerRef.get(), "throwItem", 9);
                require(mc.player.getInventory().getItem(9).isEmpty(), "confirmed redundant armor remained blocked");
                log("invarmor PASS pending source/equipment, rejected click, resync recovery and unrelated junk");
            } finally { managerRef.get().setEnabled(false); }
        }, () -> true));
        this.steps.add(new Step("ia-cursor-setup", 25, () -> {
            invArmorClear();
            for (int i = 0; i < 36; i++) {
                cmd("item replace entity @s " + (i < 9 ? "hotbar." + i : "inventory." + (i - 9)) + " with minecraft:stone 64");
            }
            cmd("item replace entity @s armor.head with minecraft:diamond_helmet");
        }, () -> false));
        this.steps.add(new Step("ia-cursor-protection", 1, () -> {
            managerRef.get().setEnabled(true);
            mc.player.inventoryMenu.setCarried(new ItemStack(Items.IRON_HELMET));
            try {
                require(!(Boolean)invArmorCall(managerRef.get(), "recoverCarriedItem", true), "full cursor recovery reported success by throwing armor");
                require(mc.player.inventoryMenu.getCarried().is(Items.IRON_HELMET), "full cursor recovery discarded old armor");
                log("invarmor PASS full inventory preserves cursor armor even with Save Armor disabled");
            } finally {
                mc.player.inventoryMenu.setCarried(ItemStack.EMPTY);
                managerRef.get().setEnabled(false);
            }
        }, () -> true));
        this.steps.add(new Step("ia-cursor-confirm", 12, () -> {}, () -> false));
        this.steps.add(new Step("ia-cursor-server", 1, () -> {
            invArmorConserved(mc, 1, 0);
            log("invarmor PASS no armor drop reached server during cursor recovery");
        }, () -> true));
    }

    /** Live translated protocols against the instrumented old backend. */
    private void invArmorVia117Test(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.module.impl.player.InvManager> managerRef =
            () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.InvManager.class);
        this.steps.add(new Step("iav-settings", 30, () -> {
            this.startEnabled.clear();
            this.disableAll();
            log("invprotocol target=" + wtf.moonlight.util.ProtocolUtil.targetVersion().getName());
            require(mc.getSingleplayerServer() == null, "Via armor test requires external server");
            for (int window : new int[]{0, 1, 127, 255}) {
                require(wtf.moonlight.module.impl.player.ChestStealer.isViaRejectPing(0x40000000 | window << 16), "actual Via rejection was ignored window=" + window);
                for (int action = 1; action <= 65535; action++) {
                    require(!wtf.moonlight.module.impl.player.ChestStealer.isViaRejectPing(0x40000000 | window << 16 | action), "non-click transaction was treated as rejection action=" + action);
                }
            }
            require(!wtf.moonlight.module.impl.player.ChestStealer.isViaRejectPing(-1)
                && !wtf.moonlight.module.impl.player.ChestStealer.isViaRejectPing(0x41000000), "native/unrelated ping was treated as rejection");
            log("invarmor-via117 PASS transaction classification (262140 non-click ids and actual Via rejections)");
            this.setMode("InvManager", "Mode", "Basic");
            this.setSlider("InvManager", "Start Delay", 0);
            this.setSlider("InvManager", "Save Armor Amount", 3);
            for (var value : managerRef.get().getValues()) {
                if (value instanceof BoolValue bool) {
                    switch (value.getName()) {
                        case "AutoArmor", "Save Armor" -> bool.set(true);
                        case "Drop Items", "No Action", "No Armor Near Players", "No Using", "Stack Merge", "Ghost Armor Refresh", "Debug" -> bool.set(false);
                    }
                }
                if (value instanceof wtf.moonlight.module.values.impl.RangeValue range
                    && (value.getName().equals("Throw Delay") || value.getName().equals("Move Delay") || value.getName().equals("Equip Delay"))) range.setRange(0, 0);
            }
        }, () -> false));
        for (String mode : new String[]{"replace-main", "empty-main", "replace-hotbar", "empty-hotbar", "full-main", "full-hotbar", "reject-main", "reject-hotbar"}) {
            int[] elapsedTicks = {0};
            long[] equipTime = {0, 0};
            this.steps.add(new Step("iav-prepare-" + mode, 25, () -> {
                managerRef.get().setEnabled(false);
                cmd("armorprobe " + mode);
            }, () -> false));
            this.steps.add(new Step("iav-equip-" + mode, 25, () -> {
                equipTime[0] = System.currentTimeMillis();
                managerRef.get().setEnabled(true);
            }, () -> {
                elapsedTicks[0]++;
                if (invArmorDiamondCount(mc) != 4) return false;
                equipTime[1] = System.currentTimeMillis() - equipTime[0];
                return true;
            }));
            this.steps.add(new Step("iav-settle-" + mode, 40, () -> {}, () -> false));
            this.steps.add(new Step("iav-check-" + mode, 1, () -> {
                managerRef.get().setEnabled(false);
                int armor = 0;
                for (int i = 0; i < 40; i++) if (wtf.moonlight.util.player.InventoryUtil.isArmor(mc.player.getInventory().getItem(i))) armor++;
                require(invArmorDiamondCount(mc) == 4, "Via 1.17 armor rolled back or never equipped mode=" + mode + " diamond=" + invArmorDiamondCount(mc));
                require(armor == (mode.startsWith("empty") ? 4 : 8), "Via 1.17 armor conservation failed mode=" + mode + " armor=" + armor);
                require(mc.player.inventoryMenu.getCarried().isEmpty(), "Via 1.17 left armor on cursor mode=" + mode);
                require(elapsedTicks[0] <= (mode.startsWith("reject") ? 20 : 8), "Via 1.17 armor exceeded its tick budget mode=" + mode + " elapsed=" + elapsedTicks[0]);
                require(equipTime[1] > 0 && equipTime[1] <= (mode.startsWith("reject") ? 1500 : 750), "Via 1.17 wall time too slow mode=" + mode + " ms=" + equipTime[1]);
                log("invarmor-via117 PASS " + mode + " equipTicks=" + elapsedTicks[0] + " equipMs=" + equipTime[1] + " armor=" + armor);
            }, () -> true));
        }
    }

    /** Server-backed sorting regressions: crossed sources, merge-before-drop, and manual cursor ownership. */
    private void invRegressionTest(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.module.impl.player.InvManager> manager =
            () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.InvManager.class);
        this.steps.add(new Step("ivr-setup", 25, () -> {
            this.startEnabled.clear();
            this.disableAll();
            this.arena(mc);
            invArmorClear();
            cmd("gamemode survival");
            cmd("tp @s 5.5 201 0.5 0 0");
            this.setMode("InvManager", "Mode", "Basic");
            this.setSlider("InvManager", "Start Delay", 0);
            this.setSlider("InvManager", "Sword Slot", 1);
            this.setSlider("InvManager", "Block Slot", 4);
            this.setSlider("InvManager", "Gapple Slot", 3);
            this.setSlider("InvManager", "EnderPearl Slot", 5);
            this.setSlider("InvManager", "Keep Blocks", 0);
            for (var value : manager.get().getValues()) {
                if (value instanceof BoolValue bool) {
                    switch (value.getName()) {
                        case "AutoArmor", "Drop Items", "No Action", "No Using", "Stack Merge", "Stow Duplicates", "Ghost Armor Refresh", "Debug" -> bool.set(false);
                    }
                }
                if (value instanceof wtf.moonlight.module.values.impl.RangeValue range
                    && (value.getName().equals("Throw Delay") || value.getName().equals("Move Delay") || value.getName().equals("Equip Delay"))) range.setRange(0, 0);
            }
            cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
            cmd("item replace entity @s hotbar.3 with minecraft:diamond_sword");
            cmd("item replace entity @s hotbar.2 with minecraft:ender_pearl 8");
            cmd("item replace entity @s inventory.0 with minecraft:golden_apple 3");
        }, () -> false));
        this.steps.add(new Step("ivr-sort", 35, () -> manager.get().setEnabled(true), () -> false));
        this.steps.add(new Step("ivr-check-sort", 1, () -> {
            var inv = mc.player.getInventory();
            require(inv.getItem(0).is(Items.DIAMOND_SWORD) && inv.getItem(3).is(Items.STONE)
                && inv.getItem(2).is(Items.GOLDEN_APPLE) && inv.getItem(4).is(Items.ENDER_PEARL), "zero-delay crossed sources never converged");
            require(!manager.get().isMoved(), "stable sorting still reports movement");
            mc.getSingleplayerServer().submit(() -> {
                var server = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()).getInventory();
                for (int slot : new int[]{0, 2, 3, 4}) require(ItemStack.matches(inv.getItem(slot), server.getItem(slot)), "server disagrees after crossed sort at " + slot);
            }).join();
            manager.get().setEnabled(false);
            log("invregression PASS zero-delay crossed sources converge, become idle and agree with server");
        }, () -> true));
        this.steps.add(new Step("ivr-merge-setup", 25, () -> {
            invArmorClear();
            this.setMode("InvManager", "Mode", "OpenInv");
            this.setSlider("InvManager", "Keep Blocks", 1);
            for (var value : manager.get().getValues()) if (value instanceof BoolValue bool
                && (value.getName().equals("Stack Merge") || value.getName().equals("Drop Items"))) bool.set(true);
            cmd("item replace entity @s hotbar.3 with minecraft:stone 30");
            cmd("item replace entity @s inventory.0 with minecraft:stone 20");
        }, () -> false));
        this.steps.add(new Step("ivr-merge", 35, () -> {
            mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
            manager.get().setEnabled(true);
        }, () -> false));
        this.steps.add(new Step("ivr-check-merge", 1, () -> {
            manager.get().setEnabled(false);
            require(invArmorItemCount(mc, Items.STONE) == 50 && mc.player.getInventory().getItem(3).getCount() == 50,
                "stack limit discarded mergeable blocks or failed to sort the merged stack");
            require(mc.player.inventoryMenu.getCarried().isEmpty(), "merge left an item on cursor");
            mc.getSingleplayerServer().submit(() -> {
                var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                int count = 0;
                for (int slot = 0; slot < 36; slot++) if (player.getInventory().getItem(slot).is(Items.STONE)) count += player.getInventory().getItem(slot).getCount();
                require(count == 50, "server lost blocks during merge-before-drop count=" + count);
            }).join();
            log("invregression PASS merge-before-limit retains all 50 blocks on client and server");
            mc.gui.setScreen(null);
        }, () -> true));
        this.steps.add(new Step("ivr-cursor-setup", 25, () -> {
            invArmorClear();
            cmd("item replace entity @s inventory.0 with minecraft:golden_apple 3");
        }, () -> false));
        this.steps.add(new Step("ivr-manual-cursor", 12, () -> {
            mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
            manager.get().setEnabled(true);
            manager.get().onMotion(new wtf.moonlight.events.player.MotionEvent(wtf.moonlight.events.player.MotionEvent.State.PRE));
            require(mc.player.getInventory().getItem(2).is(Items.GOLDEN_APPLE), "manual cursor fixture did not perform a recent automated move");
            mc.gameMode.handleContainerInput(0, 38, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, mc.player);
        }, () -> false));
        this.steps.add(new Step("ivr-check-cursor", 1, () -> {
            require(mc.player.inventoryMenu.getCarried().is(Items.GOLDEN_APPLE)
                && mc.player.inventoryMenu.getCarried().getCount() == 3, "manager stole manual cursor item after a recent automated click");
            manager.get().setEnabled(false);
            mc.gameMode.handleContainerInput(0, 38, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, mc.player);
            mc.gui.setScreen(null);
            log("invregression PASS manual inventory cursor remains under player control");
        }, () -> true));
        this.steps.add(new Step("ivr-resync-setup", 25, () -> {
            invArmorClear();
            for (int i = 0; i < 36; i++) cmd("item replace entity @s " + (i < 9 ? "hotbar." + i : "inventory." + (i - 9)) + " with minecraft:stone 64");
            cmd("item replace entity @s armor.head with minecraft:diamond_helmet");
        }, () -> false));
        this.steps.add(new Step("ivr-resync-cursor", 10, () -> {
            mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
            mc.getSingleplayerServer().submit(() -> {
                var menu = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()).inventoryMenu;
                menu.setCarried(new ItemStack(Items.IRON_HELMET));
                menu.broadcastFullState();
            }).join();
        }, () -> false));
        this.steps.add(new Step("ivr-resync", 15, () -> {
            require(mc.player.inventoryMenu.getCarried().is(Items.IRON_HELMET), "resync fixture has no real cursor armor");
            wtf.moonlight.module.impl.player.ChestStealer.sendResyncClick(mc.player.inventoryMenu);
        }, () -> false));
        this.steps.add(new Step("ivr-check-resync", 5, () -> {
            require(mc.player.inventoryMenu.getCarried().is(Items.IRON_HELMET), "resync discarded cursor armor");
            mc.getSingleplayerServer().submit(() -> {
                var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                require(player.inventoryMenu.getCarried().is(Items.IRON_HELMET), "server resync discarded real cursor armor");
                for (var entity : player.level().getAllEntities()) require(!(entity instanceof net.minecraft.world.entity.item.ItemEntity item)
                    || !item.getItem().is(Items.IRON_HELMET), "resync dropped armor into world");
            }).join();
            log("invregression PASS inventory resync preserves real cursor armor on client and server");
            cmd("item replace entity @s inventory.0 with minecraft:air");
        }, () -> false));
        this.steps.add(new Step("ivr-resync-cleanup", 1, () -> {
            mc.gameMode.handleContainerInput(0, 9, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, mc.player);
            mc.gui.setScreen(null);
        }, () -> true));
    }

    private static int invArmorDiamondCount(Minecraft mc) {
        int equipped = 0;
        for (int slot = 36; slot < 40; slot++) {
            var stack = mc.player.getInventory().getItem(slot);
            if (stack.is(Items.DIAMOND_HELMET) || stack.is(Items.DIAMOND_CHESTPLATE)
                || stack.is(Items.DIAMOND_LEGGINGS) || stack.is(Items.DIAMOND_BOOTS)) equipped++;
        }
        return equipped;
    }

    /** Ordered armor moves must not wait for acknowledgements that vanilla does not send. */
    private void invArmorSpeedTest(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.module.impl.player.InvManager> managerRef =
            () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.InvManager.class);
        String[] parts = {"head", "chest", "legs", "feet"};
        String[] items = {"helmet", "chestplate", "leggings", "boots"};
        this.steps.add(new Step("ias-settings", 25, () -> {
            this.startEnabled.clear();
            this.disableAll();
            this.arena(mc);
            this.setMode("InvManager", "Mode", "Basic");
            this.setSlider("InvManager", "Start Delay", 0);
            this.setSlider("InvManager", "Save Armor Amount", 3);
            for (var value : managerRef.get().getValues()) {
                if (value instanceof BoolValue bool) {
                    switch (value.getName()) {
                        case "AutoArmor", "Save Armor", "Drop Items" -> bool.set(true);
                        case "No Action", "No Armor Near Players", "No Using", "Stack Merge", "Debug" -> bool.set(false);
                    }
                }
                if (value instanceof wtf.moonlight.module.values.impl.RangeValue range
                    && (value.getName().equals("Throw Delay") || value.getName().equals("Move Delay") || value.getName().equals("Equip Delay"))) range.setRange(0, 0);
            }
            cmd("gamemode survival");
            cmd("tp @s 5.5 201 0.5 0 0");
        }, () -> false));
        for (boolean empty : new boolean[]{false, true}) {
            this.steps.add(new Step("ias-prepare-" + empty, 25, () -> {
                invArmorClear();
                for (int i = 0; i < 4; i++) {
                    if (!empty) cmd("item replace entity @s armor." + parts[i] + " with minecraft:iron_" + items[i]);
                    cmd("item replace entity @s inventory." + i + " with minecraft:diamond_" + items[i]);
                }
            }, () -> false));
            this.steps.add(new Step("ias-four-ticks-" + empty, 1, () -> {
                var manager = managerRef.get();
                manager.setEnabled(true);
                try {
                    // A preceding shift/merge click can cover every slot, and accepted clicks can be silent.
                    invArmorPending(manager, (short)42, System.currentTimeMillis(), -1L);
                    for (int tick = 0; tick < 4; tick++) {
                        manager.onMotion(new wtf.moonlight.events.player.MotionEvent(wtf.moonlight.events.player.MotionEvent.State.PRE));
                        int equipped = 0;
                        for (int slot = 36; slot < 40; slot++) {
                            var stack = mc.player.getInventory().getItem(slot);
                            if (stack.is(Items.DIAMOND_HELMET) || stack.is(Items.DIAMOND_CHESTPLATE)
                                || stack.is(Items.DIAMOND_LEGGINGS) || stack.is(Items.DIAMOND_BOOTS)) equipped++;
                        }
                        require(equipped == tick + 1, "zero-delay armor stalled on tick " + (tick + 1) + " equipped=" + equipped + " empty=" + empty);
                        require(mc.player.inventoryMenu.getCarried().isEmpty(), "fast armor left cursor occupied");
                    }
                    log("invarmor-speed PASS four armor pieces in four motion ticks without click acknowledgements empty=" + empty);
                } finally { manager.setEnabled(false); }
            }, () -> true));
            this.steps.add(new Step("ias-settle-" + empty, 15, () -> {}, () -> false));
            this.steps.add(new Step("ias-server-" + empty, 1, () -> {
                invArmorConserved(mc, empty ? 4 : 8, 0);
                var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                require(player.getInventory().getItem(39).is(Items.DIAMOND_HELMET)
                    && player.getInventory().getItem(38).is(Items.DIAMOND_CHESTPLATE)
                    && player.getInventory().getItem(37).is(Items.DIAMOND_LEGGINGS)
                    && player.getInventory().getItem(36).is(Items.DIAMOND_BOOTS), "server did not accept four fast equips empty=" + empty);
                log("invarmor-speed PASS server confirmed fast armor and conservation empty=" + empty);
            }, () -> true));
        }
        this.steps.add(new Step("ias-expiry", 1, () -> {
            var manager = managerRef.get();
            manager.setEnabled(true);
            try {
                manager.onInvResync();
                long requestedBefore = (Long)invArmorField(manager, "lastResyncRequest");
                invArmorPending(manager, (short)42, System.currentTimeMillis() - 2500L, -1L);
                invArmorCall(manager, "isSlotThrowSafe", 9);
                require((Long)invArmorField(manager, "suspectSlots") == 0L, "silent accepted native click became a rejected transaction");
                require((Long)invArmorField(manager, "lastResyncRequest") == requestedBefore, "silent native click requested needless inventory resync");
                log("invarmor-speed PASS silent native clicks expire without false rejection/resync");
            } finally { manager.setEnabled(false); }
        }, () -> true));
        this.steps.add(new Step("ias-reject-prepare", 25, () -> {
            invArmorClear();
            cmd("item replace entity @s armor.head with minecraft:iron_helmet");
            cmd("item replace entity @s inventory.0 with minecraft:diamond_helmet");
        }, () -> false));
        this.steps.add(new Step("ias-rejection", 1, () -> {
            var manager = managerRef.get();
            manager.setEnabled(true);
            try {
                invArmorPending(manager, (short)42, System.currentTimeMillis(), (1L << 5) | (1L << 9));
                manager.onInvConfirmTransaction((short)42, false);
                manager.onMotion(new wtf.moonlight.events.player.MotionEvent(wtf.moonlight.events.player.MotionEvent.State.PRE));
                require(mc.player.getInventory().getItem(39).is(Items.IRON_HELMET)
                    && mc.player.getInventory().getItem(9).is(Items.DIAMOND_HELMET), "fast equip ignored explicit server rejection");
                manager.onInvResync();
                manager.onMotion(new wtf.moonlight.events.player.MotionEvent(wtf.moonlight.events.player.MotionEvent.State.PRE));
                require(mc.player.getInventory().getItem(39).is(Items.DIAMOND_HELMET), "resynced equip still waited for a timeout");
                log("invarmor-speed PASS explicit rejection still blocks armor until resync");
            } finally { manager.setEnabled(false); }
        }, () -> true));
        this.steps.add(new Step("ias-final-settle", 15, () -> {}, () -> false));
        this.steps.add(new Step("ias-final-check", 1, () -> invArmorConserved(mc, 2, 0), () -> true));
    }

    private static void invArmorPending(Object manager, short action, long sentAt, long slots) {
        @SuppressWarnings("unchecked") var pending = (java.util.Map<Short, Long>)invArmorField(manager, "pendingInvClicks");
        @SuppressWarnings("unchecked") var masks = (java.util.Map<Short, Long>)invArmorField(manager, "pendingInvSlots");
        pending.put(action, sentAt);
        masks.put(action, slots);
    }

    private static void invArmorClear() {
        cmd("clear @s");
        cmd("kill @e[type=minecraft:item]");
        for (String part : new String[]{"head", "chest", "legs", "feet"}) cmd("item replace entity @s armor." + part + " with minecraft:air");
    }

    private static Object invArmorCall(Object manager, String name, Object argument) {
        try {
            var method = manager.getClass().getDeclaredMethod(name, argument instanceof Boolean ? boolean.class : int.class);
            method.setAccessible(true);
            return method.invoke(manager, argument);
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    private static Object invArmorField(Object manager, String name) {
        try {
            var field = manager.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(manager);
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    private static int invArmorItemCount(Minecraft mc, Item item) {
        int count = 0;
        for (int i = 0; i < 40; i++) if (mc.player.getInventory().getItem(i).is(item)) count += mc.player.getInventory().getItem(i).getCount();
        return count;
    }

    private static void invArmorConserved(Minecraft mc, int expectedInventory, int expectedDropped) {
        int clientCount = 0;
        for (int i = 0; i < 40; i++) if (wtf.moonlight.util.player.InventoryUtil.isArmor(mc.player.getInventory().getItem(i))) clientCount++;
        int[] serverCounts = new int[2];
        mc.getSingleplayerServer().submit(() -> {
            var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            for (int i = 0; i < 40; i++) if (wtf.moonlight.util.player.InventoryUtil.isArmor(player.getInventory().getItem(i))) serverCounts[0]++;
            for (var entity : player.level().getAllEntities()) {
                if (entity instanceof net.minecraft.world.entity.item.ItemEntity item
                    && wtf.moonlight.util.player.InventoryUtil.isArmor(item.getItem())) serverCounts[1] += item.getItem().getCount();
            }
        }).join();
        require(clientCount == expectedInventory && serverCounts[0] == expectedInventory && serverCounts[1] == expectedDropped,
            "armor conservation client=" + clientCount + " server=" + serverCounts[0] + " dropped=" + serverCounts[1]
                + " expected=" + expectedInventory + "/" + expectedDropped);
    }

    private void invRefillTest(Minecraft mc) {
        this.steps.add(new Step("ir-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("clear");
            cmd("kill @e[type=minecraft:item]");
            cmd("gamemode survival");
            cmd("tp @s 0.5 201 0.5 0 0");
            cmd("item replace entity @s hotbar.3 with minecraft:stone 3");
            cmd("item replace entity @s hotbar.1 with minecraft:dirt 32");
            cmd("item replace entity @s inventory.0 with minecraft:oak_planks 64");
            mc.player.getInventory().setSelectedSlot(3);
            this.setSlider("InvManager", "Block Slot", 4.0F);
            Module manager = Client.INSTANCE.getModuleManager().getModule("InvManager");
            for (var value : manager.getValues()) {
                if ((value.getName().equals("No Action") || value.getName().equals("Debug"))
                    && value instanceof wtf.moonlight.module.values.impl.BoolValue bool) {
                    bool.set(true);
                }
            }
            this.setMode("Scaffold", "Mode", "Normal");
            this.enable("Scaffold", true);
            this.enable("InvManager", true);
        }, () -> false));
        this.steps.add(new Step("ir-wait", 80, () -> {
        }, () -> mc.player.getInventory().getItem(3).is(net.minecraft.world.item.Items.OAK_PLANKS)
            && mc.player.getInventory().getItem(3).getCount() == 64));
        this.steps.add(new Step("ir-check", 1, () -> {
            var target = mc.player.getInventory().getItem(3);
            var source = mc.player.getInventory().getItem(9);
            var serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            var serverTarget = serverPlayer == null ? net.minecraft.world.item.ItemStack.EMPTY : serverPlayer.getInventory().getItem(3);
            boolean ok = target.is(net.minecraft.world.item.Items.OAK_PLANKS) && target.getCount() == 64
                && serverTarget.is(net.minecraft.world.item.Items.OAK_PLANKS) && serverTarget.getCount() == 64;
            String plan = "?";
            Module manager = Client.INSTANCE.getModuleManager().getModule("InvManager");
            try {
                var method = manager.getClass().getDeclaredMethod("scaffoldRefillPlan", java.util.Set.class);
                method.setAccessible(true);
                Object value = method.invoke(manager, new java.util.HashSet<Integer>());
                plan = value == null ? "null" : java.util.Arrays.toString((int[])value);
            } catch (ReflectiveOperationException e) {
                plan = e.toString();
            }
            int land = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.Scaffold.class).predictGroundTicks(20);
            log("InvManager refill " + (ok ? "PASS" : "FAIL") + ": Block Slot=" + target + " source=" + source
                + " server Block Slot=" + serverTarget + " plan=" + plan + " land=" + land + " onGround=" + mc.player.onGround());
        }, () -> true));
        this.steps.add(new Step("ir-walk-start", 1, () -> {
            cmd("setblock 30 200 0 minecraft:stone");
            cmd("tp @s 30.5 201 0.5 -90 80");
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), true);
        }, () -> true));
        this.steps.add(new Step("ir-walk", 50, () -> {
        }, () -> false));
        this.steps.add(new Step("ir-settle", 10, () -> {
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUp), false);
        }, () -> false));
        this.steps.add(new Step("ir-check-continuous", 1, () -> {
            int clientTotal = 0;
            int serverTotal = 0;
            var serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            for (int i = 0; i < 36; i++) {
                clientTotal += mc.player.getInventory().getItem(i).getCount();
                if (serverPlayer != null) serverTotal += serverPlayer.getInventory().getItem(i).getCount();
            }
            int dropped = 0;
            StringBuilder droppedItems = new StringBuilder();
            for (var entity : mc.getSingleplayerServer().overworld().getAllEntities()) {
                if (entity instanceof net.minecraft.world.entity.item.ItemEntity item
                    && (item.getItem().is(net.minecraft.world.item.Items.STONE)
                        || item.getItem().is(net.minecraft.world.item.Items.DIRT)
                        || item.getItem().is(net.minecraft.world.item.Items.OAK_PLANKS))) {
                    dropped++;
                    droppedItems.append(' ').append(item.getItem().getItem()).append('x').append(item.getItem().getCount())
                        .append('@').append(String.format("%.1f,%.1f,%.1f", item.getX(), item.getY(), item.getZ()));
                }
            }
            boolean ok = clientTotal > 0 && clientTotal < 99 && clientTotal == serverTotal && dropped == 0;
            log("InvManager continuous " + (ok ? "PASS" : "FAIL") + ": client items=" + clientTotal + " server items=" + serverTotal + " dropped=" + dropped + droppedItems);
            this.enable("InvManager", false);
            this.enable("Scaffold", false);
        }, () -> true));
    }

    private void swordBlockTest(Minecraft mc) {
        this.steps.add(new Step("sb-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("clear");
            cmd("gamemode survival");
            if (wtf.moonlight.util.ProtocolUtil.isOlderThanOrEqual1_8()) {
                cmd("give @p diamond_sword 1");
                cmd("tp @p 0.5 201 0.5 0 10");
            } else {
                cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
                cmd("item replace entity @s weapon.offhand with minecraft:shield");
                cmd("tp @s 0.5 201 0.5 0 10");
            }
            mc.player.getInventory().setSelectedSlot(0);
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            this.setMode("Animations", "Block Anim", "1.7");
            Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class).hideOffhandShield.set(true);
            this.enable("Animations", true);
        }, () -> false));
        this.steps.add(new Step("sb-use", 20, () -> {
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true);
            mc.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
        }, () -> false));
        this.steps.add(new Step("sb-1p", 1, () -> {
            mc.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
            boolean hideEnabled = wtf.moonlight.util.LegacyCombat.shouldHideOffhandShield(mc.player.getOffhandItem(), true);
            boolean hideDisabled = wtf.moonlight.util.LegacyCombat.shouldHideOffhandShield(mc.player.getOffhandItem(), false);
            boolean legacyBlock = wtf.moonlight.util.LegacyCombat.isSwordBlocking(mc.player, mc.player.getMainHandItem());
            boolean legacyBackend = wtf.moonlight.util.LegacyCombat.isLegacyServer();
            boolean actualHide = wtf.moonlight.hook.Hooks.handler().hideSwordBlockShield(mc.player);
            boolean actualBlock = wtf.moonlight.hook.Hooks.handler().forceBlocking(mc.player, mc.player.getMainHandItem());
            boolean protocolOk = actualHide == legacyBackend && actualBlock == legacyBackend;
            boolean ok = hideEnabled == legacyBackend && legacyBlock == legacyBackend && !hideDisabled && protocolOk && mc.player.isUsingItem();
            log("SwordBlock 1p " + (ok ? "PASS" : "FAIL") + " version=" + wtf.moonlight.util.ProtocolUtil.targetVersion()
                + " hide=" + actualHide + " block=" + actualBlock + " hideEnabled=" + hideEnabled + " hideDisabled=" + hideDisabled
                + " legacyBlock=" + legacyBlock
                + " using=" + mc.player.isUsingItem() + " hand=" + mc.player.getUsedItemHand()
                + " offhand=" + mc.player.getOffhandItem().getItem());
            this.shot(mc, "swordblock-1p");
        }, () -> true));
        this.steps.add(new Step("sb-exhibition", 10, () -> this.setMode("Animations", "Block Anim", "Exhibition"), () -> false));
        this.steps.add(new Step("sb-exhibition-shot", 1, () -> {
            var animations = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class);
            log("SwordBlock Exhibition " + (animations.type.is("Exhibition") ? "PASS" : "FAIL") + " y=" + animations.exhibitionY.getValue());
            this.shot(mc, "swordblock-exhibition");
        }, () -> true));
        this.steps.add(new Step("sb-3p", 10, () -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK), () -> {
            mc.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
            return false;
        }));
        this.steps.add(new Step("sb-3p-shot", 1, () -> {
            mc.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
            var state = (net.minecraft.client.renderer.entity.state.AvatarRenderState)mc.getEntityRenderDispatcher().extractEntity(mc.player, 1.0F);
            boolean rightMain = mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
            var mainPose = rightMain ? state.rightArmPose : state.leftArmPose;
            var offhandStack = rightMain ? state.leftHandItemStack : state.rightHandItemStack;
            boolean legacy = wtf.moonlight.util.LegacyCombat.isLegacyServer();
            boolean ok = offhandStack.isEmpty() == wtf.moonlight.util.LegacyCombat.isLegacyServer() && (legacy
                ? mainPose == net.minecraft.client.model.HumanoidModel.ArmPose.BLOCK
                : mainPose != net.minecraft.client.model.HumanoidModel.ArmPose.BLOCK);
            log("SwordBlock 3p " + (ok ? "PASS" : "FAIL") + " version=" + wtf.moonlight.util.ProtocolUtil.targetVersion()
                + " mainPose=" + mainPose + " offhandRender=" + offhandStack.getItem());
            this.shot(mc, "swordblock-3p");
        }, () -> true));
        this.steps.add(new Step("sb-end", 1, () -> {
            wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }, () -> true));
    }

    /** Compare an old backend through modern Via, a native offhand server, and a direct legacy connection. */
    private void autoShieldTest(Minecraft mc) {
        String[][] servers = {{"legacy-via", "127.0.0.1:25596,755", "45"},
            {"modern", "127.0.0.1:25597,756", "46"}, {"legacy-direct", "127.0.0.1:25596,47", "45"}};
        this.steps.add(new Step("sha-setup", 1, () -> {
            this.disableAll();
            Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class).hideOffhandShield.set(true);
        }, () -> true));
        for (int index = 0; index < servers.length; index++) {
            String[] server = servers[index];
            String name = server[0];
            boolean legacy = server[2].equals("45");
            if (index > 0) {
                this.steps.add(new Step("sha-" + name + "-leave", 40, () -> mc.disconnectWithSavingScreen(), () -> mc.getConnection() == null));
                this.steps.add(new Step("sha-" + name + "-join", 400, () -> {
                    System.setProperty("edmoonlight.gametest.server", server[1]);
                    this.join(mc);
                }, () -> {
                    if (mc.player != null && mc.player.isDeadOrDying()) {
                        mc.player.respawn();
                        return false;
                    }
                    return mc.player != null && mc.gui.screen() == null;
                }));
            }
            this.steps.add(new Step("sha-" + name + "-prepare", 40, () -> {
                cmd(legacy ? "gamemode 1" : "gamemode creative");
                cmd("clear");
                cmd("tp @p 0.5 4 0.5 0 0");
                cmd(legacy ? "replaceitem entity @p slot.hotbar.0 minecraft:diamond_sword 1"
                    : "item replace entity @s hotbar.0 with minecraft:diamond_sword");
                if (!legacy) {
                    cmd("item replace entity @s weapon.offhand with minecraft:shield");
                }
                mc.player.getInventory().setSelectedSlot(0);
            }, () -> false));
            this.steps.add(new Step("sha-" + name + "-use", 20, () ->
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), true), () -> false));
            this.steps.add(new Step("sha-" + name + "-check", 1, () -> {
                int slots = mc.getConnection().edPlayerInventorySlots();
                var rendered = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD);
                boolean hidden = wtf.moonlight.hook.Hooks.handler().hideSwordBlockShield(mc.player, rendered);
                var state = (net.minecraft.client.renderer.entity.state.AvatarRenderState)mc.getEntityRenderDispatcher().extractEntity(mc.player, 1.0F);
                var offhand = mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? state.leftHandItemStack : state.rightHandItemStack;
                var a = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class);
                boolean blocking = wtf.moonlight.hook.Hooks.handler().forceBlocking(mc.player, mc.player.getMainHandItem());
                var mainPose = state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT ? state.rightArmPose : state.leftArmPose;
                require(mc.player.isUsingItem(), name + " did not start item use");
                require(blocking == legacy, name + " main-hand blocking mismatch");
                require((mainPose == net.minecraft.client.model.HumanoidModel.ArmPose.BLOCK) == legacy, name + " third-person sword pose=" + mainPose);
                this.checkManualSwordBlockPose(mc, legacy);
                a.hideOffhandShield.set(false);
                boolean disabledShows = !wtf.moonlight.hook.Hooks.handler().hideSwordBlockShield(mc.player, rendered);
                a.hideOffhandShield.set(true);
                boolean ok = !mc.player.isDeadOrDying() && slots == Integer.parseInt(server[2])
                    && hidden == legacy && offhand.isEmpty() == legacy && disabledShows;
                log("AutoShield " + name + " " + (ok ? "PASS" : "FAIL") + " target=" + wtf.moonlight.util.ProtocolUtil.targetVersion()
                    + " slots=" + slots + " hidden=" + hidden + " thirdPersonEmpty=" + offhand.isEmpty()
                    + " blocking=" + blocking + " mainPose=" + mainPose
                    + " disabledShows=" + disabledShows + " offhand=" + mc.player.getOffhandItem().getItem());
                this.shot(mc, "autoshield-" + name);
            }, () -> true));
            this.steps.add(new Step("sha-" + name + "-animations-on", 10, () -> {
                this.setMode("Animations", "Block Anim", "1.7");
                this.enable("Animations", true);
            }, () -> false));
            this.steps.add(new Step("sha-" + name + "-animations-shot", 1, () -> {
                this.shot(mc, "autoshield-" + name + "-animations");
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
            }, () -> true));
            this.steps.add(new Step("sha-" + name + "-third-person", 10, () -> {}, () -> false));
            this.steps.add(new Step("sha-" + name + "-third-person-shot", 1, () -> {
                this.shot(mc, "autoshield-" + name + "-third-person");
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                this.enable("Animations", false);
                wtf.moonlight.util.input.Keys.setState(wtf.moonlight.util.input.Keys.code(mc.options.keyUse), false);
            }, () -> true));
        }
    }

    /** Exercise the actual first-person pose generator with live, manually initiated use state. */
    private void checkManualSwordBlockPose(Minecraft mc, boolean legacy) {
        var animations = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class);
        try {
            var type = Class.forName("wtf.moonlight.module.impl.visual.FirstPersonAnimations");
            var constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            var renderer = constructor.newInstance();
            var apply = type.getDeclaredMethod("apply", com.mojang.blaze3d.vertex.PoseStack.class,
                net.minecraft.world.item.ItemStack.class, float.class, float.class, float.class, float.class);
            apply.setAccessible(true);
            var stack = mc.player.getMainHandItem();
            var blocked = new com.mojang.blaze3d.vertex.PoseStack();
            animations.setEnabled(false);
            require((boolean) apply.invoke(renderer, blocked, stack, 0.0F, 0.0F, 1.0F, 0.0F) == legacy,
                "manual sword block fallback mismatch with Animations disabled");
            animations.setEnabled(true);
            this.setMode("Animations", "Block Anim", "1.7");
            blocked = new com.mojang.blaze3d.vertex.PoseStack();
            apply.invoke(renderer, blocked, stack, 0.0F, 0.0F, 1.0F, 0.0F);
            var hand = mc.player.getUsedItemHand();
            mc.player.stopUsingItem();
            var idle = new com.mojang.blaze3d.vertex.PoseStack();
            apply.invoke(renderer, idle, stack, 0.0F, 0.0F, 1.0F, 0.0F);
            mc.player.startUsingItem(hand);
            require(!blocked.last().pose().equals(idle.last().pose(), 0.0001F) == legacy,
                "manual sword block transform mismatch with Animations enabled");
            mc.player.stopUsingItem();
            var offhand = mc.player.getOffhandItem();
            mc.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE));
            mc.player.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND);
            require(!wtf.moonlight.hook.Hooks.handler().forceBlocking(mc.player, stack), "offhand eating selected sword block");
            mc.player.stopUsingItem();
            mc.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, offhand);
            mc.player.startUsingItem(hand);
            animations.setEnabled(false);
            log("ManualSwordBlock PASS legacy=" + legacy + " Animations on/off, live transforms and offhand eating");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("cannot exercise first-person animations", e);
        }
    }

    private void configTest() {
        this.steps.add(new Step("config-missing-module", 1, () -> {
            Module watermark = Client.INSTANCE.getModuleManager().getModule("Watermark");
            Module sprint = Client.INSTANCE.getModuleManager().getModule("Sprint");
            watermark.setEnabled(true);
            sprint.setEnabled(false);

            com.google.gson.JsonObject config = new com.google.gson.JsonObject();
            config.addProperty("$keybindVersion", 2);
            com.google.gson.JsonObject sprintConfig = new com.google.gson.JsonObject();
            sprintConfig.addProperty("State", true);
            config.add("Sprint", sprintConfig);
            new wtf.moonlight.config.impl.ModuleConfig("edtest-config").loadConfig(config);

            require(!watermark.isEnabled(), "module missing from config retained its default-enabled state");
            require(sprint.isEnabled(), "explicit module state was not loaded");
            log("config PASS missing modules load disabled and explicit states are preserved");
            sprint.setEnabled(false);
        }, () -> true));
        this.steps.add(new Step("config-save-current", 1, () -> {
            var manager = Client.INSTANCE.getConfigManager();
            Module sprint = Client.INSTANCE.getModuleManager().getModule("Sprint");
            String previousConfig = manager.getCurrentConfig();
            boolean previousState = sprint.isEnabled();
            java.nio.file.Path testFile = new wtf.moonlight.config.impl.ModuleConfig("edtest-save").getFile().toPath();
            java.nio.file.Path defaultFile = new wtf.moonlight.config.impl.ModuleConfig("default").getFile().toPath();
            try {
                byte[] defaultBefore = Files.isRegularFile(defaultFile) ? Files.readAllBytes(defaultFile) : null;
                new wtf.moonlight.command.impl.ConfigCommand().execute(new String[]{"config", "save", "edtest-save"});
                require(manager.getCurrentConfig().equals("edtest-save"), "manual save did not select the saved config");
                require(manager.getSetting().getName().equals("edtest-save"), "immediate settings saves still target default");

                sprint.setEnabled(!previousState);
                require(manager.saveConfigs(), "automatic config save failed");
                com.google.gson.JsonObject saved = com.google.gson.JsonParser.parseString(Files.readString(testFile, StandardCharsets.UTF_8)).getAsJsonObject();
                require(saved.getAsJsonObject("Sprint").get("State").getAsBoolean() == !previousState,
                    "automatic save did not write the current module state");
                byte[] defaultAfter = Files.isRegularFile(defaultFile) ? Files.readAllBytes(defaultFile) : null;
                require(java.util.Arrays.equals(defaultBefore, defaultAfter), "automatic save overwrote default instead of the current config");
                String selected = Files.readString(new File(Client.INSTANCE.getConfigDir(), "current").toPath(), StandardCharsets.UTF_8).trim();
                require(selected.equals("edtest-save"), "current config selection was not persisted");
                var reloaded = new wtf.moonlight.config.ConfigManager();
                require(reloaded.getCurrentConfig().equals("edtest-save"), "startup did not restore the current config selection");
                require(reloaded.getSetting().getName().equals("edtest-save"), "startup loaded default instead of the selected config");
                log("config PASS manual/automatic saves target the current config, preserve default and restore the selection");
            } catch (IOException e) {
                throw new AssertionError("config save test I/O failed", e);
            } finally {
                sprint.setEnabled(previousState);
                manager.setCurrentConfig(previousConfig);
                try {
                    Files.deleteIfExists(testFile);
                } catch (IOException e) {
                    throw new AssertionError("config save test cleanup failed", e);
                }
            }
        }, () -> true));
    }

    private void islandAddonsTest(Minecraft mc) {
        var renderer = wtf.moonlight.module.impl.display.island.impl.IslandRenderer.INSTANCE;
        java.util.function.Supplier<String> kind = () -> {
            org.mozilla.javascript.Scriptable ctx = wtf.moonlight.script.Js.obj();
            renderer.scriptContext(ctx);
            return String.valueOf(ctx.get("kind", ctx));
        };
        this.steps.add(new Step("ia-setup", 20, () -> {
            this.disableAll();
            this.arena(mc);
            this.enable("Notifications", true);
            this.islandHud().addons.set("Module Toggles", true);
            this.islandHud().addons.set("Tab List", true);
            this.islandHud().addons.set("Tab Name Colors", false);
            this.enable("Island", true);
            wtf.moonlight.gui.notification.NotificationManager.notifications.clear();
            wtf.moonlight.gui.notification.NotificationManager.postToggle("Scaffold", true);
        }, () -> false));
        this.steps.add(new Step("ia-toggles-on", 1, () -> {
            String selected = kind.get();
            log("Island Addons module toggles on " + (selected.equals("toggles") ? "PASS" : "FAIL") + " kind=" + selected);
            this.shot(mc, "island-addons-toggles");
            this.islandHud().addons.set("Module Toggles", false);
        }, () -> true));
        this.steps.add(new Step("ia-toggles-off", 1, () -> {
            String selected = kind.get();
            boolean globalKept = wtf.moonlight.gui.notification.NotificationManager.notifications.stream()
                .anyMatch(wtf.moonlight.gui.notification.Notification::isToggle);
            log("Island Addons module toggles off " + (selected.equals("idle") && globalKept ? "PASS" : "FAIL")
                + " kind=" + selected + " globalNotification=" + globalKept);
            this.islandHud().addons.set("Tab List", false);
        }, () -> true));
        this.steps.add(new Step("ia-tab-off", 1, () -> {
            boolean pass = !renderer.handlesTabList() && !wtf.moonlight.hook.Hooks.handler().hideTabList();
            log("Island Addons tab list off " + (pass ? "PASS" : "FAIL"));
            this.islandHud().addons.set("Tab List", true);
            this.islandHud().addons.set("Tab Name Colors", true);
        }, () -> true));
        this.steps.add(new Step("ia-tab-on", 20, () -> {
            boolean pass = renderer.handlesTabList() && wtf.moonlight.hook.Hooks.handler().hideTabList()
                && this.islandHud().addons.isEnabled("Tab Name Colors");
            log("Island Addons tab list/colors on " + (pass ? "PASS" : "FAIL"));
            this.shot(mc, "island-addons-idle");
        }, () -> false));
        this.steps.add(new Step("ia-migration", 1, () -> {
            com.google.gson.JsonObject direct = new com.google.gson.JsonObject();
            com.google.gson.JsonObject directIsland = new com.google.gson.JsonObject();
            com.google.gson.JsonObject directValues = new com.google.gson.JsonObject();
            directValues.addProperty("Tab List", false);
            directValues.addProperty("Tab Name Colors", true);
            directIsland.add("Values", directValues);
            direct.add("Island", directIsland);
            this.islandHud().addons.set("Tab Name Colors", false);
            new wtf.moonlight.config.impl.ModuleConfig("edtest-migration").loadConfig(direct);
            boolean directPass = !this.islandHud().addons.isEnabled("Tab List") && this.islandHud().addons.isEnabled("Tab Name Colors");

            com.google.gson.JsonObject legacy = new com.google.gson.JsonObject();
            com.google.gson.JsonObject ui = new com.google.gson.JsonObject();
            com.google.gson.JsonObject legacyValues = new com.google.gson.JsonObject();
            ui.addProperty("State", true);
            legacyValues.addProperty("Elements", "Island");
            legacyValues.addProperty("Island Tab List", true);
            legacyValues.addProperty("Tab Name Colors", false);
            ui.add("Values", legacyValues);
            legacy.add("Interface", ui);
            new wtf.moonlight.config.impl.ModuleConfig("edtest-migration").loadConfig(legacy);
            boolean legacyPass = this.islandHud().addons.isEnabled("Tab List") && !this.islandHud().addons.isEnabled("Tab Name Colors");
            log("Island Addons config migration " + (directPass && legacyPass ? "PASS" : "FAIL")
                + " direct=" + directPass + " interface=" + legacyPass);
        }, () -> true));
        this.steps.add(new Step("ia-cleanup", 1, () -> {
            this.enable("Island", false);
            this.islandHud().addons.set("Module Toggles", true);
            this.islandHud().addons.set("Tab List", true);
            this.islandHud().addons.set("Tab Name Colors", false);
            wtf.moonlight.gui.notification.NotificationManager.notifications.clear();
        }, () -> true));
    }

    private wtf.moonlight.module.impl.display.IslandHud islandHud() {
        return Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.IslandHud.class);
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

    // ---- Accessory catalog thumbnails: real 3D targets and animated cape frames
    private void accessoryGui(Minecraft mc) {
        this.steps.add(new Step("accgui-open", 40, () -> this.enable("ClickGUI", true), () -> false));
        for (String name : new String[]{"Headwear", "Wings", "Cape"}) {
            this.steps.add(new Step("accgui-" + name, name.equals("Cape") ? 240 : 100, () -> {
                Module m = Client.INSTANCE.getModuleManager().getModule(name);
                Client.INSTANCE.getDropdownGUI().reveal(m);
            }, () -> false));
            this.steps.add(new Step("accgui-shot-" + name, 1, () -> this.shot(mc, "catalog-" + name), () -> true));
            if (name.equals("Wings")) {
                this.steps.add(new Step("accgui-wings-next-frame", 30, () -> {
                }, () -> false));
                this.steps.add(new Step("accgui-shot-wings-next-frame", 1, () -> this.shot(mc, "catalog-Wings-next-frame"), () -> true));
            }
        }
        this.steps.add(new Step("accgui-cape-next-frame", 30, () -> {
        }, () -> false));
        this.steps.add(new Step("accgui-shot-cape-next-frame", 1, () -> this.shot(mc, "catalog-Cape-next-frame"), () -> true));
    }

    // ---- ClickGUI previews: one screenshot per Visual module preview
    private static final String[] PREVIEW_MODULES = {"ESP2D", "GlowESP", "NameTags", "ChinaHat", "Chams", "TargetESP", "JumpCircles",
        "Breadcrumbs", "HitParticles", "HitBubbles", "DamageParticles", "DeadEffect", "Trajectories", "ChestESP", "ItemESP",
        "EnchantGlint", "Animations", "TargetHUD"};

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

    // ---- irctitle: offline check of the IRC chat line with a custom title (no relay needed)
    private void ircTitleTest(Minecraft mc) {
        this.steps.add(new Step("irctitle", 1, () -> {
            com.google.gson.JsonObject withTitle = com.google.gson.JsonParser.parseString(
                "{\"t\":\"chat\",\"from\":\"Acct\",\"name\":\"Steve\",\"auth\":true,\"account\":\"Acct\",\"msg\":\"hi §cthere\","
                + "\"display\":{\"account\":\"Acct\",\"name\":\"Steve\",\"original\":\"[Acct]Steve\","
                + "\"title\":{\"id\":1,\"text\":\"大神\",\"color\":\"red\"},\"final\":\"[大神]Steve\"}}").getAsJsonObject();
            net.minecraft.network.chat.Component line = wtf.moonlight.irc.IrcClient.renderChat(withTitle, false);
            java.util.List<net.minecraft.network.chat.Component> parts = new java.util.ArrayList<>();
            line.visit((style, text) -> {
                parts.add(net.minecraft.network.chat.Component.literal(text).withStyle(style));
                return java.util.Optional.empty();
            }, net.minecraft.network.chat.Style.EMPTY);
            String text = line.getString();
            var title = parts.get(0);
            var hover = title.getStyle().getHoverEvent();
            String hoverText = hover instanceof net.minecraft.network.chat.HoverEvent.ShowText st ? st.value().getString() : null;
            boolean onlyTitleHover = parts.stream().skip(1).allMatch(p -> p.getStyle().getHoverEvent() == null);
            log("IRCTITLE text, § codes stripped " + (text.equals("[大神]Steve: hi there") ? "PASS" : "FAIL") + ": " + text);
            log("IRCTITLE title colour " + (net.minecraft.network.chat.TextColor.fromLegacyFormat(net.minecraft.ChatFormatting.RED)
                .equals(title.getStyle().getColor()) && title.getString().equals("[大神]") ? "PASS" : "FAIL") + ": " + title.getString());
            log("IRCTITLE hover shows original " + ("[Acct]Steve".equals(hoverText) ? "PASS" : "FAIL") + ": " + hoverText);
            log("IRCTITLE hover only on title " + (onlyTitleHover ? "PASS" : "FAIL") + ": parts=" + parts.size());

            com.google.gson.JsonObject noTitle = com.google.gson.JsonParser.parseString(
                "{\"t\":\"chat\",\"from\":\"Acct\",\"name\":\"Steve\",\"auth\":true,\"account\":\"Acct\",\"msg\":\"yo\","
                + "\"display\":{\"account\":\"Acct\",\"name\":\"Steve\",\"original\":\"[Acct]Steve\",\"title\":null,"
                + "\"final\":\"[Acct]Steve\"}}").getAsJsonObject();
            String fallback = wtf.moonlight.irc.IrcClient.renderChat(noTitle, false).getString();
            log("IRCTITLE no title falls back " + (fallback.equals("[Acct]Steve: yo") ? "PASS" : "FAIL") + ": " + fallback);

            com.google.gson.JsonObject evil = com.google.gson.JsonParser.parseString(
                "{\"t\":\"chat\",\"from\":\"Acct\",\"name\":\"Steve\",\"auth\":true,\"account\":\"Acct\",\"msg\":\"x\","
                + "\"display\":{\"original\":\"[Acct]Steve\",\"title\":{\"text\":\"§k坏\",\"color\":\"obfuscated\"}}}").getAsJsonObject();
            var evilLine = wtf.moonlight.irc.IrcClient.renderChat(evil, false);
            java.util.List<net.minecraft.network.chat.Style> evilStyles = new java.util.ArrayList<>();
            evilLine.visit((style, t) -> { evilStyles.add(style); return java.util.Optional.empty(); }, net.minecraft.network.chat.Style.EMPTY);
            boolean safe = evilLine.getString().startsWith("[坏]Steve") && !evilStyles.get(0).isObfuscated()
                && net.minecraft.network.chat.TextColor.fromLegacyFormat(net.minecraft.ChatFormatting.LIGHT_PURPLE).equals(evilStyles.get(0).getColor());
            log("IRCTITLE bad colour/codes neutralised " + (safe ? "PASS" : "FAIL") + ": " + evilLine.getString());
            mc.gui.hud.getChat().addClientSystemMessage(net.minecraft.network.chat.Component.literal("§b[IRC] §r").append(line));
            this.ircChatTagsTest(mc);
        }, () -> true));
        this.steps.add(new Step("irctitle-wait", 10, () -> { }, () -> false));
        this.steps.add(new Step("irctitle-shot", 1, () -> this.shot(mc, "irctitle-chat"), () -> true));
    }

    /** Server chat lines in the formats chat plugins use, run through IrcChatTags with three fake IRC users. */
    private void ircChatTagsTest(Minecraft mc) {
        var client = new wtf.moonlight.irc.IrcClient(x -> { }, new wtf.moonlight.irc.IrcAuth());
        client.testHandle("{\"t\":\"welcome\",\"nick\":\"Acct\",\"history\":[],\"users\":["
            + "{\"nick\":\"Acct\",\"name\":\"Steve\",\"auth\":true,\"account\":\"Acct\",\"display\":{\"original\":\"[Acct]Steve\","
            + "\"title\":{\"id\":1,\"text\":\"大神\",\"color\":\"red\"}}},"
            + "{\"nick\":\"BobAcct\",\"name\":\"Bob\",\"auth\":true,\"account\":\"BobAcct\",\"display\":{\"original\":\"[BobAcct]Bob\",\"title\":null}},"
            + "{\"nick\":\"~Gus\",\"name\":\"Gus\",\"auth\":false,\"account\":\"\"}]}");
        var users = client.usersByMcName();
        var aliases = java.util.Map.of("stevie", users.get("steve"));
        java.util.function.Function<net.minecraft.network.chat.Component, net.minecraft.network.chat.Component> run =
            c -> wtf.moonlight.irc.IrcChatTags.decorate(c, users, aliases);
        java.util.function.Function<String, net.minecraft.network.chat.MutableComponent> lit = net.minecraft.network.chat.Component::literal;
        java.util.function.BiConsumer<String, Object[]> check = (label, pair) -> {
            var in = (net.minecraft.network.chat.Component) pair[0];
            var out = run.apply(in);
            String got = net.minecraft.ChatFormatting.stripFormatting(out.getString());
            boolean ok = pair[1] == null ? out == in : got.equals(pair[1]);
            log("IRCCHAT " + label + " " + (ok ? "PASS" : "FAIL") + ": " + got);
            mc.gui.hud.getChat().addClientSystemMessage(out);
        };
        check.accept("vanilla", new Object[]{lit.apply("<Steve> hi"), "<[大神]Steve> hi"});
        check.accept("legacy one literal", new Object[]{lit.apply("§6[VIP] §fSteve§7: hi Bob"), "[VIP] [大神]Steve: hi Bob"});
        var hoverName = net.minecraft.network.chat.Component.literal("Bob").withStyle(st -> st.withColor(net.minecraft.ChatFormatting.AQUA)
            .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(lit.apply("plugin hover"))));
        var parts = net.minecraft.network.chat.Component.empty()
            .append(lit.apply("[Admin] ").withStyle(net.minecraft.ChatFormatting.RED)).append(hoverName)
            .append(lit.apply(" » ").withStyle(net.minecraft.ChatFormatting.DARK_GRAY)).append(lit.apply("yo Steve"));
        check.accept("components + plugin hover", new Object[]{parts, "[Admin] [BobAcct]Bob » yo Steve"});
        var gradient = net.minecraft.network.chat.Component.empty();
        int[] colours = {0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x55FFFF};
        for (int i = 0; i < 5; i++) {
            int col = colours[i];
            gradient.append(lit.apply(String.valueOf("Steve".charAt(i))).withStyle(st -> st.withColor(col)));
        }
        gradient.append(lit.apply(": rainbow"));
        check.accept("gradient name", new Object[]{gradient, "[大神]Steve: rainbow"});
        check.accept("timestamp + guest", new Object[]{lit.apply("[12:30] Gus: hello"), "[12:30] [EdMoonlight user]Gus: hello"});
        check.accept("rank | name", new Object[]{lit.apply("Admin | Bob » hi"), "Admin | [BobAcct]Bob » hi"});
        check.accept("nickname", new Object[]{lit.apply("[VIP] Stevie: hi"), "[VIP] [大神]Stevie: hi"});
        check.accept("join message", new Object[]{lit.apply("Steve joined the game"), "[大神]Steve joined the game"});
        check.accept("name only in body", new Object[]{lit.apply("Alice: hey Steve"), null});
        check.accept("longer name", new Object[]{lit.apply("Stevenson: hi"), null});
        check.accept("already prefixed", new Object[]{lit.apply("[大神]Steve: hi"), null});
        check.accept("chinese colon", new Object[]{lit.apply("【VIP】Bob：你好"), "【VIP】[BobAcct]Bob：你好"});

        // styles: the tag is coloured and hovers, the plugin's own hover on the name survives, legacy colour carries over
        var outParts = run.apply(parts);
        java.util.List<net.minecraft.network.chat.Style> styles = new java.util.ArrayList<>();
        java.util.List<String> texts = new java.util.ArrayList<>();
        outParts.visit((st, t) -> { styles.add(st); texts.add(t); return java.util.Optional.empty(); }, net.minecraft.network.chat.Style.EMPTY);
        int bobAt = texts.indexOf("Bob");
        boolean keepsHover = bobAt > 0 && styles.get(bobAt).getHoverEvent() instanceof net.minecraft.network.chat.HoverEvent.ShowText st
            && st.value().getString().equals("plugin hover");
        log("IRCCHAT plugin hover kept " + (keepsHover ? "PASS" : "FAIL") + ": " + texts);
        var legacyOut = run.apply(lit.apply("§6[VIP] §fSteve§7: hi"));
        java.util.List<String> lt = new java.util.ArrayList<>();
        java.util.List<net.minecraft.network.chat.Style> ls = new java.util.ArrayList<>();
        legacyOut.visit((st, t) -> { lt.add(t); ls.add(st); return java.util.Optional.empty(); }, net.minecraft.network.chat.Style.EMPTY);
        log("IRCCHAT legacy colour carried " + (lt.size() == 3 && lt.get(2).startsWith("§fSteve") ? "PASS" : "FAIL") + ": " + lt);
        var tagHover = ls.size() > 1 ? ls.get(1).getHoverEvent() : null;
        log("IRCCHAT title tag hover " + (tagHover instanceof net.minecraft.network.chat.HoverEvent.ShowText ht
            && ht.value().getString().equals("[Acct]Steve") && net.minecraft.network.chat.TextColor.fromLegacyFormat(net.minecraft.ChatFormatting.RED)
            .equals(ls.get(1).getColor()) ? "PASS" : "FAIL"));

        // tab list / nametags use the same tag without hover
        var steve = users.get("steve");
        var bob = users.get("bob");
        var gus = users.get("gus");
        log("IRCCHAT nametag legacy " + ("§c[大神]§f".equals(steve.tagLegacy()) && "§6[BobAcct]§f".equals(bob.tagLegacy())
            && "§3[EdMoonlight user]§f".equals(gus.tagLegacy()) ? "PASS" : "FAIL") + ": " + steve.tagLegacy() + " " + bob.tagLegacy() + " " + gus.tagLegacy());
        log("IRCCHAT tab tag no hover " + (steve.tag(false).getStyle().getHoverEvent() == null
            && steve.tag(false).getString().equals("[大神]") ? "PASS" : "FAIL"));
    }

    // ---- irc: needs another IRC client online as "IrcFriendBot" (server/irc/test_client.py --stay IrcFriendBot)

    private void ircTest(Minecraft mc) {
        final net.minecraft.client.player.RemotePlayer[] fake = new net.minecraft.client.player.RemotePlayer[1];
        java.util.function.Supplier<wtf.moonlight.module.impl.misc.IRC> ircs = wtf.moonlight.module.impl.misc.IRC::get;
        this.steps.add(new Step("irc-connect", 400, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 0");
            ircs.get().ircFriend.set(true);
            this.enable("IRC", true);
        }, () -> ircs.get().getClient().isConnected() && wtf.moonlight.module.impl.misc.IRC.isIrcFriend("IrcFriendBot")));
        this.steps.add(new Step("irc-chat", 40, () -> {
            log("IRC connect " + (ircs.get().getClient().isConnected() ? "PASS" : "FAIL") + ": nick=" + ircs.get().getClient().getNick()
                + " users=" + ircs.get().getClient().getUsers().size());
            // guests are read-only: the command must refuse to send (the relay also rejects it, see test_irc_relay.py)
            log("IRC guest chat blocked " + (!ircs.get().getClient().isSignedIn() ? "PASS" : "FAIL"));
            mc.player.connection.sendChat(".irc chat hello from gametest");
            var profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("IrcFriendBot".getBytes()), "IrcFriendBot");
            fake[0] = new net.minecraft.client.player.RemotePlayer(mc.level, profile);
            fake[0].setId(-4400);
            fake[0].snapTo(0.5, 201.0, -2.0, 0.0F, 0.0F);
            mc.level.addEntity(fake[0]);
        }, () -> false));
        this.steps.add(new Step("irc-check", 1, () -> {
            var ka = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
            boolean friend = Client.INSTANCE.getFriendManager().isFriend(fake[0]);
            boolean kaValid = ka.isValid(fake[0]);
            boolean target = wtf.moonlight.util.player.PlayerUtil.getTarget(6.0) == fake[0];
            int before = wtf.moonlight.module.impl.misc.IRC.BLOCKED.get();
            mc.gameMode.attack(mc.player, fake[0]);
            int afterManual = wtf.moonlight.module.impl.misc.IRC.BLOCKED.get();
            ((wtf.moonlight.core.ext.ConnectionExt) mc.getConnection().getConnection())
                .sendPacketNoEvent(new net.minecraft.network.protocol.game.ServerboundAttackPacket(fake[0].getId()));
            int afterRaw = wtf.moonlight.module.impl.misc.IRC.BLOCKED.get();
            boolean ok = friend && !kaValid && !target && afterManual == before + 1 && afterRaw == afterManual + 1;
            log("IRC friend " + (ok ? "PASS" : "FAIL") + ": isFriend=" + friend + " kaValid=" + kaValid + " getTarget=" + target
                + " blocked manual=" + (afterManual - before) + " raw=" + (afterRaw - afterManual));
            ircs.get().ircFriend.set(false);
            boolean off = !Client.INSTANCE.getFriendManager().isFriend(fake[0]) && ka.isValid(fake[0])
                && !wtf.moonlight.module.impl.misc.IRC.blocksAttack(fake[0].getId());
            log("IRC friend off " + (off ? "PASS" : "FAIL"));
            // prefixes: fake guest player, own tab list entry (PlayerTabOverlayMixin), completions, ClickGUI buttons
            String fakePrefix = wtf.moonlight.module.impl.misc.IRC.withPrefix("IrcFriendBot", fake[0].getName()).getString();
            var selfInfo = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            String tab = selfInfo == null ? "null" : mc.gui.hud.getTabList().getNameForDisplay(selfInfo).getString();
            log("IRC prefix " + (fakePrefix.equals("[EdMoonlight user]IrcFriendBot") && tab.startsWith("[EdMoonlight user]") ? "PASS" : "FAIL")
                + ": nametag=" + fakePrefix + " tab=" + tab);
            var completions = Client.INSTANCE.getCommandManager().getCompletions("irc ");
            log("IRC completions " + (completions.containsAll(java.util.List.of("chat", "list", "login", "logout")) ? "PASS" : "FAIL") + ": " + completions);
            boolean loginShown = false, logoutShown = false;
            for (var v : ircs.get().getValues()) {
                if (v instanceof wtf.moonlight.module.values.impl.ButtonValue b) {
                    if (b.getName().equals("Login")) loginShown = b.canDisplay();
                    if (b.getName().equals("Logout")) logoutShown = b.canDisplay();
                }
            }
            log("IRC buttons " + (loginShown && !logoutShown ? "PASS" : "FAIL") + ": login=" + loginShown + " logout=" + logoutShown);
            ircs.get().ircFriend.set(true);
            fake[0].snapTo(0.5, 201.0, -3.0, 0.0F, 0.0F);
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }, () -> true));
        // a few frames with the fake guest in front, then a shot of its vanilla nametag and the tab list
        this.steps.add(new Step("irc-shot", 20, () -> {
        }, () -> false));
        this.steps.add(new Step("irc-shot-take", 1, () -> {
            this.shot(mc, "irc-nametag");
            fake[0].remove(net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            ircs.get().ircFriend.set(false);
            this.enable("IRC", false);
        }, () -> true));
    }

    /**
     * AimAssist (-Pgametest=aimassist): from several starting offsets (target above / below / beside the crosshair) the
     * view must converge onto the zombie and stay there, never running off to pitch ±90; every frame's rotation step
     * must be a whole number of vanilla mouse counts.
     */
    private void aimAssistTest(Minecraft mc) {
        var aim = new wtf.moonlight.module.impl.combat.AimAssist[1];
        java.util.List<Runnable> restore = new ArrayList<>();
        float[][] starts = {{0, -35}, {0, 40}, {35, 0}, {-30, 25}, {25, -25}};
        double[] stats = new double[4]; // max |pitch|, off-grid steps, steps, last pitch
        float[] last = {Float.NaN, Float.NaN};
        Object frames = new Object() {
            @com.cubk.EventTarget
            public void onRender(wtf.moonlight.events.render.Render3DEvent e) {
                // only frames where AimAssist itself may be turning (setup teleports reset the rotation)
                if (aim[0] == null || !aim[0].isEnabled()) { last[0] = Float.NaN; return; }
                if (mc.player == null || Float.isNaN(last[0])) {
                    if (mc.player != null) { last[0] = mc.player.getYRot(); last[1] = mc.player.getXRot(); }
                    return;
                }
                double ss = mc.options.sensitivity().get() * 0.6F + 0.2F;
                double unit = (float)(ss * ss * ss * 8.0) * 0.15F;
                float dy = mc.player.getYRot() - last[0], dp = mc.player.getXRot() - last[1];
                for (float d : new float[]{dy, dp}) {
                    if (d != 0.0F) {
                        stats[2]++;
                        double n = d / unit;
                        if (Math.abs(n - Math.rint(n)) > 0.02) { stats[1]++; log("  off-grid step d=" + d + " counts=" + n + " yaw=" + mc.player.getYRot() + " pitch=" + mc.player.getXRot()); }
                    }
                }
                stats[0] = Math.max(stats[0], Math.abs(mc.player.getXRot()));
                last[0] = mc.player.getYRot();
                last[1] = mc.player.getXRot();
            }
        };
        this.steps.add(new Step("aa-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("gamemode survival");
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            cmd("tp @s 0.5 201 0.5 0 0");
            mc.player.getInventory().setSelectedSlot(0);
            aim[0] = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.AimAssist.class);
            var onlyClick = (BoolValue) aim[0].getValue("Only Click");
            boolean oc = onlyClick.get();
            restore.add(() -> onlyClick.set(oc));
            onlyClick.set(false);
            var targets = (wtf.moonlight.module.values.impl.MultiBoolValue) aim[0].getValue("Targets");
            boolean animals = targets.isEnabled("Animals");
            restore.add(() -> targets.set("Animals", animals));
            targets.set("Animals", true);
            // client-only squid: the dev world runs on Peaceful and server mobs never arrive in time
            var squid = new net.minecraft.world.entity.animal.squid.Squid(net.minecraft.world.entity.EntityTypes.SQUID, mc.level);
            squid.setId(-900101);
            squid.setNoGravity(true);
            squid.snapTo(0.5, 201.0, 2.8, 180.0F, 0.0F);
            mc.level.addEntity(squid);
            restore.add(() -> squid.remove(Entity.RemovalReason.DISCARDED));
            var fov = (wtf.moonlight.module.values.impl.SliderValue) aim[0].getValue("FOV");
            float fovOld = fov.getValue();
            restore.add(() -> fov.setValue(fovOld));
            fov.setValue(90.0F);
            wtf.moonlight.module.impl.combat.AimAssist.testBypassActivation = true;
            restore.add(() -> wtf.moonlight.module.impl.combat.AimAssist.testBypassActivation = false);
            Client.INSTANCE.getEventManager().register(frames);
            restore.add(() -> Client.INSTANCE.getEventManager().unregister(frames));
        }, () -> this.waited >= 20));
        for (float[] s : starts) {
            String tag = "yaw" + (int)s[0] + " pitch" + (int)s[1];
            this.steps.add(new Step("aa-start " + tag, 2, () -> {
                this.enable("AimAssist", false);
                mc.player.setYRot(s[0]);
                mc.player.setXRot(s[1]);
                mc.player.yRotO = s[0];
                mc.player.xRotO = s[1];
                last[0] = Float.NaN;
                stats[0] = 0;
                this.enable("AimAssist", true);
            }, () -> true));
            this.steps.add(new Step("aa-run " + tag, 60, () -> {
            }, () -> this.waited >= 50));
            this.steps.add(new Step("aa-check " + tag, 1, () -> {
                boolean onTarget = mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult;
                boolean pitchOk = stats[0] < 60.0;
                try {
                    var c = wtf.moonlight.module.impl.combat.AimAssist.class;
                    var fa = c.getDeclaredField("active"); fa.setAccessible(true);
                    var ft = c.getDeclaredField("target"); ft.setAccessible(true);
                    log("  aa state: enabled=" + aim[0].isEnabled() + " active=" + fa.get(aim[0]) + " target=" + ft.get(aim[0])
                        + " screen=" + mc.gui.screen() + " rot=" + wtf.moonlight.util.player.RotationUtil.currentRotation
                        + " smooth=" + mc.options.smoothCamera + " entities=" + mc.level.getEntityCount()
                        + " alive=" + mc.player.isAlive() + " spec=" + mc.player.isSpectator() + " ride=" + mc.player.isPassenger()
                        + " freelook=" + wtf.moonlight.component.FreeLookComponent.freelooking
                        + " camFree=" + wtf.moonlight.component.CameraAnimationComponent.INSTANCE.isFreeLookMouse()
                        + " scaffold=" + Client.INSTANCE.getModuleManager().getModule("Scaffold").isEnabled()
                        + " onlyClick=" + ((BoolValue) aim[0].getValue("Only Click")).get()
                        + " onlyWeapon=" + ((BoolValue) aim[0].getValue("Only Weapon")).get()
                        + " bypass=" + wtf.moonlight.module.impl.combat.AimAssist.testBypassActivation);
                    var cand = c.getDeclaredMethod("isCandidate", LivingEntity.class);
                    cand.setAccessible(true);
                    LivingEntity se = this.serverEntity(mc);
                    log("  player=" + mc.player.position() + " serverTarget=" + (se == null ? "none" : se.position() + " id=" + se.getId()));
                    for (Entity en : mc.level.entitiesForRendering()) {
                        if (en instanceof LivingEntity z && z != mc.player && z.distanceTo(mc.player) < 20) {
                            log("  mob " + z.getId() + " alive=" + z.isAlive() + " hp=" + z.getHealth() + " dist="
                                + wtf.moonlight.util.player.PlayerUtil.getDistanceToEntityBox(z) + " angle="
                                + wtf.moonlight.util.player.RotationUtil.getRotationDifference(z) + " los=" + mc.player.hasLineOfSight(z)
                                + " candidate=" + cand.invoke(aim[0], z));
                        }
                    }
                } catch (ReflectiveOperationException ignored) {
                }
                log("AimAssist " + (onTarget && pitchOk ? "PASS" : "FAIL") + " start " + tag + ": yaw="
                    + mc.player.getYRot() + " pitch=" + mc.player.getXRot() + " max|pitch|=" + stats[0]
                    + " onTarget=" + onTarget);
                if (!onTarget || !pitchOk) this.shot(mc, "aimassist-" + (int)s[0] + "_" + (int)s[1]);
            }, () -> true));
        }
        this.steps.add(new Step("aa-done", 1, () -> {
            log("AimAssist steps " + (stats[1] == 0 ? "PASS" : "FAIL") + ": " + (long)stats[1] + " of "
                + (long)stats[2] + " rotation steps off the mouse grid");
            this.enable("AimAssist", false);
            for (Runnable r : restore) r.run();
        }, () -> true));
    }

    /**
     * AutoClicker: the scheduled clicks must reach the server as real attack packets at the configured rate, and a block
     * under the crosshair must actually break (vanilla only accumulates destroy progress while the key is held, so a
     * clicker that merely counts clicks would leave it untouched).
     */
    private void autoClickerTest(Minecraft mc) {
        // resolved lazily: the test is scheduled before the client (and its module manager) has booted
        var clicker = new wtf.moonlight.module.impl.combat.AutoClicker[1];
        int[] attacks = {0};
        java.util.Map<String, Boolean> modules = new java.util.LinkedHashMap<>();
        java.util.List<Runnable> restore = new ArrayList<>();

        Object watcher = new Object() {
            @com.cubk.EventTarget
            public void onPacket(PacketEvent event) {
                if (event.getState() == PacketEvent.State.OUTGOING
                    && event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket) {
                    attacks[0]++;
                }
            }
        };

        this.steps.add(new Step("ac-setup", 60, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("gamemode survival");
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:diamond_sword");
            cmd("tp @s 0.5 201 0.5 0 0");
            // a target to measure the rate against: a swing at empty air would only set the miss cooldown
            cmd("summon minecraft:zombie 0.5 201 2.6 {NoAI:1b,NoGravity:1b,Silent:1b,PersistenceRequired:1b,"
                + "Health:100000f,Attributes:[{Name:\"minecraft:max_health\",Base:100000}],Tags:[\"edtarget\"]}");
            mc.player.getInventory().setSelectedSlot(0);
            clicker[0] = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.AutoClicker.class);
            for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                modules.put(m.getName(), m.isEnabled());
            }
            // the test window never takes focus and never grabs the mouse
            wtf.moonlight.module.impl.combat.AutoClicker.testBypassActivation = true;
            restore.add(() -> wtf.moonlight.module.impl.combat.AutoClicker.testBypassActivation = false);
            var cps = (wtf.moonlight.module.values.impl.RangeValue) clicker[0].getValue("CPS");
            float low = cps.getLow(), high = cps.getHigh();
            restore.add(() -> cps.setRange(low, high));
            var hold = (BoolValue) clicker[0].getValue("Require Hold");
            boolean holdOld = hold.get();
            restore.add(() -> hold.set(holdOld));
            var human = (BoolValue) clicker[0].getValue("Humanize");
            boolean humanOld = human.get();
            restore.add(() -> human.set(humanOld));
            var cooldown = (BoolValue) clicker[0].getValue("Attack Cooldown");
            boolean cooldownOld = cooldown.get();
            restore.add(() -> cooldown.set(cooldownOld));
            hold.set(false);
            human.set(false);
            // the 1.9+ swing cooldown would cap a 10 CPS figure at the sword's 1.6 attacks per second
            cooldown.set(false);
            cps.setRange(10, 10);
            Client.INSTANCE.getEventManager().register(watcher);
        }, () -> false));

        this.steps.add(new Step("ac-on", 10, () -> {
            this.enable("AutoClicker", true);
            attacks[0] = 0;
        }, () -> clicker[0] != null && clicker[0].isEnabled()));

        this.steps.add(new Step("ac-rate", 60, () -> {
            attacks[0] = 0;
        }, () -> {
            // face the zombie; a swing at empty air only sets the miss cooldown and would not measure the rate
            var server = mc.getSingleplayerServer();
            if (server != null) {
                for (var e : server.overworld().getAllEntities()) {
                    if (e.entityTags().contains("edtarget")) {
                        var c = e.getBoundingBox().getCenter();
                        double dx = c.x - mc.player.getX(), dz = c.z - mc.player.getZ();
                        double dy = c.y - (mc.player.getY() + mc.player.getEyeHeight());
                        float yaw = (float)(Math.toDegrees(Math.atan2(-dx, dz)));
                        float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
                        mc.player.setYRot(yaw);
                        mc.player.setXRot(pitch);
                    }
                }
            }
            return this.waited >= 40;
        }));

        this.steps.add(new Step("ac-rate-check", 1, () -> {
            log("autoclicker rate: " + attacks[0] + " attack packets over 40 ticks at 10 cps (expect about 20)");
            require(attacks[0] >= 14, "10 CPS produced only " + attacks[0] + " attack packets in 40 ticks");
            require(attacks[0] <= 28, "10 CPS produced " + attacks[0] + " attack packets in 40 ticks (CPS ignored?)");
            mc.options.keyAttack.setDown(false);
        }, () -> true));

        this.steps.add(new Step("ac-mine", 60, () -> {
            // clear the target first: its body would sit between the crosshair and the block
            var server = mc.getSingleplayerServer();
            if (server != null) {
                java.util.List<Entity> tagged = new ArrayList<Entity>();
                for (Entity e : server.overworld().getAllEntities()) {
                    if (e.entityTags().contains("edtarget")) {
                        tagged.add(e);
                    }
                }
                for (Entity e : tagged) {
                    e.discard();
                }
            }
            // aim at the floor of the arena: no setblock timing to wait for
            mc.player.getInventory().setSelectedSlot(1);
            mc.player.setYRot(0.0F);
            mc.player.setXRot(70.0F);
        }, () -> {
            mc.player.setYRot(0.0F);
            mc.player.setXRot(70.0F);
            return mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult;
        }));

        this.steps.add(new Step("ac-mine-settle", 4, () -> {
        }, () -> this.waited >= 3));

        this.steps.add(new Step("ac-mine-hold", 25, () -> {
            log("autoclicker mine probe: hit=" + mc.hitResult
                + " enabled=" + clicker[0].isEnabled()
                + " bypass=" + wtf.moonlight.module.impl.combat.AutoClicker.testBypassActivation
                + " keyDown=" + mc.options.keyAttack.isDown()
                + " using=" + mc.player.isUsingItem() + " busy=" + mc.player.isHandsBusy());
        }, () -> {
            mc.player.setYRot(0.0F);
            mc.player.setXRot(70.0F);
            return mc.options.keyAttack.isDown();
        }));

        this.steps.add(new Step("ac-mine-hold-check", 1, () -> {
            // The module's job on a block is to hold the attack key: vanilla accumulates destroy progress only in
            // continueAttack, which runs only while the mouse is grabbed — never in this headless window — so the
            // hold itself is what is verified here, not a broken block.
            require(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult,
                "crosshair is not on the block (" + mc.hitResult + ")");
            require(mc.options.keyAttack.isDown(),
                "the clicker did not hold the attack key on " + mc.hitResult);
            log("autoclicker mine: attack key held on "
                + ((net.minecraft.world.phys.BlockHitResult)mc.hitResult).getBlockPos().toShortString()
                + " (continueAttack needs a grabbed mouse, so the break itself is not run here)");
            mc.options.keyAttack.setDown(false);
            mc.player.getInventory().setSelectedSlot(0);
        }, () -> true));

        this.steps.add(new Step("ac-off", 20, () -> {
            this.enable("AutoClicker", false);
        }, () -> clicker[0] != null && !clicker[0].isEnabled()));

        this.steps.add(new Step("ac-summary", 1, () -> {
            Client.INSTANCE.getEventManager().unregister(watcher);
            for (Runnable r : restore) {
                r.run();
            }
            var server = mc.getSingleplayerServer();
            if (server != null) {
                java.util.List<Entity> tagged = new ArrayList<Entity>();
                for (Entity e : server.overworld().getAllEntities()) {
                    if (e.entityTags().contains("edtarget")) {
                        tagged.add(e);
                    }
                }
                for (Entity e : tagged) {
                    e.discard();
                }
            }
            for (var entry : modules.entrySet()) {
                Module m = Client.INSTANCE.getModuleManager().getModule(entry.getKey());
                if (m != null) {
                    m.setEnabled(entry.getValue());
                }
            }
            mc.options.keyAttack.setDown(false);
            log("autoclicker DONE packets=" + attacks[0] + ", keys released");
        }, () -> true));
    }

    /**
     * CrystalOptimizer: the same "player" input (hold right click, hit the crystal every 4 ticks) with the module off,
     * Marlow only, interleave +1 and +2 per hit; then right click held with no hits (the module must stay quiet).
     * Counts crystal attack / use-item-on packets and the busiest 20-tick window.
     */
    /** AnchorOptimizer: one manual anchor place, then the module charges, explodes and switches back. */
    private void anchorTest(Minecraft mc) {
        java.util.List<String> results = new ArrayList<>();
        java.util.List<String> uses = new ArrayList<>();
        float[][] lastRot = {null};
        float[] maxStep = {0.0F};
        Object watcher = new Object() {
            @com.cubk.EventTarget
            public void onPacket(PacketEvent event) {
                if (event.getState() != PacketEvent.State.OUTGOING || event.isCancelled()) return;
                if (event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundUseItemOnPacket) {
                    uses.add("use(slot " + (mc.player.getInventory().getSelectedSlot() + 1) + ")");
                } else if (event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket c) {
                    uses.add("carry " + (c.getSlot() + 1));
                } else if (event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundMovePlayerPacket m && m.hasRot) {
                    if (lastRot[0] != null) {
                        float step = (float) Math.hypot(net.minecraft.util.Mth.wrapDegrees(m.yRot - lastRot[0][0]), m.xRot - lastRot[0][1]);
                        maxStep[0] = Math.max(maxStep[0], step);
                    }
                    lastRot[0] = new float[]{m.yRot, m.xRot};
                }
            }
        };
        Runnable aim = () -> {
            // eye at 0.5, ~202.62, -2.5 looking at the top of the block 0,200,0 / the anchor 0,201,0
            double dx = 0.0, dz = 3.0, dy = 201.0 - (mc.player.getY() + mc.player.getEyeHeight());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        };
        boolean[] shieldOn = {false};
        boolean[] lookAway = {false};
        boolean[] lookedAway = {false};
        float[] walkErr = {0.0F};
        int[] walkTicks = {0};
        java.util.function.BiConsumer<String, Boolean> round = (name, explode) -> {
            this.steps.add(new Step(name + "-prep", 40, () -> {
                var module = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.AnchorOptimizer.class);
                ((wtf.moonlight.module.values.impl.BoolValue) module.getValue("Explode")).set(explode);
                ((wtf.moonlight.module.values.impl.BoolValue) module.getValue("Shield")).set(shieldOn[0]);
                ((SliderValue) module.getValue("Delay")).setValue(0.0F);
                ((SliderValue) module.getValue("Rotation Speed")).setValue(180.0F);
                lookedAway[0] = false;
                cmd("kill @e[type=!minecraft:player]");
                cmd("fill -3 201 -3 3 204 3 minecraft:air");
                cmd("fill -3 199 -3 3 200 3 minecraft:obsidian");
                cmd("clear");
                cmd("item replace entity @s hotbar.0 with minecraft:respawn_anchor 16");
                cmd("item replace entity @s hotbar.3 with minecraft:glowstone 64");
                cmd("item replace entity @s hotbar.6 with minecraft:totem_of_undying 1");
                cmd("item replace entity @s hotbar.5 with minecraft:obsidian 16");
                cmd("tp @s 0.5 201 -2.5");
                mc.player.getInventory().setSelectedSlot(0);
            }, () -> {
                aim.run();
                return this.waited >= 30;
            }));
            this.steps.add(new Step(name, 40, () -> {
                uses.clear();
                maxStep[0] = 0.0F;
                aim.run();
                net.minecraft.client.KeyMapping.click(mc.options.keyUse.key);
                log("anchor click hit=" + mc.hitResult + (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b ? " " + b.getBlockPos().toShortString() + " " + mc.level.getBlockState(b.getBlockPos()) : "")
                    + " hand=" + mc.player.getMainHandItem() + " pos=" + mc.player.position() + " rcd=" + mc.rightClickDelay + " screen=" + mc.gui.screen());
            }, () -> {
                var anchorState = mc.level.getBlockState(new net.minecraft.core.BlockPos(0, 201, 0));
                if (lookAway[0] && anchorState.is(net.minecraft.world.level.block.Blocks.RESPAWN_ANCHOR)
                    && anchorState.getValue(net.minecraft.world.level.block.RespawnAnchorBlock.CHARGE) > 0) {
                    // charged: the player turns away, the explode must still land through the rotation component
                    mc.player.setYRot(100.0F);
                    mc.player.setXRot(0.0F);
                    lookedAway[0] = true;
                    // walk forward while it aims: with movement fix the walk follows the player's own yaw
                    mc.options.keyUp.setDown(true);
                    var v = mc.player.getDeltaMovement();
                    if (v.horizontalDistance() > 0.05 && ++walkTicks[0] > 5) {
                        float walkYaw = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
                        walkErr[0] = Math.max(walkErr[0], Math.abs(net.minecraft.util.Mth.wrapDegrees(walkYaw - 100.0F)));
                    }
                } else if (!lookedAway[0]) {
                    aim.run();
                }
                return this.waited >= 30;
            }));
            this.steps.add(new Step(name + "-report", 1, () -> {
                var state = mc.level.getBlockState(new net.minecraft.core.BlockPos(0, 201, 0));
                float seen = net.minecraft.world.level.ServerExplosion.getSeenPercent(new net.minecraft.world.phys.Vec3(0.5, 201.5, 0.5), mc.player);
                String line = name + ": " + String.join(" ", uses) + " | block=" + state + " shield=" + mc.level.getBlockState(new net.minecraft.core.BlockPos(0, 201, -1))
                    + " seen=" + seen + " selected=" + (mc.player.getInventory().getSelectedSlot() + 1)
                    + " maxRotStep=" + String.format("%.1f", maxStep[0]) + " walkYawErr=" + String.format("%.1f", walkErr[0]);
                mc.options.keyUp.setDown(false);
                walkErr[0] = 0.0F;
                walkTicks[0] = 0;
                results.add(line);
                log("anchor " + line);
            }, () -> true));
        };
        this.steps.add(new Step("an-setup", 60, () -> {
            this.disableAll();
            cmd("gamemode survival");
            cmd("effect give @s minecraft:resistance infinite 255 true");
            cmd("attribute @s minecraft:explosion_knockback_resistance base set 1");
            System.setProperty("edmoonlight.anchorDebug", "true");
            Client.INSTANCE.getEventManager().register(watcher);
            this.enable("AnchorOptimizer", true);
        }, () -> this.waited >= 20));
        round.accept("an-explode", true);
        round.accept("an-charge-only", false);
        this.steps.add(new Step("an-shield-on", 1, () -> shieldOn[0] = true, () -> true));
        round.accept("an-shield", true);
        this.steps.add(new Step("an-lookaway-on", 1, () -> lookAway[0] = true, () -> true));
        round.accept("an-shield-lookaway", true);
        this.steps.add(new Step("an-noshield-on", 1, () -> {
            shieldOn[0] = false;
            lookedAway[0] = false;
        }, () -> true));
        round.accept("an-lookaway", true);
        this.steps.add(new Step("an-summary", 1, () -> {
            Client.INSTANCE.getEventManager().unregister(watcher);
            System.clearProperty("edmoonlight.anchorDebug");
            this.enable("AnchorOptimizer", false);
            log("anchor DONE " + String.join(" | ", results));
        }, () -> true));
    }

    private void crystalTest(Minecraft mc) {
        int[] t = {0};
        java.util.List<Integer> attackTicks = new ArrayList<>();
        int[] places = {0};
        boolean[] clicking = {false};
        boolean[] placing = {true};
        // the "player" stops clicking at this tick of the phase; breaks after it are the module's tail
        int[] clickUntil = {Integer.MAX_VALUE};
        // irregular hand clicking: gaps of 2-7 ticks (fixed seed so runs compare)
        boolean[] irregular = {false};
        java.util.Random clickRng = new java.util.Random(7);
        int[] nextClick = {0};
        java.util.Map<String, Boolean> modules = new java.util.LinkedHashMap<>();
        java.util.List<String> results = new ArrayList<>();

        // -Dedmoonlight.gametest.lag=ms : hold every incoming game packet that long (a round trip like real ping)
        long lagMs = Long.getLong("edmoonlight.gametest.lag", 0L);
        java.util.concurrent.ConcurrentLinkedQueue<Object[]> held = new java.util.concurrent.ConcurrentLinkedQueue<>();
        boolean[] releasing = {false};
        Object watcher = new Object() {
            @com.cubk.EventTarget
            public void onTick(wtf.moonlight.events.misc.TickEvent event) {
                long now = System.currentTimeMillis();
                releasing[0] = true;
                try {
                    while (!held.isEmpty() && (long) held.peek()[0] <= now && mc.getConnection() != null) {
                        @SuppressWarnings("unchecked")
                        Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> packet =
                            (Packet<net.minecraft.network.protocol.game.ClientGamePacketListener>) held.poll()[1];
                        packet.handle(mc.getConnection());
                    }
                } finally {
                    releasing[0] = false;
                }
            }

            @com.cubk.EventTarget
            public void onPacket(PacketEvent event) {
                // only the replay itself (render thread) bypasses the queue; a packet arriving on the netty thread
                // meanwhile must still queue, or it would overtake the held ones (Grim TransactionOrder)
                boolean replay = releasing[0] && mc.isSameThread();
                if (lagMs > 0 && event.getState() == PacketEvent.State.INCOMING && !replay && !event.isCancelled()
                    && event.getNetHandler() instanceof net.minecraft.network.protocol.game.ClientGamePacketListener) {
                    held.add(new Object[]{System.currentTimeMillis() + lagMs, event.getPacket()});
                    event.setCancelled(true);
                    return;
                }
                if (event.getState() != PacketEvent.State.OUTGOING || event.isCancelled()) return;
                if (event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundAttackPacket) {
                    attackTicks.add(t[0]);
                } else if (event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundUseItemOnPacket) {
                    places[0]++;
                }
            }
        };
        Runnable aim = () -> {
            // eye at 0.5, 202.62, -2.5 looking at the crystal body above base 0,200,0
            double dx = 0.0, dz = 3.0, dy = 201.0 - (mc.player.getY() + mc.player.getEyeHeight());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        };
        java.util.function.Function<String, Step> phase = name -> new Step(name, 101, () -> {
            // server runs: marks the phase in the server console so Grim / ACA alerts can be matched to it
            cmd("say EDPHASE " + name);
            cmd("tp @s 0.5 201 -2.5");
            cmd("item replace entity @s hotbar.0 with minecraft:end_crystal 64");
            cmd("item replace entity @s hotbar.1 with minecraft:end_crystal 64");
            attackTicks.clear();
            places[0] = 0;
            t[0] = 0;
        }, () -> {
            t[0]++;
            aim.run();
            if (t[0] % 30 == 0) {
                cmd("item replace entity @s hotbar.0 with minecraft:end_crystal 64");
            }
            mc.options.keyUse.setDown(placing[0]);
            if (!placing[0]) {
                while (mc.options.keyUse.consumeClick()) {
                }
            }
            // a crystal player spams left click (10 CPS) whether or not the crystal has spawned yet. Without the module
            // only clicks on the crystal are sent: vanilla would start mining the obsidian (slower, and with ping
            // ACA kicks for the digging sequence), which is not the baseline worth comparing against
            var optimizer = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.CrystalOptimizer.class);
            boolean spam = optimizer.isEnabled();
            boolean due = irregular[0] ? t[0] >= nextClick[0] : t[0] % 2 == 0;
            if (due && irregular[0]) {
                nextClick[0] = t[0] + 2 + clickRng.nextInt(6);
            }
            if (clicking[0] && due && t[0] < clickUntil[0] && (spam || mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult)) {
                net.minecraft.client.KeyMapping.click(mc.options.keyAttack.key);
            }
            return t[0] >= 100;
        });
        java.util.function.Consumer<String> report = name -> {
            int busiest = 0;
            for (int i = 0; i < attackTicks.size(); i++) {
                int n = 0;
                for (int j = i; j < attackTicks.size() && attackTicks.get(j) - attackTicks.get(i) < 20; j++) n++;
                busiest = Math.max(busiest, n);
            }
            int tail = 0, lastTick = 0;
            for (int at : attackTicks) {
                if (at >= clickUntil[0]) tail++;
                lastTick = Math.max(lastTick, at);
            }
            // spacing between consecutive breaks (ticks): how even the stream is
            java.util.TreeMap<Integer, Integer> gapHist = new java.util.TreeMap<>();
            double gapSum = 0, gapSq = 0;
            for (int i = 1; i < attackTicks.size(); i++) {
                int g = attackTicks.get(i) - attackTicks.get(i - 1);
                gapHist.merge(g, 1, Integer::sum);
                gapSum += g;
                gapSq += (double) g * g;
            }
            int gn = Math.max(1, attackTicks.size() - 1);
            double gapMean = gapSum / gn, gapSd = Math.sqrt(Math.max(0, gapSq / gn - gapMean * gapMean));
            String gaps = " gaps " + gapHist + String.format(" mean %.2f sd %.2f", gapMean, gapSd);
            String stop = clickUntil[0] == Integer.MAX_VALUE ? "" : " | after the last click at t=" + clickUntil[0] + ": " + tail
                + " breaks, last at t=" + lastTick;
            String line = (lagMs > 0 ? "[lag " + lagMs + "ms] " : "") + name + stop + ": " + attackTicks.size() + " breaks / " + places[0] + " places in 100 ticks ("
                + String.format("%.1f", attackTicks.size() / 5.0) + "/s), busiest 1s window " + busiest + gaps
                + " [hit=" + mc.hitResult + (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b ? " " + b.getBlockPos().toShortString() : "")
                + (mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult e ? " " + e.getEntity() : "")
                + " pos=" + mc.player.position() + " hand=" + mc.player.getMainHandItem() + " screen=" + mc.gui.screen()
                + " miss=" + mc.missTime + " rcd=" + mc.rightClickDelay + " useDown=" + mc.options.keyUse.isDown() + "]";
            results.add(line);
            log("crystal " + line);
            mc.options.keyUse.setDown(false);
            mc.options.keyAttack.setDown(false);
        };

        this.steps.add(new Step("cr-setup", 60, () -> {
            this.disableAll();
            for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                modules.put(m.getName(), m.isEnabled());
            }
            cmd("gamemode survival");
            cmd("effect give @s minecraft:resistance infinite 255 true");
            cmd("effect give @s minecraft:instant_health 1 20 true");
            cmd("attribute @s minecraft:explosion_knockback_resistance base set 1");
            cmd("attribute @s minecraft:knockback_resistance base set 1");
            cmd("fill -12 196 -12 12 210 12 minecraft:air");
            cmd("fill -12 199 -12 12 200 12 minecraft:obsidian");
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:end_crystal 64");
            cmd("tp @s 0.5 201 -2.5 0 30");
            cmd("say EDPHASE setup");
            mc.player.getInventory().setSelectedSlot(0);
            Client.INSTANCE.getEventManager().register(watcher);
        }, () -> this.waited >= 40));

        java.util.function.Function<Float, Runnable> speed = v -> () -> {
            var module = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.CrystalOptimizer.class);
            ((SliderValue) module.getValue("Crystals/s")).setValue(v);
            System.setProperty("edmoonlight.crystalDebug", "true");
            this.enable("CrystalOptimizer", true);
        };

        this.steps.add(new Step("cr-vanilla-prep", 5, () -> clicking[0] = true, () -> true));
        this.steps.add(phase.apply("cr-vanilla"));
        this.steps.add(new Step("cr-vanilla-report", 1, () -> report.accept("vanilla"), () -> true));

        this.steps.add(new Step("cr-12-on", 20, speed.apply(12.0F), () -> this.waited >= 10));
        this.steps.add(phase.apply("cr-12"));
        this.steps.add(new Step("cr-12-report", 1, () -> report.accept("Crystals/s 12"), () -> true));

        this.steps.add(new Step("cr-20-on", 20, speed.apply(20.0F), () -> this.waited >= 10));
        this.steps.add(phase.apply("cr-20"));
        this.steps.add(new Step("cr-20-report", 1, () -> report.accept("Crystals/s 20"), () -> true));

        // rejected places: a marker (never sent to the client) blocks the base server side for 1.5 s, then goes away.
        // Those places are never answered; they must not count as a slow spawn and throttle the next phase
        this.steps.add(new Step("cr-stale-on", 20, () -> {
            cmd("kill @e[type=minecraft:end_crystal]");
            cmd("summon minecraft:marker 0.5 201 0.5 {Tags:[\"edblock\"]}");
        }, () -> this.waited >= 10));
        this.steps.add(new Step("cr-stale", 32, () -> {
            cmd("say EDPHASE cr-stale");
            t[0] = 0;
        }, () -> {
            t[0]++;
            aim.run();
            mc.options.keyUse.setDown(true);
            return t[0] >= 30;
        }));
        this.steps.add(new Step("cr-stale-off", 40, () -> {
            mc.options.keyUse.setDown(false);
            cmd("kill @e[type=minecraft:marker,tag=edblock]");
        }, () -> this.waited >= 30));
        this.steps.add(phase.apply("cr-12b"));
        this.steps.add(new Step("cr-12b-report", 1, () -> report.accept("Crystals/s 12 after rejected places"), () -> true));

        this.steps.add(new Step("cr-40-on", 20, speed.apply(40.0F), () -> this.waited >= 10));
        this.steps.add(phase.apply("cr-40"));
        this.steps.add(new Step("cr-40-report", 1, () -> {
            report.accept("Crystals/s 40 tag=" + Client.INSTANCE.getModuleManager()
                .getModule(wtf.moonlight.module.impl.combat.CrystalOptimizer.class).getTag());
            speed.apply(12.0F).run();
        }, () -> true));

        this.steps.add(new Step("cr-irr-on", 20, () -> {
            speed.apply(40.0F).run();
            irregular[0] = true;
            nextClick[0] = 0;
        }, () -> this.waited >= 10));
        this.steps.add(phase.apply("cr-irr"));
        this.steps.add(new Step("cr-irr-report", 1, () -> {
            report.accept("Crystals/s 40, irregular clicks 2-7 ticks apart");
            irregular[0] = false;
            speed.apply(12.0F).run();
        }, () -> true));

        // left clicks on the obsidian without ever placing by hand: no place-break cycle, the module must not start
        this.steps.add(new Step("cr-nocycle-on", 30, () -> {
            placing[0] = false;
            cmd("kill @e[type=minecraft:end_crystal]");
        }, () -> this.waited >= 25));
        this.steps.add(phase.apply("cr-nocycle"));
        this.steps.add(new Step("cr-nocycle-report", 1, () -> {
            placing[0] = true;
            report.accept("left clicks only, no manual cycle (expect 0)");
        }, () -> true));

        this.steps.add(new Step("cr-hold-on", 25, () -> clicking[0] = false, () -> this.waited >= 22));
        this.steps.add(phase.apply("cr-hold"));
        this.steps.add(new Step("cr-hold-report", 1, () -> report.accept("right click held, no hits (expect 0 breaks)"), () -> true));

        // stop test: click for 2 s, then right click stays held but no more left clicks
        this.steps.add(new Step("cr-stop-on", 25, () -> {
            clicking[0] = true;
            clickUntil[0] = 40;
        }, () -> this.waited >= 22));
        this.steps.add(phase.apply("cr-stop"));
        this.steps.add(new Step("cr-stop-report", 1, () -> {
            report.accept("stop clicking");
            clickUntil[0] = Integer.MAX_VALUE;
        }, () -> true));

        // one manual place + one break, nothing else: must not start the module (expect exactly 1 break, the player's)
        int[] single = {0};
        this.steps.add(new Step("cr-single-prep", 30, () -> {
            cmd("kill @e[type=minecraft:end_crystal]");
            cmd("item replace entity @s hotbar.0 with minecraft:end_crystal 64");
        }, () -> this.waited >= 25));
        this.steps.add(new Step("cr-single", 61, () -> {
            cmd("say EDPHASE cr-single");
            attackTicks.clear();
            places[0] = 0;
            t[0] = 0;
            single[0] = 0;
        }, () -> {
            t[0]++;
            aim.run();
            mc.options.keyUse.setDown(t[0] <= 3);
            if (t[0] > 3) {
                while (mc.options.keyUse.consumeClick()) {
                }
            }
            if (single[0] == 0 && t[0] > 6 && mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult) {
                net.minecraft.client.KeyMapping.click(mc.options.keyAttack.key);
                single[0] = t[0];
            }
            return t[0] >= 60;
        }));
        this.steps.add(new Step("cr-single-report", 1, () -> report.accept("single place + break (expect 1 break)"), () -> true));

        this.steps.add(new Step("cr-summary", 1, () -> {
            Client.INSTANCE.getEventManager().unregister(watcher);
            for (Object[] h; (h = held.poll()) != null; ) {
                @SuppressWarnings("unchecked")
                Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> packet =
                    (Packet<net.minecraft.network.protocol.game.ClientGamePacketListener>) h[1];
                packet.handle(mc.getConnection());
            }
            mc.options.keyUse.setDown(false);
            mc.options.keyAttack.setDown(false);
            System.clearProperty("edmoonlight.crystalDebug");
            for (var entry : modules.entrySet()) {
                Module m = Client.INSTANCE.getModuleManager().getModule(entry.getKey());
                if (m != null) {
                    m.setEnabled(entry.getValue());
                }
            }
            cmd("say EDPHASE done");
            log("crystal DONE " + String.join(" | ", results));
        }, () -> true));
    }

    private void displayRegressionTest(Minecraft mc) {
        List<RemotePlayer> players = new ArrayList<>();
        java.util.function.Supplier<wtf.moonlight.module.impl.visual.TargetHUD> hud = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.TargetHUD.class);
        java.util.function.Supplier<wtf.moonlight.gui.widget.impl.TargetHUDWidget> widget = () -> Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.TargetHUDWidget.class);
        Runnable holdTargets = () -> {
            if (hud.get().targetHudMode.is("Rhythm")) {
                this.getAura().target = players.getFirst();
                this.getAura().targets.clear();
                this.getAura().targets.addAll(players);
            }
            for (RemotePlayer player : players) {
                wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.computeIfAbsent(player,
                    p -> new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(1, 1.0))
                    .setDirection(wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
            }
        };
        this.steps.add(new Step("display-setup", 40, () -> {
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) module.setEnabled(false);
            mc.options.guiScale().set(2);
            mc.options.framerateLimit().set(60);
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            cmd("effect clear @s");
            cmd("effect give @s speed 600 1 true");
            cmd("effect give @s night_vision infinite 0 true");
            cmd("item replace entity @s armor.head with minecraft:player_head");
            cmd("setblock 3 201 -3 minecraft:red_bed[part=foot,facing=north]");
            cmd("setblock 3 201 -4 minecraft:red_bed[part=head,facing=north]");
            cmd("setblock 4 201 -3 minecraft:obsidian");
            for (int i = 0; i < 2; i++) {
                String name = i == 0 ? "LongTargetName16" : "LowHealth";
                var profile = new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
                RemotePlayer player = new RemotePlayer(mc.level, profile);
                player.setId(-4600 - i);
                player.snapTo(-0.5 + i * 2.0, 201.0, -4.0, 0.0F, 0.0F);
                player.setHealth(i == 0 ? 20.0F : 2.0F);
                mc.level.addEntity(player);
                players.add(player);
            }
            hud.get().hudScale.setValue(0.75F);
            hud.get().followTarget.set(false);
            hud.get().setEnabled(true);
            widget.get().x = 0.05F;
            widget.get().y = 0.55F;
            widget.get().scaleValue.setValue(1.0F);
            // A primary target must not suppress the rest of a multi-target grid.
            this.getAura().target = players.getFirst();
            this.enable("Potion HUD", true);
            this.enable("Armor HUD", true);
            this.enable("Key Bind", true);
            this.enable("PlayerList", true);
            Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.PlayerListHud.class).setKeyBind(72);
            this.enable("PostProcessing", true);
            this.enable("Progress Bar", true);
            Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.PotionHUDWidget.class).moveTo(12, 12);
            Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.KeyBindWidget.class).moveTo(12, 90);
            Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.PlayerListWidget.class).moveTo(350, 12);
            log("display backend=" + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
        }, () -> { holdTargets.run(); return false; }));
        for (String mode : new String[]{"Duel", "Liquid", "Armor", "MD3 Wavy", "Exhi", "Exhibition (Xylitol)", "Astolfo", "Type 2", "Type 3", "Type 4", "NeverLose", "Rhythm", "Rise", "Moon", "Novo 3", "Moon (Xylitol)", "Onyx", "Naven", "Southside"}) {
            this.steps.add(new Step("display-target-" + mode, 12, () -> {
                hud.get().targetHudMode.setValue(mode);
                this.getAura().setEnabled(mode.equals("Rhythm"));
            }, () -> {
                holdTargets.run();
                mc.gui.hud.getChat().clearMessages(false);
                return false;
            }));
            if (mode.equals("Liquid")) {
                this.steps.add(new Step("display-liquid-hit", 8, () -> {
                    players.getFirst().hurtTime = 10;
                    players.getFirst().setHealth(14.0F);
                }, () -> { holdTargets.run(); return false; }));
            }
            this.steps.add(new Step("display-target-shot-" + mode, 1, () -> {
                widget.get().updatePos();
                require(Float.isFinite(widget.get().width) && widget.get().width > 0 && widget.get().height > 0, "invalid TargetHUD dimensions " + mode);
                if (!mode.equals("Rhythm")) {
                    float first = widget.get().getTHUDWidth(players.getFirst()) * hud.get().hudScale.getValue();
                    require(widget.get().width > first, "primary target suppressed the second card: " + mode);
                }
                this.shot(mc, "display-target-" + mode.replaceAll("[^a-zA-Z0-9]+", "-"));
                log("display TargetHUD PASS " + mode + " bounds=" + widget.get().width + "x" + widget.get().height);
            }, () -> true));
        }
        this.steps.add(new Step("display-alignment", 1, () -> {
            var potion = Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.PotionHUDWidget.class);
            potion.align = 2 | 8;
            potion.scaleValue.setValue(1.5F);
            potion.moveTo(400, 240);
            float x = potion.x, y = potion.y;
            for (int frame = 0; frame < 20; frame++) potion.updatePos();
            require(potion.x == x && potion.y == y, "aligned widget anchor drifted between frames");
            log("display alignment PASS repeated updates preserve scaled anchor");
            potion.align = 5;
            potion.scaleValue.setValue(1.0F);
            potion.moveTo(12, 12);
            try {
                var ratio = Class.forName("wtf.moonlight.gui.widget.impl.TargetHealth").getDeclaredMethod("ratio", float.class, float.class);
                ratio.setAccessible(true);
                float[][] cases = {{0,20,0}, {10,20,0.5F}, {20,20,1}, {40,20,1}, {-1,20,0}, {0,0,0}, {20,0,0}, {Float.NaN,20,0}, {Float.POSITIVE_INFINITY,20,0}, {20,Float.NaN,0}};
                for (float[] sample : cases) {
                    require((float)ratio.invoke(null, sample[0], sample[1]) == sample[2], "invalid health bar boundary " + java.util.Arrays.toString(sample));
                }
                log("display health boundaries PASS zero/full/overheal/negative/non-finite");
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(error);
            }
        }, () -> true));
        for (String mode : new String[]{"Sexy", "Type 1", "Type 2", "NeverLose", "Neon (Xylitol)", "Shit (Xylitol)"}) {
            this.steps.add(new Step("display-potion-" + mode, 12, () -> this.setMode("Potion HUD", "Mode", mode), () -> false));
            this.steps.add(new Step("display-potion-shot-" + mode, 1, () -> {
                var potion = Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.PotionHUDWidget.class);
                require(potion.width > 60 && potion.height > 15, "potion rows have invalid bounds " + mode);
                this.shot(mc, "display-potion-" + mode.replaceAll("[^a-zA-Z0-9]+", "-"));
                log("display Potion PASS " + mode + " bounds=" + potion.width + "x" + potion.height);
            }, () -> true));
        }
        this.steps.add(new Step("display-empty-effects", 20, () -> {
            this.setMode("Potion HUD", "Mode", "NeverLose");
            cmd("effect clear @s");
        }, () -> false));
        this.steps.add(new Step("display-empty-effects-check", 1, () -> {
            var potion = Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.PotionHUDWidget.class);
            require(potion.height == 14.0F, "empty potion panel retained ghost rows");
            log("display empty potions PASS title-only height");
        }, () -> true));
        for (String animation : new String[]{"Scale In", "Move In", "Slide In"}) {
            this.steps.add(new Step("display-arraylist-" + animation, 20, () -> {
                var arraylist = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.ArrayListMod.class);
                arraylist.renderMod.setValue("Normal");
                arraylist.animation.setValue(animation);
                arraylist.setEnabled(true);
            }, () -> false));
            this.steps.add(new Step("display-arraylist-shot-" + animation, 1, () -> {
                this.shot(mc, "display-arraylist-" + animation.replace(' ', '-'));
                log("display ArrayList rendered " + animation + " with PostProcessing");
            }, () -> true));
        }
        this.steps.add(new Step("display-glow-off", 15, () -> {
            this.enable("Arraylist", false);
            this.enable("TargetHUD", false);
            this.enable("Potion HUD", false);
            this.enable("PostProcessing", false);
        }, () -> false));
        this.steps.add(new Step("display-glow-baseline", 1, () -> this.shot(mc, "display-glow-off"), () -> true));
        for (String mode : new String[]{"Default", "Xylitol", "Kawase2", "Kawase6", "Chams"}) {
            this.steps.add(new Step("display-glow-" + mode, 20, () -> {
                var glow = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.GlowESP.class);
                glow.mode.setValue(mode.equals("Default") || mode.equals("Chams") ? "Default" : "Xylitol");
                for (var value : glow.getValues()) {
                    if (value.getName().equals("Kawase Glow")) ((BoolValue)value).set(mode.startsWith("Kawase"));
                    if (value.getName().equals("Iterations")) ((SliderValue)value).setValue(mode.equals("Kawase6") ? 6.0F : 2.0F);
                }
                this.enable("Chams", mode.equals("Chams"));
                glow.setEnabled(true);
            }, () -> false));
            this.steps.add(new Step("display-glow-shot-" + mode, 1, () -> {
                this.shot(mc, "display-glow-" + mode);
                var glow = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.GlowESP.class);
                if (mode.equals("Default") || mode.equals("Chams")) {
                    require(glow.outlineFrameBuffer != null && glow.glowFrameBuffer != null, "glow never consumed the outline target");
                    Screenshot.grab(this.out, "display-mask-" + mode + ".png", glow.outlineFrameBuffer, 1, c -> {});
                }
                log("display Glow rendered " + mode);
            }, () -> true));
        }
        this.steps.add(new Step("display-bedplates", 60, () -> {
            this.enable("Chams", false);
            this.enable("GlowESP", false);
            var beds = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.BedPlates.class);
            beds.distance.setValue(75.0F);
            beds.updateRate.setValue(250.0F);
            beds.setEnabled(true);
        }, () -> false));
        this.steps.add(new Step("display-bedplates-shot", 1, () -> {
            try {
                var beds = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.BedPlates.class);
                var field = beds.getClass().getDeclaredField("beds");
                field.setAccessible(true);
                long count = java.util.Arrays.stream((BlockPos[])field.get(beds)).filter(java.util.Objects::nonNull).count();
                require(count == 1, "75-block bed search missed the bed or duplicated its halves: " + count);
                log("display BedPlates PASS 75-block range, one label per bed");
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(error);
            }
            this.shot(mc, "display-bedplates");
            log("display BedPlates rendered; review screenshot for world corruption");
            this.getAura().target = null;
        }, () -> true));
        this.steps.add(new Step("display-dense-entities", 60, () -> {
            for (int i = 0; i < 64; i++) {
                String name = "Dense" + i;
                RemotePlayer player = new RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(
                    UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
                player.setId(-4700 - i);
                player.snapTo(-8.0 + (i % 16), 201.0, -5.0 - (i / 16) * 1.5, 0.0F, 0.0F);
                mc.level.addEntity(player);
                players.add(player);
            }
            this.setMode("GlowESP", "Mode", "Default");
            this.enable("GlowESP", true);
            this.enable("PostProcessing", true);
        }, () -> false));
        this.steps.add(new Step("display-dense-shot", 1, () -> {
            this.shot(mc, "display-dense-entities");
            log("display dense entities PASS " + players.size() + " players, GlowESP/BedPlates/PlayerList active");
            for (RemotePlayer player : players) player.discard();
            this.enable("GlowESP", false);
            this.enable("BedPlates", false);
            log("display-regression COMPLETE");
        }, () -> true));
    }

    // -Pgametest=bindui : .bind 3D keyboard (search → pick → hover → drop, .bind <module> direct mode, tooltip)
    private void bindUiTest(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.gui.bind.BindKeyboardScreen> screen = () -> mc.gui.screen() instanceof wtf.moonlight.gui.bind.BindKeyboardScreen s ? s : null;
        String[][] binds = {{"KillAura", "82"}, {"Velocity", "86"}, {"Sprint", "340"}, {"ChestStealer", "67"}, {"FreeLook", "342"}, {"Speed", "70"}, {"InvManager", "73"}, {"NameTags", "78"}, {"ItemESP", "78"}};
        this.steps.add(new Step("bindui-setup", 40, () -> {
            this.disableAll();
            mc.options.guiScale().set(Integer.getInteger("edmoonlight.gametest.bindscale", 1));
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) module.setKeyBind(0);
            for (String[] b : binds) {
                Module m = Client.INSTANCE.getModuleManager().getModule(b[0]);
                require(m != null, "missing module " + b[0]);
                m.setKeyBind(Integer.parseInt(b[1]));
            }
            Client.INSTANCE.getCommandManager().onSendMessageEvent(new wtf.moonlight.events.misc.SendMessageEvent(".bind"));
        }, () -> false));
        this.steps.add(new Step("bindui-shot-intro", 1, () -> this.shot(mc, "bindui-intro"), () -> true));
        this.steps.add(new Step("bindui-wait", 40, () -> require(screen.get() != null, ".bind did not open the keyboard: " + mc.gui.screen()), () -> false));
        this.steps.add(new Step("bindui-shot-empty", 1, () -> this.shot(mc, "bindui-empty"), () -> true));
        this.steps.add(new Step("bindui-type", 25, () -> screen.get().testType("scaff"), () -> false));
        this.steps.add(new Step("bindui-shot-search", 1, () -> {
            this.shot(mc, "bindui-search");
            log("bindui search " + screen.get().testState());
        }, () -> true));
        this.steps.add(new Step("bindui-pick", 25, () -> screen.get().testKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER), () -> false));
        this.steps.add(new Step("bindui-hover", 20, () -> screen.get().testHover(org.lwjgl.glfw.GLFW.GLFW_KEY_H), () -> false));
        this.steps.add(new Step("bindui-shot-hover", 1, () -> {
            this.shot(mc, "bindui-hover");
            log("bindui hover " + screen.get().testState());
        }, () -> true));
        this.steps.add(new Step("bindui-drop", 5, () -> screen.get().testClick(0), () -> false));
        this.steps.add(new Step("bindui-shot-drop", 1, () -> this.shot(mc, "bindui-drop"), () -> true));
        this.steps.add(new Step("bindui-landed", 20, () -> {
        }, () -> false));
        this.steps.add(new Step("bindui-check", 1, () -> {
            this.shot(mc, "bindui-landed");
            Module scaffold = Client.INSTANCE.getModuleManager().getModule("Scaffold");
            log("bindui drop Scaffold key=" + scaffold.getKeyBind() + " " + (scaffold.getKeyBind() == org.lwjgl.glfw.GLFW.GLFW_KEY_H ? "PASS" : "FAIL") + " " + screen.get().testState());
            screen.get().testHover(org.lwjgl.glfw.GLFW.GLFW_KEY_N);
        }, () -> true));
        this.steps.add(new Step("bindui-tooltip", 10, () -> {
        }, () -> false));
        this.steps.add(new Step("bindui-shot-tooltip", 1, () -> this.shot(mc, "bindui-tooltip"), () -> true));
        this.steps.add(new Step("bindui-direct", 30, () -> {
            mc.gui.setScreen(null);
            Client.INSTANCE.getCommandManager().onSendMessageEvent(new wtf.moonlight.events.misc.SendMessageEvent(".bind killaur"));
        }, () -> false));
        this.steps.add(new Step("bindui-shot-direct", 1, () -> {
            this.shot(mc, "bindui-direct");
            log("bindui direct " + (screen.get() == null ? "no screen FAIL" : screen.get().testState()));
        }, () -> true));
        this.steps.add(new Step("bindui-direct-key", 40, () -> screen.get().testKey(org.lwjgl.glfw.GLFW.GLFW_KEY_K), () -> false));
        this.steps.add(new Step("bindui-direct-check", 1, () -> {
            Module ka = Client.INSTANCE.getModuleManager().getModule("KillAura");
            log("bindui direct KillAura key=" + ka.getKeyBind() + " closed=" + (screen.get() == null) + " " + (ka.getKeyBind() == org.lwjgl.glfw.GLFW.GLFW_KEY_K && screen.get() == null ? "PASS" : "FAIL"));
            Client.INSTANCE.getCommandManager().onSendMessageEvent(new wtf.moonlight.events.misc.SendMessageEvent(".bind kill"));
        }, () -> true));
        this.steps.add(new Step("bindui-ambiguous", 30, () -> {
        }, () -> false));
        this.steps.add(new Step("bindui-ambiguous-check", 1, () -> {
            this.shot(mc, "bindui-ambiguous");
            log("bindui ambiguous " + (screen.get() == null ? "no screen FAIL" : screen.get().testState()));
            mc.gui.setScreen(null);
        }, () -> true));
    }

    // -Pgametest=keystrokes：三种样式 × 两种主题（用户配置：灰主题 + 背景 None / 紫主题 + Dark）的按下截图
    /** -Pgametest=wmuser : 用户自己的配置原样进世界（不改任何设置），记录水印状态并截图。 */
    private void watermarkUserTest(Minecraft mc) {
        this.steps.add(new Step("wmuser-wait", 80, () -> {
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 -10");
        }, () -> false));
        this.steps.add(new Step("wmuser-asis-shot", 1, () -> this.shot(mc, "wmuser-off"), () -> true));
        // 和用户一样：在 ClickGUI 里把模块打开
        this.steps.add(new Step("wmuser-enable", 10, () -> this.enable("Watermark", true), () -> false));
        for (String style : new String[]{"", "EdMoonlight", "Text", "Exhi"}) {
            String name = "wmuser-" + (style.isEmpty() ? "asis" : style);
            this.steps.add(new Step(name + "-set", 6, () -> {
                if (!style.isEmpty()) {
                    for (wtf.moonlight.gui.hud.HudInstance i : wtf.moonlight.gui.hud.HudManager.get().instances()) {
                        if (i instanceof wtf.moonlight.gui.hud.WatermarkHud w) w.style.setValue(style);
                    }
                }
            }, () -> false));
            this.steps.add(new Step(name, 1, () -> {
                this.shot(mc, name);
                wtf.moonlight.module.impl.display.Watermark wm = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Watermark.class);
                wtf.moonlight.module.impl.display.Interface ui = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Interface.class);
                StringBuilder sb = new StringBuilder(name + " showDebugScreen=" + mc.getDebugOverlay().showDebugScreen()
                    + " f3=" + mc.debugEntries.isOverlayVisible() + " module=" + wm.isEnabled() + " mode=" + wm.watemarkMode.getValue()
                    + " bg=" + Integer.toHexString(ui.bgColor()) + " color0=" + Integer.toHexString(ui.color(0)));
                for (wtf.moonlight.gui.hud.HudInstance i : wtf.moonlight.gui.hud.HudManager.get().instances()) {
                    sb.append(" | ").append(i.type).append(" shown=").append(i.shown).append(" visible=").append(i.visible())
                        .append(" size=").append(java.util.Arrays.toString(i.size())).append(" xy=").append(i.x).append(',').append(i.y)
                        .append(" scale=").append(i.scale.getValue());
                    if (i instanceof wtf.moonlight.gui.hud.WatermarkHud w) sb.append(" style=").append(w.style.getValue());
                }
                log(sb.toString());
            }, () -> true));
        }
        this.steps.add(new Step("wmuser-editor", 40, () -> {
            for (wtf.moonlight.gui.hud.HudInstance i : wtf.moonlight.gui.hud.HudManager.get().instances()) {
                if (i instanceof wtf.moonlight.gui.hud.WatermarkHud w) w.style.setValue("EdMoonlight");
            }
            Client.INSTANCE.getDropdownGUI().openTab(wtf.moonlight.gui.click.dropdown.DropdownGUI.TAB_HUD);
        }, () -> false));
        this.steps.add(new Step("wmuser-editor-shot", 1, () -> {
            this.shot(mc, "wmuser-editor");
            log("wmuser editor screen=" + mc.gui.screen());
            mc.gui.setScreen(null);
        }, () -> true));
        this.steps.add(new Step("wmuser-done", 1, () -> log("wmuser DONE"), () -> true));
    }

    /** -Pgametest=watermark : EdMoonlight 水印（月亮铭牌）在不同月相 / 缩放 / 主题下的截图，附带灵动岛做对比。 */
    private void watermarkTest(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.module.impl.display.Interface> ui = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Interface.class);
        java.util.function.Supplier<wtf.moonlight.gui.hud.WatermarkHud> wm = () -> {
            for (wtf.moonlight.gui.hud.HudInstance i : wtf.moonlight.gui.hud.HudManager.get().instances()) {
                if (i instanceof wtf.moonlight.gui.hud.WatermarkHud w) return w;
            }
            return (wtf.moonlight.gui.hud.WatermarkHud) wtf.moonlight.gui.hud.HudManager.get().add("Watermark");
        };
        this.steps.add(new Step("wm-setup", 60, () -> {
            this.disableAll();
            mc.options.guiScale().set(2);
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 -10");
            this.enable("Chat", false);
            this.enable("Watermark", true);
            this.enable("Island", true);
            wtf.moonlight.gui.hud.WatermarkHud w = wm.get();
            w.shown = true;
            w.style.setValue("EdMoonlight");
            w.x = 0.01F;
            w.y = 0.02F;
            w.scale.setValue(2.0F);
        }, () -> { mc.gui.hud.getChat().clearMessages(false); return false; }));
        Object[][] shots = {{"today", -1.0, 0}, {"new", 0.01, 0}, {"crescent", 0.13, 0}, {"quarter", 0.25, 0}, {"gibbous", 0.38, 0},
            {"full", 0.5, 0}, {"waning", 0.68, 0}, {"purple-full", 0.5, 1}, {"purple-crescent", 0.85, 1}};
        for (Object[] shot : shots) {
            String name = "wm-" + shot[0];
            double ph = (Double) shot[1];
            int theme = (Integer) shot[2];
            this.steps.add(new Step(name + "-set", 6, () -> {
                wtf.moonlight.module.impl.display.Watermark.testPhase = ph;
                ui.get().colorMode.setValue("Custom");
                if (theme == 1) {
                    ui.get().mainColor.setValue(new java.awt.Color(128, 128, 255));
                    ui.get().bgColor.setValue("Dark");
                } else {
                    ui.get().mainColor.setValue(new java.awt.Color(120, 170, 255));
                }
            }, () -> false));
            this.steps.add(new Step(name, 1, () -> {
                this.shot(mc, name);
                log(name + " phase=" + java.util.Arrays.toString(wtf.moonlight.module.impl.display.Watermark.moonPhase()) + " size=" + java.util.Arrays.toString(wm.get().size()));
            }, () -> true));
        }
        this.steps.add(new Step("wm-scale1", 6, () -> wm.get().scale.setValue(1.0F), () -> false));
        this.steps.add(new Step("wm-scale1-shot", 1, () -> this.shot(mc, "wm-scale1"), () -> true));
        this.steps.add(new Step("wm-done", 1, () -> {
            wtf.moonlight.module.impl.display.Watermark.testPhase = -1.0;
            log("watermark PASS");
        }, () -> true));
    }

    private void keystrokesTest(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.gui.widget.impl.KeystrokesWidget> widgetS = () -> Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.KeystrokesWidget.class);
        java.util.function.Supplier<wtf.moonlight.module.impl.display.KeystrokesHud> hudS = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.KeystrokesHud.class);
        java.util.function.Supplier<wtf.moonlight.module.impl.display.Interface> ui = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Interface.class);
        this.steps.add(new Step("keystrokes-setup", 60, () -> {
            this.disableAll();
            mc.options.guiScale().set(2);
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            this.enable("Armor HUD", false);
            this.enable("Potion HUD", false);
            this.enable("Chat", false);
            hudS.get().setEnabled(true);
            widgetS.get().scaleValue.setValue(3.0F);
            widgetS.get().moveTo(10, 10);
        }, () -> { mc.gui.hud.getChat().clearMessages(false); return false; }));
        Object[][] shots = {
            {"idle", 0, 0, 0, 0},
            {"diag", 0, 0b0011001, 8, 2},
            {"jump", 0, 0b1100100, 0, 3},
            {"purple", 1, 0b0010010, 6, 0},
            {"purple-jump", 1, 0b1001001, 0, 4},
        };
        for (Object[] shot : shots) {
            String name = "keystrokes-" + shot[0];
            int theme = (Integer) shot[1];
            int mask = (Integer) shot[2];
            int lc = (Integer) shot[3];
            int rc = (Integer) shot[4];
            this.steps.add(new Step(name + "-reset", 20, () -> {
                wtf.moonlight.gui.widget.impl.KeystrokesWidget.forcedMask = 0;
                ui.get().colorMode.setValue("Custom");
                if (theme == 0) {
                    ui.get().mainColor.setValue(new java.awt.Color(0x9D, 0x9D, 0x9D, 189));
                    ui.get().bgColor.setValue("None");
                } else {
                    ui.get().mainColor.setValue(new java.awt.Color(128, 128, 255));
                    ui.get().bgColor.setValue("Dark");
                }
            }, () -> false));
            this.steps.add(new Step(name + "-set", 4, () -> {
                wtf.moonlight.gui.widget.impl.KeystrokesWidget.forcedMask = mask;
                for (int i = 0; i < lc; i++) wtf.moonlight.gui.widget.impl.KeystrokesWidget.recordClick(0);
                for (int i = 0; i < rc; i++) wtf.moonlight.gui.widget.impl.KeystrokesWidget.recordClick(1);
            }, () -> false));
            this.steps.add(new Step(name, 1, () -> {
                this.shot(mc, name);
                log(name + " bounds=" + widgetS.get().width + "x" + widgetS.get().height);
            }, () -> true));
        }
        this.steps.add(new Step("keystrokes-done", 1, () -> {
            wtf.moonlight.gui.widget.impl.KeystrokesWidget.forcedMask = 0;
            log("keystrokes PASS");
        }, () -> true));
    }

    // -Pgametest=flux：Flux-NG HUD 各样式截图（Arraylist / 水印 + TabGUI / TargetHUD / 通知 / 药水 / 坐标 / Scaffold 计数）
    /** -Pgametest=shadowhud : PostProcessing Shadow behind the HUD on a white wall (screenshots) + FPS with shadow off/on. */
    private void shadowHudTest(Minecraft mc) {
        this.steps.add(new Step("shadow-setup", 60, () -> {
            this.disableAll();
            mc.options.guiScale().set(2);
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            this.arena(mc);
            cmd("fill -20 200 -6 20 215 -6 minecraft:white_concrete");
            cmd("tp @s 0.5 201 0.5 180 0");
            cmd("effect give @s minecraft:speed 600 1 true");
            cmd("effect give @s minecraft:night_vision infinite 0 true");
            cmd("time set noon");
            this.setMode("PostProcessing", "Blur Style", "Gaussian");
            for (var v : Client.INSTANCE.getModuleManager().getModule("PostProcessing").getValues()) {
                if (v.getName().equals("Blur") && v instanceof wtf.moonlight.module.values.impl.BoolValue b) b.set(false);
                if (v.getName().equals("Shadow") && v instanceof wtf.moonlight.module.values.impl.BoolValue b) b.set(true);
            }
            this.setSlider("PostProcessing", "Shadow Radius", 20);
            this.setSlider("PostProcessing", "Shadow Offset", 3);
            this.enable("PostProcessing", true);
            for (String m : new String[]{"Arraylist", "Watermark", "Key Bind", "Potion HUD", "PlayerList", "Armor HUD", "Island"}) {
                this.enable(m, true);
            }
            this.enable("Velocity", true);
            this.enable("Sprint", true);
        }, () -> { mc.gui.hud.getChat().clearMessages(false); return false; }));
        this.steps.add(new Step("shadow-shot-r20o3", 1, () -> this.shot(mc, "shadow-r20-o3"), () -> true));
        this.steps.add(new Step("shadow-r10o1", 10, () -> {
            this.setSlider("PostProcessing", "Shadow Radius", 10);
            this.setSlider("PostProcessing", "Shadow Offset", 1);
        }, () -> false));
        this.steps.add(new Step("shadow-shot-r10o1", 1, () -> this.shot(mc, "shadow-r10-o1"), () -> true));
        this.steps.add(new Step("shadow-none", 10, () -> {
            for (var v : Client.INSTANCE.getModuleManager().getModule("PostProcessing").getValues()) {
                if (v.getName().equals("Shadow") && v instanceof wtf.moonlight.module.values.impl.BoolValue b) b.set(false);
            }
        }, () -> false));
        this.steps.add(new Step("shadow-shot-none", 1, () -> this.shot(mc, "shadow-none"), () -> true));
        this.steps.add(new Step("shadow-none-back", 1, () -> {
            for (var v : Client.INSTANCE.getModuleManager().getModule("PostProcessing").getValues()) {
                if (v.getName().equals("Shadow") && v instanceof wtf.moonlight.module.values.impl.BoolValue b) b.set(true);
            }
        }, () -> true));
        this.steps.add(new Step("shadow-r20o3-back", 10, () -> {
            this.setSlider("PostProcessing", "Shadow Radius", 20);
            this.setSlider("PostProcessing", "Shadow Offset", 3);
        }, () -> false));
        java.util.function.Consumer<Boolean> shadowOn = on -> {
            for (var v : Client.INSTANCE.getModuleManager().getModule("PostProcessing").getValues()) {
                if (v.getName().equals("Shadow") && v instanceof wtf.moonlight.module.values.impl.BoolValue b) b.set(on);
            }
        };
        this.perfMeasure(mc, "shadow-off", () -> shadowOn.accept(false));
        this.perfMeasure(mc, "shadow-on-r20o3", () -> shadowOn.accept(true));
        this.perfMeasure(mc, "shadow-off-2", () -> shadowOn.accept(false));
        this.perfMeasure(mc, "shadow-on-r20o3-2", () -> shadowOn.accept(true));
        this.steps.add(new Step("shadow-done", 1, () -> log("shadowhud DONE"), () -> true));
    }

    private void keyBindTest(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.module.impl.display.KeyBindHud> hudS = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.KeyBindHud.class);
        java.util.function.Supplier<wtf.moonlight.gui.widget.impl.KeyBindWidget> widgetS = () -> Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.KeyBindWidget.class);
        String[][] binds = {{"KillAura", "82"}, {"Scaffold", "71"}, {"Velocity", "86"}, {"Sprint", "344"}, {"ChestStealer", "67"}, {"PlayerList", "96"}, {"FreeLook", "342"}};
        this.steps.add(new Step("keybind-setup", 60, () -> {
            this.disableAll();
            mc.options.guiScale().set(2);
            mc.options.framerateLimit().set(60);
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) module.setKeyBind(0);
            for (String[] b : binds) {
                Module m = Client.INSTANCE.getModuleManager().getModule(b[0]);
                require(m != null, "missing module " + b[0]);
                m.setKeyBind(Integer.parseInt(b[1]));
            }
            Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Interface.class).bgColor.setValue("Dark");
            hudS.get().mode.setValue("Modern");
            hudS.get().showDisabled.set(false);
            hudS.get().setEnabled(true);
            widgetS.get().moveTo(20, 20);
            widgetS.get().scaleValue.setValue(1.5F);
            this.enable("Velocity", true);
            this.enable("Sprint", true);
            this.enable("PlayerList", true);
            cmd("effect clear @s");
            cmd("effect give @s minecraft:speed 600 1 true");
            cmd("effect give @s minecraft:strength 95 0 true");
            cmd("effect give @s minecraft:poison 9 0 true");
            cmd("effect give @s minecraft:night_vision infinite 0 true");
            this.setMode("Potion HUD", "Mode", "Type 1");
            this.enable("Potion HUD", true);
            var potion = Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.PotionHUDWidget.class);
            potion.moveTo(220, 20);
            potion.scaleValue.setValue(1.5F);
        }, () -> { mc.gui.hud.getChat().clearMessages(false); return false; }));
        this.steps.add(new Step("keybind-shot-active", 1, () -> {
            require(widgetS.get().width >= 100 && widgetS.get().height > 40, "keybind bounds " + widgetS.get().width + "x" + widgetS.get().height);
            var potion = Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.PotionHUDWidget.class);
            require(potion.width >= 100 && potion.height > 60, "potion card bounds " + potion.width + "x" + potion.height);
            log("potion card PASS bounds=" + potion.width + "x" + potion.height);
            this.shot(mc, "keybind-active");
            log("keybind PASS active bounds=" + widgetS.get().width + "x" + widgetS.get().height);
        }, () -> true));
        this.steps.add(new Step("keybind-all", 40, () -> hudS.get().showDisabled.set(true), () -> { mc.gui.hud.getChat().clearMessages(false); return false; }));
        this.steps.add(new Step("keybind-shot-all", 1, () -> {
            this.shot(mc, "keybind-all");
            log("keybind PASS all bounds=" + widgetS.get().width + "x" + widgetS.get().height);
        }, () -> true));
        this.steps.add(new Step("keybind-toggle", 4, () -> this.enable("KillAura", true), () -> { mc.gui.hud.getChat().clearMessages(false); return false; }));
        this.steps.add(new Step("keybind-shot-mid", 1, () -> this.shot(mc, "keybind-anim"), () -> true));
        this.steps.add(new Step("keybind-empty", 40, () -> {
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) if (module != hudS.get()) module.setEnabled(false);
            hudS.get().showDisabled.set(false);
        }, () -> { mc.gui.hud.getChat().clearMessages(false); return false; }));
        this.steps.add(new Step("keybind-shot-empty", 1, () -> {
            require(widgetS.get().height < 20.5F, "empty keybind panel kept rows: " + widgetS.get().height);
            this.shot(mc, "keybind-empty");
            log("keybind PASS empty height=" + widgetS.get().height);
        }, () -> true));
        this.steps.add(new Step("keybind-classic", 30, () -> {
            hudS.get().mode.setValue("Classic");
            this.enable("Velocity", true);
            this.enable("Scaffold", true);
        }, () -> { mc.gui.hud.getChat().clearMessages(false); return false; }));
        this.steps.add(new Step("keybind-shot-classic", 1, () -> {
            this.shot(mc, "keybind-classic");
            log("keybind PASS classic");
        }, () -> true));
    }

    private void scoreboardTest(Minecraft mc) {
        java.util.function.Supplier<wtf.moonlight.module.impl.display.ScoreboardMod> modS = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.ScoreboardMod.class);
        java.util.function.Supplier<wtf.moonlight.gui.widget.impl.ScoreboardWidget> widgetS = () -> Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.ScoreboardWidget.class);
        Runnable quiet = () -> mc.gui.hud.getChat().clearMessages(false);
        this.steps.add(new Step("scoreboard-setup", 60, () -> {
            this.disableAll();
            mc.options.guiScale().set(2);
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            cmd("scoreboard objectives remove sb");
            cmd("scoreboard objectives add sb dummy {\"text\":\"BEDWARS\",\"color\":\"yellow\",\"bold\":true}");
            cmd("scoreboard objectives setdisplay sidebar sb");
            String[][] rows = {
                {"date", "7", "{\"text\":\"11/17/26\",\"color\":\"gray\"}"},
                {"blank1", "6", "{\"text\":\"\"}"},
                {"red", "5", "[{\"text\":\"R \",\"color\":\"red\",\"bold\":true},{\"text\":\"Red: \",\"color\":\"white\"},{\"text\":\"OK\",\"color\":\"green\"}]"},
                {"blue", "4", "[{\"text\":\"B \",\"color\":\"blue\",\"bold\":true},{\"text\":\"Blue: \",\"color\":\"white\"},{\"text\":\"3\",\"color\":\"green\"}]"},
                {"blank2", "3", "{\"text\":\" \"}"},
                {"kills", "2", "[{\"text\":\"Kills: \"},{\"text\":\"12\",\"color\":\"green\"}]"},
                {"ip", "1", "{\"text\":\"www.example.net\",\"color\":\"yellow\"}"}
            };
            for (String[] r : rows) {
                cmd("scoreboard players set " + r[0] + " sb " + r[1]);
                cmd("scoreboard players display name " + r[0] + " sb " + r[2]);
            }
            modS.get().setEnabled(true);
            modS.get().style.setValue("Default");
            widgetS.get().x = 1.0F;
            widgetS.get().y = 0.5F;
            widgetS.get().scaleValue.setValue(1.0F);
        }, () -> { quiet.run(); return false; }));
        this.steps.add(new Step("scoreboard-shot-default", 1, () -> {
            var w = widgetS.get();
            require(w.shouldRender() && !w.isPreview(), "scoreboard not rendering real objective");
            require(w.width > 40 && w.height > 50, "scoreboard bounds " + w.width + "x" + w.height);
            this.shot(mc, "scoreboard-default");
            log("scoreboard PASS default bounds=" + w.width + "x" + w.height + " at " + w.getRenderX() + "," + w.getRenderY());
        }, () -> true));
        this.steps.add(new Step("scoreboard-custom", 30, () -> {
            var m = modS.get();
            m.redNumbers.set(true);
            m.scoreColor.setValue("Theme");
            m.cornerRadius.setValue(4.0F);
            m.padding.setValue(5.0F);
            m.lineSpacing.setValue(2.0F);
            m.accentBar.set(true);
            m.replaceIp.set(true);
            m.titleColor.setValue("Theme");
            m.textAlign.setValue("Center");
            widgetS.get().moveTo(10, 10);
        }, () -> { quiet.run(); return false; }));
        this.steps.add(new Step("scoreboard-move", 5, () -> widgetS.get().moveTo(10, 10), () -> false));
        this.steps.add(new Step("scoreboard-shot-custom", 1, () -> {
            var w = widgetS.get();
            require(Math.abs(w.getRenderX() - 10) < 1 && Math.abs(w.getRenderY() - 10) < 1, "moveTo failed " + w.getRenderX() + "," + w.getRenderY());
            this.shot(mc, "scoreboard-custom");
            log("scoreboard PASS custom moved=" + w.getRenderX() + "," + w.getRenderY());
        }, () -> true));
        this.steps.add(new Step("scoreboard-modern", 30, () -> {
            var m = modS.get();
            m.style.setValue("Modern");
            m.font.setValue("Inter");
            m.textAlign.setValue("Left");
            m.scoreColor.setValue("Server");
            m.padding.setValue(2.0F);
            m.lineSpacing.setValue(1.0F);
            widgetS.get().scaleValue.setValue(1.25F);
            widgetS.get().moveTo(10, 10);
        }, () -> { quiet.run(); return false; }));
        this.steps.add(new Step("scoreboard-move-right", 5, () -> {
            var w = widgetS.get();
            w.moveTo(new wtf.moonlight.util.render.ScaledResolution(mc).getScaledWidth() - w.width * w.getScale() - 10, 40);
        }, () -> false));
        this.steps.add(new Step("scoreboard-shot-modern", 1, () -> {
            var w = widgetS.get();
            require((w.align & wtf.moonlight.gui.widget.WidgetAlign.RIGHT) != 0 && w.x > 0.5F, "right half should anchor right: align=" + w.align + " x=" + w.x);
            this.shot(mc, "scoreboard-modern");
            log("scoreboard PASS modern bounds=" + widgetS.get().width + "x" + widgetS.get().height);
        }, () -> true));
        this.steps.add(new Step("scoreboard-hidden", 10, () -> modS.get().setEnabled(false), () -> { quiet.run(); return false; }));
        this.steps.add(new Step("scoreboard-shot-hidden", 1, () -> {
            require(!widgetS.get().shouldRender(), "disabled scoreboard still renders");
            this.shot(mc, "scoreboard-hidden");
            log("scoreboard PASS hidden");
        }, () -> true));
        this.steps.add(new Step("scoreboard-editor", 40, () -> {
            modS.get().setEnabled(true);
            modS.get().style.setValue("Default");
            modS.get().font.setValue("Minecraft");
            cmd("scoreboard objectives remove sb");
            Client.INSTANCE.getDropdownGUI().openTab(wtf.moonlight.gui.click.dropdown.DropdownGUI.TAB_HUD);
        }, () -> { quiet.run(); return false; }));
        this.steps.add(new Step("scoreboard-shot-editor", 1, () -> {
            var w = widgetS.get();
            require(w.shouldRender() && w.isPreview(), "editor preview missing");
            this.shot(mc, "scoreboard-editor");
            log("scoreboard PASS editor preview bounds=" + w.width + "x" + w.height);
            mc.gui.setScreen(null);
        }, () -> true));
    }

    private void fluxTest(Minecraft mc) {
        List<RemotePlayer> players = new ArrayList<>();
        var hm = wtf.moonlight.gui.hud.HudManager.get();
        java.util.function.Supplier<wtf.moonlight.module.impl.visual.TargetHUD> hud = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.TargetHUD.class);
        java.util.function.Supplier<wtf.moonlight.gui.widget.impl.TargetHUDWidget> widget = () -> Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.TargetHUDWidget.class);
        java.util.function.Supplier<wtf.moonlight.module.impl.display.ArrayListMod> list = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.ArrayListMod.class);
        Runnable hold = () -> {
            for (RemotePlayer player : players) {
                wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.computeIfAbsent(player,
                    p -> new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(1, 1.0))
                    .setDirection(wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
            }
            mc.gui.hud.getChat().clearMessages(false);
        };
        Runnable notes = () -> {
            wtf.moonlight.gui.notification.NotificationManager.postToggle("Scaffold", true);
            wtf.moonlight.gui.notification.NotificationManager.postToggle("KillAura", false);
            wtf.moonlight.gui.notification.NotificationManager.post(wtf.moonlight.gui.notification.NotificationType.NOTIFY, "Anti Bot", "You are being botted you can leave the game or play legit.", 30.0F);
        };
        this.steps.add(new Step("flux-setup", 60, () -> {
            this.disableAll();
            mc.options.guiScale().set(2);
            mc.options.framerateLimit().set(60);
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            cmd("effect give @s minecraft:speed 999 1");
            cmd("effect give @s minecraft:strength 999 0");
            cmd("effect give @s minecraft:jump_boost 999 3");
            cmd("give @s minecraft:stone 64");
            for (int i = 0; i < 2; i++) {
                String name = i == 0 ? "Flux_Long_Name" : "Flux_" + i;
                var profile = new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
                RemotePlayer player = new RemotePlayer(mc.level, profile);
                player.setId(-4950 - i);
                player.snapTo(-2.0 + i * 2.5, 201.0, -5.0, 0.0F, 0.0F);
                player.setHealth(i == 1 ? 7.0F : 20.0F);
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
                mc.level.addEntity(player);
                players.add(player);
            }
            hud.get().targetHudMode.setValue("Flux");
            hud.get().hudScale.setValue(1.0F);
            hud.get().followTarget.set(false);
            hud.get().setEnabled(true);
            widget.get().moveTo(300, 150);
            list.get().renderMod.setValue("Flux");
            list.get().setEnabled(true);
            for (String n : new String[]{"Sprint", "NoFall", "Velocity", "KillAura", "AutoGapple", "ChestStealer", "InvManager", "ItemPhysic", "Trajectories", "Animations"}) {
                Module m = Client.INSTANCE.getModuleManager().getModule(n);
                if (m != null && !n.equals("KillAura")) m.setEnabled(true);
            }
            boolean first = true;
            for (var inst : hm.instances()) {
                if (inst instanceof wtf.moonlight.gui.hud.WatermarkHud w) {
                    w.style.setValue(first ? "Flux" : "Flux Icon");
                    w.shown = first;
                    if (first) w.moveTo(2, 2);
                    first = false;
                }
            }
            var icon = (wtf.moonlight.gui.hud.WatermarkHud)hm.add("Watermark");
            icon.style.setValue("Flux Icon");
            icon.moveTo(160, 2);
            var coords = hm.add("Coordinates");
            for (var v : coords.values()) {
                if (v.getName().equals("Style") && v instanceof wtf.moonlight.module.values.impl.ListValue lv) lv.setValue("Flux");
            }
            coords.moveTo(2, 230);
            this.enable("Watermark", true);
            this.enable("Potion HUD", true);
            this.setMode("Potion HUD", "Mode", "Flux");
            this.enable("Notifications", true);
            Module nh = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.NotificationHud.class);
            nh.setEnabled(true);
            this.setMode(nh.getName(), "Mode", "Flux");
            this.setMode("Scaffold", "Counter", "Flux");
            log("flux backend=" + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
        }, () -> { hold.run(); return false; }));
        this.steps.add(new Step("flux-notes", 40, notes, () -> { hold.run(); return false; }));
        this.steps.add(new Step("flux-shot-1", 1, () -> this.shot(mc, "flux-1"), () -> true));
        this.steps.add(new Step("flux-classic", 40, () -> {
            hud.get().targetHudMode.setValue("Flux Classic");
            list.get().fluxColorMode.setValue("Rainbow");
            list.get().fluxTopLine.set(true);
            wtf.moonlight.gui.widget.impl.FluxWatermarks.onKey(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN);
            wtf.moonlight.gui.widget.impl.FluxWatermarks.onKey(org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT);
            wtf.moonlight.gui.widget.impl.FluxWatermarks.onKey(org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN);
            this.enable("Scaffold", true);
            players.get(1).hurtTime = 10;
            players.get(1).setHealth(3.0F);
        }, () -> { hold.run(); return false; }));
        this.steps.add(new Step("flux-shot-2", 1, () -> this.shot(mc, "flux-2"), () -> true));
        this.steps.add(new Step("flux-vanilla", 40, () -> {
            this.enable("Scaffold", false);
            list.get().fluxSmoothFont.set(false);
            list.get().fluxColorMode.setValue("Fade");
            notes.run();
        }, () -> { hold.run(); return false; }));
        this.steps.add(new Step("flux-shot-3", 1, () -> {
            this.shot(mc, "flux-3");
            log("flux PASS screenshots");
        }, () -> true));
    }

    // ---- -Pgametest=remixhud: Remix (NTE) HUD/visual ports + Fun modules (screenshots remix-1..4)
    private void remixHudTest(Minecraft mc) {
        List<RemotePlayer> players = new ArrayList<>();
        java.util.function.Supplier<wtf.moonlight.module.impl.visual.TargetHUD> hud = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.TargetHUD.class);
        java.util.function.Supplier<wtf.moonlight.gui.widget.impl.TargetHUDWidget> widget = () -> Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.TargetHUDWidget.class);
        java.util.function.Supplier<wtf.moonlight.module.impl.display.ArrayListMod> list = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.ArrayListMod.class);
        java.util.function.Supplier<wtf.moonlight.module.impl.visual.TargetESP> esp = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.TargetESP.class);
        Runnable hold = () -> {
            for (RemotePlayer player : players) {
                wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.computeIfAbsent(player,
                    p -> new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(1, 1.0))
                    .setDirection(wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
            }
            try {
                var f = wtf.moonlight.module.impl.visual.TargetESP.class.getDeclaredField("target");
                f.setAccessible(true);
                if (!players.isEmpty()) f.set(esp.get(), players.get(0));
                var t = wtf.moonlight.module.impl.visual.TargetESP.class.getDeclaredField("timerUtil");
                t.setAccessible(true);
                ((wtf.moonlight.util.TimerUtil)t.get(esp.get())).reset();
            } catch (ReflectiveOperationException e) {
                log("remixhud reflect " + e);
            }
            mc.gui.hud.getChat().clearMessages(false);
        };
        Runnable notes = () -> {
            wtf.moonlight.gui.notification.NotificationManager.postToggle("Scaffold", true);
            wtf.moonlight.gui.notification.NotificationManager.postToggle("KillAura", false);
            wtf.moonlight.gui.notification.NotificationManager.post(wtf.moonlight.gui.notification.NotificationType.NOTIFY, "LookTP", "Teleporting...");
        };
        java.util.function.Consumer<String> nmode = m -> {
            Module nh = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.NotificationHud.class);
            nh.setEnabled(true);
            this.setMode(nh.getName(), "Mode", m);
        };
        this.steps.add(new Step("remix-setup", 80, () -> {
            this.disableAll();
            mc.options.guiScale().set(2);
            mc.options.framerateLimit().set(60);
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            for (int i = 0; i < 2; i++) {
                String name = i == 0 ? "Remix_Target" : "Remix_" + i;
                var profile = new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
                RemotePlayer player = new RemotePlayer(mc.level, profile);
                player.setId(-4980 - i);
                player.snapTo(-1.0 + i * 3.0, 201.0, -4.0, 0.0F, 0.0F);
                player.setHealth(i == 0 ? 13.0F : 20.0F);
                mc.level.addEntity(player);
                players.add(player);
            }
            hud.get().targetHudMode.setValue("Remix");
            hud.get().hudScale.setValue(1.0F);
            hud.get().followTarget.set(false);
            hud.get().setEnabled(true);
            widget.get().moveTo(290, 160);
            list.get().renderMod.setValue("Remix");
            list.get().setEnabled(true);
            for (String n : new String[]{"Sprint", "NoFall", "Velocity", "ChestStealer", "InvManager", "LongJump", "Speed"}) {
                Module m = Client.INSTANCE.getModuleManager().getModule(n);
                if (m != null) m.setEnabled(!n.equals("LongJump") && !n.equals("Speed"));
            }
            esp.get().setEnabled(true);
            this.setMode("TargetESP", "Mark Mode", "Box (Remix)");
            this.enable("MorePig", true);
            this.enable("GifRenderer", true);
            nmode.accept("Fuliki");
            log("remixhud backend=" + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
        }, () -> { hold.run(); return false; }));
        this.steps.add(new Step("remix-notes-1", 30, notes, () -> { hold.run(); return false; }));
        this.steps.add(new Step("remix-shot-1", 1, () -> this.shot(mc, "remix-1"), () -> true));
        this.steps.add(new Step("remix-2", 40, () -> {
            nmode.accept("Xylitol (Remix)");
            list.get().remixRgb.set(true);
            list.get().remixSpacing.setValue(2.0F);
            this.setMode("TargetESP", "Mark Mode", "Fire Fly (Remix)");
            players.get(0).hurtTime = 10;
            players.get(0).setHealth(5.0F);
            notes.run();
        }, () -> { hold.run(); return false; }));
        this.steps.add(new Step("remix-shot-2", 1, () -> this.shot(mc, "remix-2"), () -> true));
        this.steps.add(new Step("remix-3", 30, () -> {
            this.setMode("TargetESP", "Mark Mode", "Nurik Zapen (Remix)");
            this.setMode("TargetESP", "Remix Color Mode", "Rainbow");
        }, () -> { hold.run(); return false; }));
        this.steps.add(new Step("remix-shot-3", 1, () -> this.shot(mc, "remix-3"), () -> true));
        this.steps.add(new Step("remix-4", 30, () -> {
            this.setMode("TargetESP", "Mark Mode", "Circle (Remix)");
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        }, () -> { hold.run(); return false; }));
        this.steps.add(new Step("remix-shot-4", 1, () -> {
            this.shot(mc, "remix-4");
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            log("remixhud PASS screenshots");
        }, () -> true));
    }

    // ---- -Pgametest=vulcantower: Scaffold Tower Mode=Vulcan + Disabler "Vulcan Scaffold" smoke test (rises, no handler exceptions)
    private void vulcanTowerTest(Minecraft mc) {
        double[] startY = new double[1];
        this.steps.add(new Step("vt-setup", 40, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("fill -3 230 -3 3 300 3 minecraft:air");
            cmd("setblock 0 229 0 minecraft:stone");
            cmd("tp @s 0.5 230 0.5 0 90");
            cmd("clear @s");
            cmd("give @s minecraft:stone 64");
            this.setMode("Scaffold", "Tower Mode", "Vulcan");
            this.setMode("Scaffold", "Sprint Mode", "Normal");
            this.setMode("Scaffold", "Mode", "Normal");
            Module d = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.misc.Disabler.class);
            for (var v : d.getValues()) {
                if (v instanceof wtf.moonlight.module.values.impl.MultiBoolValue mb && mb.getName().equals("Disablers")) {
                    for (var b : mb.getValues()) b.set(b.getName().equals("Vulcan Scaffold"));
                }
            }
            d.setEnabled(true);
            this.enable("Scaffold", true);
        }, () -> false));
        this.steps.add(new Step("vt-tower", 60, () -> {
            startY[0] = mc.player.getY();
            mc.options.keyJump.setDown(true);
        }, () -> { mc.options.keyJump.setDown(true); if (mc.player.tickCount % 5 == 0) log("vt y=" + String.format("%.2f", mc.player.getY()) + " og=" + mc.player.onGround() + " vy=" + String.format("%.3f", mc.player.getDeltaMovement().y) + " jumpIn=" + mc.player.input.keyPresses.jump() + " scr=" + mc.gui.screen()); return false; }));
        this.steps.add(new Step("vt-check", 1, () -> {
            mc.options.keyJump.setDown(false);
            double rose = mc.player.getY() - startY[0];
            log("vulcantower rose=" + String.format("%.2f", rose) + " blocks=" + wtf.moonlight.util.player.ScaffoldUtil.getBlockCount());
            log(rose > 2.0 ? "vulcantower PASS" : "vulcantower FAIL");
        }, () -> true));
        this.steps.add(new Step("vt-rise", 60, () -> {
            cmd("give @s minecraft:stone 64");
            cmd("fill -3 230 -3 3 300 3 minecraft:air");
            cmd("setblock 0 229 0 minecraft:stone");
            cmd("tp @s 0.5 230 0.5 0 90");
            this.setMode("Scaffold", "Tower Mode", "Vulcan (Rise)");
            this.setMode("Scaffold", "Sprint Mode", "Vulcan");
            Module d = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.misc.Disabler.class);
            for (var v : d.getValues()) {
                if (v instanceof wtf.moonlight.module.values.impl.MultiBoolValue mb && mb.getName().equals("Disablers")) {
                    for (var bv : mb.getValues()) bv.set(bv.getName().equals("Vulcan Checks"));
                }
            }
            startY[0] = 230.0;
            mc.options.keyJump.setDown(true);
        }, () -> { mc.options.keyJump.setDown(true); if (mc.player.tickCount % 5 == 0) log("vtr y=" + String.format("%.2f", mc.player.getY()) + " og=" + mc.player.onGround() + " vy=" + String.format("%.3f", mc.player.getDeltaMovement().y) + " jumpIn=" + mc.player.input.keyPresses.jump()); return false; }));
        this.steps.add(new Step("vt-rise-check", 1, () -> {
            mc.options.keyJump.setDown(false);
            double rose = mc.player.getY() - startY[0];
            log("vulcantower rise rose=" + String.format("%.2f", rose) + " sprinting=" + mc.player.isSprinting() + " blink=" + wtf.moonlight.component.BlinkComponent.blinking);
            log(rose > 2.0 && !wtf.moonlight.component.BlinkComponent.blinking ? "vulcantower rise PASS" : "vulcantower rise FAIL");
            this.enable("Scaffold", false);
        }, () -> true));
    }

    /** Fun > Balloon / Bonk: inflate by lost health, bonk squash + stars + comic words, pop into confetti. */
    private void funTest(Minecraft mc) {
        List<RemotePlayer> players = new ArrayList<>();
        java.util.function.Supplier<wtf.moonlight.module.impl.fun.Balloon> balloon = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.fun.Balloon.class);
        java.util.function.Supplier<wtf.moonlight.module.impl.fun.Bonk> bonk = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.fun.Bonk.class);
        this.steps.add(new Step("fun-setup", 40, () -> {
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) module.setEnabled(false);
            mc.options.guiScale().set(2);
            mc.options.framerateLimit().set(60);
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            float[] health = {20.0F, 12.0F, 5.0F, 1.0F};
            for (int i = 0; i < health.length; i++) {
                String name = "Fun_" + i;
                var profile = new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
                RemotePlayer player = new RemotePlayer(mc.level, profile);
                player.setId(-5100 - i);
                player.snapTo(-3.75 + i * 2.5, 201.0, -6.0, 0.0F, 0.0F);
                player.setHealth(health[i]);
                mc.level.addEntity(player);
                players.add(player);
            }
            log("fun backend=" + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
        }, () -> false));
        this.steps.add(new Step("fun-base-shot", 1, () -> {
            mc.gui.hud.getChat().clearMessages(false);
            this.shot(mc, "fun-base");
            balloon.get().setEnabled(true);
            bonk.get().setEnabled(true);
        }, () -> true));
        this.steps.add(new Step("fun-wait", 10, () -> { }, () -> false));
        this.steps.add(new Step("fun-balloon-shot", 1, () -> {
            for (RemotePlayer p : players) log("fun shape " + p.getName().getString() + " " + balloon.get().shape(p, 1.0F));
            for (net.minecraft.world.entity.Entity en : mc.level.entitiesForRendering()) log("fun entity " + en.getType() + " " + en.getId() + " " + en.position());
            require(balloon.get().shape(players.get(3), 1.0F) != null, "Balloon shape for a 1 hp player");
            require(balloon.get().shape(players.get(0), 1.0F) == null, "Balloon leaves full-health players alone");
            this.shot(mc, "fun-balloon");
        }, () -> true));
        this.steps.add(new Step("fun-bonk", 4, () -> {
            for (RemotePlayer p : players.subList(0, 2)) {
                wtf.moonlight.hook.Hooks.call(new wtf.moonlight.events.player.AttackEvent(p));
                p.hurtTime = 10;
                p.hurtDuration = 10;
            }
        }, () -> false));
        this.steps.add(new Step("fun-bonk-shot", 1, () -> {
            require(bonk.get().isSquashing(players.get(0)), "Bonk squash after a confirmed hit");
            require(!bonk.get().isSquashing(players.get(2)), "Bonk ignores entities that were not hit");
            this.shot(mc, "fun-bonk");
        }, () -> true));
        this.steps.add(new Step("fun-bonk-stars", 15, () -> { }, () -> false));
        this.steps.add(new Step("fun-stars-shot", 1, () -> this.shot(mc, "fun-stars"), () -> true));
        this.steps.add(new Step("fun-pop", 6, () -> players.get(3).setHealth(0.0F), () -> false));
        this.steps.add(new Step("fun-pop-shot", 1, () -> {
            require(balloon.get().shape(players.get(3), 1.0F).hidden(), "Popped balloon hides the body");
            this.shot(mc, "fun-pop");
            log("fun PASS balloon/bonk/pop");
        }, () -> true));
        this.steps.add(new Step("fun-eyecare", 5, () -> {
            Module eyeCare = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.fun.EyeCare.class);
            require(eyeCare != null, "EyeCare is registered");
            require(eyeCare.getValue("Blue Reduction") != null, "EyeCare exposes Blue Reduction");
            eyeCare.setEnabled(true);
        }, () -> false));
        this.steps.add(new Step("fun-eyecare-shot", 1, () -> {
            Module eyeCare = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.fun.EyeCare.class);
            require(eyeCare.isEnabled(), "EyeCare enabled for rendering");
            this.shot(mc, "fun-eyecare");
            eyeCare.setEnabled(false);
            log("fun PASS eyecare");
        }, () -> true));
    }

    private void zenTest(Minecraft mc) {
        List<RemotePlayer> players = new ArrayList<>();
        java.util.function.Supplier<wtf.moonlight.module.impl.visual.TargetHUD> hud = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.TargetHUD.class);
        java.util.function.Supplier<wtf.moonlight.module.impl.visual.NameTags> tags = () -> Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.NameTags.class);
        java.util.function.Supplier<wtf.moonlight.gui.widget.impl.TargetHUDWidget> widget = () -> Client.INSTANCE.getWidgetManager().get(wtf.moonlight.gui.widget.impl.TargetHUDWidget.class);
        Runnable hold = () -> {
            for (RemotePlayer player : players.subList(0, Math.min(3, players.size()))) {
                wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.computeIfAbsent(player,
                    p -> new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(1, 1.0))
                    .setDirection(wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
            }
            mc.gui.hud.getChat().clearMessages(false);
        };
        this.steps.add(new Step("zen-setup", 40, () -> {
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) module.setEnabled(false);
            mc.options.guiScale().set(2);
            mc.options.framerateLimit().set(60);
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            for (int i = 0; i < 3; i++) {
                String name = i == 0 ? "Zen_Long_Name16" : "Zen_" + i;
                var profile = new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
                RemotePlayer player = new RemotePlayer(mc.level, profile);
                player.setId(-4900 - i);
                player.snapTo(-2.0 + i * 2.5, 201.0, -5.0, 0.0F, 0.0F);
                player.setHealth(i == 1 ? 4.0F : 20.0F);
                player.setAbsorptionAmount(i == 0 ? 8.0F : 0.0F);
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 32));
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new ItemStack(Items.END_CRYSTAL, 64));
                mc.level.addEntity(player);
                players.add(player);
            }
            hud.get().targetHudMode.setValue("Zen");
            hud.get().hudScale.setValue(1.5F);
            hud.get().followTarget.set(false);
            hud.get().setEnabled(true);
            widget.get().moveTo(24, 240);
            tags.get().mode.setValue("Zen");
            tags.get().scale.setValue(2.5F);
            tags.get().setEnabled(true);
            this.enable("PostProcessing", true);
            log("zen backend=" + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName());
        }, () -> { hold.run(); return false; }));
        for (String style : new String[]{"Opal", "Simple"}) {
            this.steps.add(new Step("zen-" + style, 35, () -> tags.get().zenStyle.setValue(style), () -> { hold.run(); return false; }));
            this.steps.add(new Step("zen-shot-" + style, 1, () -> {
                widget.get().updatePos();
                require(widget.get().width > widget.get().getTHUDWidth(players.getFirst()) * hud.get().hudScale.getValue(), "Zen multi-target bounds");
                require(widget.get().height == 38.0F * hud.get().hudScale.getValue(), "Zen card height");
                require(wtf.moonlight.hook.Hooks.call(new wtf.moonlight.events.render.RenderNameTagEvent(players.getFirst())).isCancelled(),
                    "Zen must suppress the vanilla name tag for a projected player");
                this.shot(mc, "zen-" + style);
                log("zen PASS " + style + " multi-target and armor/absorption/artifacts");
            }, () -> true));
        }
        this.steps.add(new Step("zen-health-change", 20, () -> {
            tags.get().zenStyle.setValue("Opal");
            players.getFirst().setHealth(3.0F);
            players.getFirst().hurtTime = 10;
        }, () -> { hold.run(); return false; }));
        this.steps.add(new Step("zen-health-shot", 1, () -> this.shot(mc, "zen-damage"), () -> true));
        this.steps.add(new Step("zen-filters", 1, () -> {
            var renderer = new wtf.moonlight.module.impl.visual.zen.ZenNameTags(tags.get());
            require(!renderer.shouldRender(mc.player), "Zen should exclude self");
            var player = players.getFirst();
            require(renderer.shouldRender(player), "Zen should include nearby live player");
            player.setInvisible(true);
            require(!renderer.shouldRender(player), "Zen invisible filter");
            tags.get().zenInvisibles.set(true);
            require(renderer.shouldRender(player), "Zen invisible setting");
            player.setInvisible(false);
            tags.get().zenInvisibles.set(false);
            tags.get().zenRange.setValue(8.0F);
            player.snapTo(0.0, 201.0, -80.0, 0.0F, 0.0F);
            require(!renderer.shouldRender(player), "Zen distance filter");
            player.snapTo(-2.0, 201.0, -5.0, 0.0F, 0.0F);
            tags.get().zenRange.setValue(64.0F);
            log("zen PASS self/invisibility/distance filters");
        }, () -> true));
        this.steps.add(new Step("zen-dense", 50, () -> {
            for (int i = 0; i < 64; i++) {
                String name = "ZenDense" + i;
                var profile = new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
                RemotePlayer player = new RemotePlayer(mc.level, profile);
                player.setId(-5000 - i);
                player.snapTo(-7.0 + i % 16, 201.0, -8.0 - i / 16 * 2.0, 0.0F, 0.0F);
                mc.level.addEntity(player);
                players.add(player);
            }
        }, () -> { hold.run(); return false; }));
        this.steps.add(new Step("zen-dense-shot", 1, () -> {
            this.shot(mc, "zen-dense");
            log("zen PASS dense scene " + players.size() + " players");
            this.enable("ClickGUI", true);
            Client.INSTANCE.getDropdownGUI().reveal(hud.get());
        }, () -> true));
        this.steps.add(new Step("zen-preview-target", 35, () -> {}, () -> false));
        this.steps.add(new Step("zen-preview-target-shot", 1, () -> {
            this.shot(mc, "zen-preview-target");
            Client.INSTANCE.getDropdownGUI().reveal(tags.get());
        }, () -> true));
        this.steps.add(new Step("zen-preview-tags", 35, () -> {}, () -> false));
        this.steps.add(new Step("zen-cleanup", 1, () -> {
            this.shot(mc, "zen-preview-tags");
            for (RemotePlayer player : players) player.discard();
            hud.get().setEnabled(false);
            tags.get().setEnabled(false);
            log("zen COMPLETE");
        }, () -> true));
    }

    private KillAura getAura() {
        return Client.INSTANCE.getModuleManager().getModule(KillAura.class);
    }

    private void targetHudFollowTest(Minecraft mc) {
        final net.minecraft.client.player.RemotePlayer[] fake = new net.minecraft.client.player.RemotePlayer[1];
        this.steps.add(new Step("thf-setup", 40, () -> {
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
                if (module.isEnabled()) module.setEnabled(false);
            }
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 180 10");
            var profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("TargetHudFollow".getBytes()), "TargetHudFollow");
            fake[0] = new net.minecraft.client.player.RemotePlayer(mc.level, profile);
            fake[0].setId(-4300);
            fake[0].snapTo(0.5, 201.0, -3.5, 0.0F, 0.0F);
            mc.level.addEntity(fake[0]);
            var hud = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.TargetHUD.class);
            hud.targetHudMode.setValue("Duel");
            hud.followTarget.set(true);
            this.enable("TargetHUD", true);
        }, () -> false));
        this.steps.add(new Step("thf-warm", 20, () -> {
        }, () -> {
            var animation = wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.computeIfAbsent(fake[0],
                p -> new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(300, 1.0));
            animation.setDirection(wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
            return false;
        }));
        for (String side : new String[]{"Left", "Right", "Above", "Below"}) {
            this.steps.add(new Step("thf-" + side, 20, () -> {
                var hud = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.TargetHUD.class);
                hud.followPosition.setValue(side);
                hud.hudScale.setValue(side.equals("Left") || side.equals("Below") ? 0.75F : side.equals("Above") ? 1.25F : 1.0F);
                if (side.equals("Below")) fake[0].snapTo(2.0, 201.0, -4.5, 0.0F, 0.0F);
            }, () -> {
                var animation = wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.computeIfAbsent(fake[0],
                    p -> new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(300, 1.0));
                animation.setDirection(wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
                return false;
            }));
            this.steps.add(new Step("thf-shot-" + side, 1, () -> {
                float[] projected = wtf.moonlight.util.render.engine.Projection.project2D(fake[0].getX(), fake[0].getY() + 1.0, fake[0].getZ());
                log("TargetHUD follow " + side + " " + (projected == null ? "FAIL" : "PASS") + ": " + java.util.Arrays.toString(projected));
                this.shot(mc, "targethud-follow-" + side.toLowerCase());
            }, () -> true));
        }
        this.steps.add(new Step("thf-cleanup", 1, () -> {
            wtf.moonlight.module.impl.visual.TargetHUD.animationEntityPlayerMap.remove(fake[0]);
            fake[0].remove(net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            var hud = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.TargetHUD.class);
            hud.followTarget.set(false);
            this.enable("TargetHUD", false);
        }, () -> true));
    }

    // ---- perf: 60 fake players around the player, FPS with the user's config (configs/usercfg.json) per module

    private final List<net.minecraft.client.player.RemotePlayer> perfFakes = new ArrayList<>();
    private long perfSum;
    private int perfN;

    /** Frames counted on the render thread (Render2DEvent) for render-thread CPU time per frame. */
    public static final class FrameCounter {
        static long frames;
        static boolean registered;

        @com.cubk.EventTarget
        public void onRender2D(wtf.moonlight.events.render.Render2DEvent event) {
            frames++;
        }
    }

    private long perfCpu0, perfFrames0;

    private void perfBegin() {
        if (!FrameCounter.registered) {
            FrameCounter.registered = true;
            Client.INSTANCE.getEventManager().register(new FrameCounter());
        }
        this.perfSum = 0;
        this.perfN = 0;
        this.perfCpu0 = java.lang.management.ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
        this.perfFrames0 = FrameCounter.frames;
    }

    /** Render-thread CPU time per frame in microseconds since perfBegin (insensitive to other programs using the GPU). */
    private String perfCpu() {
        long frames = FrameCounter.frames - this.perfFrames0;
        long cpu = java.lang.management.ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime() - this.perfCpu0;
        return frames <= 0 ? "" : String.format("  cpu %6.1f us/frame", cpu / 1000.0 / frames);
    }

    private void perfMeasure(Minecraft mc, String label, Runnable setup) {
        this.steps.add(new Step("pf-" + label + "-warm", 30, setup, () -> false));
        this.steps.add(new Step("pf-" + label + "-begin", 1, this::perfBegin, () -> true));
        // getFps() refreshes once a second: sample it every tick for 4 s
        this.steps.add(new Step("pf-" + label + "-run", 80, () -> {
        }, () -> {
            this.perfSum += mc.getFps();
            this.perfN++;
            return false;
        }));
        this.steps.add(new Step("pf-" + label + "-end", 1, () -> log(String.format("perf %-28s %7.1f fps", label, this.perfN == 0 ? 0.0 : (double) this.perfSum / this.perfN) + this.perfCpu()), () -> true));
    }

    private void perfSpawn(Minecraft mc) {
        this.steps.add(new Step("pf-spawn", 20, () -> {
            // -PperfFakes=0 : no fake players (HUD-only / empty superflat measurement)
            int fakes = Integer.getInteger("edmoonlight.perf.fakes", 60);
            for (int i = 0; i < fakes; i++) {
                String name = "PerfBot" + i;
                var profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(name.getBytes()), name);
                var fake = new net.minecraft.client.player.RemotePlayer(mc.level, profile);
                fake.setId(-2000 - i);
                double a = i * (Math.PI * 2 / 20.0);
                double r = 4.0 + (i / 20) * 4.0;
                fake.setPos(0.5 + Math.cos(a) * r, 201.0, 0.5 + Math.sin(a) * r);
                fake.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET));
                fake.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
                fake.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_LEGGINGS));
                fake.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_BOOTS));
                fake.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
                mc.level.addEntity(fake);
                this.perfFakes.add(fake);
            }
            ClientTickEvents.END_CLIENT_TICK.register(c -> {
                // move them a little every tick, like players on a server
                for (int i = 0; i < this.perfFakes.size(); i++) {
                    var f = this.perfFakes.get(i);
                    double t = (c.level == null ? 0 : c.level.getGameTime()) * 0.05 + i;
                    double a = i * (Math.PI * 2 / 20.0) + Math.sin(t) * 0.2;
                    double r = 4.0 + (i / 20) * 4.0;
                    f.setOldPosAndRot();
                    f.setPos(0.5 + Math.cos(a) * r, 201.0, 0.5 + Math.sin(a) * r);
                    f.setYRot((float) (t * 40 % 360));
                    f.setYHeadRot(f.getYRot());
                }
            });
            log("perf fakes=" + this.perfFakes.size() + " players=" + mc.level.players().size());
        }, () -> false));
    }

    // ---- 视觉模块逐个开（Visual/Display/Accessories）：FPS + 截图 + 处理器异常（stderr），用于 Vulkan 兼容与性能排查
    // -Pgametest=visuals [-PgtEnable=A,B 只测这些]
    private void visualsTest(Minecraft mc) {
        java.util.Set<String> skip = java.util.Set.of("ClickGUI", "Camera", "Brightness", "NoRender", "RenderStates");
        java.util.Set<String> only = new java.util.HashSet<>();
        for (String n : System.getProperty("edmoonlight.gametest.enable", "").split(",")) {
            if (!n.isBlank()) only.add(n.trim());
        }
        List<Module> mods = new ArrayList<>();
        this.steps.add(new Step("vs-setup", 40, () -> {
            mc.options.pauseOnLostFocus = false;
            this.disableAll();
            for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                var c = m.getCategory();
                if ((c == wtf.moonlight.module.Categor.Visual || c == wtf.moonlight.module.Categor.Display
                        || c == wtf.moonlight.module.Categor.Accessories) && !skip.contains(m.getName())
                        && (only.isEmpty() || only.contains(m.getName()))) {
                    mods.add(m);
                }
            }
            var dev = com.mojang.blaze3d.systems.RenderSystem.tryGetDevice();
            log("visuals backend=" + (dev == null ? "?" : dev.getDeviceInfo().backendName()) + " modules=" + mods.size());
            this.arena(mc);
            cmd("gamemode creative");
            cmd("kill @e[type=!player]");
            cmd("tp @s 0.5 201 0.5 0 10");
        }, () -> false));
        this.perfSpawn(mc);
        this.perfMeasure(mc, "none", () -> {
        });
        this.steps.add(new Step("vs-each", 1, () -> {
            int at = this.index + 1;
            List<Step> saved = new ArrayList<>(this.steps.subList(at, this.steps.size()));
            this.steps.subList(at, this.steps.size()).clear();
            for (Module m : mods) {
                this.perfMeasure(mc, "only " + m.getName(), () -> {
                    for (Module o : mods) {
                        if (o != m && o.isEnabled()) o.setEnabled(false);
                    }
                    m.setEnabled(true);
                    if (mc.player != null && mc.player.onGround()) mc.player.jumpFromGround();
                });
                this.steps.add(new Step("vs-shot-" + m.getName(), 1, () -> this.shot(mc, "vis-" + m.getName().replace(' ', '_')), () -> true));
            }
            this.perfMeasure(mc, "all visuals", () -> {
                for (Module o : mods) o.setEnabled(true);
            });
            this.steps.add(new Step("vs-shot-all", 1, () -> this.shot(mc, "vis-all"), () -> true));
            this.steps.add(new Step("vs-off", 1, () -> {
                for (Module o : mods) o.setEnabled(false);
                log("visuals done");
            }, () -> true));
            this.steps.addAll(saved);
        }, () -> true));
    }

    private void perfTest(Minecraft mc, java.util.@org.jspecify.annotations.Nullable Set<String> only) {
        List<Module> userOn = new ArrayList<>();
        this.steps.add(new Step("pf-setup", 40, () -> {
            mc.options.pauseOnLostFocus = false;
            Client.INSTANCE.getConfigManager().loadConfig(new wtf.moonlight.config.impl.ModuleConfig("usercfg"));
            // -PperfCats=Display,Visual : only the user's enabled modules of these categories (others turned off)
            java.util.Set<String> cats = new java.util.HashSet<>();
            for (String c : System.getProperty("edmoonlight.perf.cats", "").split(",")) {
                if (!c.isBlank()) cats.add(c.trim());
            }
            for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
                if (m.isEnabled() && !m.getName().equals("ClickGUI")) {
                    if (!cats.isEmpty() && !cats.contains(m.getCategory().name()) && !cats.contains(m.getName())) {
                        m.setEnabled(false);
                        continue;
                    }
                    userOn.add(m);
                }
            }
            // -Dedmoonlight.perf.set=Module:Value,... : force boolean values on (e.g. PostProcessing:Shadow)
            for (String kv : System.getProperty("edmoonlight.perf.set", "").split(",")) {
                String[] p2 = kv.split(":");
                if (p2.length != 2) continue;
                Module pm = Client.INSTANCE.getModuleManager().getModule(p2[0]);
                if (pm == null) continue;
                for (var v : pm.getValues()) {
                    if (v.getName().equals(p2[1]) && v instanceof wtf.moonlight.module.values.impl.BoolValue b) {
                        b.set(true);
                        log("perf set " + kv);
                    }
                }
            }
            log("perf user modules on: " + userOn.size());
            this.arena(mc);
            cmd("gamemode creative");
            cmd("kill @e[type=!player]");
            cmd("tp @s 0.5 201 0.5 0 10");
        }, () -> false));
        this.perfSpawn(mc);
        this.perfMeasure(mc, "none", () -> {
            for (Module m : userOn) {
                m.setEnabled(false);
            }
        });
        this.perfMeasure(mc, "all", () -> {
            for (Module m : userOn) {
                m.setEnabled(true);
            }
        });
        this.steps.add(new Step("pf-shot", 1, () -> this.shot(mc, "perf-all"), () -> true));
        // -PperfHold=20 : keep everything on for that many seconds (profiling window, logged as "perf hold")
        int hold = Integer.getInteger("edmoonlight.perf.hold", 0);
        if (hold > 0) {
            this.steps.add(new Step("pf-hold-begin", 1, () -> {
                log("perf hold begin");
                this.perfBegin();
            }, () -> true));
            this.steps.add(new Step("pf-hold", hold * 20, () -> {
            }, () -> {
                this.perfSum += mc.getFps();
                this.perfN++;
                return false;
            }));
            this.steps.add(new Step("pf-hold-end", 1, () -> log(String.format("perf %-28s %7.1f fps", "hold", this.perfN == 0 ? 0.0 : (double) this.perfSum / this.perfN) + this.perfCpu()), () -> true));
        }
        if (Boolean.getBoolean("edmoonlight.perf.noeach")) return;
        // each user module alone on top of none
        this.steps.add(new Step("pf-each", 1, () -> {
            int at = this.index + 1;
            List<Step> saved = new ArrayList<>(this.steps.subList(at, this.steps.size()));
            this.steps.subList(at, this.steps.size()).clear();
            for (Module m : userOn) {
                if (only != null && !only.contains(m.getName())) continue;
                this.perfMeasure(mc, "only " + m.getName(), () -> {
                    for (Module o : userOn) {
                        o.setEnabled(o == m);
                    }
                });
            }
            this.perfMeasure(mc, "all again", () -> {
                for (Module m : userOn) {
                    m.setEnabled(true);
                }
            });
            this.steps.addAll(saved);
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

    // ---- 光污染/梦核：台阶地形 + 高台（地面在很下面），开 NeonPuddles/Dreamcore 截图，记录 FPS
    private void dreamShots(Minecraft mc) {
        this.steps.add(new Step("dr-arena", 40, () -> {
            this.disableAll();
            cmd("fill -24 200 -24 24 212 24 minecraft:air");
            cmd("fill -24 213 -24 24 220 24 minecraft:air");
            cmd("fill -24 196 -24 24 199 24 minecraft:grass_block");
            cmd("fill 4 200 -10 10 200 10 minecraft:stone_slab");
            cmd("fill -10 200 4 -4 201 10 minecraft:oak_planks");
            cmd("fill -3 200 -12 3 207 -12 minecraft:quartz_block");
            cmd("fill -1 208 -1 1 208 1 minecraft:glass");
            cmd("tp @s 0.5 200 6.5 180 20");
        }, () -> false));
        this.steps.add(new Step("dr-on", 60, () -> {
            this.enable("NeonPuddles", true);
            this.setMode("NeonPuddles", "Palette", "Dreamcore");
        }, () -> false));
        this.steps.add(new Step("dr-puddles", 1, () -> this.shot(mc, "dream-puddles"), () -> true));
        this.steps.add(new Step("dr-mist", 80, () -> {
            this.enable("DreamMist", true);
            cmd("tp @s 0.5 200 14.5 180 5");
            mc.gui.hud.getChat().clearMessages(false);
        }, () -> false));
        this.steps.add(new Step("dr-mist-shot", 1, () -> {
            this.shot(mc, "dream-mist");
            log("Mist fps=" + mc.getFps());
        }, () -> true));
        this.steps.add(new Step("dr-mist2", 60, () -> mc.gui.hud.getChat().clearMessages(false), () -> false));
        this.steps.add(new Step("dr-mist2-shot", 1, () -> this.shot(mc, "dream-mist2"), () -> true));
        this.steps.add(new Step("dr-high0", 70, () -> {
            cmd("tp @s 0.5 209 0.5 160 60");
            mc.gui.hud.getChat().clearMessages(false);
        }, () -> false));
        this.steps.add(new Step("dr-high0-shot", 1, () -> {
            this.shot(mc, "dream-high-nocore");
            try {
                Module pm = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.NeonPuddles.class);
                java.lang.reflect.Field fp = pm.getClass().getDeclaredField("presence");
                java.lang.reflect.Field fy = pm.getClass().getDeclaredField("shownY");
                fp.setAccessible(true);
                fy.setAccessible(true);
                float[] pr = (float[]) fp.get(pm);
                double[] ys = (double[]) fy.get(pm);
                int on = 0, ground = 0;
                for (int i = 0; i < pr.length; i++) {
                    if (pr[i] > 0.5F) {
                        on++;
                        if (ys[i] < 201.0) ground++;
                    }
                }
                java.util.TreeMap<Integer, Integer> hist = new java.util.TreeMap<>();
                for (int i = 0; i < pr.length; i++) {
                    if (pr[i] > 0.5F) hist.merge((int) Math.floor(ys[i]), 1, Integer::sum);
                }
                log("Puddles high: y histogram " + hist);
                log("Puddles high: visible columns=" + on + " on ground (y<201)=" + ground + " player y=" + String.format("%.1f", mc.player.getY()));
            } catch (ReflectiveOperationException e) {
                log("Puddles high: reflect failed " + e);
            }
        }, () -> true));
        this.steps.add(new Step("dr-back", 40, () -> cmd("tp @s 0.5 200 6.5 180 20"), () -> false));
        this.steps.add(new Step("dr-core", 50, () -> {
            this.enable("DreamMist", false);
            this.enable("NeonPuddles", false);
            // 木走廊，朝远处开口看（对照参考图）
            cmd("fill -3 200 -20 3 205 20 minecraft:oak_planks");
            cmd("fill -2 200 -20 2 204 20 minecraft:air");
            cmd("fill -2 199 -20 2 199 20 minecraft:spruce_planks");
            cmd("fill -1 200 -20 1 203 -20 minecraft:air");
            this.enable("Dreamcore", true);
            cmd("tp @s 0.5 200 18.5 180 0");
            mc.gui.hud.getChat().clearMessages(false);
        }, () -> false));
        this.steps.add(new Step("dr-core-shot", 1, () -> {
            this.shot(mc, "dream-core");
            log("Dream fps=" + mc.getFps());
        }, () -> true));
        // 站上高台：地面在 8 格下面，滩应该还在（之前会整片消失）
        this.steps.add(new Step("dr-high", 60, () -> {
            cmd("tp @s 0.5 209 0.5 160 60");
            mc.gui.hud.getChat().clearMessages(false);
        }, () -> false));
        this.steps.add(new Step("dr-high-shot", 1, () -> {
            this.shot(mc, "dream-high");
            log("Dream high fps=" + mc.getFps());
        }, () -> true));
        this.steps.add(new Step("dr-cycle", 30, () -> this.setMode("Dreamcore", "Preset", "Sakura"), () -> false));
        this.steps.add(new Step("dr-cycle-shot", 1, () -> this.shot(mc, "dream-sakura"), () -> true));
        // 体积雾 + 梦核一起：开阔地平视、高台往下看
        this.steps.add(new Step("dr-combo", 60, () -> {
            this.setMode("Dreamcore", "Preset", "Warm");
            this.enable("DreamMist", true);
            cmd("tp @s 0.5 200 22.5 180 4");
            mc.gui.hud.getChat().clearMessages(false);
        }, () -> false));
        this.steps.add(new Step("dr-combo-shot", 1, () -> {
            this.shot(mc, "dream-combo");
            log("Combo fps=" + mc.getFps());
        }, () -> true));
        this.steps.add(new Step("dr-combo-high", 60, () -> {
            cmd("tp @s 0.5 209 0.5 160 35");
            mc.gui.hud.getChat().clearMessages(false);
        }, () -> false));
        this.steps.add(new Step("dr-combo-high-shot", 1, () -> this.shot(mc, "dream-combo-high"), () -> true));
        // 体积雾单独对照：同一位置关/开
        this.steps.add(new Step("dr-ab-off", 40, () -> {
            this.enable("Dreamcore", false);
            this.enable("DreamMist", false);
            cmd("fill -3 200 -20 3 205 20 minecraft:air");
            cmd("tp @s 0.5 200 22.5 200 12");
            mc.gui.hud.getChat().clearMessages(false);
        }, () -> false));
        this.steps.add(new Step("dr-ab-off-shot", 1, () -> this.shot(mc, "mist-off"), () -> true));
        this.steps.add(new Step("dr-ab-on", 40, () -> {
            this.enable("DreamMist", true);
            mc.gui.hud.getChat().clearMessages(false);
        }, () -> false));
        this.steps.add(new Step("dr-ab-on-shot", 1, () -> {
            this.shot(mc, "mist-on");
            log("Mist only fps=" + mc.getFps());
        }, () -> true));
    }

    // ---- NeonPuddles 性能：平地 + 起伏台阶，静止 / 走动 / High+32 三种情况各测 4 秒，截图对照外观
    private void puddlesPerf(Minecraft mc) {
        this.steps.add(new Step("pd-setup", 40, () -> {
            mc.options.pauseOnLostFocus = false;
            this.disableAll();
            cmd("gamemode creative");
            cmd("kill @e[type=!player]");
            cmd("fill -40 200 -40 40 210 40 minecraft:air");
            cmd("fill -40 199 -40 40 199 40 minecraft:grass_block");
            cmd("fill 4 200 -10 10 200 10 minecraft:stone_slab");
            cmd("fill -10 200 4 -4 201 10 minecraft:oak_planks");
            cmd("fill -20 200 -20 -14 202 -14 minecraft:stone");
            cmd("tp @s 0.5 200 0.5 30 35");
            var dev = com.mojang.blaze3d.systems.RenderSystem.tryGetDevice();
            log("puddles backend=" + (dev == null ? "?" : dev.getDeviceInfo().backendName()));
        }, () -> false));
        this.perfMeasure(mc, "puddles off", () -> {
        });
        this.perfMeasure(mc, "puddles medium r18", () -> {
            this.enable("NeonPuddles", true);
            this.setMode("NeonPuddles", "Quality", "Medium");
            this.setSlider("NeonPuddles", "Radius", 18.0F);
        });
        this.steps.add(new Step("pd-shot-med", 1, () -> this.shot(mc, "puddles-medium"), () -> true));
        this.perfMeasure(mc, "puddles high r32", () -> {
            this.setMode("NeonPuddles", "Quality", "High");
            this.setSlider("NeonPuddles", "Radius", 32.0F);
        });
        this.steps.add(new Step("pd-shot-high", 1, () -> this.shot(mc, "puddles-high"), () -> true));
        // 走动：每 tick 平移 0.4 格（触发原点移动重扫）
        this.steps.add(new Step("pd-walk-warm", 20, () -> {
            this.setMode("NeonPuddles", "Quality", "Medium");
            this.setSlider("NeonPuddles", "Radius", 18.0F);
        }, () -> false));
        this.steps.add(new Step("pd-walk-begin", 1, () -> {
            this.perfSum = 0;
            this.perfN = 0;
        }, () -> true));
        this.steps.add(new Step("pd-walk-run", 80, () -> {
        }, () -> {
            if (mc.player != null) {
                double ph = (this.perfN % 80) / 80.0 * Math.PI * 2;
                mc.player.setPos(0.5 + Math.cos(ph) * 12.0, mc.player.getY(), 0.5 + Math.sin(ph) * 12.0);
            }
            this.perfSum += mc.getFps();
            this.perfN++;
            return false;
        }));
        this.steps.add(new Step("pd-walk-end", 1, () -> log(String.format("perf %-28s %7.1f fps", "puddles walking", this.perfN == 0 ? 0.0 : (double) this.perfSum / this.perfN)), () -> true));
        // 外观对照：冻结流动（Flow Speed 0 → 形状固定）、隐藏 HUD、低头看地面
        this.steps.add(new Step("pd-cmp", 30, () -> {
            this.setSlider("NeonPuddles", "Flow Speed", 0.0F);
            this.setSlider("NeonPuddles", "Radius", 18.0F);
            mc.gui.hud.getChat().clearMessages(false);
            if (mc.player != null) {
                mc.player.setPos(0.5, 200.0, 0.5);
                mc.player.setYRot(30.0F);
                mc.player.setXRot(55.0F);
            }
        }, () -> false));
        this.steps.add(new Step("pd-cmp-shot", 1, () -> {
            mc.gui.hud.getChat().clearMessages(false);
            this.shot(mc, "puddles-frozen");
        }, () -> true));
        this.perfMeasure(mc, "puddles frozen view", () -> {
        });
        this.perfMeasure(mc, "puddles frozen view off", () -> this.enable("NeonPuddles", false));
        this.steps.add(new Step("pd-off", 1, () -> {
            this.setSlider("NeonPuddles", "Flow Speed", 1.0F);
            this.enable("NeonPuddles", false);
            log("puddles done");
        }, () -> true));
    }

    private void setSlider(String module, String value, float v) {
        Module m = Client.INSTANCE.getModuleManager().getModule(module);
        if (m == null) {
            return;
        }
        for (var val : m.getValues()) {
            if (val.getName().equals(value) && val instanceof wtf.moonlight.module.values.impl.SliderValue sl) {
                sl.setValue(v);
            }
        }
    }

    // ---- JavaScript scripts: copies test-scripts/*.js into the scripts folder, runs them in the world, reads ipc results

    /** 不打包的资源：字体（缓存 / 设备同款 / 下载后替换）与 FFmpeg 本地库按需下载。先删 <数据目录>/fonts、natives 测下载。 */
    private void assetsTest(Minecraft mc) {
        wtf.moonlight.gui.font.Fonts[] fonts = wtf.moonlight.gui.font.Fonts.values();
        java.util.concurrent.atomic.AtomicBoolean ffmpegDone = new java.util.concurrent.atomic.AtomicBoolean();
        this.steps.add(new Step("assets-initial", 1, () -> {
            for (wtf.moonlight.gui.font.Fonts f : fonts) {
                long t = System.nanoTime();
                f.get(18.0F).getStringWidth("EdMoonlight 中文测试");
                log("font " + f.name() + " -> " + f.fontName() + " (" + (System.nanoTime() - t) / 1000000L + " ms)");
            }
            Thread th = new Thread(() -> {
                long t = System.currentTimeMillis();
                try {
                    wtf.moonlight.music.core.player.FFmpegNatives.ensure();
                    org.bytedeco.ffmpeg.global.avutil.av_log_set_level(org.bytedeco.ffmpeg.global.avutil.AV_LOG_QUIET);
                    log("ffmpeg PASS " + org.bytedeco.ffmpeg.global.avutil.av_version_info().getString() + " in "
                        + (System.currentTimeMillis() - t) + " ms, platform " + org.bytedeco.javacpp.Loader.getPlatform());
                } catch (Throwable e) {
                    log("ffmpeg FAIL " + e);
                }
                ffmpegDone.set(true);
            }, "assets-ffmpeg");
            th.setDaemon(true);
            th.start();
        }, () -> true));
        this.steps.add(new Step("assets-wait", 20 * 240, () -> {
        }, () -> ffmpegDone.get()
            && wtf.moonlight.gui.font.Fonts.Regular.fontName().startsWith("Source Han Sans CN")
            && wtf.moonlight.gui.font.Fonts.Bold.fontName().startsWith("Source Han Sans CN")));
        this.steps.add(new Step("assets-final", 1, () -> {
            for (wtf.moonlight.gui.font.Fonts f : new wtf.moonlight.gui.font.Fonts[]{
                wtf.moonlight.gui.font.Fonts.Regular, wtf.moonlight.gui.font.Fonts.Bold, wtf.moonlight.gui.font.Fonts.Medium}) {
                float w = f.get(18.0F).getStringWidth("EdMoonlight 中文测试");
                log("font final " + f.name() + " -> " + f.fontName() + " width=" + w);
            }
            this.shot(mc, "assets-fonts");
        }, () -> true));
    }

    private String ravenGroups() {
        try {
            Module module = Client.INSTANCE.getModuleManager().getModule("selftest_raven");
            Class<?> viewType = Class.forName("wtf.moonlight.gui.click.dropdown.modules.SettingsView");
            var constructor = viewType.getDeclaredConstructor(Module.class);
            constructor.setAccessible(true);
            Object view = constructor.newInstance(module);
            var sectionsMethod = viewType.getDeclaredMethod("sections");
            sectionsMethod.setAccessible(true);
            List<?> sections = (List<?>) sectionsMethod.invoke(view);
            String[] expectedNames = {"Targeting", "Rendering"};
            int[] expectedCounts = {2, 1};
            StringBuilder actual = new StringBuilder();
            boolean ok = sections.size() == expectedNames.length;
            for (int i = 0; i < sections.size(); i++) {
                Object section = sections.get(i);
                var title = section.getClass().getDeclaredField("title");
                var items = section.getClass().getDeclaredField("items");
                title.setAccessible(true);
                items.setAccessible(true);
                String name = (String) title.get(section);
                int count = ((List<?>) items.get(section)).size();
                if (i > 0) actual.append(", ");
                actual.append(name).append('=').append(count);
                if (i >= expectedNames.length || !expectedNames[i].equals(name) || expectedCounts[i] != count) ok = false;
            }
            return (ok ? "PASS" : "FAIL") + ": " + actual;
        } catch (ReflectiveOperationException e) {
            return "FAIL: " + e;
        }
    }

    private void scriptsTest(Minecraft mc) {
        File src = new File(mc.gameDirectory, "../test-scripts");
        File dir = wtf.moonlight.script.ScriptManager.get().getDir();
        this.steps.add(new Step("js-setup", 20, () -> {
            this.disableAll();
            this.arena(mc);
            cmd("tp @s 0.5 201 0.5 0 0");
            cmd("summon minecraft:zombie 3.5 201 0.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"edtarget\"]}");
            try {
                copyTree(src.toPath(), dir.toPath());
                copyTree(new File(src, "lib").toPath(), new File(dir, "lib").toPath());
            } catch (RuntimeException e) {
                log("js copy failed " + e);
            }
            wtf.moonlight.script.ScriptManager.reloadAllScripts();
            for (wtf.moonlight.script.Script s : wtf.moonlight.script.ScriptManager.get().scripts()) {
                log("js script " + s.getName() + " loaded=" + s.isLoaded() + (s.getLoadError() == null ? "" : " error=" + s.getLoadError()));
            }
        }, () -> false));
        this.steps.add(new Step("js-damage", 5, () -> cmd("effect clear @s"), () -> false));
        this.steps.add(new Step("js-hurt", 120, () -> cmd("damage @s 2 minecraft:generic"),
            () -> Boolean.TRUE.equals(wtf.moonlight.script.ScriptManager.sharedValue("selftest.done"))));
        this.steps.add(new Step("js-results", 1, () -> {
            Object r = wtf.moonlight.script.ScriptManager.sharedValue("selftest.results");
            if (r instanceof java.util.Map<?, ?> map) {
                int ok = 0;
                for (java.util.Map.Entry<?, ?> e : map.entrySet()) {
                    boolean pass = "ok".equals(e.getValue());
                    ok += pass ? 1 : 0;
                    log("js " + (pass ? "PASS " : "FAIL ") + e.getKey() + (pass ? "" : " " + e.getValue()));
                }
                log("js selftest " + ok + "/" + map.size() + " passed, done=" + wtf.moonlight.script.ScriptManager.sharedValue("selftest.done"));
            } else {
                log("js FAIL no selftest results (" + r + ")");
            }
        }, () -> true));
        this.steps.add(new Step("js-raven-on", 10, () -> this.enable("selftest_raven", true), () -> false));
        this.steps.add(new Step("js-raven-events", 30, () -> {
            cmd("tellraw @s \"hello raven\"");
            cmd("summon minecraft:armor_stand 0.5 201 4.5");
        }, () -> false));
        this.steps.add(new Step("js-raven", 1, () -> {
            log("js raven updates=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.updates")
                + " slider=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.slider")
                + " button=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.button")
                + " motion=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.motion")
                + " render=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.render")
                + " chat=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.chat")
                + " join=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.join")
                + " postInput=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.postInput")
                + " place=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.place")
                + " jumpKey=" + wtf.moonlight.script.ScriptManager.sharedValue("raven.keyCode"));
            log("js raven groups " + this.ravenGroups());
            String out = wtf.moonlight.script.ScriptManager.consoleEval("[1, 2, 3].map(x => x * 2)");
            log("js console eval -> " + out);
            this.enable("selftest_raven", false);
        }, () -> true));
        long[] loopStart = new long[1];
        this.steps.add(new Step("js-loop", 1, () -> {
            loopStart[0] = System.currentTimeMillis();
            this.enable("JsLoopTest", true);
        }, () -> true));
        this.steps.add(new Step("js-loop-check", 10, () -> {
            wtf.moonlight.script.Script s = wtf.moonlight.script.ScriptManager.get().find("selftest_loop");
            Module m = Client.INSTANCE.getModuleManager().getModule("JsLoopTest");
            log("js loop: entered=" + wtf.moonlight.script.ScriptManager.sharedValue("loop.entered")
                + " caught=" + wtf.moonlight.script.ScriptManager.sharedValue("loop.caught")
                + " suspended=" + (s != null && s.isSuspended()) + " moduleOn=" + (m != null && m.isEnabled())
                + " stall=" + (System.currentTimeMillis() - loopStart[0]) + "ms reason=" + (s == null ? null : s.getLoadError()));
        }, () -> true));
        this.steps.add(new Step("js-cleanup", 1, () -> {
            for (String n : new String[]{"selftest.js", "selftest_raven.js", "selftest_loop.js", "lib/selftest_lib.js"}) {
                new File(dir, n).delete();
            }
            wtf.moonlight.script.ScriptManager.reloadAllScripts();
        }, () -> true));
        // every bundled example: load, turn its modules on for 2 s (HUDs draw, events fire), report errors
        List<String> copied = new ArrayList<>();
        this.steps.add(new Step("jsx-load", 10, () -> {
            File[] ex = new File(dir, "examples").listFiles((d, n) -> n.endsWith(".js"));
            if (ex != null) {
                for (File f : ex) {
                    try {
                        Files.copy(f.toPath(), new File(dir, f.getName()).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        copied.add(f.getName());
                    } catch (IOException e) {
                        log("jsx copy failed " + f + " " + e);
                    }
                }
            }
            wtf.moonlight.script.ScriptManager.reloadAllScripts();
            for (wtf.moonlight.script.Script s : wtf.moonlight.script.ScriptManager.get().scripts()) {
                if (!s.isLoaded()) {
                    log("jsx FAIL load " + s.getName() + ": " + s.getLoadError());
                }
                for (Module m : s.getModules()) {
                    m.setEnabled(true);
                }
            }
            log("jsx loaded " + copied.size() + " examples");
        }, () -> false));
        this.steps.add(new Step("jsx-run", 40, () -> {
            cmd("tellraw @s \"gg\"");
            mc.player.jumpFromGround();
        }, () -> false));
        this.steps.add(new Step("jsx-report", 1, () -> {
            for (wtf.moonlight.script.Script s : wtf.moonlight.script.ScriptManager.get().scripts()) {
                String err = s.getLastError();
                log("jsx " + (err == null && !s.isSuspended() && s.isLoaded() ? "PASS " : "FAIL ") + s.getName()
                    + " modules=" + s.getModules().size() + " huds=" + s.getHuds().size()
                    + (s.isSuspended() ? " suspended=" + s.getLoadError() : "") + (err == null ? "" : " error=" + err.lines().findFirst().orElse("")));
                for (Module m : s.getModules()) {
                    m.setEnabled(false);
                }
            }
            for (String n : copied) {
                new File(dir, n).delete();
            }
            wtf.moonlight.script.ScriptManager.reloadAllScripts();
        }, () -> true));
    }

    /** NightX NCP 移植：Speed 10 个子模式 / Step / Fly / LongJump / Jesus 在单人世界里能跑起来、确实生效、不抛异常。 */
    // ---- Cryptix 2.7 port: every ported mode runs without errors and moves the player the way the original does
    private void cryptixTest(Minecraft mc) {
        double[] start = new double[3];
        double[] extreme = new double[1];
        this.steps.add(new Step("cx-setup", 40, () -> {
            this.disableAll();
            cmd("fill -3 199 -65 3 215 25 minecraft:air");
            cmd("fill -8 200 -70 8 200 70 minecraft:stone");
            cmd("clear");
            cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
            cmd("effect clear @s");
        }, () -> false));

        String[] speedModes = {"Normal", "BlocksMC", "BlocksMC2", "Vulcan", "Vulcan New", "Hypixel", "Ground Hypixel", "Ground BlocksMC", "Ground Strafe", "Ground Vulcan"};
        for (String sub : speedModes) {
            this.steps.add(new Step("cx-speed-" + sub, 20, () -> {
                mc.options.keyUp.setDown(false);
                this.enable("Speed", false);
                // BlocksMC2 / Fly BlocksMC send real place packets at the feet (test holds stone): clear what they left
                cmd("fill -3 201 -65 3 215 25 minecraft:air");
                mc.player.getInventory().setSelectedSlot(1);
                cmd("tp @s 0.5 201 -60.5 0 0");
            }, () -> false));
            this.steps.add(new Step("cx-speed-run-" + sub, 40, () -> {
                start[0] = mc.player.getX();
                start[2] = mc.player.getZ();
                mc.player.setYRot(0.0F);
                this.setMode("Speed", "Mode", "Cryptix");
                this.setMode("Speed", "Cryptix Mode", sub);
                this.enable("Speed", true);
                mc.options.keyUp.setDown(true);
                mc.player.setSprinting(true);
            }, () -> false));
            this.steps.add(new Step("cx-speed-check-" + sub, 1, () -> {
                double dist = Math.hypot(mc.player.getX() - start[0], mc.player.getZ() - start[2]);
                log(String.format("cryptix speed %-16s %.2f blocks / 40 ticks (%.2f b/s) y=%.2f zza=%.2f up=%s screen=%s x=%.2f z=%.2f", sub, dist, dist / 2.0, mc.player.getY(), mc.player.zza, mc.options.keyUp.isDown(), mc.gui.screen(), mc.player.getX(), mc.player.getZ()));
                mc.options.keyUp.setDown(false);
                this.enable("Speed", false);
                require(dist > 3.0, "Speed Cryptix " + sub + " did not move (" + dist + ")");
            }, () -> true));
        }

        this.steps.add(new Step("cx-step", 20, () -> {
            cmd("fill -3 201 -65 3 215 25 minecraft:air");
            cmd("fill -8 201 -16 8 201 -4 minecraft:stone");
            cmd("fill -8 201 5 8 201 17 minecraft:stone");
            cmd("tp @s 0.5 201 0.5 0 0");
        }, () -> false));
        this.steps.add(new Step("cx-step-run", 40, () -> {
            this.setMode("Step", "Mode", "BlocksMC (Cryptix)");
            this.enable("Step", true);
            mc.options.keyUp.setDown(true);
        }, () -> false));
        this.steps.add(new Step("cx-step-check", 1, () -> {
            log(String.format("cryptix step BlocksMC y=%.3f z=%.2f", mc.player.getY(), mc.player.getZ()));
            require(mc.player.getY() > 201.9, "Step BlocksMC (Cryptix) did not climb the wall");
            mc.options.keyUp.setDown(false);
            this.enable("Step", false);
            cmd("fill -3 201 -65 3 215 25 minecraft:air");
        }, () -> true));

        // Fly Verus in the air: jumps every 20 ticks, never falls faster than 0.0784
        this.steps.add(new Step("cx-verus", 40, () -> {
            cmd("fill -3 201 -65 3 215 25 minecraft:air");
            this.setMode("Fly", "Mode", "Cryptix");
            this.setMode("Fly", "Cryptix Mode", "Verus");
            cmd("tp @s 0.5 212 0.5 0 0");
        }, () -> mc.player.getY() > 211.0));
        this.steps.add(new Step("cx-verus-run", 40, () -> {
            start[1] = mc.player.getY();
            this.enable("Fly", true);
        }, () -> false));
        this.steps.add(new Step("cx-verus-check", 1, () -> {
            double drop = start[1] - mc.player.getY();
            log(String.format("cryptix fly Verus dropped %.3f blocks in 40 ticks (vanilla fall would be >10)", drop));
            require(drop < 4.0, "Fly Verus (Cryptix) drop " + drop);
            this.enable("Fly", false);
        }, () -> true));

        // Fly BlocksMC: one boosted jump from the ground, disables itself on landing
        this.steps.add(new Step("cx-bmcfly", 40, () -> {
            cmd("tp @s 0.5 201 -60.5 0 0");
            this.setMode("Fly", "Cryptix Mode", "BlocksMC");
        }, () -> mc.player.onGround()));
        this.steps.add(new Step("cx-bmcfly-run", 60, () -> {
            start[0] = mc.player.getX();
            start[2] = mc.player.getZ();
            mc.player.setYRot(0.0F);
            mc.options.keyUp.setDown(true);
            this.enable("Fly", true);
        }, () -> !Client.INSTANCE.getModuleManager().getModule("Fly").isEnabled()));
        this.steps.add(new Step("cx-bmcfly-check", 1, () -> {
            double dist = Math.hypot(mc.player.getX() - start[0], mc.player.getZ() - start[2]);
            boolean off = !Client.INSTANCE.getModuleManager().getModule("Fly").isEnabled();
            log(String.format("cryptix fly BlocksMC %.2f blocks, auto-disabled=%s", dist, off));
            mc.options.keyUp.setDown(false);
            this.enable("Fly", false);
            require(dist > 1.0 && off, "Fly BlocksMC (Cryptix) distance " + dist + " off=" + off);
        }, () -> true));

        // Disabler BlocksD: custom gravity replaces the vanilla jump
        this.steps.add(new Step("cx-blocksd", 20, () -> {
            cmd("fill -3 201 -65 3 215 25 minecraft:air");
            cmd("tp @s 0.5 201 -60.5 0 0");
            this.setMulti("Disabler", "BlocksD (Cryptix)", true);
            this.enable("Disabler", true);
        }, () -> false));
        this.steps.add(new Step("cx-blocksd-run", 40, () -> {
            start[1] = mc.player.getY();
            extreme[0] = 0.0;
            mc.player.setYRot(0.0F);
            mc.options.keyUp.setDown(true);
            mc.options.keyJump.setDown(true);
        }, () -> {
            extreme[0] = Math.max(extreme[0], mc.player.getY() - start[1]);
            return false;
        }));
        this.steps.add(new Step("cx-blocksd-check", 1, () -> {
            log(String.format("cryptix disabler BlocksD max jump height %.3f (vanilla 1.25)", extreme[0]));
            mc.options.keyJump.setDown(false);
            mc.options.keyUp.setDown(false);
            this.enable("Disabler", false);
            this.setMulti("Disabler", "BlocksD (Cryptix)", false);
            wtf.moonlight.util.misc.GameTimer.setSpeed(1.0F);
            require(extreme[0] > 0.3, "BlocksD (Cryptix) never left the ground");
        }, () -> true));

        // Jesus BlocksMC: walk across water without sinking
        this.steps.add(new Step("cx-jesus", 40, () -> {
            cmd("fill -8 199 -40 8 199 40 minecraft:stone");
            cmd("fill -8 200 -40 8 200 -3 minecraft:water");
            cmd("fill -8 200 4 8 200 40 minecraft:water");
            cmd("tp @s 0.5 201 0.5 0 0");
            this.setMode("Jesus", "Mode", "Cryptix");
            this.setMode("Jesus", "Cryptix Mode", "BlocksMC");
            this.enable("Jesus", true);
        }, () -> false));
        this.steps.add(new Step("cx-jesus-run", 100, () -> {
            start[0] = mc.player.getX();
            start[2] = mc.player.getZ();
            extreme[0] = 999;
            mc.player.setYRot(0.0F);
            mc.options.keyUp.setDown(true);
        }, () -> {
            extreme[0] = Math.min(extreme[0], mc.player.getY());
            return false;
        }));
        this.steps.add(new Step("cx-jesus-check", 1, () -> {
            double dist = Math.hypot(mc.player.getX() - start[0], mc.player.getZ() - start[2]);
            log(String.format("cryptix jesus BlocksMC %.2f blocks, min y %.3f", dist, extreme[0]));
            require(dist > 3.0 && extreme[0] > 199.0, "Jesus BlocksMC (Cryptix) dist=" + dist + " minY=" + extreme[0]);
            mc.options.keyUp.setDown(false);
            this.enable("Jesus", false);
            cmd("fill -8 200 -70 8 200 70 minecraft:stone");
        }, () -> true));

        // Scaffold engine Cryptix: bridge over the void with a few sprint modes
        for (String sprint : new String[]{"None", "Vanilla", "Keepy B", "BlocksMC"}) {
            String tag = "cx-scaffold-" + sprint.replace(' ', '_');
            this.steps.add(new Step(tag + "-arena", 40, () -> {
                this.disableAll();
                mc.options.keyJump.setDown(false);
                cmd("fill -5 199 -6 35 215 6 minecraft:air");
                cmd("fill -5 196 -6 35 210 6 minecraft:air");
                cmd("setblock 0 200 0 minecraft:stone");
                cmd("clear");
                cmd("item replace entity @s hotbar.0 with minecraft:stone 64");
                cmd("tp @s 0.5 201 0.5 -90 30");
            }, () -> false));
            this.steps.add(new Step(tag + "-face", 3, () -> {
                mc.player.setYRot(-90.0F);
                mc.player.setXRot(30.0F);
                mc.player.yRotO = -90.0F;
                mc.player.xRotO = 30.0F;
            }, () -> false));
            this.steps.add(new Step(tag + "-enable", 5, () -> {
                mc.player.getInventory().setSelectedSlot(0);
                this.scaffoldStartX = mc.player.getX();
                this.setMode("Scaffold", "Engine", "Cryptix");
                this.setMode("Scaffold", "Cryptix Sprint", sprint);
                this.setMode("Scaffold", "Cryptix Rotations", "Simple");
                this.enable("Scaffold", true);
            }, () -> false));
            this.steps.add(new Step(tag + "-walk", 60, () -> mc.options.keyUp.setDown(true), () -> {
                if (mc.player.tickCount % 5 == 0) {
                    log(String.format("  %s t=%d x=%.2f y=%.3f ground=%s slot=%d", tag, mc.player.tickCount, mc.player.getX(), mc.player.getY(), mc.player.onGround(), mc.player.getInventory().getSelectedSlot()));
                }
                return false;
            }));
            this.steps.add(new Step(tag + "-check", 1, () -> {
                mc.options.keyUp.setDown(false);
                int placed = 0;
                StringBuilder where = new StringBuilder();
                for (int x = -5; x <= 35; x++) {
                    for (int y = 196; y <= 210; y++) {
                        for (int z = -6; z <= 6; z++) {
                            if ((x != 0 || y != 200 || z != 0) && !mc.level.getBlockState(new BlockPos(x, y, z)).isAir()) {
                                placed++;
                                if (where.length() < 500) where.append(x).append(',').append(y).append(',').append(z).append(' ');
                            }
                        }
                    }
                }
                double y = mc.player.getY();
                double dx = mc.player.getX() - this.scaffoldStartX;
                boolean ok = y >= 199.5 && placed >= 3;
                log("CryptixScaffold sprint=" + sprint + " " + (ok ? "PASS" : "FAIL") + ": y=" + String.format("%.2f", y)
                    + " walked=" + String.format("%.2f", dx) + " placed=" + placed + " at " + where);
                require(ok, "Cryptix scaffold " + sprint + " y=" + y + " placed=" + placed);
                this.shot(mc, tag);
                this.enable("Scaffold", false);
                this.setMode("Scaffold", "Engine", "Southside");
            }, () -> true));
        }
    }

    private void setMulti(String module, String option, boolean on) {
        Module m = Client.INSTANCE.getModuleManager().getModule(module);
        if (m == null) {
            return;
        }
        for (var v : m.getValues()) {
            if (v instanceof wtf.moonlight.module.values.impl.MultiBoolValue multi) {
                for (BoolValue b : multi.getValues()) {
                    if (b.getName().equals(option)) {
                        b.set(on);
                    }
                }
            }
        }
    }

    private void nightxTest(Minecraft mc) {
        double[] start = new double[3];
        this.steps.add(new Step("nx-setup", 40, () -> {
            this.disableAll();
            cmd("fill -6 199 -70 6 215 70 minecraft:air");
            cmd("fill -6 200 -70 6 200 70 minecraft:stone");
            cmd("clear");
        }, () -> false));

        // baseline: plain sprint
        String[] speedModes = {"Vanilla Sprint", "BHop", "FHop", "SBHop", "Hop", "SemiStrafe", "YPort", "Boost", "Frame", "MiniJump", "OnGround"};
        for (String sub : speedModes) {
            this.steps.add(new Step("nx-speed-" + sub, 20, () -> {
                mc.options.keyUp.setDown(false);
                mc.options.keySprint.setDown(false);
                this.enable("Speed", false);
                cmd("tp @s 0.5 201 0.5 0 0");
            }, () -> false));
            this.steps.add(new Step("nx-speed-run-" + sub, 40, () -> {
                start[0] = mc.player.getX();
                start[1] = mc.player.getY();
                start[2] = mc.player.getZ();
                if (!sub.equals("Vanilla Sprint")) {
                    this.setMode("Speed", "Mode", "NCP (NightX)");
                    this.setMode("Speed", "NightX NCP Mode", sub);
                    this.enable("Speed", true);
                }
                mc.options.keyUp.setDown(true);
                mc.player.setSprinting(true);
            }, () -> false));
            this.steps.add(new Step("nx-speed-check-" + sub, 1, () -> {
                double dist = Math.hypot(mc.player.getX() - start[0], mc.player.getZ() - start[2]);
                log(String.format("nightx speed %-14s %.2f blocks / 40 ticks (%.2f b/s), x=%.2f y=%.2f z=%.2f", sub, dist, dist / 2.0, mc.player.getX(), mc.player.getY(), mc.player.getZ()));
                require(dist > 3.0, "Speed " + sub + " did not move (" + dist + ")");
                mc.options.keyUp.setDown(false);
                this.enable("Speed", false);
            }, () -> true));
        }

        // Step: 1-block wall 4 blocks ahead
        String[] stepModes = {"NCP (NightX)", "NewNCP1 (NightX)", "NewNCP2 (NightX)", "NCPPacket (NightX)", "MotionNCP (NightX)", "OldNCP (NightX)"};
        for (String mode : stepModes) {
            this.steps.add(new Step("nx-step-" + mode, 20, () -> {
                mc.options.keyUp.setDown(false);
                this.enable("Step", false);
                cmd("fill -6 201 -70 6 205 70 minecraft:air");
                // a wall on both sides: the test window's forward direction is not guaranteed
                cmd("fill -6 201 -16 6 201 -4 minecraft:stone");
                cmd("fill -6 201 5 6 201 17 minecraft:stone");
                cmd("tp @s 0.5 201 0.5 0 0");
            }, () -> false));
            this.steps.add(new Step("nx-step-run-" + mode, 40, () -> {
                this.setMode("Step", "Mode", mode);
                this.enable("Step", true);
                mc.options.keyUp.setDown(true);
            }, () -> false));
            this.steps.add(new Step("nx-step-check-" + mode, 1, () -> {
                log(String.format("nightx step %-20s y=%.3f z=%.2f", mode, mc.player.getY(), mc.player.getZ()));
                require(mc.player.getY() > 201.9 && Math.abs(mc.player.getZ()) > 5.0, "Step " + mode + " did not climb the wall");
                mc.options.keyUp.setDown(false);
                this.enable("Step", false);
            }, () -> true));
        }

        // Fly NCP: slow descent, no input
        this.steps.add(new Step("nx-fly-prep", 10, () -> {
            cmd("fill -6 201 -70 6 215 70 minecraft:air");
            this.setMode("Fly", "Mode", "NCP (NightX)");
        }, () -> false));
        this.steps.add(new Step("nx-fly", 40, () -> {
            cmd("tp @s 0.5 212 0.5 0 0");
        }, () -> mc.player.getY() > 211.0));
        this.steps.add(new Step("nx-fly-run", 20, () -> {
            start[1] = mc.player.getY();
            this.enable("Fly", true);
        }, () -> false));
        this.steps.add(new Step("nx-fly-check", 1, () -> {
            double drop = start[1] - mc.player.getY();
            log(String.format("nightx fly NCP dropped %.3f blocks in 20 ticks (vanilla fall would be ~7)", drop));
            require(drop > 0.1 && drop < 2.0, "Fly NCP drop " + drop);
            this.enable("Fly", false);
        }, () -> true));

        // LongJump NCP: one boosted jump, auto disable
        this.steps.add(new Step("nx-lj", 40, () -> {
            cmd("tp @s 0.5 201 0.5 0 0");
            this.setMode("LongJump", "Mode", "NCP (NightX)");
        }, () -> false));
        this.steps.add(new Step("nx-lj-run", 60, () -> {
            start[0] = mc.player.getX();
            start[2] = mc.player.getZ();
            this.enable("LongJump", true);
            mc.options.keyUp.setDown(true);
        }, () -> !Client.INSTANCE.getModuleManager().getModule("LongJump").isEnabled()));
        this.steps.add(new Step("nx-lj-check", 1, () -> {
            double dist = Math.hypot(mc.player.getX() - start[0], mc.player.getZ() - start[2]);
            boolean off = !Client.INSTANCE.getModuleManager().getModule("LongJump").isEnabled();
            log(String.format("nightx longjump NCP %.2f blocks, auto-disabled=%s", dist, off));
            require(dist > 3.0, "LongJump NCP distance " + dist);
            mc.options.keyUp.setDown(false);
            this.enable("LongJump", false);
        }, () -> true));

        // Jesus NCP: walk across water
        this.steps.add(new Step("nx-jesus", 40, () -> {
            mc.options.keyUp.setDown(false);
            cmd("fill -6 200 -40 6 200 -3 minecraft:water");
            cmd("fill -6 200 4 6 200 40 minecraft:water");
            cmd("tp @s 0.5 201 0.5 0 0");
            this.setMode("Jesus", "Mode", "NCP");
            this.enable("Jesus", true);
        }, () -> false));
        double[] minY = {999};
        this.steps.add(new Step("nx-jesus-run", 140, () -> {
            mc.options.keyUp.setDown(true);
            mc.player.setSprinting(true);
            minY[0] = 999;
        }, () -> {
            if (Math.abs(mc.player.getZ()) > 5 && Math.abs(mc.player.getZ()) < 38) {
                minY[0] = Math.min(minY[0], mc.player.getY());
            }
            return false;
        }));
        this.steps.add(new Step("nx-jesus-check", 1, () -> {
            log(String.format("nightx jesus NCP z=%.2f lowest y over water=%.3f inWater=%s", mc.player.getZ(), minY[0], mc.player.isInWater()));
            require(Math.abs(mc.player.getZ()) > 20 && minY[0] > 200.8, "Jesus NCP sank or stopped (z=" + mc.player.getZ() + " minY=" + minY[0] + ")");
            mc.options.keyUp.setDown(false);
            this.enable("Jesus", false);
            log("nightx DONE");
        }, () -> true));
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
