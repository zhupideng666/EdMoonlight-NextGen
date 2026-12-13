package wtf.moonlight.gui.click.dropdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.hud.HudItem;
import wtf.moonlight.gui.hud.HudManager;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * HUD 编辑页的屏幕部分：在 HUD 自己的坐标系（ScaledResolution）里画高亮、命中、拖动。
 * 拖动时吸附到屏幕中线、边距以及其他元素的边和中线（按住 Shift 关闭吸附）。
 * 选中状态与右侧 HUD 面板共用（selectedId）。
 */
public final class HudEditor {
   private static final float SNAP = 4.0F;
   private static final float EDGE = 4.0F;
   private final Minecraft mc = Minecraft.getInstance();
   private String dragging;
   private float grabX;
   private float grabY;
  /** 按下时鼠标的位置：移动超过阈值才算真的在拖（单击选中不触发设置卡片的收起）。 */
   private float pressX;
   private float pressY;
   private boolean moved;
   private float snapX = Float.NaN;
   private float snapY = Float.NaN;
  /** 当前选中的元素 id（和 HUD 面板联动）。 */
   String selectedId;
  /** 本帧要标注的元素（悬停优先，其次选中），由 {@link #drawOverlay} 在 ClickGUI 的坐标系里画标签。 */
   private HudItem labelItem;
  // 选中框的动画：位置/尺寸平滑跟随，换选中时从旧框滑过去
   private float[] markRect;
   private String markId;

  /** HUD 元素是否处于编辑预览状态（替代原先的“聊天栏打开”判断）。 */
   public static boolean isEditing() {
      Minecraft mc = Minecraft.getInstance();
      return mc.gui.screen() != null && mc.gui.screen() == Client.INSTANCE.getDropdownGUI() && Client.INSTANCE.getDropdownGUI().isHudEditing();
   }

  /** 屏幕上可编辑的元素（显示中且有区域）。 */
   private List<HudItem> editable() {
      List<HudItem> list = new ArrayList<>();
      for (HudItem item : HudManager.get().items()) {
         if (item.visible() && item.movable() && item.bounds() != null) {
            list.add(item);
         }
      }

      return list;
   }

   private HudItem at(List<HudItem> list, float mx, float my) {
  // 自定义实例在列表前面，画在内置元素上层；倒序命中让最上层优先
      for (int i = list.size() - 1; i >= 0; i--) {
         HudItem item = list.get(i);
         float[] b = item.bounds();
         if (mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3]) {
            return item;
         }
      }

      return null;
   }

   private float[] mouse(ScaledResolution sr, int rawX, int rawYTop) {
      return new float[]{rawX / (float)sr.getScaleFactor(), rawYTop / (float)sr.getScaleFactor()};
   }

  /** alpha：整页透明度（切换/开关动画）；interactive=false 时不响应悬停（鼠标在面板上等）。 */
   public void draw(int rawX, int rawYTop, float alpha, boolean interactive) {
      if (alpha <= 0.01F) {
         return;
      }

      ScaledResolution sr = new ScaledResolution(this.mc);
      float[] m = this.mouse(sr, rawX, rawYTop);
      List<HudItem> list = this.editable();
      if (this.dragging != null) {
         this.drag(list, sr, m[0], m[1]);
      }

      HudItem hover = this.dragging != null ? this.find(list, this.dragging) : interactive ? this.at(list, m[0], m[1]) : null;

      Color accent = DropdownStyle.accent();
  // 1.5 个物理像素宽的线
      float line = 1.5F / sr.getScaleFactor();
      if (this.dragging != null) {
  // 吸附参考线：中间亮、两端淡出，不画成贯穿屏幕的硬线
         if (!Float.isNaN(this.snapX)) {
            float hh = sr.getScaledHeight() / 2.0F;
            RenderUtil.drawGradientRect(this.snapX - line / 2.0F, 0.0F, line, hh, false, argb(accent, 0.02F * alpha), argb(accent, 0.8F * alpha));
            RenderUtil.drawGradientRect(this.snapX - line / 2.0F, hh, line, hh, false, argb(accent, 0.8F * alpha), argb(accent, 0.02F * alpha));
         }

         if (!Float.isNaN(this.snapY)) {
            float hw = sr.getScaledWidth() / 2.0F;
            RenderUtil.drawGradientRect(0.0F, this.snapY - line / 2.0F, hw, line, true, argb(accent, 0.02F * alpha), argb(accent, 0.8F * alpha));
            RenderUtil.drawGradientRect(hw, this.snapY - line / 2.0F, hw, line, true, argb(accent, 0.8F * alpha), argb(accent, 0.02F * alpha));
         }
      }

      HudItem marked = null;
      for (HudItem item : list) {
         float[] b = item.bounds();
         boolean selected = item.id().equals(this.selectedId) || item.id().equals(this.dragging);
         boolean hot = hover != null && item.id().equals(hover.id());
         boolean empty = item.placeholder();
  // 统一皮肤：每个可编辑元素都是同一套淡底 + 细描边（悬停更亮）。
  // 没有内容的元素不再画成黑色卡片，只把名字写在同一条淡框里，和别的元素看起来一致。
         float bx = b[0] - 2.0F;
         float by = b[1] - 2.0F;
         float bw = b[2] + 4.0F;
         float bh = b[3] + 4.0F;
         RoundedUtil.drawRound(bx, by, bw, bh, 4.0F, fade(DropdownStyle.white(empty ? (hot ? 26 : 14) : hot ? 22 : 7), alpha));
         RoundedUtil.drawRoundOutline(
            bx, by, bw, bh, 4.0F, 0.75F / sr.getScaleFactor(),
            fade(new Color(255, 255, 255, 0), alpha),
            fade(DropdownStyle.white(hot ? 64 : empty ? 34 : 22), alpha)
         );

         if (empty && !selected) {
            FontRenderer f = Fonts.interMedium.get(13.0F);
            if (alpha > 0.1F && b[3] >= 9.0F) {
               f.drawCenteredString(wtf.moonlight.gui.main.MenuStyle.trim(item.title(), 13.0F, true, Math.max(8.0F, b[2] - 4.0F)), b[0] + b[2] / 2.0F, b[1] + f.getMiddleOfBox(b[3]) + 2.0F, argb(DropdownStyle.TEXT_FAINT, alpha));
            }
         }

         if (selected) {
            marked = item;
         }
      }

      if (marked != null) {
         this.drawMark(marked.id(), marked.bounds(), line, accent, alpha);
      } else {
         this.markRect = null;
         this.markId = null;
      }

      this.labelItem = hover != null ? hover : this.selectedId != null ? this.find(list, this.selectedId) : null;
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  /**
  * 选中框：主题色淡底 + 四角取景标记（不画整圈描边）。换选中元素时框从上一个元素滑过去；拖动时紧跟元素。
  */
   private void drawMark(String id, float[] b, float line, Color accent, float alpha) {
      float[] target = {b[0] - 2.0F, b[1] - 2.0F, b[2] + 4.0F, b[3] + 4.0F};
      if (this.markRect == null || id.equals(this.dragging) || !DropdownStyle.setting().dropdownAnimations.get()) {
         this.markRect = target.clone();
      } else {
         for (int i = 0; i < 4; i++) {
            this.markRect[i] = Math.abs(this.markRect[i] - target[i]) < 0.05F ? target[i] : RenderUtil.animate(this.markRect[i], target[i], 18.0F);
         }
      }

      this.markId = id;
      float x = this.markRect[0];
      float y = this.markRect[1];
      float w = this.markRect[2];
      float h = this.markRect[3];
      RoundedUtil.drawRound(x, y, w, h, 4.0F, fade(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 34), alpha));
      int c = argb(accent, alpha);
      float len = Math.max(3.0F, Math.min(7.0F, Math.min(w, h) / 3.0F));
  // 左上、右上、左下、右下
      RenderUtil.drawRect(x, y, len, line, c);
      RenderUtil.drawRect(x, y, line, len, c);
      RenderUtil.drawRect(x + w - len, y, len, line, c);
      RenderUtil.drawRect(x + w - line, y, line, len, c);
      RenderUtil.drawRect(x, y + h - line, len, line, c);
      RenderUtil.drawRect(x, y + h - len, line, len, c);
      RenderUtil.drawRect(x + w - len, y + h - line, len, line, c);
      RenderUtil.drawRect(x + w - line, y + h - len, line, len, c);
   }

  /**
  * 在 ClickGUI 的虚拟坐标系里画标签（与三栏同一套字体与胶囊）：名称 + 缩放；拖动时显示坐标。
  * k = 虚拟坐标 → HUD 坐标的比例。
  */
   void drawOverlay(float k, float screenW) {
      HudItem item = this.labelItem;
      if (item == null || item.bounds() == null) {
         return;
      }

      float[] b = item.bounds();
      float bx = (b[0] - 2.0F) / k;
      float by = (b[1] - 2.0F) / k;
      float bw = (b[2] + 4.0F) / k;
      float bh = (b[3] + 4.0F) / k;
      DropdownFont font = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      String title = item.title();
      String extra = item.id().equals(this.dragging) ? Math.round(b[0]) + ", " + Math.round(b[1]) : scaleText(item);
      float w = font.getStringWidth(title) + (extra.isEmpty() ? 0.0F : 6.0F + small.getStringWidth(extra)) + 14.0F;
      float h = 15.0F;
      float x = Math.max(4.0F, Math.min(screenW - w - 4.0F, bx + bw / 2.0F - w / 2.0F));
      float y = by - 4.0F - h;
      if (y < 4.0F) {
         y = by + bh + 4.0F;
      }

      boolean selected = item.id().equals(this.selectedId) || item.id().equals(this.dragging);
      DropdownStyle.round(x, y, w, h, h / 2.0F, DropdownStyle.panel());
      float cy = y + h / 2.0F;
      if (selected) {
  // 与模块页选中行同一记号：左侧主题色短条
         DropdownStyle.round(x + 4.0F, cy - 2.5F, 2.0F, 5.0F, 1.0F, DropdownStyle.accent());
      }

      float tx = x + 8.0F + (selected ? 2.0F : 0.0F);
      font.drawString(title, tx, DropdownStyle.textY(font, cy), DropdownStyle.TEXT.getRGB());
      if (!extra.isEmpty()) {
         small.drawString(extra, tx + font.getStringWidth(title) + 6.0F, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
      }
   }

   private HudItem find(List<HudItem> list, String id) {
      for (HudItem item : list) {
         if (item.id().equals(id)) {
            return item;
         }
      }

      return null;
   }

  /** 缩放不是 1 时在标签里显示，如 “125%”。 */
   static String scaleText(HudItem item) {
      for (wtf.moonlight.module.values.Value v : item.settings()) {
         if (v.getName().equals("Scale") && v instanceof wtf.moonlight.module.values.impl.SliderValue s) {
            int pct = Math.round(s.getValue() * 100.0F);
            return pct == 100 ? "" : pct + "%";
         }
      }

      return "";
   }

   private void drag(List<HudItem> list, ScaledResolution sr, float mx, float my) {
      HudItem live = this.find(list, this.dragging);
      if (live == null) {
         this.dragging = null;
         return;
      }

      if (!this.moved && Math.abs(mx - this.pressX) + Math.abs(my - this.pressY) < 2.0F) {
         return;
      }

      this.moved = true;
      float[] b = live.bounds();
      float w = b[2];
      float h = b[3];
      float x = mx - this.grabX;
      float y = my - this.grabY;
      this.snapX = Float.NaN;
      this.snapY = Float.NaN;
      if (!Minecraft.getInstance().hasShiftDown()) {
         float sw = sr.getScaledWidth();
         float sh = sr.getScaledHeight();
  // 候选：屏幕中线 / 边距 / 其他元素的左右边和中线
         List<Float> xs = new ArrayList<>();
         List<Float> ys = new ArrayList<>();
         xs.add(sw / 2.0F);
         xs.add(EDGE);
         xs.add(sw - EDGE);
         ys.add(sh / 2.0F);
         ys.add(EDGE);
         ys.add(sh - EDGE);
         for (HudItem other : list) {
            if (other.id().equals(this.dragging)) {
               continue;
            }

            float[] o = other.bounds();
            xs.add(o[0]);
            xs.add(o[0] + o[2]);
            xs.add(o[0] + o[2] / 2.0F);
            ys.add(o[1]);
            ys.add(o[1] + o[3]);
            ys.add(o[1] + o[3] / 2.0F);
         }

         float[] sx = snap(x, w, xs);
         float[] sy = snap(y, h, ys);
         x = sx[0];
         y = sy[0];
         this.snapX = sx[1];
         this.snapY = sy[1];
      }

      live.moveTo(x, y);
   }

  /** 把区间 [p, p+size] 的左边 / 中线 / 右边吸到最近的候选线；返回 {新位置, 吸附线或 NaN}。 */
   private static float[] snap(float p, float size, List<Float> lines) {
      float best = SNAP;
      float result = p;
      float line = Float.NaN;
      float[] offsets = new float[]{0.0F, size / 2.0F, size};
      for (float l : lines) {
         for (float off : offsets) {
            float d = Math.abs(p + off - l);
            if (d < best) {
               best = d;
               result = l - off;
               line = l;
            }
         }
      }

      return new float[]{result, line};
   }

  /** 鼠标下的元素 id。 */
   public String idAt(int rawX, int rawYTop) {
      float[] m = this.mouse(new ScaledResolution(this.mc), rawX, rawYTop);
      HudItem item = this.at(this.editable(), m[0], m[1]);
      return item == null ? null : item.id();
   }

  /** 把元素中心放到 (sx, sy)（ScaledResolution 坐标）；新建的实例还没画过，按其尺寸居中。 */
   public void placeCentered(HudItem item, float sx, float sy) {
      float[] b = item.bounds();
      float w = b == null ? 0.0F : b[2];
      float h = b == null ? 0.0F : b[3];
      item.moveTo(sx - w / 2.0F, sy - h / 2.0F);
   }

  /** 左键按下：选中并开始拖动；返回是否点中了元素。 */
   public boolean mouseClicked(int rawX, int rawYTop, int button) {
      ScaledResolution sr = new ScaledResolution(this.mc);
      float[] m = this.mouse(sr, rawX, rawYTop);
      HudItem item = this.at(this.editable(), m[0], m[1]);
      if (item == null) {
         if (button == 0) {
            this.selectedId = null;
         }

         return false;
      }

      if (button == 0) {
         this.selectedId = item.id();
         this.dragging = item.id();
         float[] b = item.bounds();
         this.grabX = m[0] - b[0];
         this.grabY = m[1] - b[1];
         this.pressX = m[0];
         this.pressY = m[1];
         this.moved = false;
      }

      return true;
   }

   public void mouseReleased() {
      if (this.dragging != null) {
         this.dragging = null;
         this.moved = false;
         this.snapX = Float.NaN;
         this.snapY = Float.NaN;
         save();
      }
   }

  /** 新建实例，中心放在 (sx, sy)（HUD 坐标）并选中。 */
   public HudItem create(String type, float sx, float sy) {
      HudItem hud = HudManager.get().add(type);
      this.placeCentered(hud, sx, sy);
      this.selectedId = hud.id();
      save();
      return hud;
   }

   void delete(HudItem item) {
      if (item.id().equals(this.selectedId)) {
         this.selectedId = null;
      }

      item.remove();
      save();
   }

  /** 复制一个实例：同类型、同设置，位置稍微错开，并选中副本。 */
   void duplicate(HudItem item) {
      if (!(item instanceof wtf.moonlight.gui.hud.HudInstance src)) {
         return;
      }

      wtf.moonlight.gui.hud.HudInstance copy = HudManager.get().add(src.type);
      com.google.gson.JsonObject values = new com.google.gson.JsonObject();
      for (wtf.moonlight.module.values.Value v : src.values()) {
         HudManager.writeValue(values, v);
      }

      for (wtf.moonlight.module.values.Value v : copy.values()) {
         if (values.has(v.getName())) {
            HudManager.readValue(v, values.get(v.getName()));
         }
      }

      copy.shown = true;
      float[] b = src.bounds();
      copy.moveTo(b[0] + 8.0F, b[1] + 8.0F);
      this.selectedId = copy.id();
      save();
   }

  /** 位置、缩放、实例都存在 elements.json。 */
   static void save() {
      Client.INSTANCE.getConfigManager().saveConfig(Client.INSTANCE.getConfigManager().getElements());
   }

  /** 正在拖动且已经移动过（设置卡片此时收起）。 */
   public boolean isMoving() {
      return this.dragging != null && this.moved;
   }

   public boolean isDragging() {
      return this.dragging != null;
   }

   public void cancel() {
      this.mouseReleased();
   }

   private static Color fade(Color c, float alpha) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.round(c.getAlpha() * alpha));
   }

   private static int argb(Color c, float alpha) {
      return Math.max(1, Math.round(c.getAlpha() * alpha)) << 24 | c.getRGB() & 0xFFFFFF;
   }
}
