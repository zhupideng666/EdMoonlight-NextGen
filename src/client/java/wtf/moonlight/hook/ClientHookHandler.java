package wtf.moonlight.hook;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.util.render.engine.BlurEngine;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.engine.Projection;
import wtf.moonlight.util.render.engine.RenderContext;

/** The client's answers to {@link Hooks}, plus the per-frame render context around Render2D/Render3D handlers. */
public final class ClientHookHandler implements HookHandler {
    private GuiGraphicsExtractor previous;

    @Override
    public void onGameLoaded() {
        Client.INSTANCE.init();
        // 1.8: Minecraft.startGame played the splash right after the client initialised
        wtf.moonlight.gui.SplashScreen.drawScreen();
    }

    @Override
    public void onGameStop() {
        Client.INSTANCE.onStop();
    }

    @Override
    public void wirePacket(net.minecraft.network.protocol.Packet<?> packet) {
        // 1.8 NetworkManager.dispatchPacket: block-rate estimate, ArmorBreaker server model, Scaffold's Grim place checks
        wtf.moonlight.component.BlockRateComponent.onWire(packet);
        wtf.moonlight.module.impl.combat.ArmorBreakerServerModel.onWire(packet);
        wtf.moonlight.component.GrimPlaceComponent.onWire(packet);
    }

    @Override
    public float[] motionRotation(float yaw, float pitch) {
        // 1.8 EntityPlayerSP.onUpdateWalkingPlayer
        float[] current = wtf.moonlight.util.player.RotationUtil.currentRotation;
        if (current != null) {
            wtf.moonlight.util.player.RotationUtil.previousRotation = current;
            return new float[]{current[0], current[1]};
        }
        float[] own = new float[]{yaw, pitch};
        wtf.moonlight.util.player.RotationUtil.previousRotation = own;
        return own;
    }

    @Override
    public void beforeGuiDraw() {
        if (Client.INSTANCE.getModuleManager() != null) {
            Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.MotionBlur.class).apply();
        }
        BlurEngine.renderUnlessSplit();
    }

    private static wtf.moonlight.module.impl.visual.GlowESP glowEsp() {
        return Client.INSTANCE.getModuleManager() == null ? null : Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.GlowESP.class);
    }

    @Override
    public int entityOutlineColor(net.minecraft.world.entity.Entity entity, int vanilla) {
        wtf.moonlight.module.impl.visual.GlowESP glow = glowEsp();
        return glow == null ? vanilla : glow.outlineColor(entity, vanilla);
    }

    @Override
    public boolean customEntityOutline() {
        wtf.moonlight.module.impl.visual.GlowESP glow = glowEsp();
        return glow != null && glow.customOutline();
    }

    @Override
    public void renderEntityOutline(com.mojang.blaze3d.pipeline.RenderTarget outlineTarget) {
        wtf.moonlight.module.impl.visual.GlowESP glow = glowEsp();
        if (glow != null) {
            glow.renderOutline(outlineTarget);
        }
    }

    @Override
    public net.minecraft.client.renderer.SubmitNodeCollector entityCollector(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, net.minecraft.client.renderer.SubmitNodeCollector collector) {
        return wtf.moonlight.module.impl.visual.xylitol.XylitolChams.collector(state, collector);
    }

    @Override
    public boolean submitEntityModel(net.minecraft.client.model.EntityModel<?> model, net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack,
                                     net.minecraft.client.renderer.SubmitNodeCollector collector, net.minecraft.client.renderer.rendertype.RenderType renderType, int light, int overlay, int tint) {
        wtf.moonlight.module.impl.visual.Chams chams = Client.INSTANCE.getModuleManager() == null ? null : Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Chams.class);
        if (chams == null) {
            return false;
        }
        return chams.submitModel(model, state, poseStack, collector, light, overlay, renderType)
            || wtf.moonlight.module.impl.visual.xylitol.XylitolChams.submitModel(model, state, poseStack, collector, light, overlay, renderType);
    }

    @Override
    public int framerateLimit(int vanilla, int userLimit, boolean menu) {
        if (menu) {
            // 菜单是全屏着色器夜空：不超过用户帧率上限，低端机压到 60
            int menuCap = wtf.moonlight.util.misc.Platform.isLowEnd() ? 60 : 144;
            return wtf.moonlight.module.impl.performance.FPSReducer.limit(Math.min(userLimit, menuCap));
        }
        return wtf.moonlight.module.impl.performance.FPSReducer.limit(vanilla);
    }

    @Override
    public boolean cullEntity(net.minecraft.world.entity.Entity entity, double camX, double camY, double camZ) {
        return wtf.moonlight.module.impl.performance.EntityCulling.cull(entity, camX, camY, camZ);
    }

    @Override
    public boolean cullBlockEntity(net.minecraft.world.level.block.entity.BlockEntity blockEntity, double distanceSq) {
        return wtf.moonlight.module.impl.performance.EntityCulling.cull(blockEntity, distanceSq);
    }

    @Override
    public boolean doRender(String what) {
        return Client.INSTANCE.getModuleManager() == null || wtf.moonlight.module.impl.visual.NoRender.doRender(what);
    }

    @Override
    public boolean renderFirstPersonItem(net.minecraft.client.player.AbstractClientPlayer player, net.minecraft.world.item.ItemStack stack, float partialTicks,
                                         float equipProgress, float handHeight, float swingProgress, com.mojang.blaze3d.vertex.PoseStack poseStack,
                                         net.minecraft.client.renderer.SubmitNodeCollector collector, int light) {
        return Client.INSTANCE.getModuleManager() != null && Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class)
            .renderFirstPerson(player, stack, partialTicks, equipProgress, handHeight, swingProgress, poseStack, collector, light);
    }

    @Override
    public boolean submitItemEntity(net.minecraft.client.renderer.entity.state.ItemEntityRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack,
                                    net.minecraft.client.renderer.SubmitNodeCollector collector) {
        if (Client.INSTANCE.getModuleManager() == null) {
            return false;
        }
        wtf.moonlight.module.impl.visual.ItemPhysic physic = wtf.moonlight.module.impl.visual.ItemPhysic.active();
        return physic != null && physic.submit(state, poseStack, collector);
    }

    @Override
    public boolean keepItemRotation() {
        return Client.INSTANCE.getModuleManager() != null && wtf.moonlight.module.impl.visual.ItemPhysic.active() != null;
    }

    @Override
    public int swingDuration(net.minecraft.world.entity.LivingEntity entity, int vanilla) {
        if (Client.INSTANCE.getModuleManager() == null) {
            return vanilla;
        }
        wtf.moonlight.module.impl.visual.Animations animations = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class);
        // 1.8 EntityLivingBase.getArmSwingAnimationEnd: always scaled by the slider and the game timer speed
        int end = (int)(vanilla * (-animations.swingSpeed.getValue() / 100.0F + 1.0F));
        return (int)(end * wtf.moonlight.util.misc.GameTimer.getSpeed());
    }

    private static boolean hideScaffoldUseAnim() {
        wtf.moonlight.module.impl.movement.Scaffold scaffold = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.Scaffold.class);
        return scaffold.isEnabled() && !scaffold.isSwingAddonEnabled();
    }

    @Override
    public boolean hidePlaceSwing() {
        return Client.INSTANCE.getModuleManager() != null && hideScaffoldUseAnim();
    }

    @Override
    public boolean noUseAnim() {
        return Client.INSTANCE.getModuleManager() != null
            && (Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class).noUseAnim.get() || hideScaffoldUseAnim());
    }

    @Override
    public float timerSpeed() {
        return wtf.moonlight.util.misc.GameTimer.getSpeed();
    }

    private static wtf.moonlight.module.impl.visual.Animations animations() {
        return Client.INSTANCE.getModuleManager() == null ? null : Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class);
    }

    @Override
    public boolean forceBlocking(net.minecraft.world.entity.Avatar avatar, net.minecraft.world.item.ItemStack stack) {
        if (Client.INSTANCE.getModuleManager() == null || avatar != net.minecraft.client.Minecraft.getInstance().player) {
            return false;
        }
        wtf.moonlight.module.impl.combat.KillAura aura = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
        // 1.8 ModelBiped / LayerHeldItem: KillAura's blocking display on the local player
        return aura.isHoldingSword() && aura.renderBlocking;
    }

    @Override
    public boolean oldBlockingPose() {
        wtf.moonlight.module.impl.visual.Animations a = animations();
        return a != null && a.thirdPersonBlocking.get();
    }

    @Override
    public boolean oldBlockingItem(net.minecraft.world.item.ItemStack stack) {
        wtf.moonlight.module.impl.visual.Animations a = animations();
        return a != null && a.thirdPersonBlocking.get() && wtf.moonlight.util.player.InventoryUtil.isSword(stack);
    }

    @Override
    public net.minecraft.client.renderer.SubmitNodeCollector armorCollector(net.minecraft.client.renderer.entity.state.HumanoidRenderState state, net.minecraft.client.renderer.SubmitNodeCollector collector) {
        wtf.moonlight.module.impl.visual.Animations a = animations();
        if (a == null || !a.redArmor.get() || !state.hasRedOverlay) {
            return collector;
        }
        return new wtf.moonlight.util.render.entity.RedArmorCollector(collector);
    }

    @Override
    public boolean oldHearts() {
        wtf.moonlight.module.impl.visual.Animations a = animations();
        return a != null && a.oldHearts.get();
    }

    @Override
    public boolean auraBlockSlow() {
        if (Client.INSTANCE.getModuleManager() == null) {
            return false;
        }
        wtf.moonlight.module.impl.combat.KillAura aura = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
        return aura.isEnabled() && aura.target != null && aura.slow.get() && aura.shouldBlock() && aura.isBlocking;
    }

    @Override
    public boolean hideContainerScreen(net.minecraft.client.gui.screens.Screen screen) {
        if (Client.INSTANCE.getModuleManager() == null) {
            return false;
        }
        wtf.moonlight.module.impl.player.ChestStealer module = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.ChestStealer.class);
        if (module.canSteal()) {
            if (module.silent.get()) {
                module.stealing = true;
                net.minecraft.client.Minecraft.getInstance().mouseHandler.grabMouse();
                return true;
            }
            if (module.freeLook.get()) {
                net.minecraft.client.Minecraft.getInstance().mouseHandler.grabMouse();
            }
        }
        return false;
    }

    @Override
    public void containerButton(int id) {
        if (Client.INSTANCE.getModuleManager() == null) {
            return;
        }
        Class<? extends wtf.moonlight.module.Module> type = switch (id) {
            case 1001 -> wtf.moonlight.module.impl.combat.KillAura.class;
            case 1002 -> wtf.moonlight.module.impl.player.InvManager.class;
            case 1003 -> wtf.moonlight.module.impl.player.ChestStealer.class;
            default -> null;
        };
        if (type != null) {
            wtf.moonlight.module.Module module = Client.INSTANCE.getModuleManager().getModule(type);
            if (module.isEnabled()) {
                module.toggle();
            }
        }
    }

    private static final wtf.moonlight.util.debug.AutoTest AUTO_TEST = System.getenv("EDMOONLIGHT_AUTOTEST") != null ? new wtf.moonlight.util.debug.AutoTest() : null;
    private static final boolean AUTO_SHOT = System.getenv("EDMOONLIGHT_AUTOSHOT") != null;
    private long lastShot;
    private int shotIndex;

    /** EDMOONLIGHT_AUTOSHOT: a screenshot every 8 s into screenshots/auto-N.png (testing without a visible window). */
    @Override
    public void afterFrame() {
        if (AUTO_TEST != null) {
            AUTO_TEST.frame();
        }
        if (!AUTO_SHOT) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - this.lastShot < 8000L) {
            return;
        }
        this.lastShot = now;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.client.Screenshot.grab(mc.gameDirectory, "auto-" + (this.shotIndex++ % 30) + ".png", mc.gameRenderer.mainRenderTarget(), 1, message -> {
        });
    }

    @Override
    public net.minecraft.client.gui.screens.Screen replaceScreen(net.minecraft.client.gui.screens.Screen screen) {
        if (screen instanceof net.minecraft.client.gui.screens.TitleScreen) {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            // 1.8 displayGuiScreen(MainMenu): debug overlay off, chat cleared
            mc.debugEntries.setOverlayVisible(false);
            mc.gui.hud.getChat().clearMessages(false);
            return new wtf.moonlight.gui.main.MainMenu();
        }
        return screen;
    }

    @Override
    public void screenChanged() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != null && mc.gui.screen() == null && wtf.moonlight.gui.main.MenuSky.joining()) {
            // 1.8 GuiDownloadTerrain.onGuiClosed: in the world, the next return to the menu moves the camera again
            wtf.moonlight.gui.main.MenuSky.endJoin();
        }
        wtf.moonlight.ingameime.Hooks.postDisplayScreen();
    }

    @Override
    public void fullscreenToggle(boolean before) {
        if (before) {
            wtf.moonlight.ingameime.Hooks.preToggleFullscreen();
        } else {
            wtf.moonlight.ingameime.Hooks.postToggleFullscreen();
        }
    }

    // ---------------------------------------------------------------- camera, zoom, brightness, atmosphere

    private static <T extends wtf.moonlight.module.Module> T module(Class<T> type) {
        return Client.INSTANCE.getModuleManager() == null ? null : Client.INSTANCE.getModuleManager().getModule(type);
    }

    @Override
    public void cameraUpdate(net.minecraft.world.entity.Entity entity, int view, float partialTicks) {
        wtf.moonlight.module.impl.visual.Camera camera = module(wtf.moonlight.module.impl.visual.Camera.class);
        if (camera != null) {
            camera.updateCamera(view, entity, partialTicks);
        }
    }

    @Override
    public boolean cameraThirdPerson(boolean vanillaDetached) {
        wtf.moonlight.module.impl.visual.Camera camera = module(wtf.moonlight.module.impl.visual.Camera.class);
        return camera == null ? vanillaDetached : camera.isThirdPerson(vanillaDetached);
    }

    @Override
    public boolean cameraCustomThirdPerson() {
        return module(wtf.moonlight.module.impl.visual.Camera.class) != null;
    }

    @Override
    public float cameraYaw(float yaw) {
        return module(wtf.moonlight.module.impl.visual.Camera.class) == null ? yaw : wtf.moonlight.component.CameraAnimationComponent.INSTANCE.getYaw(yaw);
    }

    @Override
    public float cameraPitch(float pitch) {
        return module(wtf.moonlight.module.impl.visual.Camera.class) == null ? pitch : wtf.moonlight.component.CameraAnimationComponent.INSTANCE.getPitch(pitch);
    }

    @Override
    public float cameraFrontView() {
        return wtf.moonlight.component.CameraAnimationComponent.INSTANCE.getFrontView();
    }

    @Override
    public float cameraDistance() {
        return wtf.moonlight.component.CameraAnimationComponent.INSTANCE.getDistance();
    }

    @Override
    public float cameraArc() {
        return wtf.moonlight.component.CameraAnimationComponent.INSTANCE.getArc();
    }

    @Override
    public boolean cameraViewClip() {
        wtf.moonlight.module.impl.visual.Camera camera = module(wtf.moonlight.module.impl.visual.Camera.class);
        return camera != null && camera.viewClip();
    }

    @Override
    public net.minecraft.world.phys.Vec3 cameraMotionOffset(net.minecraft.world.entity.Entity entity, float partialTicks) {
        wtf.moonlight.module.impl.visual.Camera camera = module(wtf.moonlight.module.impl.visual.Camera.class);
        return camera == null || !camera.isEnabled() ? net.minecraft.world.phys.Vec3.ZERO : camera.getMotionCameraOffset(entity, partialTicks);
    }

    @Override
    public boolean turnCamera(double dx, double dy) {
        // 1.8 EntityRenderer.updateCameraAndRender: free look moves the camera, not the player
        if (Client.INSTANCE.getModuleManager() != null && wtf.moonlight.component.CameraAnimationComponent.INSTANCE.isFreeLookMouse()) {
            wtf.moonlight.component.FreeLookComponent.overrideMouse((float) dx, (float) dy);
            return true;
        }
        return false;
    }

    @Override
    public double mouseSensitivityMultiplier() {
        wtf.moonlight.module.impl.visual.Zoom zoom = module(wtf.moonlight.module.impl.visual.Zoom.class);
        return zoom == null ? 1.0 : zoom.getSensitivityMultiplier();
    }

    @Override
    public boolean zoomScroll(int wheel) {
        wtf.moonlight.module.impl.visual.Zoom zoom = module(wtf.moonlight.module.impl.visual.Zoom.class);
        return zoom != null && wheel != 0 && zoom.handleScroll(wheel);
    }

    @Override
    public float fovModifierHand(float vanilla) {
        wtf.moonlight.module.impl.visual.Camera camera = module(wtf.moonlight.module.impl.visual.Camera.class);
        return camera == null ? vanilla : camera.getFovModifierHand(vanilla);
    }

    @Override
    public float zoomFov(float fov) {
        wtf.moonlight.module.impl.visual.Zoom zoom = module(wtf.moonlight.module.impl.visual.Zoom.class);
        return zoom == null ? fov : zoom.getFOVModifier(fov);
    }

    @Override
    public boolean noHurtCam() {
        wtf.moonlight.module.impl.visual.Camera camera = module(wtf.moonlight.module.impl.visual.Camera.class);
        return camera != null && camera.noHurtCam();
    }

    @Override
    public float aspectRatio(float vanilla) {
        wtf.moonlight.module.impl.visual.Camera camera = module(wtf.moonlight.module.impl.visual.Camera.class);
        return camera == null ? vanilla : camera.getAspectRatio(vanilla);
    }

    @Override
    public float fireOffset(float vanilla) {
        wtf.moonlight.module.impl.visual.Camera camera = module(wtf.moonlight.module.impl.visual.Camera.class);
        return camera == null ? vanilla : camera.getFireOffset(vanilla);
    }

    @Override
    public int entityLight(net.minecraft.world.entity.Entity entity, int vanilla) {
        wtf.moonlight.module.impl.visual.Camera camera = module(wtf.moonlight.module.impl.visual.Camera.class);
        return camera != null && entity instanceof net.minecraft.world.entity.player.Player && camera.brightPlayers()
            ? net.minecraft.util.LightCoordsUtil.FULL_BRIGHT : vanilla;
    }

    @Override
    public float gamma(float vanilla) {
        wtf.moonlight.module.impl.visual.Brightness brightness = module(wtf.moonlight.module.impl.visual.Brightness.class);
        return brightness == null ? vanilla : brightness.getGamma(vanilla);
    }

    @Override
    public int worldColor() {
        wtf.moonlight.module.impl.visual.Atmosphere atmosphere = module(wtf.moonlight.module.impl.visual.Atmosphere.class);
        return atmosphere != null && atmosphere.isWorldColor() ? atmosphere.getWorldColor() | 0xFF000000 : 0;
    }

    @Override
    public int worldFogColor() {
        wtf.moonlight.module.impl.visual.Atmosphere atmosphere = module(wtf.moonlight.module.impl.visual.Atmosphere.class);
        return atmosphere != null && atmosphere.isWorldFog() ? atmosphere.getFogColor() | 0xFF000000 : 0;
    }

    @Override
    public float worldFogStart(float vanillaFactor) {
        wtf.moonlight.module.impl.visual.Atmosphere atmosphere = module(wtf.moonlight.module.impl.visual.Atmosphere.class);
        return atmosphere == null ? vanillaFactor : atmosphere.getFogStart(vanillaFactor);
    }

    @Override
    public void modelAnimated(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, net.minecraft.client.model.EntityModel<?> model) {
        wtf.moonlight.module.impl.visual.ESP2D esp = module(wtf.moonlight.module.impl.visual.ESP2D.class);
        if (esp != null && model instanceof net.minecraft.client.model.player.PlayerModel playerModel
            && wtf.moonlight.util.render.entity.RenderStates.entity(state) instanceof net.minecraft.world.entity.player.Player player && esp.shouldDrawSkeletons()) {
            esp.addEntity(player, playerModel);
        }
    }

    @Override
    public void entityTicked(net.minecraft.world.entity.Entity entity, net.minecraft.world.phys.Vec3 previous) {
        if (entity instanceof net.minecraft.client.player.LocalPlayer player && !player.position().equals(previous)) {
            wtf.moonlight.module.impl.visual.DashTrail trail = module(wtf.moonlight.module.impl.visual.DashTrail.class);
            if (trail != null) {
                trail.onEntityMove(player, previous);
            }
        }
    }

    // ---------------------------------------------------------------- out-of-world screens (1.8 menu style)

    @Override
    public boolean screenRender(net.minecraft.client.gui.screens.Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        return wtf.moonlight.gui.main.vanilla.MenuScreens.render(screen, graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void menuJoin(boolean singleplayer, String title, String subtitle) {
        // 1.8 Minecraft.launchIntegratedServer / GuiConnecting: the title before the first loading frame
        wtf.moonlight.gui.main.JoinView.begin(title, subtitle);
        this.menuJoin(singleplayer);
    }

    @Override
    public void menuJoin(boolean singleplayer) {
        if (wtf.moonlight.gui.main.MenuSky.active()) {
            wtf.moonlight.gui.main.MenuSky.beginJoin(singleplayer);
        }
    }

    @Override
    public void screenText(net.minecraft.client.gui.screens.Screen screen, boolean begin) {
        wtf.moonlight.gui.main.vanilla.MenuScreens.screenText(screen, begin);
    }

    @Override
    public boolean screenBackground(net.minecraft.client.gui.screens.Screen screen, GuiGraphicsExtractor graphics) {
        return wtf.moonlight.gui.main.vanilla.MenuScreens.background(screen, graphics);
    }

    @Override
    public boolean widgetRender(net.minecraft.client.gui.components.AbstractWidget widget, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        return wtf.moonlight.gui.main.vanilla.MenuScreens.widget(widget, graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean guiText(GuiGraphicsExtractor graphics, net.minecraft.client.gui.Font font, net.minecraft.util.FormattedCharSequence text, int x, int y, int color) {
        return wtf.moonlight.gui.main.vanilla.MenuScreens.text(graphics, font, text, x, y, color);
    }

    @Override
    public boolean menuList(net.minecraft.client.gui.components.AbstractSelectionList<?> list) {
        return wtf.moonlight.gui.main.vanilla.MenuScreens.menuList(list);
    }

    @Override
    public void listItems(boolean begin) {
        wtf.moonlight.gui.main.vanilla.MenuScreens.listItems(begin);
    }

    @Override
    public void listSelection(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
        wtf.moonlight.gui.main.vanilla.MenuScreens.listSelection(graphics, x, y, w, h);
    }

    @Override
    public boolean screenMouseClicked(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        return wtf.moonlight.gui.main.vanilla.MenuScreens.mouseClicked(screen, event, doubleClick);
    }

    @Override
    public boolean screenMouseReleased(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.input.MouseButtonEvent event) {
        return wtf.moonlight.gui.main.vanilla.MenuScreens.mouseReleased(screen, event);
    }

    @Override
    public boolean screenMouseDragged(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        return wtf.moonlight.gui.main.vanilla.MenuScreens.mouseDragged(screen, event, dx, dy);
    }

    @Override
    public boolean screenMouseScrolled(net.minecraft.client.gui.screens.Screen screen, double x, double y, double h, double v) {
        return wtf.moonlight.gui.main.vanilla.MenuScreens.mouseScrolled(screen, x, y, h, v);
    }

    // ---------------------------------------------------------------- SilentView body

    private static wtf.moonlight.module.impl.misc.SilentView silentView(net.minecraft.world.entity.LivingEntity entity) {
        if (entity != net.minecraft.client.Minecraft.getInstance().player || !wtf.moonlight.util.player.RotationUtil.shouldRotate() || Client.INSTANCE.getModuleManager() == null) {
            return null;
        }
        wtf.moonlight.module.impl.misc.SilentView view = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.misc.SilentView.class);
        return view != null && view.isEnabled() ? view : null;
    }

    @Override
    public float bodyTurnYaw(net.minecraft.world.entity.LivingEntity entity, float yaw) {
        wtf.moonlight.module.impl.misc.SilentView view = silentView(entity);
        return view != null && view.body.get() ? wtf.moonlight.util.player.RotationUtil.currentRotation[0] : yaw;
    }

    @Override
    public float swingBodyYaw(net.minecraft.world.entity.LivingEntity entity, float yaw) {
        wtf.moonlight.module.impl.misc.SilentView view = silentView(entity);
        return view != null && view.realistic.get() ? wtf.moonlight.util.player.RotationUtil.currentRotation[0] : yaw;
    }

    @Override
    public boolean bodyLocked(net.minecraft.world.entity.LivingEntity entity) {
        wtf.moonlight.module.impl.misc.SilentView view = silentView(entity);
        return view != null && view.body.get() && !view.realistic.get();
    }

    @Override
    public boolean hideTabList() {
        return wtf.moonlight.module.impl.display.island.impl.IslandRenderer.INSTANCE.handlesTabList();
    }

    @Override
    public void onScroll(double horizontal, double vertical) {
        wtf.moonlight.util.input.Mouse.addWheel(vertical);
    }

    @Override
    public boolean renderChat(net.minecraft.client.gui.components.ChatComponent chat, GuiGraphicsExtractor graphics, int tickCount, boolean focused) {
        wtf.moonlight.module.impl.display.Chat module = Client.INSTANCE.getModuleManager() == null
            ? null
            : Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Chat.class);
        if (module == null || !module.isEnabled()) {
            return false;
        }
        GuiGraphicsExtractor prev = RenderContext.push(graphics);
        try {
            module.drawChat(chat, tickCount, focused);
        } finally {
            RenderContext.pop(prev);
        }
        return true;
    }

    @EventTarget
    @EventPriority(Integer.MIN_VALUE)
    public void beginRender2D(Render2DEvent event) {
        this.previous = RenderContext.push(event.graphics());
        Draw2D.resetFrame();
        // 1.8 blurred the framebuffer with the vanilla HUD already in it: the blur source is taken after the GUI so far is drawn
        BlurEngine.splitHere(event.graphics());
        // 1.8 GuiIngame: PostProcessing.renderShaders() right before Render2DEvent
        Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.PostProcessing.class).renderShaders();
    }

    @EventTarget
    @EventPriority(Integer.MAX_VALUE)
    public void endRender2D(Render2DEvent event) {
        RenderContext.pop(this.previous);
        this.previous = null;
    }

    @EventTarget
    @EventPriority(Integer.MIN_VALUE)
    public void beginRender3D(Render3DEvent event) {
        Projection.update(event);
        Draw3D.begin(event);
        wtf.moonlight.util.render.legacy.LegacyGL.beginWorld();
    }

    @EventTarget
    @EventPriority(Integer.MAX_VALUE)
    public void endRender3D(Render3DEvent event) {
        wtf.moonlight.util.render.legacy.LegacyGL.endWorld();
        Draw3D.flush();
    }
}
