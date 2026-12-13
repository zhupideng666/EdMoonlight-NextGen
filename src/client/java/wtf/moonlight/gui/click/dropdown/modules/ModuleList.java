package wtf.moonlight.gui.click.dropdown.modules;



import java.awt.Color;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 中栏：当前分类的模块。每行 = 名称 + 快捷键胶囊（有绑定时）+ 开关。
 * 左键点行选中（右栏显示它的设置），点开关切换；右键或中键切换；点快捷键胶囊开始绑定。
 * 只绘制可见区域内的行，滚动是帧率无关的平滑逼近；搜索时显示所有分类的匹配项并插入分类小标题。
 */
final class ModuleList {
   private static final float HEADER_H = 30.0F;
   private static final float ROW_H = 20.0F;
   private static final float ROW_GAP = 2.0F;
   private static final float LABEL_H = 16.0F;
   private static final float INSET = 6.0F;
   private final ModulesPage page;
   private final Map<Module, float[]> anim = new IdentityHashMap<>();
   private float scroll;
   private float scrollTarget;
   private float contentH;
   private float viewH;
   private float highlightY = Float.NaN;
   private float lastTop;
  /** 切换分类：行从被点的分类那一行的高度展开。 */
   private final Unfold unfold = new Unfold();
  /** this column is under the mouse and nothing is animating: the script chips light up only then */
   private boolean chipHover;
  /** 本帧的行：{模块或 null(分类标题), y(内容坐标), h} */
   private final List<Object[]> rows = new ArrayList<>();

   ModuleList(ModulesPage page) {
      this.page = page;
   }

   private float[] anim(Module m) {
      return this.anim.computeIfAbsent(m, k -> new float[]{k.isEnabled() ? 1.0F : 0.0F, 0.0F});
   }

   private void buildRows() {
      this.rows.clear();
      boolean filtering = this.page.gui.isFiltering();
      float y = 0.0F;
      Categor last = null;
      for (Module m : this.page.visibleModules()) {
         if (filtering && m.getCategory() != last) {
            last = m.getCategory();
            this.rows.add(new Object[]{null, y, LABEL_H, last});
            y += LABEL_H;
         }

         this.rows.add(new Object[]{m, y, ROW_H, null});
         y += ROW_H + ROW_GAP;
      }

      this.contentH = y + 4.0F;
   }

   private float bodyTop(float[] r) {
      return r[1] + HEADER_H;
   }

   void draw(float[] r, int mx, int my, boolean hoverColumn) {
      this.lastMx = mx;
      this.lastMy = my;
      this.chipHover = hoverColumn && !this.unfold.settling();
      this.buildRows();
      this.drawHeader(r);
      float top = this.bodyTop(r);
      this.lastTop = top;
      this.viewH = r[3] - HEADER_H - 4.0F;
      float maxScroll = Math.max(0.0F, this.contentH - this.viewH);
      this.scrollTarget = Math.max(0.0F, Math.min(maxScroll, this.scrollTarget));
      this.scroll = Widgets.approach(this.scroll, this.scrollTarget, 18.0F, 0.05F);
      float baseAlpha = DropdownStyle.alpha();
      float x = r[0] + INSET;
      float w = r[2] - INSET * 2.0F;
  // 展开前半程不给悬停，行从鼠标下滑过时不闪
      boolean hover = hoverColumn && !this.unfold.settling();
      if (hover) {
         DropdownStyle.setHoverClip(r[0], top, r[2], this.viewH);
      }

  // 柔光按整张卡片裁剪（不是列表区域），被切到的地方只会落在卡片自己的边上，不会在标题下面切出一条线
      this.page.gui.scissor(r[0], r[1], r[2], r[3]);
      this.unfold.drawGlow(r[0], r[2], r[1], r[3]);
      RenderUtil.stopGlScissor();
      this.page.gui.scissor(r[0], top, r[2], this.viewH);
      try {
         this.drawSelection(x, w, top, baseAlpha);
         for (Object[] row : this.rows) {
            float h = (float)row[2];
            float y0 = top + (float)row[1] - this.scroll;
            float[] mo = this.unfold.motion(y0 + h / 2.0F);
            float y = y0 + mo[0];
            if (mo[1] <= 0.01F || y + h < top || y > top + this.viewH) {
               continue;
            }

            DropdownStyle.setAlpha(baseAlpha * mo[1]);
            if (row[0] == null) {
               this.drawLabel((Categor)row[3], x, y);
            } else {
               this.drawRow((Module)row[0], x, y, w, mx, my, hover);
            }
         }
      } finally {
         RenderUtil.stopGlScissor();
         DropdownStyle.clearHoverClip();
         DropdownStyle.setAlpha(baseAlpha);
      }

      this.drawScrollbar(r, top, maxScroll);
   }

   private void drawHeader(float[] r) {
      DropdownFont font = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      float cy = r[1] + HEADER_H / 2.0F + 1.0F;
      boolean filtering = this.page.gui.isFiltering();
      String title = filtering ? "Results" : this.page.category == null ? "" : this.page.category.getName();
      font.drawString(title, r[0] + 11.0F, DropdownStyle.textY(font, cy), DropdownStyle.TEXT.getRGB());
      String info;
      if (filtering) {
         info = this.page.visibleModules().size() + " found";
      } else {
         int on = 0;
         List<Module> list = this.page.visibleModules();
         for (Module m : list) {
            if (m.isEnabled()) {
               on++;
            }
         }

         info = on + " / " + list.size();
      }

      if (this.scriptChips(r)) {
         return;
      }

      small.drawString(info, r[0] + r[2] - 11.0F - small.getStringWidth(info), DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
   }

  /** Scripts 分类的标题栏：Folder / Reload / AI Prompt 三个按钮（从右往左），代替开启数量。 */
   private static final String[] SCRIPT_CHIPS = {"AI Prompt", "Reload", "Folder"};
   private final float[][] chipRects = new float[SCRIPT_CHIPS.length][];
   private int lastMx;
   private int lastMy;

   private boolean scriptChips(float[] r) {
      if (this.page.gui.isFiltering() || this.page.category != wtf.moonlight.module.Categor.Scripts) {
         return false;
      }

      float cy = r[1] + HEADER_H / 2.0F + 1.0F;
      float right = r[0] + r[2] - 9.0F;
      float minX = r[0] + 11.0F + DropdownStyle.header().getStringWidth(this.page.category.getName()) + 6.0F;
      for (int i = 0; i < SCRIPT_CHIPS.length; i++) {
         float w = DropdownStyle.chipWidth(SCRIPT_CHIPS[i]);
         if (right - w < minX) {
            this.chipRects[i] = null;
            continue;
         }

         float[] rect = {right - w, cy - DropdownStyle.CHIP_H / 2.0F, w, DropdownStyle.CHIP_H};
         boolean hover = this.chipHover && Widgets.inside(rect[0], rect[1], rect[2], rect[3], this.lastMx, this.lastMy);
         DropdownStyle.drawChip(right, cy, SCRIPT_CHIPS[i], false, false, hover);
         this.chipRects[i] = rect;
         right -= w + 4.0F;
      }

      return true;
   }

  /** 点了 Scripts 标题栏的按钮就执行并返回 true。 */
   boolean clickScriptChip(int mx, int my) {
      if (this.page.category != wtf.moonlight.module.Categor.Scripts || this.page.gui.isFiltering()) {
         return false;
      }

      for (int i = 0; i < SCRIPT_CHIPS.length; i++) {
         float[] c = this.chipRects[i];
         if (c != null && Widgets.inside(c[0], c[1], c[2], c[3], mx, my)) {
            switch (SCRIPT_CHIPS[i]) {
               case "Folder" -> wtf.moonlight.script.ScriptManager.openFolder();
               case "Reload" -> wtf.moonlight.script.ScriptManager.reloadAllScripts();
               default -> wtf.moonlight.script.ScriptManager.copyAiPrompt();
            }

            return true;
         }
      }

      return false;
   }

  /** 选中行的底色在行之间滑动；选中项不在本列表时淡出。 */
   private void drawSelection(float x, float w, float top, float baseAlpha) {
      Float target = null;
      for (Object[] row : this.rows) {
         if (row[0] == this.page.selected) {
            target = (float)row[1];
            break;
         }
      }

      if (target == null) {
         this.highlightY = Float.NaN;
         return;
      }

      if (Float.isNaN(this.highlightY)) {
         this.highlightY = target;
      }

      this.highlightY = Widgets.approach(this.highlightY, target, 20.0F, 0.05F);
  // 展开中：底色跟着选中行一起走
      float y0 = top + this.highlightY - this.scroll;
      float[] mo = this.unfold.motion(y0 + ROW_H / 2.0F);
      if (mo[1] <= 0.01F) {
         return;
      }

      DropdownStyle.setAlpha(baseAlpha * mo[1]);
      float y = y0 + mo[0];
      DropdownStyle.drawSelection(x, y, w, ROW_H, 1.0F);
   }

   private void drawLabel(Categor c, float x, float y) {
      DropdownFont small = DropdownStyle.small();
      small.drawString(c.getName().toUpperCase(), x + 5.0F, DropdownStyle.textY(small, y + LABEL_H / 2.0F + 1.0F), DropdownStyle.TEXT_FAINT.getRGB());
   }

   private float switchX(float x, float w) {
      return x + w - 7.0F - Widgets.SWITCH_W;
   }

   private void drawRow(Module m, float x, float y, float w, int mx, int my, boolean hoverColumn) {
      float[] a = this.anim(m);
      a[0] = Widgets.toggle(m);
      boolean over = hoverColumn && DropdownStyle.hovered(x, y, w, ROW_H, mx, my);
      a[1] = Widgets.approach(a[1], over ? 1.0F : 0.0F, 22.0F, 0.01F);
      boolean selected = m == this.page.selected;
      if (a[1] > 0.01F && !selected) {
         DropdownStyle.round(x, y, w, ROW_H, 5.0F, DropdownStyle.white(Math.round(9 * a[1])));
      }

      float cy = y + ROW_H / 2.0F;
      float sx = this.switchX(x, w);
      boolean overSwitch = over && Widgets.inside(sx - 2.0F, cy - 7.0F, Widgets.SWITCH_W + 4.0F, 14.0F, mx, my);
      Widgets.drawSwitch(sx, cy - Widgets.SWITCH_H / 2.0F, a[0], overSwitch);
      float right = sx - 5.0F;
      boolean binding = this.page.binding == m;
      String key = binding ? "..." : Widgets.keyName(m.getKeyBind());
      if (key != null) {
         float cw = Widgets.chipWidth(key);
         boolean overChip = over && Widgets.inside(right - cw, cy - Widgets.CHIP_H / 2.0F, cw, Widgets.CHIP_H, mx, my);
         right -= Widgets.drawKeyChip(right, cy, key, binding, overChip) + 5.0F;
      }

      DropdownFont font = DropdownStyle.module();
      Color dim = DropdownStyle.lerp(DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, a[1] * 0.5F);
      Color text = DropdownStyle.lerp(dim, DropdownStyle.TEXT, Math.max(a[0], selected ? 1.0F : 0.0F));
      float textX = x + 9.0F;
      if (this.page.gui.isFiltering()) {
         String query = this.page.gui.filterQuery();
         if (!wtf.moonlight.gui.click.dropdown.DropdownGUI.nameMatches(m, query)) {
  // 只因设置名命中：右侧标出命中的设置数
            int hits = wtf.moonlight.gui.click.dropdown.DropdownGUI.settingMatchCount(m, query);
            if (hits > 0) {
               DropdownFont small = DropdownStyle.small();
               String tag = hits + (hits == 1 ? " setting" : " settings");
               float tw = small.getStringWidth(tag);
               small.drawString(tag, right - tw - 2.0F, DropdownStyle.textY(small, cy), Widgets.accent(200).getRGB());
               right -= tw + 6.0F;
            }
         }
      }

      font.drawString(DropdownStyle.trim(font, m.getName(), right - textX - 2.0F), textX, DropdownStyle.textY(font, cy), text.getRGB());
   }

   private void drawScrollbar(float[] r, float top, float maxScroll) {
      if (maxScroll <= 0.5F) {
         return;
      }

      float trackTop = top + 3.0F;
      float trackH = this.viewH - 6.0F;
      float thumbH = Math.max(16.0F, trackH * (this.viewH / this.contentH));
      float thumbY = trackTop + (trackH - thumbH) * Math.max(0.0F, Math.min(1.0F, this.scroll / maxScroll));
      DropdownStyle.round(r[0] + r[2] - 3.5F, thumbY, 1.5F, thumbH, 0.75F, DropdownStyle.white(45));
   }

   void mouseClicked(float[] r, int mx, int my, int button) {
      if (button == 0 && this.clickScriptChip(mx, my)) {
         return;
      }

  // rows are still sliding after a category switch: a click would land on whatever row ends up here
      if (this.unfold.settling()) {
         return;
      }

      float top = this.bodyTop(r);
      if (my < top || my > top + this.viewH) {
         return;
      }

      float x = r[0] + INSET;
      float w = r[2] - INSET * 2.0F;
      for (Object[] row : this.rows) {
         if (row[0] == null) {
            continue;
         }

         float y = top + (float)row[1] - this.scroll;
         if (!Widgets.inside(x, y, w, ROW_H, mx, my)) {
            continue;
         }

         Module m = (Module)row[0];
         float cy = y + ROW_H / 2.0F;
         float sx = this.switchX(x, w);
         if (button == 1 || button == 2) {
            m.toggle();
            return;
         }

         if (button != 0) {
            return;
         }

         if (Widgets.inside(sx - 2.0F, cy - 7.0F, Widgets.SWITCH_W + 4.0F, 14.0F, mx, my)) {
            m.toggle();
            return;
         }

         String key = Widgets.keyName(m.getKeyBind());
         if (key != null) {
            float cw = Widgets.chipWidth(key);
            if (Widgets.inside(sx - 5.0F - cw, cy - Widgets.CHIP_H / 2.0F, cw, Widgets.CHIP_H, mx, my)) {
               this.page.select(m, cy);
               this.page.binding = m;
               return;
            }
         }

         this.page.select(m, cy);
         return;
      }
   }

   void scroll(int direction) {
      this.scrollTarget -= direction * (ROW_H + ROW_GAP) * 2.0F;
   }

  /** anchorY：被点的分类行中心（虚拟坐标），NaN = 直接到位。 */
   void onCategoryChanged(float anchorY) {
      this.scroll = 0.0F;
      this.scrollTarget = 0.0F;
      this.highlightY = Float.NaN;
      if (Float.isNaN(anchorY)) {
         this.unfold.snap();
      } else {
         this.unfold.start(anchorY);
      }
   }

  /** 选中行当前的中心高度（虚拟坐标）；不在列表里时为 NaN。 */
   float rowCenter(Module m) {
      for (Object[] row : this.rows) {
         if (row[0] == m) {
            return this.lastTop + (float)row[1] - this.scroll + ROW_H / 2.0F;
         }
      }

      return Float.NaN;
   }

  /** ↑/↓ 在可见模块间移动选中项，并保证它在可见区域内。 */
   void move(int delta) {
      List<Module> list = this.page.visibleModules();
      if (list.isEmpty()) {
         return;
      }

      int i = list.indexOf(this.page.selected);
      int next = i < 0 ? 0 : Math.max(0, Math.min(list.size() - 1, i + delta));
      Module m = list.get(next);
      this.scrollToSelected(m);
      this.page.select(m, this.rowCenter(m));
   }

   void scrollToSelected() {
      this.scrollToSelected(this.page.selected);
   }

   private void scrollToSelected(Module target) {
      this.buildRows();
      for (Object[] row : this.rows) {
         if (row[0] == target) {
            float y = (float)row[1];
            float view = this.viewH <= 0.0F ? 200.0F : this.viewH;
            if (y < this.scrollTarget) {
               this.scrollTarget = Math.max(0.0F, y - LABEL_H);
            } else if (y + ROW_H > this.scrollTarget + view) {
               this.scrollTarget = y + ROW_H - view + 4.0F;
            }

            return;
         }
      }
   }
}
