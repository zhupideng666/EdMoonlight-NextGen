// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown;



import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.gui.hud.HudItem;
import wtf.moonlight.gui.hud.HudManager;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.RenderUtil;

/**
 * HUD 编辑页的右键菜单。
 * 空白处右键：新建 HUD（任意类型，可以重复添加），以及显示被隐藏 / 固定位置的元素；
 * 元素上右键：编辑 / 复制 / 隐藏 / 恢复大小 / 删除。
 */
public final class HudMenu {
   private static final float W = 128.0F;
   private static final float ROW_H = 16.0F;
   private static final float HEADER_H = 15.0F;
   private static final float GAP = 5.0F;
   private static final float PAD = 4.0F;
   /** 每行依次出现的间隔与单行时长。 */
   private static final float ROW_STAGGER_MS = 16.0F;
   private static final float ROW_MS = 170.0F;
   private static final Color RED = new Color(255, 69, 58);
   private final HudEditor editor;
   private final List<Row> rows = new ArrayList<>();
   /** 逻辑上是否打开（接收点击）；关闭后 anim 还会播完收起动画才真正不画。 */
   private boolean open;
   private long openedAt;
   // 展开弹簧：轻微过冲，背景从锚点一侧长出来；关闭时同一个弹簧收回
   private final DropdownSpring anim = new DropdownSpring(24.0F, 0.74F, false);
   /** 菜单是在点击处上方展开的（贴近屏幕底边时），此时从底边往上长。 */
   private boolean upward;
   // 悬停高亮块在行之间滑动，而不是逐行硬切
   private float hlY = Float.NaN;
   private float hlAlpha;
   private float hlRed;
   private float x;
   private float y;
   private float h;
   /** 打开菜单处的 HUD 坐标（新建的 HUD 放在这里）。 */
   private float placeX;
   private float placeY;

   /** header=true 为分组标题；action 为空表示不可点。 */
   private static final class Row {
      final String text;
      final boolean header;
      final boolean destructive;
      final Runnable action;
      final String hint;

      Row(String text, boolean header, boolean destructive, String hint, Runnable action) {
         this.text = text;
         this.header = header;
         this.destructive = destructive;
         this.hint = hint;
         this.action = action;
      }
   }

   HudMenu(HudEditor editor) {
      this.editor = editor;
   }

   boolean isOpen() {
      return this.open;
   }

   void close() {
      this.open = false;
      this.anim.setTarget(false);
   }

   /** 不播收起动画，直接隐藏（ClickGUI 关闭时用，避免下次打开残留一帧）。 */
   void hide() {
      this.close();
      this.anim.reset(0.0F);
   }

   /**
    * 在虚拟坐标 (vx, vy) 打开；(sx, sy) 为对应的 HUD 坐标；target 为右键点中的元素（可为 null）。
    */
   void open(float vx, float vy, float sx, float sy, HudItem target, float screenW, float screenH) {
      this.rows.clear();
      this.placeX = sx;
      this.placeY = sy;
      if (target != null) {
         this.editor.selectedId = target.id();
         this.rows.add(new Row(target.title(), true, false, null, null));
         if (target.custom()) {
            this.rows.add(new Row("Duplicate", false, false, null, () -> this.editor.duplicate(target)));
         }

         if (target.toggleable()) {
            this.rows.add(new Row("Hide", false, false, null, () -> {
               target.setVisible(false);
               HudEditor.save();
            }));
         }

         SliderValue scale = scaleOf(target);
         if (scale != null && Math.abs(scale.getValue() - 1.0F) > 1.0E-3F) {
            this.rows.add(new Row("Reset size", false, false, Math.round(scale.getValue() * 100.0F) + "%", () -> {
               scale.setValue(1.0F);
               HudEditor.save();
            }));
         }

         if (target.custom()) {
            this.rows.add(new Row("Delete", false, true, "Del", () -> this.editor.delete(target)));
         }
      } else {
         this.rows.add(new Row("New HUD", true, false, null, null));
         for (String type : HudManager.TYPES) {
            this.rows.add(new Row(type, false, false, null, () -> this.editor.create(type, this.placeX, this.placeY)));
         }

         // 隐藏的元素、以及在屏幕上点不到的固定元素（Island、Scoreboard）
         List<Row> extra = new ArrayList<>();
         for (HudItem item : HudManager.get().items()) {
            boolean hidden = item.toggleable() && !item.visible();
            boolean unreachable = item.visible() && (!item.movable() || item.bounds() == null);
            if (hidden || unreachable) {
               extra.add(new Row(item.title(), false, false, hidden ? "Show" : "Edit", () -> {
                  if (!item.visible()) {
                     item.setVisible(true);
                  }

                  this.editor.selectedId = item.id();
                  HudEditor.save();
               }));
            }
         }

         if (!extra.isEmpty()) {
            this.rows.add(new Row("Elements", true, false, null, null));
            this.rows.addAll(extra);
         }
      }

      this.h = PAD * 2.0F;
      for (int i = 0; i < this.rows.size(); i++) {
         Row r = this.rows.get(i);
         this.h += r.header ? HEADER_H + (i > 0 ? GAP : 0.0F) : ROW_H;
      }

      // 靠近边缘时向左 / 向上展开
      this.x = vx + W + 4.0F > screenW ? vx - W : vx;
      this.upward = vy + this.h + 4.0F > screenH;
      this.y = this.upward ? Math.max(4.0F, vy - this.h) : vy;
      this.open = true;
      this.openedAt = System.currentTimeMillis();
      // 新菜单总是从零开始长（位置可能换了），高亮也重新出现
      this.anim.reset(0.0F);
      this.anim.setTarget(true);
      this.hlY = Float.NaN;
      this.hlAlpha = 0.0F;
   }

   private static SliderValue scaleOf(HudItem item) {
      for (Value v : item.settings()) {
         if (v.getName().equals("Scale") && v instanceof SliderValue s) {
            return s;
         }
      }

      return null;
   }

   boolean contains(int mx, int my) {
      return this.open && mx >= this.x && mx <= this.x + W && my >= this.y && my <= this.y + this.h;
   }

   void draw(int mx, int my) {
      float s = this.anim.get();
      if (!this.open && s <= 0.001F) {
         return;
      }

      // p：0..1 的进度（透明度等用）；s 可能略过冲到 1.02，只用于背景高度，形成一点回弹
      float p = Math.max(0.0F, Math.min(1.0F, s));
      float prev = DropdownStyle.alpha();
      float fade = Math.min(1.0F, p * 1.8F);
      DropdownStyle.setAlpha(prev * fade);
      // 背景从锚点一侧长出（向下展开从顶边、向上展开从底边），同时朝锚点方向轻移 4 单位；不缩放，文字保持清晰
      float bgH = Math.max(14.0F, this.h * (0.35F + 0.65F * Math.min(1.02F, s)));
      float shift = (1.0F - p) * 4.0F * (this.upward ? 1.0F : -1.0F);
      float bgY = (this.upward ? this.y + this.h - bgH : this.y) + shift;
      // 与 ClickGUI 面板同一底色 / 透明度（Panel Alpha）
      DropdownStyle.round(this.x, bgY, W, bgH, 7.0F, DropdownStyle.panel());
      clip(this.x, bgY, W, bgH);
      DropdownFont label = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      long now = System.currentTimeMillis();
      boolean interactive = this.open && p > 0.95F;
      // 先找悬停行，让高亮块滑过去
      float hoverY = Float.NaN;
      boolean hoverRed = false;
      float cy = this.y + PAD;
      for (int i = 0; i < this.rows.size(); i++) {
         Row r = this.rows.get(i);
         if (r.header) {
            cy += HEADER_H + (i > 0 ? GAP : 0.0F);
            continue;
         }

         if (interactive && mx >= this.x + 3.0F && mx <= this.x + W - 3.0F && my >= cy && my < cy + ROW_H) {
            hoverY = cy;
            hoverRed = r.destructive;
         }

         cy += ROW_H;
      }

      if (!Float.isNaN(hoverY)) {
         this.hlY = Float.isNaN(this.hlY) || this.hlAlpha < 0.02F ? hoverY : RenderUtil.animate(this.hlY, hoverY, 22.0F);
      }

      this.hlAlpha = RenderUtil.animate(this.hlAlpha, Float.isNaN(hoverY) ? 0.0F : 1.0F, 18.0F);
      this.hlRed = RenderUtil.animate(this.hlRed, hoverRed ? 1.0F : 0.0F, 18.0F);
      if (!Float.isNaN(this.hlY) && this.hlAlpha > 0.02F) {
         // 与模块页选中行同一记号：浅底 + 左侧主题色短条；删除项换成红色
         float hy = this.hlY + shift;
         if (this.hlRed > 0.02F) {
            DropdownStyle.round(this.x + 3.0F, hy, W - 6.0F, ROW_H, 5.0F, new Color(255, 69, 58, Math.round(50 * this.hlAlpha * this.hlRed)));
         }

         DropdownStyle.drawSelection(this.x + 3.0F, hy, W - 6.0F, ROW_H, this.hlAlpha * (1.0F - this.hlRed));
      }

      cy = this.y + PAD;
      for (int i = 0; i < this.rows.size(); i++) {
         Row r = this.rows.get(i);
         float gap = r.header && i > 0 ? GAP : 0.0F;
         float rowH = r.header ? HEADER_H : ROW_H;
         cy += gap;
         // 打开时各行按顺序（离锚点近的先）淡入并滑到位；关闭时整体随进度淡出
         int order = this.upward ? this.rows.size() - 1 - i : i;
         float rp = this.open ? smooth((now - this.openedAt - order * ROW_STAGGER_MS) / ROW_MS) : p;
         if (rp > 0.01F) {
            DropdownStyle.setAlpha(prev * fade * rp);
            float ry = cy + shift + (1.0F - rp) * 3.0F * (this.upward ? 1.0F : -1.0F);
            if (r.header) {
               small.drawString(r.text.toUpperCase(), this.x + 9.0F, DropdownStyle.textY(small, ry + HEADER_H / 2.0F + 1.0F), DropdownStyle.TEXT_FAINT.getRGB());
            } else {
               // 高亮块经过时文字逐渐变白
               float near = Float.isNaN(this.hlY) ? 0.0F : this.hlAlpha * Math.max(0.0F, 1.0F - Math.abs(this.hlY - cy) / ROW_H);
               Color base = r.destructive ? RED : DropdownStyle.TEXT;
               Color tc = DropdownStyle.lerp(base, Color.WHITE, near);
               label.drawString(DropdownStyle.trim(label, r.text, W - 46.0F), this.x + 9.0F, DropdownStyle.textY(label, ry + ROW_H / 2.0F), tc.getRGB());
               if (r.hint != null) {
                  small.drawString(r.hint, this.x + W - 9.0F - small.getStringWidth(r.hint), DropdownStyle.textY(small, ry + ROW_H / 2.0F), DropdownStyle.TEXT_FAINT.getRGB());
               }
            }
         }

         cy += rowH;
      }

      RenderUtil.stopGlScissor();
      DropdownStyle.setAlpha(prev);
   }

   private static void clip(float x, float y, float w, float h) {
      wtf.moonlight.Client.INSTANCE.getDropdownGUI().scissor(x, y, w, h);
   }

   private static float smooth(float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      float f = 1.0F - t;
      return 1.0F - f * f * f;
   }

   /** 菜单打开时的任何点击：点在行上执行，然后关闭；点在外面只关闭。总是消费这次点击。 */
   void mouseClicked(int mx, int my, int button) {
      if (button == 0 && this.contains(mx, my)) {
         float cy = this.y + PAD;
         for (int i = 0; i < this.rows.size(); i++) {
            Row r = this.rows.get(i);
            if (r.header) {
               cy += HEADER_H + (i > 0 ? GAP : 0.0F);
               continue;
            }

            if (my >= cy && my < cy + ROW_H) {
               if (r.action != null) {
                  this.close();
                  r.action.run();
               }

               return;
            }

            cy += ROW_H;
         }

         return;
      }

      this.close();
   }
}
