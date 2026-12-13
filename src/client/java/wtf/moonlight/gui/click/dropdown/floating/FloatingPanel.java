package wtf.moonlight.gui.click.dropdown.floating;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.IComponent;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownSpring;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 一个浮动分类面板（1.8.9 Dropdown 的 CategoryPanel 移植）：标题栏 + 可滚动的模块列表。
 * 列表超过可用高度时在面板内部滚动（滚轮作用于鼠标下的面板），不整屏平移。
 */
public final class FloatingPanel implements IComponent {
   private static final float DRAG_THRESHOLD = 3.0F;
   private float x;
   private float y;
   private float dragX;
   private float dragY;
   private float pressX;
   private float pressY;
   private float width = DropdownStyle.PANEL_W;
   private float height = DropdownStyle.HEADER_H;
   private boolean pressed;
   private boolean dragging;
   private boolean moved;
   private boolean opened = true;
   private final DropdownSpring openAnimation = new DropdownSpring(17.0F, 0.9F, true);
   private final Categor category;
   private List<FloatingModule> moduleComponents;
   private float scrollTarget;
   private float scroll;
   private float bodyHeight;
   private float contentHeight;

   FloatingPanel(Categor category) {
      this.category = category;
      this.moduleComponents = rows();
   }

   private List<FloatingModule> rows() {
      List<FloatingModule> out = new ArrayList<>();
      for (Module module : Client.INSTANCE.getModuleManager().getModulesByCategory(this.category)) {
         out.add(new FloatingModule(module));
      }

      return out;
   }

   void refresh() {
      // 保留已展开模块的设置展开状态（按模块名对应）
      List<Module> open = new ArrayList<>();
      for (FloatingModule row : this.moduleComponents) {
         if (row.isOpened()) {
            open.add(row.getModule());
         }
      }

      this.moduleComponents = this.rows();
      for (FloatingModule row : this.moduleComponents) {
         if (open.contains(row.getModule())) {
            row.setOpened(true);
         }
      }
   }

   private DropdownGUI gui() {
      return INSTANCE.getDropdownGUI();
   }

   private boolean effectiveOpen() {
      if (this.gui().isFiltering()) {
         return this.matchCount() > 0;
      }

      return this.opened;
   }

   private int matchCount() {
      int count = 0;
      for (FloatingModule component : this.moduleComponents) {
         if (this.gui().matches(component.getModule())) {
            count++;
         }
      }

      return count;
   }

   private float maxBodyHeight() {
      float top = this.y + DropdownStyle.HEADER_H;
      return Math.max(DropdownStyle.ROW_H * 3.0F, this.gui().getBodyLimitY() - top);
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      this.drawScreen(mouseX, mouseY, true);
   }

   void drawScreen(int mouseX, int mouseY, boolean topmost) {
      this.update(mouseX, mouseY);
      this.openAnimation.setTarget(this.effectiveOpen());
      float open = Math.min(1.0F, this.openAnimation.get());
      this.width = DropdownStyle.PANEL_W;
      // 先量高度（不绘制），再决定可见区域与滚动范围
      float content = DropdownStyle.BODY_PAD;
      for (FloatingModule component : this.moduleComponents) {
         component.setWidth(this.width - DropdownStyle.ROW_INSET * 2.0F);
         float h = component.getVisualHeight();
         if (h > 0.0F) {
            content += h + DropdownStyle.ROW_GAP;
         }
      }

      content += DropdownStyle.BODY_PAD;
      this.contentHeight = content;
      this.bodyHeight = Math.min(content, this.maxBodyHeight());
      float maxScroll = Math.max(0.0F, this.contentHeight - this.bodyHeight);
      this.scrollTarget = Math.max(0.0F, Math.min(maxScroll, this.scrollTarget));
      this.scroll = RenderUtil.animate(this.scroll, this.scrollTarget, 18.0F);
      if (Math.abs(this.scroll - this.scrollTarget) < 0.05F) {
         this.scroll = this.scrollTarget;
      }

      float visibleBody = this.bodyHeight * open;
      this.height = DropdownStyle.HEADER_H + visibleBody;
      DropdownStyle.round(this.x, this.y, this.width, this.height, DropdownStyle.RADIUS, DropdownStyle.panel());
      this.drawHeader(mouseX, mouseY, topmost);
      float bodyTop = this.y + DropdownStyle.HEADER_H;
      if (topmost) {
         DropdownStyle.setHoverClip(this.x, bodyTop, this.width, visibleBody);
      } else {
         DropdownStyle.clearHoverClip();
      }

      if (visibleBody > 0.5F) {
         this.gui().scissor(this.x, bodyTop, this.width, visibleBody);
         float rowY = bodyTop + DropdownStyle.BODY_PAD - this.scroll;
         for (FloatingModule component : this.moduleComponents) {
            float h = component.getVisualHeight();
            component.setX(this.x + DropdownStyle.ROW_INSET);
            component.setY(rowY);
            if (h <= 0.0F) {
               continue;
            }

            // 只画可见区域内的行
            if (rowY + h > bodyTop && rowY < bodyTop + visibleBody) {
               component.drawScreen(mouseX, mouseY);
            }

            rowY += h + DropdownStyle.ROW_GAP;
         }

         RenderUtil.stopGlScissor();
         this.drawScrollbar(bodyTop, visibleBody, open);
      }

      DropdownStyle.clearHoverClip();
   }

   private void drawHeader(int mouseX, int mouseY, boolean topmost) {
      DropdownFont font = DropdownStyle.header();
      float centerY = this.y + DropdownStyle.HEADER_H / 2.0F;
      boolean filtering = this.gui().isFiltering();
      int matches = filtering ? this.matchCount() : 0;
      Color titleColor = filtering && matches == 0 ? DropdownStyle.TEXT_FAINT : DropdownStyle.TEXT;
      font.drawString(this.category.getName(), this.x + 9.0F, DropdownStyle.textY(font, centerY), titleColor.getRGB());
      String info = null;
      if (filtering) {
         info = String.valueOf(matches);
      } else if (DropdownStyle.setting().dropdownCount.get()) {
         int enabled = 0;
         for (FloatingModule component : this.moduleComponents) {
            if (component.getModule().isEnabled()) {
               enabled++;
            }
         }

         info = enabled + "/" + this.moduleComponents.size();
      }

      // 展开/收起指示：收起指向右，展开指向下，随面板展开弹簧旋转
      float open = Math.max(0.0F, Math.min(1.0F, this.openAnimation.get()));
      boolean hover = topmost && this.overHeader(mouseX, mouseY);
      Color chevron = DropdownStyle.lerp(DropdownStyle.TEXT_FAINT, DropdownStyle.TEXT_DIM, hover ? 1.0F : 0.35F);
      float chevronX = this.x + this.width - 9.0F - 1.5F;
      DropdownStyle.drawChevron(chevronX, centerY, 6.0F, open, chevron);
      if (info != null) {
         DropdownFont small = DropdownStyle.small();
         float infoRight = chevronX - 3.0F - 5.0F;
         small.drawString(info, infoRight - small.getStringWidth(info), DropdownStyle.textY(small, centerY), DropdownStyle.TEXT_FAINT.getRGB());
      }
   }

   /** 细滚动条，仅在内容超出时出现；不占用布局宽度。 */
   private void drawScrollbar(float bodyTop, float visibleBody, float open) {
      if (this.contentHeight <= this.bodyHeight + 0.5F || open < 0.9F) {
         return;
      }

      float trackTop = bodyTop + 3.0F;
      float trackH = visibleBody - 6.0F;
      float thumbH = Math.max(14.0F, trackH * (this.bodyHeight / this.contentHeight));
      float maxScroll = this.contentHeight - this.bodyHeight;
      float progress = maxScroll <= 0.0F ? 0.0F : Math.max(0.0F, Math.min(1.0F, this.scroll / maxScroll));
      float thumbY = trackTop + (trackH - thumbH) * progress;
      DropdownStyle.round(this.x + this.width - 3.5F, thumbY, 1.5F, thumbH, 0.75F, DropdownStyle.white(this.dragging ? 70 : 45));
   }

   void scroll(int mouseX, int mouseY, int direction) {
      if (!this.effectiveOpen() || this.openAnimation.get() <= 0.7F) {
         return;
      }

      // 鼠标在饰品选择器的缩略图网格上：滚轮先交给网格自己（与三栏页 SettingsPane 的顺序一致），
      // 否则披风/头饰/宠物/翅膀这类长目录只会带动外层列表，网格本身滚不动
      if (CatalogComponent.scrollHovered(direction)) {
         return;
      }

      // Shift / Ctrl + 滚轮悬停在滑条上：微调数值，不滚动
      for (FloatingModule row : this.moduleComponents) {
         if (row.wheel(mouseX, mouseY, direction)) {
            return;
         }
      }

      this.scrollTarget -= direction * DropdownStyle.ROW_H * 1.5F;
   }

  /** gametest：直接滚一段（跳过缓动），把卡片挪到可见区域。 */
   void testScrollBy(float dy) {
      this.scrollTarget += dy;
      this.scroll += dy;
   }

  /** gametest：位置/可见高度/内容高度/滚动。 */
   String testState() {
      return "x=" + this.x + " y=" + this.y + " w=" + this.width + " h=" + this.height
         + " body=" + this.bodyHeight + " content=" + this.contentHeight + " scroll=" + this.scrollTarget;
   }

  /** gametest：当前滚动目标。 */
   float testScrollTarget() {
      return this.scrollTarget;
   }

   void scrollTo(Module module) {
      float offset = DropdownStyle.BODY_PAD;
      for (FloatingModule row : this.moduleComponents) {
         float h = row.getVisualHeight();
         if (h <= 0.0F) {
            continue;
         }

         if (row.getModule() == module) {
            this.scrollTarget = Math.max(0.0F, offset - DropdownStyle.BODY_PAD);
            return;
         }

         offset += h + DropdownStyle.ROW_GAP;
      }
   }

   boolean contains(int mouseX, int mouseY) {
      return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y && mouseY <= this.y + this.height;
   }

   private boolean overHeader(int mouseX, int mouseY) {
      return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y && mouseY <= this.y + DropdownStyle.HEADER_H;
   }

   private boolean overBody(int mouseX, int mouseY) {
      float bodyTop = this.y + DropdownStyle.HEADER_H;
      return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= bodyTop && mouseY <= this.y + this.height;
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      if (this.overHeader(mouseX, mouseY)) {
         if (mouseButton == 0) {
            this.pressed = true;
            this.pressX = mouseX;
            this.pressY = mouseY;
            this.dragX = this.x - mouseX;
            this.dragY = this.y - mouseY;
         } else if (mouseButton == 1) {
            this.opened = !this.opened;
            this.dismissLoadouts();
         }

         this.blurInputs();
         return;
      }

      boolean inBody = this.effectiveOpen() && this.openAnimation.get() > 0.7F && this.overBody(mouseX, mouseY);
      for (FloatingModule component : this.moduleComponents) {
         if (inBody && component.getVisualHeight() > 0.0F) {
            component.mouseClicked(mouseX, mouseY, mouseButton);
         } else {
            component.mouseClicked(Integer.MIN_VALUE / 2, Integer.MIN_VALUE / 2, mouseButton);
         }
      }
   }

   void blurInputs() {
      this.moduleComponents.forEach(FloatingModule::blurInputs);
   }

   /** 面板收起时，里面的 Loadout 小窗一起收回。 */
   private void dismissLoadouts() {
      for (FloatingModule row : this.moduleComponents) {
         LoadoutComponent loadout = row.loadout();
         if (loadout != null) {
            loadout.dismiss();
         }
      }
   }

   boolean isTyping() {
      for (FloatingModule row : this.moduleComponents) {
         if (row.isTyping()) {
            return true;
         }
      }

      return false;
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      this.moduleComponents.forEach(component -> component.keyTyped(typedChar, keyCode));
   }

   @Override
   public void mouseReleased(int mouseX, int mouseY, int state) {
      if (state == 0) {
         if (this.pressed && !this.dragging && this.overHeader(mouseX, mouseY)) {
            this.opened = !this.opened;
            this.dismissLoadouts();
         }

         this.pressed = false;
         this.dragging = false;
      }

      this.moduleComponents.forEach(component -> component.mouseReleased(mouseX, mouseY, state));
   }

   private void update(int mouseX, int mouseY) {
      if (this.pressed && !this.dragging && (Math.abs(mouseX - this.pressX) > DRAG_THRESHOLD || Math.abs(mouseY - this.pressY) > DRAG_THRESHOLD)) {
         this.dragging = true;
         this.moved = true;
      }

      if (this.dragging) {
         this.x = mouseX + this.dragX;
         this.y = mouseY + this.dragY;
         this.clampTo(this.gui().getVirtualWidth(), this.gui().getVirtualHeight());
      }
   }

   /** 保证标题栏始终留在屏幕内，能被拖回来。 */
   void clampTo(float screenWidth, float screenHeight) {
      this.x = Math.max(0.0F, Math.min(screenWidth - this.width, this.x));
      this.y = Math.max(0.0F, Math.min(screenHeight - DropdownStyle.HEADER_H, this.y));
   }

   float getX() {
      return this.x;
   }

   float getY() {
      return this.y;
   }

   float getWidth() {
      return this.width;
   }

   float getHeight() {
      return this.height;
   }

   boolean isDragging() {
      return this.dragging;
   }

   boolean isOpened() {
      return this.opened;
   }

   boolean isMoved() {
      return this.moved;
   }

   DropdownSpring getOpenAnimation() {
      return this.openAnimation;
   }

   Categor getCategory() {
      return this.category;
   }

   List<FloatingModule> getModuleComponents() {
      return this.moduleComponents;
   }

   void setX(float x) {
      this.x = x;
   }

   void setY(float y) {
      this.y = y;
   }

   void setOpened(boolean opened) {
      this.opened = opened;
   }
}
