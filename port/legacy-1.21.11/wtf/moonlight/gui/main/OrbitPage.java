// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main;

import wtf.moonlight.util.render.legacy.LegacyButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.font.Fonts;

/**
 * 设置的子页面（视频、声音、聊天、皮肤、OptiFine 的各页、按键绑定）：与语言页一样的轨道转盘。
 * 原版按钮不改逻辑，只是每帧把它们摆到轨道上的一行（选项"名称 … 值"、滑块、进入子页面），
 * "完成"等放到左下角、"全部重置"等放到右下角；点击、拖动滑块、OptiFine 的提示框都照常工作。
 * 按键绑定这类不是按钮的条目由 {@link Extras} 提供，排在按钮后面。
 */
public final class OrbitPage {
   /** 不是按钮的条目（按键绑定的分类名和按键） */
   public interface Extras {
      int count();

      boolean header(int i);

      /** 画第 i 项：x / cy 为行左缘和中线，w 为行宽，emph 为悬停强调，alpha 为不透明度 */
      void paint(int i, float x, float cy, float w, float emph, float alpha, int mouseX, int mouseY);
   }

   /** 行高 */
   private static final float ROW_H = 20.0F;
   private final Screen screen;
   private final Extras extras;
   private final List<LegacyButton> rows = new ArrayList<>();
   private final List<LegacyButton> barLeft = new ArrayList<>();
   private final List<LegacyButton> barRight = new ArrayList<>();
   private final OrbitList orbit;
   /** 上次分好类时 buttonList 里的按钮（改窗口大小时 initGui 会换一批新按钮，列表对象还是同一个） */
   private final List<LegacyButton> snapshot = new ArrayList<>();
   private boolean preloaded;

   public OrbitPage(Screen screen, Extras extras) {
      this.screen = screen;
      this.extras = extras;
      this.orbit = new OrbitList("settings").compact(22.0F, 240.0F).headers(i -> {
         int k = i - this.rows.size();
         return k >= 0 && this.extras != null && this.extras.header(k);
      });
   }

   /** 本帧悬停的是第几个 extras 条目（-1 = 没有，或悬停的是按钮）。 */
   public int hoveredExtra() {
      int i = this.orbit.hovered();
      int k = i - this.rows.size();
      return i >= 0 && this.orbit.interactive(i) && k >= 0 ? k : -1;
   }

   /** 把第 k 个 extras 条目转进可见范围（点击后、等待按键时）。 */
   public void ensureVisibleExtra(int k) {
      this.orbit.ensureVisible(this.rows.size() + k);
   }

   public void scroll(int dir) {
      this.orbit.scroll(dir);
   }

   /** 原版的"完成 / 返回 / 取消"放左下角，"全部重置 / 全开 / 全关"放右下角，其余排在轨道上。 */
   private void sort(List<LegacyButton> buttons) {
      this.rows.clear();
      this.barLeft.clear();
      this.barRight.clear();
      String done = I18n.get("gui.done");
      String back = I18n.get("gui.back");
      String cancel = I18n.get("gui.cancel");
      for (LegacyButton b : buttons) {
         if (!b.visible && b.orbitStyle == 0) {
            // 原本就不显示的按钮（OptiFine 的占位）不放上来
            continue;
         }

         String t = b.displayString == null ? "" : b.displayString;
         if (b.id == 200 || t.equals(done) || t.equals(back) || t.equals(cancel)) {
            this.barLeft.add(b);
         } else if (b.id == 201 && this.extras != null
            || b.id == 210 && t.equals(I18n.get("of.options.other.reset"))
            || (b.id == 210 || b.id == 211) && this.screen.getClass().getSimpleName().equals("GuiAnimationSettingsOF")) {
            // 按键绑定的"全部重置"、OptiFine 其他设置的"重置"、动画设置的"全开 / 全关"
            this.barRight.add(b);
         } else {
            this.rows.add(b);
         }
      }

      this.snapshot.clear();
      this.snapshot.addAll(buttons);
   }

   /** 每帧在按钮画出来之前调用：摆好轨道、底部操作，画轨道细线和点。 */
   public void layout(List<LegacyButton> buttons, int mouseX, int mouseY) {
      boolean changed = buttons.size() != this.snapshot.size();
      for (int i = 0; !changed && i < buttons.size(); i++) {
         changed = buttons.get(i) != this.snapshot.get(i);
      }

      if (changed) {
         this.sort(buttons);
         this.orbit.reset();
      }

      int extra = this.extras == null ? 0 : this.extras.count();
      if (!this.preloaded) {
         this.preloaded = true;
         for (LegacyButton b : this.rows) {
            Fonts.interMedium.get(14.0F).preload(b.displayString);
            Fonts.interRegular.get(14.0F).preload(b.displayString);
         }
      }

      int w = this.screen.width;
      int h = this.screen.height;
      int count = this.rows.size() + extra;
      this.orbit.layout(count, w, h, 44.0F, h - 40.0F, mouseX, mouseY);
      // 不在轨道可见范围里的按钮先藏起来（点不到），轨道画的时候再把可见的摆出来
      for (LegacyButton b : this.rows) {
         b.visible = false;
         b.orbitStyle = MenuStyle.STYLE_ROW;
      }

      this.orbit.draw(-1, (i, x, cy, maxW, emph, selected, alpha) -> {
         // 按钮从点的左边一点开始（整行含点都能点），文字从点右边开始（MenuStyle 的行里文字在 x + 14）
         // 行宽由轨道给：所有行的右缘对齐在同一条竖线上，值成一列
         float rowW = maxW;
         if (i < this.rows.size()) {
            LegacyButton b = this.rows.get(i);
            b.xPosition = x - 14.0F;
            b.yPosition = cy - ROW_H / 2.0F;
            b.setWidth(rowW + 14.0F);
            b.setHeight(ROW_H);
            b.orbitAlpha = alpha;
            // 快要出现 / 已经淡到看不清的行不响应点击
            b.visible = alpha > 0.3F;
         } else if (this.extras != null) {
            this.extras.paint(i - this.rows.size(), x, cy, rowW, emph, alpha, mouseX, mouseY);
         }
      });
      // 底部操作
      float y = h - 24.0F;
      float lx = 16.0F;
      for (LegacyButton b : this.barLeft) {
         b.orbitStyle = MenuStyle.STYLE_BAR;
         b.orbitAlpha = 1.0F;
         b.setWidth(12.0F + MenuStyle.textWidth(b.displayString, 14.0F, true) + 4.0F);
         b.setHeight(16.0F);
         b.xPosition = lx;
         b.yPosition = y;
         b.visible = true;
         lx += b.getButtonWidth() + 18.0F;
      }

      float rx = w - 16.0F;
      for (LegacyButton b : this.barRight) {
         b.orbitStyle = MenuStyle.STYLE_BAR;
         b.orbitAlpha = 1.0F;
         b.setWidth(12.0F + MenuStyle.textWidth(b.displayString, 14.0F, true) + 4.0F);
         b.setHeight(16.0F);
         rx -= b.getButtonWidth();
         b.xPosition = rx;
         b.yPosition = y;
         b.visible = true;
         rx -= 18.0F;
      }

      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   /**
    * 这些界面用轨道页（只在世界外）。GuiControls（按键绑定）自己建 OrbitPage（要加按键条目），不在这里。
    */
   public static boolean applies(Screen screen) {
      if (!MenuSky.active()) {
         return false;
      }

      String n = screen.getClass().getName();
      return n.equals("net.minecraft.client.gui.GuiVideoSettings")
         || n.equals("net.minecraft.client.gui.GuiScreenOptionsSounds")
         || n.equals("net.minecraft.client.gui.ScreenChatOptions")
         || n.equals("net.minecraft.client.gui.GuiCustomizeSkin")
         || n.equals("net.optifine.gui.GuiQualitySettingsOF")
         || n.equals("net.optifine.gui.GuiDetailSettingsOF")
         || n.equals("net.optifine.gui.GuiAnimationSettingsOF")
         || n.equals("net.optifine.gui.GuiPerformanceSettingsOF")
         || n.equals("net.optifine.gui.GuiOtherSettingsOF");
   }
}
