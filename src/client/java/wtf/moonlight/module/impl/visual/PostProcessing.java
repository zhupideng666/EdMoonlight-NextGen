package wtf.moonlight.module.impl.visual;

import java.awt.Color;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.BlurEngine;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.ShadowEngine;
import wtf.moonlight.util.render.shader.LiquidGlass;

/**
 * EdMoonlight 1.21: 1.8 drew the Shader2DEvent shapes into a stencil / framebuffer and ran KawaseBlur / KawaseBloom over
 * them. Here the handlers draw with {@link Draw2D#setPass} set, which turns each filled shape into a blurred-backdrop
 * or soft-shadow shape directly ({@link BlurEngine} keeps one blurred copy of the scene per frame).
 */
@ModuleInfo(
   name = "PostProcessing",
   category = Categor.Display
)
public class PostProcessing extends Module {
   public final BoolValue blur = new BoolValue("Blur", true, this);
   private final SliderValue blurRadius = new SliderValue("Blur Radius", 8.0F, 1.0F, 50.0F, 1.0F, this, this.blur::get);
   private final SliderValue blurCompression = new SliderValue("Blur Compression", 2.0F, 1.0F, 50.0F, 1.0F, this, this.blur::get);
  /** Liquid Glass = ReGlass（MIT, RedxAx）对齐：折射 + 色散 + 菲涅尔 + 眩光，默认值与 ReGlassConfig 一致。 */
   private final ListValue blurStyle = new ListValue("Blur Style", new String[]{"Frosted", "Liquid Glass"}, "Frosted", this, this.blur::get);
   private final SliderValue glassThickness = new SliderValue("Glass Thickness", 13.0F, 1.0F, 40.0F, 0.5F, this, this::glassVisible);
   private final SliderValue glassRefraction = new SliderValue("Glass Refraction", 1.4F, 1.0F, 2.5F, 0.05F, this, this::glassVisible);
   private final SliderValue glassBend = new SliderValue("Glass Bend", 1.0F, 0.0F, 3.0F, 0.05F, this, this::glassVisible);
   private final SliderValue glassDispersion = new SliderValue("Glass Dispersion", 7.0F, 0.0F, 20.0F, 0.5F, this, this::glassVisible);
   private final SliderValue glassFresnel = new SliderValue("Glass Fresnel", 20.0F, 0.0F, 100.0F, 1.0F, this, this::glassVisible);
   private final SliderValue glassFresnelRange = new SliderValue("Glass Fresnel Range", 40.0F, 5.0F, 100.0F, 1.0F, this, this::glassVisible);
   private final SliderValue glassGlare = new SliderValue("Glass Glare", 90.0F, 0.0F, 100.0F, 1.0F, this, this::glassVisible);
   private final SliderValue glassGlareAngle = new SliderValue("Glass Glare Angle", 135.0F, 0.0F, 360.0F, 5.0F, this, this::glassVisible);
   private final ColorValue glassTint = new ColorValue("Glass Tint", new Color(255, 255, 255, 0), this, this::glassVisible);
   private final LiquidGlass.Params glassParams = new LiquidGlass.Params();
   private boolean glassErrorLogged;
   private final BoolValue shadow = new BoolValue("Shadow", true, this);
   private final SliderValue shadowRadius = new SliderValue("Shadow Radius", 10.0F, 1.0F, 20.0F, 1.0F, this, this.shadow::get);
   private final SliderValue shadowOffset = new SliderValue("Shadow Offset", 1.0F, 1.0F, 15.0F, 1.0F, this, this.shadow::get);
  /** 关闭（默认）时模糊/阴影的横向 pass 用半分辨率，GPU 填充量约为原来的 1/4；画质差别肉眼几乎不可见。 */
   private final BoolValue fullRes = new BoolValue("Full Res Shaders", false, this, () -> this.blur.get() || this.shadow.get());

   private boolean glassVisible() {
      return this.blur.get() && this.blurStyle.is("Liquid Glass");
   }

  /** ClickGUI 预览用的只读访问。 */
   public float getBlurRadius() {
      return this.blurRadius.getValue();
   }

   public boolean isShadowEnabled() {
      return this.shadow.get();
   }

   public float getShadowRadius() {
      return this.shadowRadius.getValue();
   }

   public float getShadowOffset() {
      return this.shadowOffset.getValue();
   }

  /**
  * 1.8 GuiIngame.renderGameOverlay calls this right before Render2DEvent (hook: ClientHookHandler.beginRender2D).
  * Blur = the 1.8 separable Gaussian of the scene (BlurEngine.setGaussian), shadow = the 1.8 silhouette shadow
  * (ShadowEngine); Full Res Shaders only switched 1.8 to half-resolution passes of the same look and is kept as a setting.
  */
   public void renderShaders() {
      if (this.isEnabled()) {
         if (this.blur.get() && this.blurStyle.is("Liquid Glass") && LiquidGlass.available()) {
  // 1.8: BLUR shapes are the glass mask, then the ReGlass refraction / dispersion / fresnel / glare composite
            try {
               LiquidGlass.beginMask();
               try {
                  INSTANCE.getEventManager().call(new Shader2DEvent(Shader2DEvent.ShaderType.BLUR));
               } finally {
                  LiquidGlass.endMask();
               }

               LiquidGlass.render(this.updateGlassParams());
            } catch (Throwable t) {
               if (!this.glassErrorLogged) {
                  this.glassErrorLogged = true;
                  org.apache.logging.log4j.LogManager.getLogger("EdMoonlight Render").warn("[LiquidGlass] render failed", t);
               }
            }
         } else if (this.blur.get()) {
  // 1.8 KawaseBlur.endBlur(radius, compression): Gaussian, sigma = radius / 2, tap step = compression pixels
            BlurEngine.setGaussian(this.blurRadius.getValue(), this.blurCompression.getValue().intValue(), this.fullRes.get());
            Draw2D.setPass(Draw2D.Pass.BLUR, 0.0F);
            try {
               INSTANCE.getEventManager().call(new Shader2DEvent(Shader2DEvent.ShaderType.BLUR));
            } finally {
               Draw2D.setPass(Draw2D.Pass.NORMAL, 0.0F);
            }
         }

         if (this.shadow.get()) {
  // 1.8: SHADOW shapes into a silhouette framebuffer, then KawaseBloom.renderBloom(radius, offset)
            Draw2D.setPass(Draw2D.Pass.SHADOW, 0.0F);
            ShadowEngine.begin();
            try {
               INSTANCE.getEventManager().call(new Shader2DEvent(Shader2DEvent.ShaderType.SHADOW));
            } finally {
               Draw2D.setPass(Draw2D.Pass.NORMAL, 0.0F);
               ShadowEngine.end(this.shadowRadius.getValue().intValue(), this.shadowOffset.getValue().intValue());
            }
         }
      }
   }

   private LiquidGlass.Params updateGlassParams() {
      LiquidGlass.Params p = this.glassParams;
      p.blurRadius = this.blurRadius.getValue();
      p.compression = this.blurCompression.getValue();
      p.thickness = this.glassThickness.getValue();
      p.refraction = this.glassRefraction.getValue();
      p.bend = this.glassBend.getValue();
      p.dispersion = this.glassDispersion.getValue();
      p.fresnel = this.glassFresnel.getValue();
      p.fresnelRange = this.glassFresnelRange.getValue();
      p.glare = this.glassGlare.getValue();
      p.glareAngleDeg = this.glassGlareAngle.getValue();
      Color tint = this.glassTint.get();
      p.tintR = tint.getRed() / 255.0F;
      p.tintG = tint.getGreen() / 255.0F;
      p.tintB = tint.getBlue() / 255.0F;
      p.tintA = tint.getAlpha() / 255.0F;
      return p;
   }
}
