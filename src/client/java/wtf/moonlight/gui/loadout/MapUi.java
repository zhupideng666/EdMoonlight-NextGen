package wtf.moonlight.gui.loadout;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.lwjgl.glfw.GLFW;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * 编辑器屏幕坐标下的小控件：每帧重建的点击区列表、按钮 / 胶囊、单行文本框。
 * 所有控件画完就登记点击区，点击时从后往前找（后画的在上面）。
 */
final class MapUi {
   static final int TEXT = DropdownStyle.TEXT.getRGB();
   static final int DIM = DropdownStyle.TEXT_DIM.getRGB();
   static final int FAINT = DropdownStyle.TEXT_FAINT.getRGB();
   static final int DANGER = 0xFFFF786E;
   /** 文本框高度（= StringComponent 的 BOX_H）。 */
   static final float FIELD_H = 14.0F;

   record Hit(float x, float y, float w, float h, int button, Runnable action) {
      boolean inside(int mx, int my) {
         return mx >= this.x && mx <= this.x + this.w && my >= this.y && my <= this.y + this.h;
      }
   }

   final List<Hit> hits = new ArrayList<>();
   int mouseX;
   int mouseY;

   /** 正在编辑的文本框：key 区分是哪一个，提交回调在失焦 / 回车时调用。 */
   String fieldKey;
   String fieldText = "";
   private Consumer<String> fieldCommit;
   /** 正在编辑的文本框这一帧的矩形；点在它外面就先提交。 */
   float[] fieldRect;

   void beginFrame(int mx, int my) {
      this.hits.clear();
      this.mouseX = mx;
      this.mouseY = my;
   }

   boolean hover(float x, float y, float w, float h) {
      return this.mouseX >= x && this.mouseX <= x + w && this.mouseY >= y && this.mouseY <= y + h;
   }

   void hit(float x, float y, float w, float h, Runnable action) {
      this.hits.add(new Hit(x, y, w, h, 0, action));
   }

   void hitRight(float x, float y, float w, float h, Runnable action) {
      this.hits.add(new Hit(x, y, w, h, 1, action));
   }

   /** 点中了某个控件就执行并返回 true。 */
   boolean click(int mx, int my, int button) {
      for (int i = this.hits.size() - 1; i >= 0; i--) {
         Hit h = this.hits.get(i);
         if (h.button() == button && h.inside(mx, my)) {
            h.action().run();
            return true;
         }
      }
      return false;
   }

   boolean over(int mx, int my) {
      for (Hit h : this.hits) {
         if (h.inside(mx, my)) {
            return true;
         }
      }
      return false;
   }

   // ---------------------------------------------------------------- 控件

   /** 胶囊按钮（与 ClickGUI 模式胶囊同尺寸同配色：选中 = 主题色实底），从 x 往右画，返回宽度。 */
   float chip(float x, float cy, String text, boolean active, boolean danger, Runnable action) {
      return this.chip(x, cy, text, active, danger, true, action);
   }

   /** enabled=false：灰字、无悬停、不可点（撤销栈空时的 Undo 等）。 */
   float chip(float x, float cy, String text, boolean active, boolean danger, boolean enabled, Runnable action) {
      DropdownFont font = DropdownStyle.small();
      float w = DropdownStyle.chipWidth(text);
      float h = DropdownStyle.CHIP_H;
      boolean hover = enabled && this.hover(x, cy - h / 2.0F, w, h);
      Color bg;
      Color fg;
      if (active) {
         bg = DropdownStyle.accent();
         fg = DropdownStyle.onAccent();
      } else if (danger) {
         bg = new Color(255, 69, 58, hover ? 90 : 34);
         fg = hover ? Color.WHITE : new Color(DANGER, true);
      } else {
         bg = DropdownStyle.white(!enabled ? 9 : hover ? 30 : 16);
         fg = !enabled ? DropdownStyle.TEXT_FAINT : hover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM;
      }
      DropdownStyle.round(x, cy - h / 2.0F, w, h, h / 2.0F, bg);
      font.drawString(text, x + (w - font.getStringWidth(text)) / 2.0F, DropdownStyle.textY(font, cy), fg.getRGB());
      if (action != null && enabled) {
         this.hit(x, cy - h / 2.0F, w, h, action);
      }
      return w;
   }

   /** 圆形小按钮（关闭 / 折叠等），直径 = 胶囊高；danger 悬停变红。返回是否悬停。 */
   boolean roundButton(float cx, float cy, boolean danger, Runnable action) {
      return this.roundButton(cx, cy, DropdownStyle.CHIP_H / 2.0F, danger, action);
   }

   boolean roundButton(float cx, float cy, float r, boolean danger, Runnable action) {
      boolean hover = this.hover(cx - r, cy - r, r * 2.0F, r * 2.0F);
      Color bg = hover && danger ? new Color(255, 69, 58, 200) : DropdownStyle.white(hover ? 30 : 16);
      Draw2D.circle(cx, cy, r, DropdownStyle.fade(bg.getRGB()));
      if (action != null) {
         this.hit(cx - r, cy - r, r * 2.0F, r * 2.0F, action);
      }
      return hover;
   }

   void label(String text, float x, float cy, int color) {
      DropdownFont font = DropdownStyle.small();
      font.drawString(text, x, DropdownStyle.textY(font, cy), color);
   }

   /**
    * 单行文本框。没在编辑时显示 {@code value}（空时显示淡色 {@code hint}），点击开始编辑；
    * 编辑中的文字在 {@link #fieldText}，回车或点别处时交给 {@code commit}。
    */
   void field(String key, float x, float cy, float w, String value, String hint, Consumer<String> commit) {
      // 与 ClickGUI 的文本设置（StringComponent）同样的框：圆角 3、白色低透明度底，编辑中提亮
      DropdownFont font = DropdownStyle.small();
      float h = FIELD_H;
      boolean editing = key.equals(this.fieldKey);
      boolean hover = this.hover(x, cy - h / 2.0F, w, h);
      DropdownStyle.round(x, cy - h / 2.0F, w, h, 3.0F, DropdownStyle.white(editing ? 26 : hover ? 20 : 12));
      if (editing) {
         this.fieldRect = new float[]{x, cy - h / 2.0F, w, h};
      }
      String shown = editing ? this.fieldText : value;
      boolean empty = shown == null || shown.isEmpty();
      String text = DropdownStyle.trim(font, empty ? (editing ? "" : hint) : shown, w - 8.0F);
      if (editing && !empty) {
         text = fitTail(font, shown, w - 8.0F);
      }
      int color = empty ? FAINT : editing ? TEXT : DIM;
      font.drawString(text, x + 4.0F, DropdownStyle.textY(font, cy), color);
      if (editing && (System.currentTimeMillis() / 530L) % 2L == 0L) {
         float cx = x + 4.0F + (empty ? 0.0F : font.getStringWidth(text)) + 0.5F;
         DropdownStyle.rect(cx, cy - h / 2.0F + 3.5F, 0.75F, h - 7.0F, TEXT);
      }
      this.hit(x, cy - h / 2.0F, w, h, () -> this.focus(key, value == null ? "" : value, commit));
   }

   private static String fitTail(DropdownFont font, String text, float max) {
      String t = text;
      while (t.length() > 1 && font.getStringWidth(t) > max) {
         t = t.substring(1);
      }
      return t;
   }

   void focus(String key, String value, Consumer<String> commit) {
      if (key.equals(this.fieldKey)) {
         return;
      }
      this.commitField();
      this.fieldKey = key;
      this.fieldText = value;
      this.fieldCommit = commit;
   }

   void commitField() {
      if (this.fieldKey != null && this.fieldCommit != null) {
         Consumer<String> c = this.fieldCommit;
         String text = this.fieldText;
         this.fieldKey = null;
         this.fieldCommit = null;
         c.accept(text);
      }
      this.fieldKey = null;
      this.fieldCommit = null;
   }

   void cancelField() {
      this.fieldKey = null;
      this.fieldCommit = null;
   }

   /** 点击落在正在编辑的文本框外面时先提交它（点按钮前要先把输入的值存下来）。 */
   void commitIfOutside(int mx, int my) {
      float[] r = this.fieldRect;
      if (this.fieldKey != null && (r == null || mx < r[0] || mx > r[0] + r[2] || my < r[1] || my > r[1] + r[3])) {
         this.commitField();
      }
   }

   boolean editing() {
      return this.fieldKey != null;
   }

   /** 文本框收到按键：返回 true = 已处理。 */
   boolean key(char c, int code) {
      if (this.fieldKey == null) {
         return false;
      }
      if (code == 0) {
         if (c >= ' ' && c != 127 && this.fieldText.length() < 96) {
            this.fieldText += c;
         }
         return true;
      }
      switch (code) {
         case GLFW.GLFW_KEY_BACKSPACE -> {
            if (!this.fieldText.isEmpty()) {
               this.fieldText = this.fieldText.substring(0, this.fieldText.length() - 1);
            }
         }
         case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_TAB -> this.commitField();
         case GLFW.GLFW_KEY_ESCAPE -> this.cancelField();
         case GLFW.GLFW_KEY_V -> {
            if (wtf.moonlight.util.render.legacy.LegacyScreen.isCtrlKeyDown()) {
               String clip = wtf.moonlight.util.render.legacy.LegacyScreen.getClipboardString();
               if (clip != null) {
                  this.fieldText = (this.fieldText + clip.replace("\n", "").replace("\r", ""));
                  if (this.fieldText.length() > 96) {
                     this.fieldText = this.fieldText.substring(0, 96);
                  }
               }
            }
         }
         default -> {
         }
      }
      return true;
   }

   /**
    * 浮层底色：ClickGUI 面板色（带主题色的近黑），但不透明——编辑器浮在 ClickGUI 各栏上面，
    * 跟着 Panel Alpha 变透明的话底下栏目的文字会透上来。
    */
   static int panel() {
      Color p = DropdownStyle.panel();
      return DropdownStyle.fade(new Color(p.getRed(), p.getGreen(), p.getBlue(), 255).getRGB());
   }

   /**
    * 浮层投影（沿用旧版 Loadout 弹出菜单）：向下偏 4 的一层淡黑圆角，再套一圈 0.5 的白色细边。
    * 菜单和选物品弹窗共用；窗口本身的投影随展开动画画在 LoadoutWindow 里。
    */
   static void dropShadow(float x, float y, float w, float h, float radius, float k) {
      DropdownStyle.round(x + 1.0F, y + 4.0F, w, h, radius + 1.0F, DropdownStyle.black(Math.round(36.0F * k)));
      DropdownStyle.round(x - 0.5F, y - 0.5F, w + 1.0F, h + 1.0F, radius + 0.5F, DropdownStyle.white(Math.round(14.0F * k)));
   }

   /** 分组卡片（和模块页右栏的设置分组同一底色 / 圆角）。 */
   static void section(float x, float y, float w, float h) {
      DropdownStyle.round(x, y, w, h, 6.0F, DropdownStyle.white(7));
   }

   /** 分组标题：大写淡色小字（同设置分组标题）。 */
   void sectionTitle(String text, float x, float cy) {
      DropdownFont font = DropdownStyle.small();
      font.drawString(text.toUpperCase(java.util.Locale.ROOT), x, DropdownStyle.textY(font, cy), FAINT);
   }
}
