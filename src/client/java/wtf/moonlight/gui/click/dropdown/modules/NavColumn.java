package wtf.moonlight.gui.click.dropdown.modules;



import java.awt.Color;
import java.util.Map;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.MoonIcon;
import wtf.moonlight.module.Categor;

/**
 * 左栏：顶部月牙 + 客户端名，下面是分类。选中项是一块滑动的主题色浅底 + 左侧短亮条，
 * 切换时滑块弹过去（与底部分段栏同一手感）；右侧淡色数字是该分类已开启的模块数（搜索时为匹配数）。
 */
final class NavColumn {
   private static final float BRAND_H = 40.0F;
   private static final float ITEM_H = 22.0F;
   private static final float ITEM_GAP = 2.0F;
   private static final float INSET = 6.0F;
   private final ModulesPage page;
   private float highlightY = Float.NaN;
   private final float[] hover;

   NavColumn(ModulesPage page) {
      this.page = page;
      this.hover = new float[page.categories.size()];
   }

  /** 分类多到放不下时压缩行高，不溢出卡片。 */
   private float itemH(float[] r) {
      int n = this.page.categories.size();
      float avail = r[3] - BRAND_H - 26.0F;
      return n == 0 ? ITEM_H : Math.max(14.0F, Math.min(ITEM_H, avail / n - ITEM_GAP));
   }

   private float itemY(float[] r, int i) {
      return r[1] + BRAND_H + i * (this.itemH(r) + ITEM_GAP);
   }

   void draw(float[] r, int mx, int my, boolean hoverColumn) {
      this.drawBrand(r);
      Map<Categor, int[]> stats = this.page.stats();
      boolean filtering = this.page.gui.isFiltering();
      float itemH = this.itemH(r);
      int index = this.page.categories.indexOf(this.page.category);
      float targetY = index < 0 ? 0.0F : this.itemY(r, index);
      if (Float.isNaN(this.highlightY)) {
         this.highlightY = targetY;
      }

      this.highlightY = Widgets.approach(this.highlightY, targetY, 18.0F, 0.05F);
      float x = r[0] + INSET;
      float w = r[2] - INSET * 2.0F;
      if (index >= 0) {
  // 搜索时分类不再是“当前视图”，选中块淡一些
         int a = filtering ? 18 : 34;
         DropdownStyle.round(x, this.highlightY, w, itemH, 5.0F, Widgets.accent(a));
         DropdownStyle.round(x + 1.5F, this.highlightY + itemH * 0.28F, 2.0F, itemH * 0.44F, 1.0F, DropdownStyle.accent());
      }

      DropdownFont font = DropdownStyle.module();
      DropdownFont small = DropdownStyle.small();
      for (int i = 0; i < this.page.categories.size(); i++) {
         Categor c = this.page.categories.get(i);
         float y = this.itemY(r, i);
         boolean over = hoverColumn && Widgets.inside(x, y, w, itemH, mx, my);
         this.hover[i] = Widgets.approach(this.hover[i], over ? 1.0F : 0.0F, 20.0F, 0.01F);
         if (this.hover[i] > 0.01F && i != index) {
            DropdownStyle.round(x, y, w, itemH, 5.0F, DropdownStyle.white(Math.round(10 * this.hover[i])));
         }

         int[] s = stats.get(c);
         boolean selected = i == index;
         boolean empty = filtering && s[2] == 0;
         Color text = empty ? DropdownStyle.TEXT_FAINT
            : selected ? DropdownStyle.TEXT
            : DropdownStyle.lerp(DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, this.hover[i] * 0.6F);
         float cy = y + itemH / 2.0F;
         String count = filtering ? String.valueOf(s[2]) : DropdownStyle.setting().dropdownCount.get() ? String.valueOf(s[0]) : null;
         float countW = count == null ? 0.0F : small.getStringWidth(count);
         float textX = x + 10.0F;
         font.drawString(DropdownStyle.trim(font, c.getName(), w - 14.0F - countW - 4.0F), textX, DropdownStyle.textY(font, cy), text.getRGB());
         if (count != null && (filtering || s[0] > 0)) {
            Color cc = filtering && s[2] > 0 ? DropdownStyle.accent() : DropdownStyle.TEXT_FAINT;
            small.drawString(count, x + w - 6.0F - countW, DropdownStyle.textY(small, cy), cc.getRGB());
         }
      }

  // 底部：搜索提示（岛关闭且没开搜索栏时不提示）
      if (DropdownStyle.setting().dropdownSearch.get()) {
         String hint = filtering ? "Esc  clear search" : "Ctrl+F  search";
         small.drawString(DropdownStyle.trim(small, hint, w - 4.0F), x + 4.0F, DropdownStyle.textY(small, r[1] + r[3] - 12.0F), DropdownStyle.TEXT_FAINT.getRGB());
      }
   }

  /** 月牙 + 柔光 + 客户端名。光晕克制：只在月牙背后，很淡。 */
   private void drawBrand(float[] r) {
      float cx = r[0] + 17.0F;
      float cy = r[1] + BRAND_H / 2.0F;
      if (DropdownStyle.setting().dropdownGlow.get()) {
  // 光晕限制在卡片内，不溢出到卡片外
         this.page.gui.scissor(r[0], r[1], r[2], r[3]);
         MoonIcon.drawGlow(cx, cy, 46.0F, Widgets.accent(70));
         wtf.moonlight.util.render.RenderUtil.stopGlScissor();
      }

      Color moon = DropdownStyle.lerp(new Color(232, 234, 246), DropdownStyle.accent(), 0.25F);
      MoonIcon.drawCrescent(cx, cy, 13.0F, moon);
      DropdownFont title = DropdownStyle.header();
      String name = Client.INSTANCE.clientName;
      title.drawString(DropdownStyle.trim(title, name, r[2] - 36.0F), r[0] + 29.0F, DropdownStyle.textY(title, cy), DropdownStyle.TEXT.getRGB());
   }

   void mouseClicked(float[] r, int mx, int my, int button) {
      if (button != 0) {
         return;
      }

      float x = r[0] + INSET;
      float w = r[2] - INSET * 2.0F;
      float itemH = this.itemH(r);
      for (int i = 0; i < this.page.categories.size(); i++) {
         if (Widgets.inside(x, this.itemY(r, i), w, itemH, mx, my)) {
            this.page.selectCategory(this.page.categories.get(i), this.itemY(r, i) + itemH / 2.0F);
            return;
         }
      }
   }
}
