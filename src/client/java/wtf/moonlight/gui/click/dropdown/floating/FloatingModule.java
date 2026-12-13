package wtf.moonlight.gui.click.dropdown.floating;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.IComponent;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownSpring;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.component.Settings;
import wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.SliderComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.StringComponent;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.EaseInOutQuad;
import wtf.moonlight.util.render.animations.advanced.impl.EaseOutSine;

/**
 * 浮动面板里的一行模块（1.8.9 Dropdown 的 ModuleComponent 移植）。
 * 左键开关，右键展开设置；行本身无底色，悬停时浅色高亮；开启状态用名称颜色表示；有设置的模块右侧有展开箭头。
 * 设置组件直接复用 NextGen 的 {@link Settings#componentFor}，与三栏页共用同一套控件。
 */
public final class FloatingModule implements IComponent {
   private float x;
   private float y;
   private float width;
   private float height = DropdownStyle.ROW_H;
   private final Module module;
   private final List<Component> settings = new ArrayList<>();
   private boolean opened;
   private final DropdownSpring openAnimation = new DropdownSpring(19.0F, 0.86F, false);
   private final EaseOutSine toggleAnimation = new EaseOutSine(300, 1.0);
   private final EaseOutSine hoverAnimation = new EaseOutSine(150, 1.0);
   // 搜索过滤时行高的收起/展开
   private final EaseInOutQuad filterAnimation = new EaseInOutQuad(180, 1.0);

   FloatingModule(Module module) {
      this.module = module;
      this.toggleAnimation.setDirection(module.isEnabled() ? Direction.FORWARDS : Direction.BACKWARDS);
      this.hoverAnimation.setDirection(Direction.BACKWARDS);
      this.filterAnimation.setDirection(Direction.FORWARDS);

      for (Value value : module.getValues()) {
         Component component = Settings.componentFor(value);
         if (component != null) {
            this.settings.add(component);
         }
      }
   }

   private DropdownGUI gui() {
      return INSTANCE.getDropdownGUI();
   }

   private float settingWidth() {
      return this.width - DropdownStyle.SET_INSET * 2.0F;
   }

   private float settingsHeight() {
      float total = 0.0F;
      float w = this.settingWidth();
      for (Component component : this.settings) {
         if (component.isVisible()) {
            component.setWidth(w);
            total += component.getHeight();
         }
      }

      return total <= 0.0F ? 0.0F : total + DropdownStyle.SET_V_PAD * 2.0F;
   }

   boolean hasVisibleSettings() {
      for (Component component : this.settings) {
         if (component.isVisible()) {
            return true;
         }
      }

      return false;
   }

   /** 本行当前占用的高度（含设置区展开与搜索过滤动画），面板据此布局。 */
   float getVisualHeight() {
      this.filterAnimation.setDirection(this.gui().matches(this.module) ? Direction.FORWARDS : Direction.BACKWARDS);
      this.openAnimation.setTarget(this.opened);
      float filter = (float)this.filterAnimation.getOutput();
      if (filter <= 0.01F) {
         this.height = 0.0F;
         return 0.0F;
      }

      float open = Math.min(1.0F, this.openAnimation.get());
      float expanded = this.settingsHeight();
      this.height = (DropdownStyle.ROW_H + expanded * open) * filter;
      return this.height;
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      this.toggleAnimation.setDirection(this.module.isEnabled() ? Direction.FORWARDS : Direction.BACKWARDS);
      boolean hovered = this.height > 0.0F && DropdownStyle.hovered(this.x, this.y, this.width, Math.min(DropdownStyle.ROW_H, this.height), mouseX, mouseY);
      this.hoverAnimation.setDirection(hovered ? Direction.FORWARDS : Direction.BACKWARDS);
      float filter = (float)this.filterAnimation.getOutput();
      boolean clipped = filter < 0.999F;
      if (clipped) {
         // 搜索过滤收起中：按当前行高裁剪，内容不缩放、不重叠
         this.gui().scissor(this.x, this.y, this.width, this.height);
      }

      float hover = (float)this.hoverAnimation.getOutput();
      if (hover > 0.01F) {
         DropdownStyle.round(this.x, this.y, this.width, DropdownStyle.ROW_H, 4.0F, DropdownStyle.white((int)(14.0F * hover)));
      }

      float toggle = (float)this.toggleAnimation.getOutput();
      boolean expandable = this.hasVisibleSettings();
      DropdownFont font = DropdownStyle.module();
      float nameMax = this.width - DropdownStyle.ROW_PAD * 2.0F - (expandable ? 10.0F : 0.0F);
      Color nameColor = DropdownStyle.lerp(DropdownStyle.lerp(DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, hover * 0.5F), DropdownStyle.accent(), toggle);
      font.drawString(
         DropdownStyle.trim(font, this.module.getName(), nameMax),
         this.x + DropdownStyle.ROW_PAD,
         DropdownStyle.textY(font, this.y + DropdownStyle.ROW_H / 2.0F),
         nameColor.getRGB()
      );
      float open = Math.min(1.0F, this.openAnimation.get());
      if (expandable) {
         Color chevron = DropdownStyle.lerp(DropdownStyle.TEXT_FAINT, DropdownStyle.TEXT_DIM, Math.max(hover, open));
         DropdownStyle.drawChevron(this.x + this.width - DropdownStyle.ROW_PAD - 1.5F, this.y + DropdownStyle.ROW_H / 2.0F, 6.0F, open, chevron);
      }

      if (open > 0.001F) {
         this.drawSettings(mouseX, mouseY, open);
      }

      if (clipped) {
         RenderUtil.stopGlScissor();
      }
   }

   private void drawSettings(int mouseX, int mouseY, float open) {
      float full = this.settingsHeight();
      if (full <= 0.0F) {
         return;
      }

      // NextGen 只有 Animations 开关，没有 1.8.9 的动画样式选项：固定用 Mask（背景铺满、内容自上而下揭开）
      String anim = "Mask";
      float blockX = this.x + DropdownStyle.SET_INSET;
      float blockY = this.y + DropdownStyle.ROW_H + 1.0F;
      float blockW = this.settingWidth();
      float revealed = full * open;
      // Mask：背景一次铺满，内容自上而下揭开；Curtain/Slide：背景随动画生长；Drop：背景生长、内容从上方滑落
      boolean mask = anim.equals("Mask");
      float bgHeight = mask ? full : revealed;
      float dropOffset = anim.equals("Drop") ? -full * (1.0F - Math.min(1.0F, open)) : 0.0F;
      boolean slide = anim.equals("Slide");
      int bgAlpha = mask ? (int)(70.0F * Math.min(1.0F, open * 2.5F)) : 70;
      DropdownStyle.round(blockX, blockY, blockW, bgHeight, 4.0F, DropdownStyle.black(bgAlpha));
      this.gui().scissor(blockX, blockY, blockW, revealed);
      float settingY = blockY + DropdownStyle.SET_V_PAD + dropOffset;
      float clipBottom = blockY + revealed;
      // Mask / Curtain：每行在揭开边缘经过时从略高处落到位
      boolean settle = !slide && dropOffset == 0.0F;

      for (Component component : this.settings) {
         if (component.isVisible()) {
            float h = component.getHeight();
            component.setX(blockX);
            float y = slide ? blockY + (settingY - blockY) * open : settingY;
            if (settle) {
               float local = Math.max(0.0F, Math.min(1.0F, (clipBottom - settingY) / Math.max(1.0F, h)));
               float ease = 1.0F - (1.0F - local) * (1.0F - local);
               y -= (1.0F - ease) * 5.0F;
            }

            component.setY(y);
            component.setWidth(blockW);
            if (component.getY() < clipBottom && component.getY() + h > blockY && (!slide || open > 0.7F)) {
               component.drawScreen(mouseX, mouseY);
            }

            settingY += h;
         }
      }

      RenderUtil.stopGlScissor();
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      if (this.isHovered(mouseX, mouseY)) {
         switch (mouseButton) {
            case 0:
               this.module.toggle();
               break;
            case 1:
               if (this.hasVisibleSettings()) {
                  this.opened = !this.opened;
                  LoadoutComponent loadout = this.loadout();
                  if (!this.opened && loadout != null) {
                     loadout.dismiss();
                  }
               }
         }

         this.blurInputs();
         return;
      }

      boolean active = this.opened && this.openAnimation.get() > 0.7F;
  // 有按键按钮在等键：这一下归它（键盘 / 鼠标键直接成为绑定）
      if (active) {
         for (Component setting : this.settings) {
            if (setting instanceof KeyComponent key && key.isListening()) {
               key.mouseClicked(mouseX, mouseY, mouseButton);
               return;
            }
         }
      }

      for (Component setting : this.settings) {
         if (active && setting.isVisible()) {
            setting.mouseClicked(mouseX, mouseY, mouseButton);
         } else if (setting instanceof StringComponent string) {
            string.blur();
         }
      }
   }

  /** gametest：本行展开的饰品网格矩形；没有则 null。 */
   float[] testCatalogGridRect() {
      if (!this.opened || this.openAnimation.get() <= 0.7F) {
         return null;
      }

      for (Component component : this.settings) {
         if (component instanceof CatalogComponent catalog && catalog.isVisible()) {
            return catalog.testGridRect();
         }
      }

      return null;
   }

  /** gametest：本行展开的饰品网格中心（虚拟坐标）；没有则 null。 */
   float[] testCatalogGridCenter() {
      if (!this.opened || this.openAnimation.get() <= 0.7F) {
         return null;
      }

      for (Component component : this.settings) {
         if (component instanceof CatalogComponent catalog && catalog.isVisible()) {
            return catalog.testGridCenter();
         }
      }

      return null;
   }

   /** 滚轮：展开时悬停在滑条上并按住 Shift / Ctrl 按步长微调。返回是否消费了这次滚动。 */
   boolean wheel(int mouseX, int mouseY, int direction) {
      if (!this.opened || this.openAnimation.get() <= 0.7F) {
         return false;
      }

      Minecraft mc = Minecraft.getInstance();
      boolean shift = mc.hasShiftDown();
      boolean ctrl = mc.hasControlDown();
      if (!shift && !ctrl) {
         return false;
      }

      for (Component component : this.settings) {
         if (component instanceof SliderComponent slider
            && slider.isVisible()
            && mouseX >= slider.getX()
            && mouseX <= slider.getX() + slider.getWidth()
            && mouseY >= slider.getY()
            && mouseY <= slider.getY() + slider.getHeight()) {
            slider.nudge(direction * (shift && ctrl ? 10 : 1));
            return true;
         }
      }

      return false;
   }

   @Override
   public void mouseReleased(int mouseX, int mouseY, int state) {
      // 总是转发，保证拖动中的滑条在任何位置松开都能结束
      this.settings.forEach(setting -> setting.mouseReleased(mouseX, mouseY, state));
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      if (this.opened) {
         this.settings.forEach(setting -> setting.keyTyped(typedChar, keyCode));
      }
   }

   void blurInputs() {
      for (Component setting : this.settings) {
         if (setting instanceof StringComponent string) {
            string.blur();
         } else if (setting instanceof KeyComponent key) {
            key.blur();
         }
      }
   }

   boolean isTyping() {
      for (Component setting : this.settings) {
         if (setting instanceof StringComponent string && string.isInputting()) {
            return true;
         }

         if (setting instanceof KeyComponent key && key.isListening()) {
            return true;
         }
      }

      return false;
   }

   /** 点击命中（面板已保证点在可见区域内）。 */
   boolean isHovered(int mouseX, int mouseY) {
      return this.height > 0.0F
         && mouseX >= this.x
         && mouseX <= this.x + this.width
         && mouseY >= this.y
         && mouseY <= this.y + Math.min(DropdownStyle.ROW_H, this.height);
   }

   Module getModule() {
      return this.module;
   }

   boolean isOpened() {
      return this.opened;
   }

   void setOpened(boolean opened) {
      this.opened = opened;
      LoadoutComponent loadout = this.loadout();
      if (!opened && loadout != null) {
         loadout.dismiss();
      }
   }

  /** gametest：本行全部设置组件。 */
   java.util.List<Component> testSettings() {
      return this.settings;
   }

  /** 本行设置里的 Loadout 卡片（没有则 null）。 */
   LoadoutComponent loadout() {
      for (Component component : this.settings) {
         if (component instanceof LoadoutComponent loadout) {
            return loadout;
         }
      }

      return null;
   }

   void setX(float x) {
      this.x = x;
   }

   void setY(float y) {
      this.y = y;
   }

   void setWidth(float width) {
      this.width = width;
   }
}
