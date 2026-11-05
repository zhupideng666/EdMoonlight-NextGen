// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import wtf.moonlight.util.render.legacy.Framebuffer;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.impl.BoolValue;

/**
 * 以玩家自己为主角的预览：玩家站在舞台中央（可拖动转视角、右键复位），右上角 Still / Live 切换（ClickGUI 的 Preview Motion，所有预览共用）。
 * 子类按需重写：
 * <ul>
 *    <li>{@link #fx3d}：在离屏场景里、模型空间画 3D 效果（会被身体遮挡）；</li>
 *    <li>{@link #composite}：怎么把场景贴回舞台（默认原样；GlowESP 光晕、Chams 剪影等重写）；</li>
 *    <li>{@link #overlay}：贴回之后在舞台上画的 2D / 透视叠加（ESP 方框、名字等），可用 {@link Scene#project} 定位。</li>
 * </ul>
 */
public abstract class PlayerPreview extends Preview {
   protected final Scene scene;
   /** 1 格多少虚拟单位、脚底到舞台底边的距离。 */
   protected float blockSize = 50.0F;
   protected float feetMargin = 22.0F;

   protected PlayerPreview(Module module, float defaultPitch) {
      super(module);
      this.scene = new Scene(defaultPitch);
   }

   @Override
   public float height() {
      return 196.0F;
   }

   protected static BoolValue motionSetting() {
      return DropdownStyle.setting().dropdownPreviewMotion;
   }

   @Override
   public String[] chips() {
      return new String[]{motionSetting().get() ? "Live" : "Still"};
   }

   @Override
   public boolean chipActive(int i) {
      return motionSetting().get();
   }

   @Override
   public void chipClicked(int i) {
      motionSetting().set(!motionSetting().get());
   }

   @Override
   public boolean draggable() {
      return true;
   }

   @Override
   public void drag(float dx, float dy) {
      this.scene.drag(dx, dy);
   }

   @Override
   public void reset() {
      this.scene.reset();
   }

   @Override
   public void draw(Stage s) {
      if (!Scene.available()) {
         DropdownFont label = DropdownStyle.label();
         String t = "Join a world to preview";
         label.drawString(t, s.cx() - label.getStringWidth(t) / 2.0F, DropdownStyle.textY(label, s.cy()), DropdownStyle.TEXT_FAINT.getRGB());
         return;
      }

      this.scene.update(s, motionSetting().get(), this.blockSize, this.feetMargin);
      Framebuffer fb = this.scene.render(() -> this.fx3d(s));
      this.composite(s, fb);
      this.overlay(s);
   }

   /** 场景里的 3D 效果（模型空间），默认没有。 */
   protected void fx3d(Stage s) {
   }

   protected void composite(Stage s, Framebuffer fb) {
      SceneComposite.draw(s, fb);
   }

   /** 贴回之后的叠加，默认没有。 */
   protected void overlay(Stage s) {
   }
}
