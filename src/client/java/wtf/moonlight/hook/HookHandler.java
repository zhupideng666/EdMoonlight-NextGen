package wtf.moonlight.hook;

/**
 * Client behaviour the game source asks for directly (not through events), e.g. "should this packet be delayed".
 * Every method has a vanilla-behaviour default; the client overrides them. Add methods here when a hook
 * needs an answer from a specific module.
 */
public interface HookHandler {
    /** Called once from the Minecraft constructor after the window and options exist, before resources load. */
    default void onGameStart() {
    }

    /** Called when the first resource load finished (1.8: end of Minecraft.startGame). */
    default void onGameLoaded() {
    }

    default void onGameStop() {
    }

    /** LocalPlayer.sendPosition: rotation sent this tick (1.8 onUpdateWalkingPlayer used RotationUtil.currentRotation). */
    default float[] motionRotation(float yaw, float pitch) {
        return new float[]{yaw, pitch};
    }

    /**
     * Connection.sendPacket on the client: every packet really written to the network, in order, including
     * sendPacketNoEvent and released Blink packets (1.8 NetworkManager.dispatchPacket).
     */
    default void wirePacket(net.minecraft.network.protocol.Packet<?> packet) {
    }

    /** Right before the frame's GUI elements are drawn (GameRenderer.render); used to prepare the blur backdrop. */
    default void beforeGuiDraw() {
    }

    /**
     * Replaces the chat box drawing (1.8 GuiNewChat.drawChat); return true when the client drew it.
     * {@code focused} = chat screen open, {@code tickCount} = gui ticks used for line fading.
     */
    default boolean renderChat(net.minecraft.client.gui.components.ChatComponent chat, net.minecraft.client.gui.GuiGraphicsExtractor graphics, int tickCount, boolean focused) {
        return false;
    }

    /** Frame rate cap; {@code menu} = out-of-world screen (vanilla caps it at 60). */
    default int framerateLimit(int vanilla, int userLimit, boolean menu) {
        return vanilla;
    }

    /** true = skip rendering this entity this frame (camera position given). */
    default boolean cullEntity(net.minecraft.world.entity.Entity entity, double camX, double camY, double camZ) {
        return false;
    }

    default boolean cullBlockEntity(net.minecraft.world.level.block.entity.BlockEntity blockEntity, double distanceSq) {
        return false;
    }

    /** Outline (glowing) colour of an entity this frame; 0 = no outline. */
    default int entityOutlineColor(net.minecraft.world.entity.Entity entity, int vanilla) {
        return vanilla;
    }

    /** true = the client handles the entity outline target itself (vanilla post chain and blit are skipped). */
    default boolean customEntityOutline() {
        return false;
    }

    /** With {@link #customEntityOutline()}: the outline target holds this frame's raw entity silhouettes. */
    default void renderEntityOutline(com.mojang.blaze3d.pipeline.RenderTarget outlineTarget) {
    }

    /** Collector a living entity submits its model and layers to (wrap it to change their render types). */
    default net.minecraft.client.renderer.SubmitNodeCollector entityCollector(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, net.minecraft.client.renderer.SubmitNodeCollector collector) {
        return collector;
    }

    /** Submits a living entity's main model instead of vanilla; return true when handled. */
    default boolean submitEntityModel(net.minecraft.client.model.EntityModel<?> model, net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack,
                                      net.minecraft.client.renderer.SubmitNodeCollector collector, net.minecraft.client.renderer.rendertype.RenderType renderType, int light, int overlay, int tint) {
        return false;
    }

    /** true = the client draws the player list itself (vanilla tab list skipped). */
    default boolean hideTabList() {
        return false;
    }

    /** NoRender: false = skip the named vanilla effect (names as in the NoRender module, e.g. "Nausea"). */
    default boolean doRender(String what) {
        return true;
    }

    /**
     * Main-hand first-person item (right arm). {@code equipProgress} = 1 - lerped hand height, {@code handHeight} = raw height.
     * Return true when the client submitted the item itself.
     */
    default boolean renderFirstPersonItem(net.minecraft.client.player.AbstractClientPlayer player, net.minecraft.world.item.ItemStack stack, float partialTicks,
                                          float equipProgress, float handHeight, float swingProgress, com.mojang.blaze3d.vertex.PoseStack poseStack,
                                          net.minecraft.client.renderer.SubmitNodeCollector collector, int light) {
        return false;
    }

    /** Dropped item rendering (ItemPhysic); return true when the client submitted it. Pose is at the entity. */
    default boolean submitItemEntity(net.minecraft.client.renderer.entity.state.ItemEntityRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack,
                                     net.minecraft.client.renderer.SubmitNodeCollector collector) {
        return false;
    }

    /** true = client-side item entities keep their own rotation when the server moves them (ItemPhysic). */
    default boolean keepItemRotation() {
        return false;
    }

    /** Arm swing duration in ticks (Animations swing slowdown, timer speed). */
    default int swingDuration(net.minecraft.world.entity.LivingEntity entity, int vanilla) {
        return vanilla;
    }

    /** true = placing a block sends the swing packet without the client swing animation. */
    default boolean hidePlaceSwing() {
        return false;
    }

    /** true = using an item does not reset the hand's equip animation. */
    default boolean noUseAnim() {
        return false;
    }

    /** Game timer speed multiplier (1.8 Minecraft.timer.timerSpeed). */
    default float timerSpeed() {
        return 1.0F;
    }

    /** true = show this player's main hand as blocking (third person). */
    default boolean forceBlocking(net.minecraft.world.entity.Avatar avatar, net.minecraft.world.item.ItemStack stack) {
        return false;
    }

    /** true = 1.8 blocking arm pose (no sideways angle). */
    default boolean oldBlockingPose() {
        return false;
    }

    /** true = rotate the blocked item like 1.8 LayerHeldItem. */
    default boolean oldBlockingItem(net.minecraft.world.item.ItemStack stack) {
        return false;
    }

    /** Collector the armor layer submits to (wrap it to tint armor). */
    default net.minecraft.client.renderer.SubmitNodeCollector armorCollector(net.minecraft.client.renderer.entity.state.HumanoidRenderState state, net.minecraft.client.renderer.SubmitNodeCollector collector) {
        return collector;
    }

    /** true = health hearts without the damage blink (1.7). */
    default boolean oldHearts() {
        return false;
    }

    /** Container screen frame (1.8 GuiContainer.drawScreen head); true = draw nothing (ChestStealer silent). */
    /** KillAura Slowdown: the player is slowed while KillAura holds a block it only sent as packets. */
    default boolean auraBlockSlow() {
        return false;
    }

    default boolean hideContainerScreen(net.minecraft.client.gui.screens.Screen screen) {
        return false;
    }

    /** The client's buttons on container screens (ids 1001 – 1003 as in 1.8). */
    default void containerButton(int id) {
    }

    /** After the frame (world + GUI) was rendered, before the buffer swap. */
    default void afterFrame() {
    }

    /** Screen about to be shown (1.8 displayGuiScreen replaced GuiMainMenu with the client's MainMenu). */
    default net.minecraft.client.gui.screens.Screen replaceScreen(net.minecraft.client.gui.screens.Screen screen) {
        return screen;
    }

    /** After Minecraft.setScreen finished. */
    default void screenChanged() {
    }

    /** Around Window.toggleFullScreen. */
    default void fullscreenToggle(boolean before) {
    }

    // ---- camera (1.8 EntityRenderer.orientCamera; Camera module, FreeLook, camera animation)
    default void cameraUpdate(net.minecraft.world.entity.Entity entity, int view, float partialTicks) {
    }

    default boolean cameraThirdPerson(boolean vanillaDetached) {
        return vanillaDetached;
    }

    /** true = the client places the third person camera (1.8 orientCamera math). */
    default boolean cameraCustomThirdPerson() {
        return false;
    }

    default float cameraYaw(float yaw) {
        return yaw;
    }

    default float cameraPitch(float pitch) {
        return pitch;
    }

    default float cameraFrontView() {
        return 0.0F;
    }

    default float cameraDistance() {
        return 4.0F;
    }

    default float cameraArc() {
        return 0.0F;
    }

    default boolean cameraViewClip() {
        return false;
    }

    default net.minecraft.world.phys.Vec3 cameraMotionOffset(net.minecraft.world.entity.Entity entity, float partialTicks) {
        return net.minecraft.world.phys.Vec3.ZERO;
    }

    /** Mouse look deltas; true = consumed (free look turns only the camera). */
    default boolean turnCamera(double dx, double dy) {
        return false;
    }

    default double mouseSensitivityMultiplier() {
        return 1.0;
    }

    /** Mouse wheel in game; true = consumed (Zoom). */
    default boolean zoomScroll(int wheel) {
        return false;
    }

    default float fovModifierHand(float vanilla) {
        return vanilla;
    }

    default float zoomFov(float fov) {
        return fov;
    }

    default boolean noHurtCam() {
        return false;
    }

    default float aspectRatio(float vanilla) {
        return vanilla;
    }

    default float fireOffset(float vanilla) {
        return vanilla;
    }

    default float gamma(float vanilla) {
        return vanilla;
    }

    /** ARGB lightmap override (Atmosphere World Color), 0 = none. */
    default int worldColor() {
        return 0;
    }

    /** ARGB fog colour override (Atmosphere World Fog), 0 = none. */
    default int worldFogColor() {
        return 0;
    }

    default float worldFogStart(float vanillaFactor) {
        return vanillaFactor;
    }

    /** After a living entity's model was posed for this frame. */
    default void modelAnimated(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, net.minecraft.client.model.EntityModel<?> model) {
    }

    /** After a client entity ticked; {@code previous} = position before the tick. */
    default void entityTicked(net.minecraft.world.entity.Entity entity, net.minecraft.world.phys.Vec3 previous) {
    }

    /** Packed light an entity is drawn with (Camera Bright Players). */
    default int entityLight(net.minecraft.world.entity.Entity entity, int vanilla) {
        return vanilla;
    }

    // ---- out-of-world screens (1.8 MenuSky / MenuStyle / OrbitPage)

    /** A server / world is being joined from the menu (1.8 MenuSky.beginJoin). */
    default void menuJoin(boolean singleplayer) {
    }

    /** Same, with the loading view's title (world / server name) and subtitle (1.8 JoinView.begin). */
    default void menuJoin(boolean singleplayer, String title, String subtitle) {
        this.menuJoin(singleplayer);
    }

    /** true = the client drew the whole screen (orbit page). */
    default boolean screenRender(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.gui.GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        return false;
    }

    /** Around a screen's own background + render (vanilla text in it may be replaced). */
    default void screenText(net.minecraft.client.gui.screens.Screen screen, boolean begin) {
    }

    /** true = the client drew the background (menu sky). */
    default boolean screenBackground(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.gui.GuiGraphicsExtractor graphics) {
        return false;
    }

    /** true = the client drew the widget. */
    default boolean widgetRender(net.minecraft.client.gui.components.AbstractWidget widget, net.minecraft.client.gui.GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        return false;
    }

    /** true = the client drew the text. */
    default boolean guiText(net.minecraft.client.gui.GuiGraphicsExtractor graphics, net.minecraft.client.gui.Font font, net.minecraft.util.FormattedCharSequence text, int x, int y, int color) {
        return false;
    }

    /** true = list drawn without background / separators, with the client selection. */
    default boolean menuList(net.minecraft.client.gui.components.AbstractSelectionList<?> list) {
        return false;
    }

    default void listItems(boolean begin) {
    }

    default void listSelection(net.minecraft.client.gui.GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
    }

    default boolean screenMouseClicked(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        return false;
    }

    default boolean screenMouseReleased(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.input.MouseButtonEvent event) {
        return false;
    }

    default boolean screenMouseDragged(net.minecraft.client.gui.screens.Screen screen, net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        return false;
    }

    default boolean screenMouseScrolled(net.minecraft.client.gui.screens.Screen screen, double x, double y, double h, double v) {
        return false;
    }

    // ---- SilentView (1.8 EntityLivingBase.updateDistance / onLivingUpdate)
    default float bodyTurnYaw(net.minecraft.world.entity.LivingEntity entity, float yaw) {
        return yaw;
    }

    default float swingBodyYaw(net.minecraft.world.entity.LivingEntity entity, float yaw) {
        return yaw;
    }

    default boolean bodyLocked(net.minecraft.world.entity.LivingEntity entity) {
        return false;
    }

    /** Raw GLFW scroll (notches), before the game handles it. */
    default void onScroll(double horizontal, double vertical) {
    }

    /** Yaw (degrees) of the player's movement input; default = facing yaw. Used by omni sprint. */
    default float movementDirection(float facingYaw) {
        return facingYaw;
    }
}
