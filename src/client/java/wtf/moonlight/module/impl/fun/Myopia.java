package wtf.moonlight.module.impl.fun;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * 近视：按真实屈光原理的离焦模糊，不是整屏高斯。
 * 越出"清晰距离（远点）"的物体按距离散成圆形光斑（bokeh），越远越大越糊；近处完全清晰。
 * 带真实近视的光学特征：边缘纵向色散（紫/绿边）、可选散光拉伸、高光溢出成光斑。
 * 读取世界深度缓冲，所以"近清远糊"是真的逐像素距离驱动，不是简单的远处加雾。
 * 在世界（和雾、积水、氛围）合成之后、第一人称手之前运行，所以手和 HUD 保持清晰。
 */
@ModuleInfo(name = "Myopia", category = Categor.Fun)
public final class Myopia extends Module {
   private static final RenderPipeline FILTER = PostFx.pipeline("myopia", "InSampler", "DepthSampler");

   private final LabelValue groupFocus = this.group("Focus");
   private final SliderValue strength = new SliderValue("Diopter", 0.18F, 0.02F, 0.6F, 0.01F, this);
   private final SliderValue clearDist = new SliderValue("Far Point", 8.0F, 1.0F, 48.0F, 0.5F, this);
   private final SliderValue maxBlur = new SliderValue("Max Blur", 24.0F, 4.0F, 64.0F, 1.0F, this);

   private final LabelValue groupOptics = this.group("Optics");
   private final SliderValue chromatic = new SliderValue("Chromatic", 0.02F, 0.0F, 0.08F, 0.005F, this);
   private final SliderValue astig = new SliderValue("Astigmatism", 0.0F, 0.0F, 1.0F, 0.05F, this);
   private final SliderValue bokeh = new SliderValue("Bokeh", 0.6F, 0.0F, 1.5F, 0.05F, this);
   private final SliderValue samples = new SliderValue("Samples", 16.0F, 8.0F, 24.0F, 4.0F, this);

   private RenderTarget scene;

   /** Hook: level composed (AO / fog / puddles / ambience), depth still intact, hand not drawn yet. */
   public void blurPass(Matrix4f projection, Matrix4fc viewRotation) {
      RenderTarget main = mc.gameRenderer.mainRenderTarget();
      if (!this.isEnabled() || mc.level == null || mc.player == null) {
         return;
      }
      if (!main.useDepth || main.getDepthTextureView() == null) {
         return;
      }
      int width = main.width, height = main.height;
      if (width <= 2 || height <= 2) {
         return;
      }

      this.scene = PostFx.ensure(this.scene, "myopia scene", width, height);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
         main.getColorTexture(), this.scene.getColorTexture(), 0, 0, 0, 0, 0, width, height);

      float[] p = new float[64];
      new Matrix4f(projection).mul(viewRotation).invert().get(p, 0);
      // 眨眼期间临时减轻离焦（"暂时消除一点近视"），但不动飞蚊症
      EyelidBlink blink = this.getModule(EyelidBlink.class);
      float relief = blink != null ? blink.myopiaRelief() : 1.0F;
      p[16] = this.strength.getValue() * relief;
      p[17] = this.clearDist.getValue();
      p[18] = this.maxBlur.getValue();
      p[19] = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1.0F : 0.0F;
      p[20] = this.chromatic.getValue();
      p[21] = this.astig.getValue();
      p[22] = this.bokeh.getValue();
      p[23] = this.samples.getValue();
      PostFx.run(FILTER, main.getColorTextureView(), p, false,
         "InSampler", this.scene.getColorTextureView(), "DepthSampler", main.getDepthTextureView());
   }
}
