package wtf.moonlight.module.impl.visual;

import com.cubk.EventTarget;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.xylitol.XylitolGlowESP;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * EdMoonlight 1.21: 1.8 drew the players into its own framebuffer in Render3D and ran the outline / glow shaders
 * over it in Render2D. 1.21 already renders entity silhouettes into the entity outline target (the "glowing"
 * effect): the hooks give the chosen players an outline colour (white here, per-entity colour in Xylitol mode),
 * skip the vanilla outline post chain, and hand the raw silhouettes to {@link #renderOutline} right after the
 * world, where the same two shaders run as full-screen passes and the glow is blended onto the scene.
 */
@ModuleInfo(
   name = "GlowESP",
   category = Categor.Visual
)
public class GlowESP extends Module {
   /** glBlendFunc(770, 771, 1, 0) */
   private static final BlendFunction BLEND = new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ZERO);
   private static final RenderPipeline OUTLINE = PostFx.blended("glowesp_outline", BLEND, "InSampler");
   private static final RenderPipeline GLOW = PostFx.blended("glowesp_glow", BLEND, "InSampler");

   public final ListValue mode = new ListValue("Mode", new String[]{"Default", "Xylitol"}, "Default", this);
   private final SliderValue exposure = new SliderValue("Exposure", 2.2F, 0.5F, 3.5F, 0.1F, this);
   public SliderValue radius = new SliderValue("Radius", 4.0F, 2.0F, 30.0F, 1.0F, this);
   // Xylitol 模式的设置（Radius / Exposure 共用上面两个）
   private final BoolValue kawaseGlow = new BoolValue("Kawase Glow", false, this, this::isXylitol);
   private final ListValue colorMode = new ListValue("Color Mode", new String[]{"Sync", "Random", "Custom"}, "Sync", this, this::isXylitol);
   private final ColorValue playerColor = new ColorValue("Player Color", new Color(255, 255, 255), this, () -> this.isXylitol() && this.colorMode.is("Custom"));
   private final ColorValue hurtTimeColor = new ColorValue("Hurt Time Color", Color.RED, this, this::isXylitol);
   private final SliderValue iterationsSetting = new SliderValue("Iterations", 4.0F, 2.0F, 10.0F, 1.0F, this, () -> this.isXylitol() && this.kawaseGlow.get());
   private final SliderValue offsetSetting = new SliderValue("Offset", 4.0F, 2.0F, 10.0F, 1.0F, this, () -> this.isXylitol() && this.kawaseGlow.get());
   private final XylitolGlowESP xylitol = new XylitolGlowESP();
   private final XylitolGlowESP.Settings xySettings = new XylitolGlowESP.Settings();
   public RenderTarget outlineFrameBuffer;
   public RenderTarget glowFrameBuffer;

   private boolean isXylitol() {
      return this.mode.is("Xylitol");
   }

   private XylitolGlowESP.Settings xySettings() {
      XylitolGlowESP.Settings s = this.xySettings;
      s.kawaseGlow = this.kawaseGlow.get();
      s.colorMode = this.colorMode.getValue();
      s.playerColor = this.playerColor.getValue();
      s.hurtTimeColor = this.hurtTimeColor.getValue();
      // HUD.color(8) → Interface color(0)
      s.syncColor = this.getColor();
      s.radius = this.radius.getValue();
      s.iterations = this.iterationsSetting.getValue().intValue();
      s.offset = this.offsetSetting.getValue().intValue();
      s.exposure = this.exposure.getValue();
      return s;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.xylitol.onWorld();
   }

   @Override
   public void onEnable() {
      super.onEnable();
      this.xylitol.reset();
   }

   /** Hook (EntityRenderer.extractRenderState): outline colour for the silhouette mask; 1.8 collectEntities. */
   public int outlineColor(Entity entity, int vanilla) {
      if (!this.isEnabled() || !(entity instanceof Player player) || !player.isAlive()) {
         return vanilla;
      }

      if (entity == mc.player && mc.options.getCameraType().isFirstPerson()) {
         return vanilla;
      }

      return this.isXylitol() ? this.xylitol.getColor(entity, this.xySettings()).getRGB() | 0xFF000000 : 0xFFFFFFFF;
   }

   /** Hook (LevelRenderer): GlowESP processes the outline target instead of the vanilla post chain. */
   public boolean customOutline() {
      return this.isEnabled();
   }

   /** Hook (LevelRenderer.doEntityOutline): {@code mask} holds this frame's silhouettes. 1.8 onRender2D. */
   public void renderOutline(RenderTarget mask) {
      if (this.isXylitol()) {
         this.xylitol.render(mask, this.xySettings());
         return;
      }

      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      this.outlineFrameBuffer = PostFx.ensure(this.outlineFrameBuffer, "glowesp outline", main.width, main.height);
      this.glowFrameBuffer = PostFx.ensure(this.glowFrameBuffer, "glowesp glow", main.width, main.height);
      PostFx.clear(this.outlineFrameBuffer);
      PostFx.run(OUTLINE, this.outlineFrameBuffer, this.outlineParams(0.0F, 1.0F, main), false, "InSampler", mask.getColorTextureView());
      PostFx.run(OUTLINE, this.outlineFrameBuffer, this.outlineParams(1.0F, 0.0F, main), false, "InSampler", mask.getColorTextureView());
      PostFx.clear(this.glowFrameBuffer);
      PostFx.run(GLOW, this.glowFrameBuffer, this.glowParams(1.0F, 0.0F, main), false, "InSampler", this.outlineFrameBuffer.getColorTextureView());
      PostFx.run(GLOW, main, this.glowParams(0.0F, 1.0F, main), false, "InSampler", this.glowFrameBuffer.getColorTextureView());
   }

   /**
    * ClickGUI 预览：对 mask（已画好玩家模型的透明帧缓冲）跑与游戏内相同的 描边 → 双向模糊 两遍着色器，
    * 用 a、b 两个透明帧缓冲做中间结果，返回装着最终光晕的那个（透明底）。
    */
   public RenderTarget renderPreviewGlow(RenderTarget mask, RenderTarget scratch, RenderTarget out) {
      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      PostFx.clear(scratch);
      PostFx.run(OUTLINE, scratch, this.outlineParams(0.0F, 1.0F, main), false, "InSampler", mask.getColorTextureView());
      PostFx.run(OUTLINE, scratch, this.outlineParams(1.0F, 0.0F, main), false, "InSampler", mask.getColorTextureView());
      PostFx.clear(out);
      PostFx.run(GLOW, out, this.glowParams(1.0F, 0.0F, main), false, "InSampler", scratch.getColorTextureView());
      // 第二遍竖向模糊写回 scratch，最终结果在 scratch
      PostFx.clear(scratch);
      PostFx.run(GLOW, scratch, this.glowParams(0.0F, 1.0F, main), false, "InSampler", out.getColorTextureView());
      return scratch;
   }

   private float[] glowParams(float dirX, float dirY, RenderTarget main) {
      Color c = this.getColor();
      return new float[]{
         1.0F / main.width, 1.0F / main.height, dirX, dirY,
         this.radius.getValue(), this.exposure.getValue(), 0.0F, 0.0F,
         c.getRed() / 255.0F, c.getGreen() / 255.0F, c.getBlue() / 255.0F, 0.0F
      };
   }

   private float[] outlineParams(float dirX, float dirY, RenderTarget main) {
      Color c = this.getColor();
      return new float[]{
         1.0F / main.width, 1.0F / main.height, dirX, dirY,
         this.radius.getValue() / 1.5F, c.getRed() / 255.0F, c.getGreen() / 255.0F, c.getBlue() / 255.0F
      };
   }

   private Color getColor() {
      return new Color(this.getModule(Interface.class).color());
   }
}
