// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.module.Module;

/**
 * 设置栏顶部的一张预览卡的内容。卡片外框（夜空底、标题、右上角胶囊、提示文字、点击分发）由 {@link PreviewCard} 统一画，
 * 子类只负责舞台里的内容。每个 Visual / Display 模块一个子类，在 {@link Previews} 里登记。
 * <p>
 * 坐标：Dropdown 的虚拟坐标（1 单位 = GUI 缩放 2 时的 1 像素）。舞台矩形 = {@link Stage#x}..，内容只能画在舞台里（已裁剪）。
 * 透明度：用 DropdownStyle.round/rect/... 画的东西会自动乘卡片透明度；直接调 GL / FontRenderer 的要自己乘 {@link Stage#alpha}。
 */
public abstract class Preview {
   protected final Module module;

   protected Preview(Module module) {
      this.module = module;
   }

   /** 舞台高度（虚拟单位）。 */
   public float height() {
      return 120.0F;
   }

   /** 标题右侧的灰色小字（如当前模式名），null = 不显示。 */
   public String subtitle() {
      return null;
   }

   /** 右上角胶囊的文字（从右往左排），null / 空 = 没有。 */
   public String[] chips() {
      return null;
   }

   /** 第 i 个胶囊是否为“选中”状态（主题色）。 */
   public boolean chipActive(int i) {
      return false;
   }

   /** 点了第 i 个胶囊。 */
   public void chipClicked(int i) {
   }

   /** 舞台是否能拖动（转视角等）；为 true 时卡片会显示拖动提示并转发拖动。 */
   public boolean draggable() {
      return false;
   }

   /** 拖动：本帧鼠标相对上一帧的位移（虚拟单位）。 */
   public void drag(float dx, float dy) {
   }

   /** 右键舞台：复位（视角回正、重播动画等）。 */
   public void reset() {
   }

   /** 鼠标在舞台上时左下角显示的提示，null = 不显示。 */
   public String hint() {
      return this.draggable() ? "Drag to rotate  ·  Right-click reset" : null;
   }

   /** 画舞台内容。卡片底和标题已经画好，裁剪已设为舞台矩形。 */
   public abstract void draw(Stage stage);

   /** 每帧绘制时传给预览的上下文。 */
   public static final class Stage {
      public DropdownGUI gui;
      public float x;
      public float y;
      public float w;
      public float h;
      public int mx;
      public int my;
      /** 卡片当前的整体透明度（0..1），直接画 GL / 字体时乘上它。 */
      public float alpha;
      /** 鼠标是否在舞台上（且没有被别的东西挡住）。 */
      public boolean hover;
      /** 真实时间（毫秒），做循环动画用。 */
      public long now;

      public float cx() {
         return this.x + this.w / 2.0F;
      }

      public float cy() {
         return this.y + this.h / 2.0F;
      }

      /** 按虚拟坐标裁剪（与外层裁剪求交集），用 RenderUtil.stopGlScissor() 结束。 */
      public void scissor(float sx, float sy, float sw, float sh) {
         this.gui.scissor(sx, sy, sw, sh);
      }

      /** 内容是否可以“实心”地画：用不支持整体透明度的绘制（MC 字体、物品、HUD 原生绘制）时，只在卡片基本淡入完成后画。 */
      public boolean solid() {
         return this.alpha > 0.9F;
      }
   }
}
