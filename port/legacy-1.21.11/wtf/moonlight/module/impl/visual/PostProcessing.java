package wtf.moonlight.module.impl.visual;

import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.engine.BlurEngine;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.ShadowEngine;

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
   private final BoolValue shadow = new BoolValue("Shadow", true, this);
   private final SliderValue shadowRadius = new SliderValue("Shadow Radius", 10.0F, 1.0F, 20.0F, 1.0F, this, this.shadow::get);
   private final SliderValue shadowOffset = new SliderValue("Shadow Offset", 1.0F, 1.0F, 15.0F, 1.0F, this, this.shadow::get);
   /** 关闭（默认）时模糊/阴影的横向 pass 用半分辨率，GPU 填充量约为原来的 1/4；画质差别肉眼几乎不可见。 */
   private final BoolValue fullRes = new BoolValue("Full Res Shaders", false, this, () -> this.blur.get() || this.shadow.get());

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
         if (this.blur.get()) {
            // 1.8 KawaseBlur.endBlur(radius, compression): Gaussian, sigma = radius / 2, tap step = compression pixels
            BlurEngine.setGaussian(this.blurRadius.getValue(), this.blurCompression.getValue().intValue());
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
}
