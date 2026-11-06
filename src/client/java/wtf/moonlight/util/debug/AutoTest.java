package wtf.moonlight.util.debug;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import wtf.moonlight.Client;
import wtf.moonlight.gui.main.MainMenu;
import wtf.moonlight.module.Module;

/**
 * Development smoke test (environment variable {@code EDMOONLIGHT_AUTOTEST}): from the main menu it opens or creates the
 * creative world "edtest", spawns a few entities, switches on visual modules, opens the ClickGUI and takes a screenshot
 * after each step (screenshots/autotest-N.png), then quits. Each step's errors are logged, not thrown.
 */
public final class AutoTest {
    private static final String WORLD = "edtest2";
    private final List<Step> steps = new ArrayList<>();
    private int index;
    private long stepStart;
    private boolean started;
    private int current;

    private record Step(String name, long delayMs, Runnable action) {
    }

    public AutoTest() {
        Minecraft mc = Minecraft.getInstance();
        String size = System.getenv("EDMOONLIGHT_AUTOTEST_SIZE");
        if (size != null) {
            String[] wh = size.split("x");
            this.steps.add(new Step("resize", 500L, () -> mc.getWindow().setWindowed(Integer.parseInt(wh[0]), Integer.parseInt(wh[1]))));
        }
        if (System.getenv("EDMOONLIGHT_AUTOTEST_HELD") != null) {
            this.held(mc);
            return;
        }
        this.steps.add(new Step("menu", 6000L, this::shot));
        // out-of-world sub-screens (1.8 orbit pages)
        this.steps.add(new Step("options", 500L, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(new MainMenu(), mc.options, false))));
        this.steps.add(new Step("options-shot", 2500L, this::shot));
        this.steps.add(new Step("video", 500L, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.options.VideoSettingsScreen(mc.gui.screen(), mc, mc.options))));
        this.steps.add(new Step("video-shot", 2500L, this::shot));
        this.steps.add(new Step("language", 500L, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.options.LanguageSelectScreen(mc.gui.screen(), mc.options, mc.getLanguageManager()))));
        this.steps.add(new Step("language-shot", 2500L, this::shot));
        this.steps.add(new Step("keybinds", 500L, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(mc.gui.screen(), mc.options))));
        this.steps.add(new Step("keybinds-shot", 2500L, this::shot));
        this.steps.add(new Step("create-world", 500L, () -> net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.openFresh(mc, () -> mc.gui.setScreen(new MainMenu()))));
        this.steps.add(new Step("create-world-shot", 3500L, this::shot));
        this.steps.add(new Step("multiplayer", 500L, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(new MainMenu()))));
        this.steps.add(new Step("multiplayer-shot", 2500L, this::shot));
        this.steps.add(new Step("singleplayer", 500L, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(new MainMenu()))));
        this.steps.add(new Step("singleplayer-shot", 2500L, this::shot));
        this.steps.add(new Step("join", 500L, () -> {
            // same field of view as the 1.8 reference install (options.txt fov 94)
            mc.options.fov().set(94);
            if (mc.getLevelSource().levelExists(WORLD)) {
                mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.gui.setScreen(new MainMenu()));
            } else {
                LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE,
                        new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(20261029L, true, false),
                        AutoTest::flatWorld, new MainMenu());
            }
        }));
        this.steps.add(new Step("world", 25000L, this::shot));
        this.steps.add(new Step("tp", 500L, () -> command("tp @s 0.5 200 0.5 0 0")));
        this.steps.add(new Step("spawn", 3000L, () -> {
            command("fill -6 199 -6 6 199 10 minecraft:stone");
            command("tp @s 0.5 200 0.5 0 0");
            command("time set 1000");
            command("weather clear");
            command("fill -6 199 -6 6 199 10 minecraft:stone");
            command("summon zombie 1 200 2.6 {NoAI:1b,Rotation:[180f,0f],Health:1000f,attributes:[{id:\"minecraft:max_health\",base:1000}],equipment:{head:{id:\"minecraft:leather_helmet\",count:1}}}");
            command("summon zombie -1 200 5.5 {NoAI:1b,Rotation:[180f,0f],Health:1000f,attributes:[{id:\"minecraft:max_health\",base:1000}],equipment:{head:{id:\"minecraft:leather_helmet\",count:1}}}");
            command("summon zombie 1.5 200 -3.5 {NoAI:1b,Rotation:[0f,0f],Health:1000f,attributes:[{id:\"minecraft:max_health\",base:1000}],equipment:{head:{id:\"minecraft:leather_helmet\",count:1}}}");
            command("summon item 0.5 200 -2.5 {Item:{id:\"minecraft:diamond\",count:1}}");
            command("summon item 0.5 200 2.5 {Item:{id:\"minecraft:diamond\",count:1}}");
            command("give @s diamond_sword");
        }));
        this.steps.add(new Step("bots", 500L, () -> {
            // client-side fake players: PlayerList / NameTags / GlowESP / Chams / TargetHUD need players
            int id = -4200;
            for (double[] p : new double[][]{{2.5, 200, 5.5}, {-2.5, 200, 7.5}}) {
                net.minecraft.client.player.RemotePlayer bot = new net.minecraft.client.player.RemotePlayer(mc.level,
                        new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(("EdBot" + id).getBytes()), "EdBot" + (-id - 4199)));
                bot.setId(id--);
                bot.snapTo(p[0], p[1], p[2], 180.0F, 0.0F);
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
                mc.level.addEntity(bot);
            }
        }));
        this.steps.add(new Step("entities", 3000L, this::shot));
        this.steps.add(new Step("modules", 500L, () -> {
            for (String name : new String[]{"ESP2D", "Chams", "NameTags", "GlowESP", "ItemPhysic", "Animations"}) {
                enable(name);
            }
        }));
        this.steps.add(new Step("visuals", 3000L, () -> {
            this.shot();
            if (mc.level != null) for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) Client.LOGGER.info("[AutoTest] entity {} at {}", e.getType().toShortString(), e.position());
        }));
        this.steps.add(new Step("no-anim", 500L, () -> disable("Animations")));
        this.steps.add(new Step("vanilla-hand", 2000L, this::shot));
        this.steps.add(new Step("third-person", 500L, () -> {
            enable("Animations");
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        }));
        this.steps.add(new Step("third-shot", 2000L, this::shot));
        this.steps.add(new Step("first-person", 500L, () -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON)));
        this.steps.add(new Step("aura", 500L, () -> {
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
                if (module.getName().equals("KillAura")) {
                    for (wtf.moonlight.module.values.Value v : module.getValues()) {
                        if (v instanceof wtf.moonlight.module.values.impl.MultiBoolValue m && v.getName().equals("Targets")) m.set("Mobs", true);
                    }
                }
            }
            enable("KillAura");
        }));
        for (String name : new String[]{"TargetESP", "JumpCircles", "Particles", "FireFlies", "DashTrail", "LineGlyphs", "Health", "HitParticles", "HitBubbles", "DamageParticles", "ItemESP", "TargetHUD", "ChinaHat", "Atmosphere", "MotionBlur", "Breadcrumbs", "EnchantGlint"}) {
            this.steps.add(new Step("fx-" + name, 500L, () -> {
                enable(name);
                if (mc.player != null && mc.player.onGround()) mc.player.jumpFromGround();
            }));
            this.steps.add(new Step("fx-" + name + "-shot", 2500L, this::shot));
            this.steps.add(new Step("fx-" + name + "-off", 300L, () -> disable(name)));
        }
        this.steps.add(new Step("aura-off", 500L, () -> disable("KillAura")));
        // Scaffold (user's config): run off the platform edge with W + sprint, third person to see the head
        this.steps.add(new Step("scaffold-setup", 500L, () -> {
            command("give @s stone 128");
            command("tp @s 0.5 200 -4.5 180 30");
        }));
        this.steps.add(new Step("scaffold-start", 1500L, () -> {
            mc.player.getInventory().setSelectedSlot(0);
            enable("Scaffold");
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            mc.options.keyUp.setDown(true);
            mc.options.keySprint.setDown(true);
            this.trace = true;
        }));
        this.steps.add(new Step("scaffold-mid-shot", 1500L, this::shot));
        this.steps.add(new Step("scaffold-end", 2500L, () -> {
            this.shot();
            int placed = 0;
            for (int z = -60; z < -6; z++) for (int x = -2; x <= 2; x++) for (int y = 195; y <= 201; y++)
                if (!mc.level.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).isAir()) placed++;
            Client.LOGGER.info("[AutoTest] scaffold result pos={} placed={}", mc.player.position(), placed);
            this.trace = false;
            mc.options.keyUp.setDown(false);
            mc.options.keySprint.setDown(false);
            disable("Scaffold");
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }));
        this.steps.add(new Step("inventory", 500L, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player))));
        this.steps.add(new Step("inventory-shot", 2000L, this::shot));
        this.steps.add(new Step("inventory-close", 300L, () -> mc.gui.setScreen(null)));
        this.steps.add(new Step("pause", 500L, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true))));
        this.steps.add(new Step("pause-shot", 2000L, this::shot));
        this.steps.add(new Step("pause-close", 300L, () -> mc.gui.setScreen(null)));
        this.steps.add(new Step("chat", 500L, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen(".help", false))));
        this.steps.add(new Step("chat-shot", 1500L, this::shot));
        this.steps.add(new Step("chat-send", 500L, () -> {
            if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen chat) {
                chat.handleChatInput(".help", true);
            }
            mc.gui.setScreen(null);
        }));
        this.steps.add(new Step("chat-result", 1500L, this::shot));
        this.steps.add(new Step("clickgui", 500L, () -> enable("ClickGUI")));
        this.steps.add(new Step("clickgui-shot", 3000L, this::shot));
        this.steps.add(new Step("close", 500L, () -> mc.gui.setScreen(null)));
        this.steps.add(new Step("quit", 3000L, () -> {
            this.shot();
            mc.stop();
        }));
    }

    // Vanilla reference for the 1.8 client's ModernHeld (_tmp/crossver/agent "held"): same items, poses and camera
    private void held(Minecraft mc) {
        this.steps.add(new Step("join", 6000L, () -> {
            mc.options.fov().set(70);
            if (mc.getLevelSource().levelExists(WORLD)) {
                mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.gui.setScreen(new MainMenu()));
            } else {
                LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE,
                        new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(20261029L, true, false),
                        AutoTest::flatWorld, new MainMenu());
            }
        }));
        this.steps.add(new Step("world", 25000L, () -> {
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
                if (module.isEnabled() && !module.getName().equals("ClickGUI") && !module.getName().equals("Interface")) module.setEnabled(false);
            }
            command("gamemode survival");
            command("time set noon");
            command("fill -4 99 -4 12 106 12 minecraft:air");
            command("fill -4 99 -4 12 99 12 minecraft:stone");
            command("tp @s 4.5 100 4.5 0 0");
            command("clear");
            command("item replace entity @s hotbar.0 with minecraft:shield");
            command("item replace entity @s hotbar.1 with minecraft:diamond_spear");
            command("item replace entity @s hotbar.2 with minecraft:mace");
            command("item replace entity @s hotbar.3 with minecraft:trident");
        }));
        this.pose(mc, "shield1p", 0, net.minecraft.client.CameraType.FIRST_PERSON, false);
        this.pose(mc, "shield1p-block", 0, net.minecraft.client.CameraType.FIRST_PERSON, true);
        this.pose(mc, "shield3p", 0, net.minecraft.client.CameraType.THIRD_PERSON_FRONT, false);
        this.pose(mc, "shield3p-block", 0, net.minecraft.client.CameraType.THIRD_PERSON_FRONT, true);
        this.pose(mc, "spear1p", 1, net.minecraft.client.CameraType.FIRST_PERSON, false);
        this.pose(mc, "spear3p", 1, net.minecraft.client.CameraType.THIRD_PERSON_FRONT, false);
        this.pose(mc, "mace1p", 2, net.minecraft.client.CameraType.FIRST_PERSON, false);
        this.pose(mc, "mace3p", 2, net.minecraft.client.CameraType.THIRD_PERSON_FRONT, false);
        this.pose(mc, "trident1p", 3, net.minecraft.client.CameraType.FIRST_PERSON, false);
        this.steps.add(new Step("quit", 1000L, mc::stop));
    }

    private void pose(Minecraft mc, String name, int slot, net.minecraft.client.CameraType camera, boolean use) {
        this.steps.add(new Step("pose-" + name, 600L, () -> {
            mc.player.getInventory().setSelectedSlot(slot);
            mc.options.setCameraType(camera);
            mc.player.setYRot(0.0F);
            mc.player.setXRot(0.0F);
            if (mc.gui.hud.isHidden()) {
                mc.gui.hud.toggle();
            }
            mc.options.keyUse.setDown(use);
        }));
        this.steps.add(new Step("held-" + name, 1500L, this::shot));
        this.steps.add(new Step("rel-" + name, 200L, () -> mc.options.keyUse.setDown(false)));
    }

    private int joinIndex() {
        for (int i = 0; i < this.steps.size(); i++) {
            if (this.steps.get(i).name.equals("join")) {
                return i;
            }
        }
        return 0;
    }

    private static void command(String command) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.connection.sendCommand(command);
        }
    }

    private static void enable(String name) {
        for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            if (module.getName().equalsIgnoreCase(name)) {
                if (!module.isEnabled()) {
                    module.setEnabled(true);
                }
                Client.LOGGER.info("[AutoTest] enabled {}", name);
                return;
            }
        }
        Client.LOGGER.warn("[AutoTest] no module {}", name);
    }

    private static void disable(String name) {
        for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            if (module.getName().equalsIgnoreCase(name) && module.isEnabled()) {
                module.setEnabled(false);
            }
        }
    }

    private void shot() {
        Minecraft mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, "autotest-" + this.current + "-" + this.steps.get(this.current).name + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {
        });
    }

    /** Called once per frame. */
    private boolean trace;
    private int lastTraceTick = -1;

    private void trace() {
        Minecraft mc = Minecraft.getInstance();
        if (!this.trace || mc.player == null || mc.player.tickCount == this.lastTraceTick) return;
        this.lastTraceTick = mc.player.tickCount;
        float[] rot = wtf.moonlight.util.player.RotationUtil.currentRotation;
        String note = "";
        try {
            java.lang.reflect.Field f = wtf.moonlight.module.impl.movement.Scaffold.class.getDeclaredField("placeNote");
            f.setAccessible(true);
            note = String.valueOf(f.get(Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.Scaffold.class)));
        } catch (Throwable ignored) {
        }
        Client.LOGGER.info("[AutoTest] trace note={} head={},{} hit={}", note, mc.player.yHeadRot, mc.player.ed().rotationPitchHead, mc.hitResult == null ? "null" : mc.hitResult.getLocation());
        Client.LOGGER.info("[AutoTest] trace t={} pos={} yRot={} rot={} corr={} move={} zza={} xxa={} dm={} ground={} sprint={}",
                mc.player.tickCount, mc.player.position(), mc.player.getYRot(), rot == null ? "null" : rot[0] + "," + rot[1],
                wtf.moonlight.util.player.RotationUtil.currentCorrection, mc.player.input.getMoveVector(), mc.player.zza, mc.player.xxa,
                mc.player.getDeltaMovement(), mc.player.onGround(), mc.player.isSprinting());
        Client.LOGGER.info("[AutoTest] trace speed={} attr={} crouch={} shift={} fly={} use={} input={} timer={}",
                mc.player.getSpeed(), mc.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED),
                mc.player.isCrouching(), mc.player.isShiftKeyDown(), mc.player.getAbilities().flying, mc.player.isUsingItem(),
                mc.player.input.keyPresses, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
    }

    public void frame() {
        this.trace();
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (!this.started) {
            if (!(mc.gui.screen() instanceof MainMenu)) {
                return;
            }
            this.started = true;
            this.stepStart = now;
        }
        if (this.index >= this.steps.size()) {
            return;
        }
        Step step = this.steps.get(this.index);
        // the world steps wait for a loaded level
        if (this.index > this.joinIndex() && (mc.level == null || mc.player == null) && !step.name.equals("quit")) {
            this.stepStart = now;
            return;
        }
        if (now - this.stepStart < step.delayMs) {
            return;
        }
        Client.LOGGER.info("[AutoTest] step {} {}", this.index, step.name);
        // advance first: actions like opening a world render frames themselves (re-entrant frame() calls)
        int current = this.index;
        this.index++;
        this.stepStart = now;
        try {
            this.current = current;
            step.action.run();
        } catch (Throwable t) {
            Client.LOGGER.error("[AutoTest] step {} failed", step.name, t);
        }
    }

    /** 26.2 removed WorldPresets.createFlatWorldDimensions: the flat preset's dimensions. */
    private static net.minecraft.world.level.levelgen.WorldDimensions flatWorld(net.minecraft.core.HolderLookup.Provider registries) {
        return registries.lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
    }
}
