package wtf.moonlight.gui.loadout;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * 右键 / "+" 弹出的竖排菜单（窗口内坐标），样式与 HUD 编辑页的右键菜单一致：
 * 大写淡色分组标题、Inter 14 的行、右侧淡色快捷键提示，悬停是滑动的浅底 + 主题色短条，删除类行为红色。点菜单外面关闭。
 */
final class MapMenu {
   /** label 为 null 时是分组标题（header 文本放在 hint 里）。 */
   record Entry(String label, String hint, boolean danger, Runnable action) {
      Entry(String label, boolean danger, Runnable action) {
         this(label, null, danger, action);
      }

      static Entry header(String title) {
         return new Entry(null, title, false, null);
      }

      boolean isHeader() {
         return this.label == null;
      }
   }

   private static final float W = 128.0F;
   private static final float ROW_H = 16.0F;
   private static final float HEADER_H = 15.0F;
   private static final float GAP = 5.0F;
   private static final float PAD = 4.0F;
   private static final Color RED = new Color(255, 69, 58);

   private final List<Entry> entries = new ArrayList<>();
   private float x;
   private float y;
   private boolean open;
   private long openedAt;
   /** 关闭的时刻：之后 CLOSE_MS 内继续画淡出，不接收点击。 */
   private long closedAt;
   private static final float OPEN_MS = 140.0F;
   private static final float CLOSE_MS = 90.0F;
   private float hlY = Float.NaN;
   private float hlAlpha;
   private float hlRed;

   boolean isOpen() {
      return this.open;
   }

   void open(float x, float y, List<Entry> entries) {
      this.entries.clear();
      this.entries.addAll(entries);
      this.x = x;
      this.y = y;
      this.open = !entries.isEmpty();
      this.openedAt = System.currentTimeMillis();
      this.hlY = Float.NaN;
      this.hlAlpha = 0.0F;
   }

   void close() {
      if (this.open) {
         this.closedAt = System.currentTimeMillis();
      }
      this.open = false;
   }

   private float height() {
      float h = PAD * 2.0F;
      for (int i = 0; i < this.entries.size(); i++) {
         h += this.entries.get(i).isHeader() ? HEADER_H + (i > 0 ? GAP : 0.0F) : ROW_H;
      }
      return h;
   }

   void draw(MapUi ui, int sw, int sh) {
      long now = System.currentTimeMillis();
      float p;
      if (this.open) {
         p = Math.min(1.0F, (now - this.openedAt) / OPEN_MS);
      } else {
         // 收起：从关闭那一刻的进度往回淡出
         float from = Math.min(1.0F, (this.closedAt - this.openedAt) / OPEN_MS);
         p = from * (1.0F - (now - this.closedAt) / CLOSE_MS);
         if (p <= 0.01F || this.entries.isEmpty()) {
            return;
         }
      }
      // 打开：三次缓出；收起：二次（同旧版菜单）
      p = this.open ? 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p) : p * p;
      boolean interactive = this.open;
      float h = this.height();
      float mx = Math.max(4.0F, Math.min(this.x, sw - W - 4.0F));
      float my = Math.max(4.0F, Math.min(this.y, sh - h - 4.0F));
      if (interactive) {
         ui.hit(0, 0, sw, sh, this::close);
         ui.hitRight(0, 0, sw, sh, this::close);
      }
      // 打开时淡入并朝下滑 3 单位，关闭时原路淡出（和 HUD 菜单一样短促）
      float prev = DropdownStyle.alpha();
      DropdownStyle.setAlpha(prev * p);
      my -= (1.0F - p) * 4.0F;
      try {
         MapUi.dropShadow(mx, my, W, h, 8.0F, 1.0F);
         Draw2D.round(mx, my, W, h, 8.0F, MapUi.panel());
         if (interactive) {
            ui.hit(mx, my, W, h, () -> { });
         }

         float hoverY = Float.NaN;
         boolean hoverRed = false;
         float cy = my + PAD;
         for (int i = 0; i < this.entries.size(); i++) {
            Entry e = this.entries.get(i);
            if (e.isHeader()) {
               cy += HEADER_H + (i > 0 ? GAP : 0.0F);
               continue;
            }
            if (interactive && ui.hover(mx + 3.0F, cy, W - 6.0F, ROW_H - 0.01F)) {
               hoverY = cy;
               hoverRed = e.danger();
            }
            cy += ROW_H;
         }
         if (!Float.isNaN(hoverY)) {
            this.hlY = Float.isNaN(this.hlY) || this.hlAlpha < 0.02F ? hoverY : RenderUtil.animate(this.hlY, hoverY, 22.0F);
         }
         this.hlAlpha = RenderUtil.animate(this.hlAlpha, Float.isNaN(hoverY) ? 0.0F : 1.0F, 18.0F);
         this.hlRed = RenderUtil.animate(this.hlRed, hoverRed ? 1.0F : 0.0F, 18.0F);
         if (!Float.isNaN(this.hlY) && this.hlAlpha > 0.02F) {
            if (this.hlRed > 0.02F) {
               DropdownStyle.round(mx + 3.0F, this.hlY, W - 6.0F, ROW_H, 5.0F, new Color(255, 69, 58, Math.round(50 * this.hlAlpha * this.hlRed)));
            }
            DropdownStyle.drawSelection(mx + 3.0F, this.hlY, W - 6.0F, ROW_H, this.hlAlpha * (1.0F - this.hlRed));
         }

         DropdownFont label = DropdownStyle.label();
         DropdownFont small = DropdownStyle.small();
         cy = my + PAD;
         for (int i = 0; i < this.entries.size(); i++) {
            Entry e = this.entries.get(i);
            if (e.isHeader()) {
               cy += i > 0 ? GAP : 0.0F;
               small.drawString(e.hint().toUpperCase(java.util.Locale.ROOT), mx + 9.0F, DropdownStyle.textY(small, cy + HEADER_H / 2.0F + 1.0F),
                  MapUi.FAINT);
               cy += HEADER_H;
               continue;
            }
            float near = Float.isNaN(this.hlY) ? 0.0F : this.hlAlpha * Math.max(0.0F, 1.0F - Math.abs(this.hlY - cy) / ROW_H);
            Color tc = DropdownStyle.lerp(e.danger() ? RED : DropdownStyle.TEXT, Color.WHITE, near);
            label.drawString(DropdownStyle.trim(label, e.label(), W - 46.0F), mx + 9.0F, DropdownStyle.textY(label, cy + ROW_H / 2.0F), tc.getRGB());
            if (e.hint() != null) {
               small.drawString(e.hint(), mx + W - 9.0F - small.getStringWidth(e.hint()), DropdownStyle.textY(small, cy + ROW_H / 2.0F), MapUi.FAINT);
            }
            Runnable action = e.action();
            if (action != null && interactive) {
               ui.hit(mx + 3.0F, cy, W - 6.0F, ROW_H, () -> {
                  this.close();
                  action.run();
               });
            }
            cy += ROW_H;
         }
      } finally {
         DropdownStyle.setAlpha(prev);
      }
   }
}
