package wtf.moonlight.module.impl.visual;

import com.cubk.EventTarget;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.BlendFactor;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.classic.ClassicGlowESP;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * EdMoonlight 1.21: 1.8 drew the players into its own framebuffer in Render3D and ran the outline / glow shaders
 * over it in Render2D. 1.21 already renders entity silhouettes into the entity outline target (the "glowing"
 * effect): the hooks give the chosen players an outline colour (white here, per-entity colour in Classic mode),
 * skip the vanilla outline post chain, and hand the raw silhouettes to {@link #renderOutline} right after the
 * world, where the same two shaders run as full-screen passes and the glow is blended onto the scene.
 */
@ModuleInfo(
   name = "GlowESP",
   category = Categor.Visual
)
public class GlowESP extends Module {
  /** glBlendFunc(770, 771, 1, 0) */
   private static final BlendFunction BLEND = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO);
  /**
  * Glow = normalised gaussian blur of the silhouette mask, in two separable passes. The horizontal pass overwrites
  * an intermediate target; the vertical pass tone-maps the coverage, cuts the silhouettes out and blends onto the scene.
  * (The old outline pass summed alpha along each axis, which gave a cross-shaped spread with square corners.)
  */
   private static final RenderPipeline BLUR = PostFx.pipeline("glowesp_blur", "InSampler", "MaskSampler");
   private static final RenderPipeline GLOW = PostFx.blended("glowesp_blur", BLEND, "InSampler", "MaskSampler");
  /** Inner line: alpha also blended over (ONE, ONE_MINUS_SRC_ALPHA) so the ClickGUI preview keeps the glow under it. */
   private static final RenderPipeline EDGE = PostFx.blended("glowesp_edge",
      new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA), "InSampler");

   public final ListValue mode = new ListValue("Mode", new String[]{"Default", "Classic"}, "Default", this);
   private final SliderValue exposure = new SliderValue("Exposure", 2.2F, 0.5F, 3.5F, 0.1F, this);
   public SliderValue radius = new SliderValue("Radius", 4.0F, 2.0F, 30.0F, 1.0F, this);
  // 外层光晕 + 里面一圈实线描边
   private final BoolValue innerLine = new BoolValue("Inner Line", true, this, () -> !this.isClassic());
   private final SliderValue lineWidth = new SliderValue("Line Width", 2.0F, 0.5F, 4.0F, 0.5F, this, () -> !this.isClassic() && this.innerLine.get());
   private final SliderValue lineWhiteness = new SliderValue("Line Whiteness", 0.6F, 0.0F, 1.0F, 0.05F, this, () -> !this.isClassic() && this.innerLine.get());
   private final SliderValue lineOpacity = new SliderValue("Line Opacity", 1.0F, 0.1F, 1.0F, 0.05F, this, () -> !this.isClassic() && this.innerLine.get());
  // Classic 模式的设置（Radius / Exposure 共用上面两个）
   private final BoolValue kawaseGlow = new BoolValue("Kawase Glow", false, this, this::isClassic);
   private final ListValue colorMode = new ListValue("Color Mode", new String[]{"Sync", "Random", "Custom"}, "Sync", this, this::isClassic);
   private final ColorValue playerColor = new ColorValue("Player Color", new Color(255, 255, 255), this, () -> this.isClassic() && this.colorMode.is("Custom"));
   private final ColorValue hurtTimeColor = new ColorValue("Hurt Time Color", Color.RED, this, this::isClassic);
   private final SliderValue iterationsSetting = new SliderValue("Iterations", 4.0F, 2.0F, 6.0F, 1.0F, this, () -> this.isClassic() && this.kawaseGlow.get());
   private final SliderValue offsetSetting = new SliderValue("Offset", 4.0F, 2.0F, 10.0F, 1.0F, this, () -> this.isClassic() && this.kawaseGlow.get());
   private final ClassicGlowESP classic = new ClassicGlowESP();
   private final ClassicGlowESP.Settings xySettings = new ClassicGlowESP.Settings();
   public RenderTarget outlineFrameBuffer;

   private boolean isClassic() {
      return this.mode.is("Classic");
   }

   private ClassicGlowESP.Settings xySettings() {
      ClassicGlowESP.Settings s = this.xySettings;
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
      this.classic.onWorld();
   }

   @Override
   public void onEnable() {
      super.onEnable();
      this.classic.reset();
   }

  /** Hook (EntityRenderer.extractRenderState): outline colour for the silhouette mask; 1.8 collectEntities. */
   public int outlineColor(Entity entity, int vanilla) {
      if (!this.isEnabled() || !(entity instanceof Player player) || !player.isAlive()) {
         return vanilla;
      }

      if (entity == mc.player && mc.options.getCameraType().isFirstPerson()) {
         return vanilla;
      }

      return this.isClassic() ? this.classic.getColor(entity, this.xySettings()).getRGB() | 0xFF000000 : 0xFFFFFFFF;
   }

  /** Hook (LevelRenderer): GlowESP processes the outline target instead of the vanilla post chain. */
   public boolean customOutline() {
      return this.isEnabled();
   }

  /** Hook (LevelRenderer.doEntityOutline): {@code mask} holds this frame's silhouettes. 1.8 onRender2D. */
   public void renderOutline(RenderTarget mask) {
      if (this.isClassic()) {
         this.classic.render(mask, this.xySettings());
         return;
      }

      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      this.outlineFrameBuffer = PostFx.ensure(this.outlineFrameBuffer, "glowesp blur", main.width, main.height);
      this.blur(mask, this.outlineFrameBuffer, main, main);
   }

   private void drawInnerLine(RenderTarget mask, RenderTarget to, RenderTarget main) {
      if (!this.innerLine.get()) {
         return;
      }
      Color c = this.getColor();
      float w = this.lineWhiteness.getValue();
      PostFx.run(EDGE, to, new float[]{
         1.0F / main.width, 1.0F / main.height, this.lineWidth.getValue(), 0.0F,
         mixWhite(c.getRed(), w), mixWhite(c.getGreen(), w), mixWhite(c.getBlue(), w), this.lineOpacity.getValue()
      }, false, "InSampler", mask.getColorTextureView());
   }

   private static float mixWhite(int channel, float whiteness) {
      return channel / 255.0F * (1.0F - whiteness) + whiteness;
   }

  /**
  * ClickGUI 预览：对 mask（已画好玩家模型的透明帧缓冲）跑与游戏内相同的 横向模糊 → 纵向模糊 + 内描边，
  * scratch 存中间结果，返回装着最终光晕的 out（透明底）。
  */
   public RenderTarget renderPreviewGlow(RenderTarget mask, RenderTarget scratch, RenderTarget out) {
      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      PostFx.clear(out);
      this.blur(mask, scratch, out, main);
      return out;
   }

  /** Horizontal blur of {@code mask} into {@code scratch}, then vertical blur + tone map + inner line onto {@code to}. */
   private void blur(RenderTarget mask, RenderTarget scratch, RenderTarget to, RenderTarget main) {
      PostFx.run(BLUR, scratch, this.blurParams(1.0F, 0.0F, false, main), false,
         "InSampler", new PostFx.Linear(mask.getColorTextureView()), "MaskSampler", mask.getColorTextureView());
      PostFx.run(GLOW, to, this.blurParams(0.0F, 1.0F, true, main), false,
         "InSampler", new PostFx.Linear(scratch.getColorTextureView()), "MaskSampler", mask.getColorTextureView());
      this.drawInnerLine(mask, to, main);
   }

   private float[] blurParams(float dirX, float dirY, boolean finalPass, RenderTarget main) {
      Color c = this.getColor();
      return new float[]{
         1.0F / main.width, 1.0F / main.height, dirX, dirY,
         this.radius.getValue(), this.exposure.getValue(), finalPass ? 1.0F : 0.0F, 0.0F,
         c.getRed() / 255.0F, c.getGreen() / 255.0F, c.getBlue() / 255.0F, 0.0F
      };
   }

   private Color getColor() {
      return new Color(this.getModule(Interface.class).color());
   }
}
