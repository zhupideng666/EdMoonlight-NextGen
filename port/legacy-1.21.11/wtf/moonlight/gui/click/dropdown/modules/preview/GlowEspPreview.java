// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import wtf.moonlight.util.render.legacy.Framebuffer;
import wtf.moonlight.module.impl.visual.GlowESP;

/** GlowESP：用模块自己的描边 + 模糊着色器给玩家剪影加光晕，半径 / 曝光 / 颜色与游戏内一致。 */
final class GlowEspPreview extends PlayerPreview {
   private final GlowESP glow;

   GlowEspPreview(GlowESP glow) {
      super(glow, 0.0F);
      this.glow = glow;
      // 脚下投影不能进遮罩，否则地面也会发光
      this.scene.floor = false;
   }

   @Override
   protected void composite(Stage s, Framebuffer fb) {
      SceneComposite.glow(s, this.glow, fb);
      SceneComposite.draw(s, fb);
   }
}
