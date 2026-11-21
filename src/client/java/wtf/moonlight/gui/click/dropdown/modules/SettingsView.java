package wtf.moonlight.gui.click.dropdown.modules;



import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownSpring;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.component.Settings;
import wtf.moonlight.gui.click.dropdown.modules.preview.PreviewCard;
import wtf.moonlight.gui.click.dropdown.component.impl.BooleanComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.ColorPickerComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.MessageListComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.ModeComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.MultiBooleanComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.StringComponent;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 一个模块在右栏里的设置视图（按模块缓存，切回来时滚动位置、展开状态、颜色选择器状态都保留）。
 * Raven registerGroup 的显式分组优先；其他模块设置多时（Group Settings 打开且可见项 ≥ 7）按类型分组成
 * 可折叠卡片：Modes / Toggles / Values / Colors / Text，组内保持模块里声明的顺序；设置少时只有一张不带标题的卡片。
 */
final class SettingsView {
   static final float SECTION_GAP = 6.0F;
   static final float SECTION_HEADER_H = 18.0F;
   static final float CARD_PAD = 3.0F;
   private static final int GROUP_THRESHOLD = 7;
   private static final String[] GROUPS = {"Modes", "Toggles", "Values", "Colors", "Text"};

   final Module module;
   final List<Component> components = new ArrayList<>();
   private final List<Section> groups = new ArrayList<>();
   private final List<Section> declaredGroups = new ArrayList<>();
   private final Section flat = new Section(null);
   private boolean hasDeclaredGroups;
   final PreviewCard preview;
   float scroll;
   float scrollTarget;
   float contentH;

   static final class Section {
      final String title;
      final List<Component> items = new ArrayList<>();
      final DropdownSpring open = new DropdownSpring(19.0F, 0.88F, true);
      // 本帧布局：卡片 y 与当前（含折叠动画的）高度
      float y;
      float h;

      Section(String title) {
         this.title = title;
      }

      int visibleCount() {
         int n = 0;
         for (Component c : this.items) {
            if (c.isVisible()) {
               n++;
            }
         }

         return n;
      }
   }

   /** 建立时模块的设置数量（变了就重建）。 */
   final int valueCount;

   SettingsView(Module module) {
      this.module = module;
      this.valueCount = module.getValues().size();
      for (int i = 0; i < GROUPS.length; i++) {
         this.groups.add(new Section(GROUPS[i]));
      }

      Section declared = null;
      for (Value value : module.getValues()) {
         Component c = Settings.componentFor(value);
         if (c == null) {
            continue;
         }

         this.components.add(c);
         this.flat.items.add(c);
         this.groups.get(groupOf(c)).items.add(c);
         if (value instanceof LabelValue label && label.isHeader()) {
            this.hasDeclaredGroups = true;
            declared = new Section(label.getName());
            this.declaredGroups.add(declared);
         } else {
            if (declared == null) {
               declared = new Section(null);
               this.declaredGroups.add(declared);
            }
            declared.items.add(c);
         }
      }

      this.preview = PreviewCard.of(module);
   }

   private static int groupOf(Component c) {
      if (c instanceof ModeComponent || c instanceof MultiBooleanComponent || c instanceof CatalogComponent) {
         return 0;
      } else if (c instanceof BooleanComponent) {
         return 1;
      } else if (c instanceof ColorPickerComponent) {
         return 3;
      } else {
         return c instanceof StringComponent || c instanceof MessageListComponent ? 4 : 2;
      }
   }

   int visibleCount() {
      return this.flat.visibleCount();
   }

   /** 当前要显示的分组（空组不显示）。Raven 的显式分组不能再按控件类型拆开。 */
   List<Section> sections() {
      List<Section> out = new ArrayList<>();
      boolean grouped = DropdownStyle.setting().dropdownGroups.get();
      if (grouped && this.hasDeclaredGroups) {
         for (Section s : this.declaredGroups) {
            if (s.visibleCount() > 0) {
               out.add(s);
            }
         }
      } else if (grouped && this.visibleCount() >= GROUP_THRESHOLD) {
         for (Section s : this.groups) {
            if (s.visibleCount() > 0) {
               out.add(s);
            }
         }
      } else if (this.visibleCount() > 0) {
         out.add(this.flat);
      }

      return out;
   }

   private static float bodyHeight(Section s, float w) {
      float h = 0.0F;
      for (Component c : s.items) {
         if (c.isVisible()) {
            c.setWidth(w);
            h += c.getHeight();
         }
      }

      return h + CARD_PAD * 2.0F;
   }

   /** 布局：从 y=0（内容坐标）开始排卡片；返回内容总高度。 */
   float layout(float w) {
      float y = 0.0F;
      if (this.preview != null) {
         y += this.preview.height() + SECTION_GAP;
      }

      for (Section s : this.sections()) {
         float header = s.title == null ? 0.0F : SECTION_HEADER_H;
         float open = s.title == null ? 1.0F : Math.max(0.0F, Math.min(1.0F, s.open.get()));
         if (!Widgets.animated()) {
            open = s.open.getTarget();
         }

         s.y = y;
         s.h = header + bodyHeight(s, w - CARD_PAD * 2.0F + 0.0F) * open;
         y += s.h + SECTION_GAP;
      }

      this.contentH = Math.max(0.0F, y - SECTION_GAP);
      return this.contentH;
   }

   /** 画在 (x, top)；top 已含滚动，unfold 给每个块加切换偏移。clipTop/clipBottom 为可见区域（虚拟坐标）。 */
   void draw(SettingsPane pane, float x, float top, float w, float clipTop, float clipBottom, int mx, int my, boolean hover, Unfold unfold) {
      float baseAlpha = DropdownStyle.alpha();
      try {
         if (this.preview != null) {
            float[] mo = unfold.motion(top + this.preview.height() / 2.0F);
            float py = top + mo[0];
            if (mo[1] > 0.01F && py + this.preview.height() > clipTop && py < clipBottom) {
               DropdownStyle.setAlpha(baseAlpha * mo[1]);
               this.preview.draw(pane.page.gui, x, py, w, mx, my);
            }
         }

         for (Section s : this.sections()) {
            float[] mo = unfold.motion(top + s.y + s.h / 2.0F);
            if (mo[1] <= 0.01F) {
               continue;
            }

            DropdownStyle.setAlpha(baseAlpha * mo[1]);
            this.drawSection(pane, s, x, top + s.y + mo[0], w, clipTop, clipBottom, mx, my, hover);
         }
      } finally {
         DropdownStyle.setAlpha(baseAlpha);
      }
   }

   private void drawSection(SettingsPane pane, Section s, float x, float y, float w, float clipTop, float clipBottom, int mx, int my, boolean hover) {
      DropdownFont small = DropdownStyle.small();
      if (y > clipBottom || y + s.h < clipTop) {
         return;
      }

      DropdownStyle.round(x, y, w, s.h, 6.0F, DropdownStyle.white(7));
      float bodyY = y;
      if (s.title != null) {
         float cy = y + SECTION_HEADER_H / 2.0F + 0.5F;
         boolean overHeader = hover && DropdownStyle.hovered(x, y, w, SECTION_HEADER_H, mx, my);
         float open = Math.max(0.0F, Math.min(1.0F, s.open.get()));
         small.drawString(s.title.toUpperCase(), x + 8.0F, DropdownStyle.textY(small, cy),
            (overHeader ? DropdownStyle.TEXT_DIM : DropdownStyle.TEXT_FAINT).getRGB());
         String count = String.valueOf(s.visibleCount());
         float chevronX = x + w - 9.0F;
         small.drawString(count, chevronX - 7.0F - small.getStringWidth(count), DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
         DropdownStyle.drawChevron(chevronX, cy, 5.0F, Widgets.animated() ? open : s.open.getTarget(),
            overHeader ? DropdownStyle.TEXT_DIM : DropdownStyle.TEXT_FAINT);
         bodyY += SECTION_HEADER_H;
      }

      float bodyH = y + s.h - bodyY;
      if (bodyH <= 0.5F) {
         return;
      }

      // 折叠动画中按当前高度裁剪
      pane.page.gui.scissor(x, bodyY, w, bodyH);
      try {
         float cy = bodyY + CARD_PAD;
         for (Component c : s.items) {
            if (!c.isVisible()) {
               continue;
            }

            c.setX(x + CARD_PAD);
            c.setY(cy);
            c.setWidth(w - CARD_PAD * 2.0F);
            float h = c.getHeight();
            if (cy + h > Math.max(clipTop, bodyY) && cy < Math.min(clipBottom, bodyY + bodyH)) {
               c.drawScreen(mx, my);
            }

            cy += h;
         }
      } finally {
         RenderUtil.stopGlScissor();
      }
   }

   /** 点击：先看分组标题（折叠），再转发给落在可见区域内的组件；其余组件只失去输入焦点。 */
   void mouseClicked(float x, float top, float w, float clipTop, float clipBottom, int mx, int my, int button) {
      boolean inView = my >= clipTop && my <= clipBottom;
      if (inView && this.preview != null && this.preview.mouseClicked(mx, my, button)) {
         return;
      }

      for (Section s : this.sections()) {
         float y = top + s.y;
         if (s.title != null && inView && button == 0 && Widgets.inside(x, y, w, SECTION_HEADER_H, mx, my)) {
            s.open.setTarget(s.open.getTarget() < 0.5F);
            this.blurInputs();
            return;
         }
      }

      for (Section s : this.sections()) {
         float y = top + s.y;
         float bodyY = y + (s.title == null ? 0.0F : SECTION_HEADER_H);
         float bodyBottom = Math.min(clipBottom, y + s.h);
         boolean live = inView && my >= Math.max(bodyY, clipTop) && my <= bodyBottom && (s.title == null || s.open.get() > 0.7F);
         for (Component c : s.items) {
            if (!c.isVisible()) {
               continue;
            }

            if (live) {
               c.mouseClicked(mx, my, button);
            } else {
               blur(c);
            }
         }
      }
   }

   void mouseReleased(int mx, int my, int state) {
      // 总是转发：拖动中的滑条/取色在任何位置松开都能结束
      for (Component c : this.components) {
         c.mouseReleased(mx, my, state);
      }
   }

   void keyTyped(char typedChar, int keyCode) {
      for (Component c : this.components) {
         c.keyTyped(typedChar, keyCode);
      }
   }

   boolean isTyping() {
      for (Component c : this.components) {
         if (c instanceof StringComponent s && s.isInputting()) {
            return true;
         }

         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent k && k.isListening()) {
            return true;
         }
      }

      return MessageListComponent.isTyping() || CatalogComponent.isTyping();
   }

   void blurInputs() {
      this.components.forEach(SettingsView::blur);
   }

   private static void blur(Component c) {
      if (c instanceof StringComponent s) {
         s.blur();
      } else if (c instanceof MessageListComponent l) {
         l.blur();
      } else if (c instanceof CatalogComponent g) {
         g.blur();
      } else if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent k) {
         k.blur();
      }
   }
}
