package wtf.moonlight.gui.click.dropdown.modules;



import java.util.IdentityHashMap;
import java.util.Map;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 右栏：选中模块的标题（名称 / 分类与设置数 / 绑定胶囊 / 总开关）+ 可滚动的设置卡片。
 * 切换模块时新内容淡入并上浮 6 单位（160ms），旧内容立即让位，不会两套内容叠在一起。
 */
final class SettingsPane {
   private static final float HEADER_H = 40.0F;
   private static final float PAD = 8.0F;
   final ModulesPage page;
   private final Map<Module, SettingsView> views = new IdentityHashMap<>();
  /** 切换模块：标题与每张卡片从中栏被点的那一行的高度展开。 */
   final Unfold unfold = new Unfold();

   SettingsPane(ModulesPage page) {
      this.page = page;
   }

   private SettingsView view() {
      Module m = this.page.selected;
      if (m == null) {
         return null;
      }
      SettingsView v = this.views.get(m);
  // JS 脚本给模块加 / 删了设置（animations.block、scaffold.counter 的模式设置）：重建这一栏
      if (v == null || v.valueCount != m.getValues().size()) {
         v = new SettingsView(m);
         this.views.put(m, v);
      }
  // 模块名本身命中搜索词时显示全部设置；只按设置名命中时才只列出命中的设置
      String query = this.page.gui.filterQuery();
      v.filter = query.isEmpty() || wtf.moonlight.gui.click.dropdown.DropdownGUI.nameMatches(m, query) ? "" : query;
      return v;
   }

   void onSelect(float anchorY) {
      this.blurAll();
      if (Float.isNaN(anchorY)) {
         this.unfold.snap();
      } else {
         this.unfold.start(anchorY);
      }
   }

  /** 跳转栏顶边（紧接标题区）。 */
   private float navTop(float[] r) {
      return r[1] + HEADER_H;
   }

  /** 卡片区顶边：标题区 + 跳转栏（有的话）。跳转栏固定不随卡片滚动。 */
   private float bodyTop(SettingsView view, float[] r) {
      return r[1] + HEADER_H + view.navHeight(this.innerW(r));
   }

   private float bodyH(SettingsView view, float[] r) {
      return r[3] - HEADER_H - view.navHeight(this.innerW(r)) - PAD * 0.5F;
   }

  /** 卡片与跳转栏的可用宽度。 */
   private float innerW(float[] r) {
      return r[2] - PAD * 2.0F;
   }

   private float switchX(float[] r) {
      return r[0] + r[2] - PAD - 4.0F - Widgets.SWITCH_W;
   }

   private String bindLabel(Module m) {
      if (this.page.binding == m) {
         return "Press a key";
      }

      String key = Widgets.keyName(m.getKeyBind());
      return key == null ? "Bind" : key;
   }

   void draw(float[] r, int mx, int my, boolean hoverColumn) {
      SettingsView view = this.view();
      if (view == null) {
         DropdownFont font = DropdownStyle.label();
         String s = "Select a module";
         font.drawString(s, r[0] + (r[2] - font.getStringWidth(s)) / 2.0F, DropdownStyle.textY(font, r[1] + r[3] / 2.0F), DropdownStyle.TEXT_FAINT.getRGB());
         return;
      }

      float baseAlpha = DropdownStyle.alpha();
      boolean hover = hoverColumn && !this.unfold.settling();
      this.page.gui.scissor(r[0], r[1], r[2], r[3]);
      try {
         this.unfold.drawGlow(r[0], r[2], r[1], r[3]);
         float[] mo = this.unfold.motion(r[1] + HEADER_H / 2.0F);
         DropdownStyle.setAlpha(baseAlpha * mo[1]);
         this.drawHeader(view.module, r, mx, my, hover, mo[0]);
      } finally {
         RenderUtil.stopGlScissor();
         DropdownStyle.setAlpha(baseAlpha);
      }

      this.drawBody(view, r, mx, my, hover);
   }

   private void drawHeader(Module m, float[] r, int mx, int my, boolean hoverColumn, float shift) {
      DropdownFont title = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      float x = r[0] + PAD + 3.0F;
      float sx = this.switchX(r);
      float cy = r[1] + HEADER_H / 2.0F + shift;
      boolean overSwitch = hoverColumn && Widgets.inside(sx - 2.0F, cy - 7.0F, Widgets.SWITCH_W + 4.0F, 14.0F, mx, my);
      Widgets.drawSwitch(sx, cy - Widgets.SWITCH_H / 2.0F, Widgets.toggle(m), overSwitch);
      String bind = this.bindLabel(m);
      float bw = Widgets.chipWidth(bind);
      float chipRight = sx - 6.0F;
      boolean overChip = hoverColumn && Widgets.inside(chipRight - bw, cy - Widgets.CHIP_H / 2.0F, bw, Widgets.CHIP_H, mx, my);
      Widgets.drawKeyChip(chipRight, cy, bind, this.page.binding == m, overChip);
      float maxW = chipRight - bw - 8.0F - x;
      title.drawString(DropdownStyle.trim(title, m.getName(), maxW), x, DropdownStyle.textY(title, cy - 5.0F), DropdownStyle.TEXT.getRGB());
      SettingsView view = this.view();
      int n = view == null ? 0 : view.visibleCount();
      String sub = m.getCategory().getName() + "  ·  " + (n == 0 ? "No settings" : n + (n == 1 ? " setting" : " settings"));
      if (this.page.binding == m) {
         sub = "Esc cancel  ·  Backspace clear";
      } else if (view != null && view.isBinding()) {
         sub = "Press a key  ·  Esc cancel";
      } else if (view != null && view.hoveredChanged != null) {
  // 悬停在改过的设置上：同样的淡色，只换文字
         sub = "Right-click to reset";
      }

      small.drawString(DropdownStyle.trim(small, sub, maxW), x, DropdownStyle.textY(small, cy + 7.0F), DropdownStyle.TEXT_FAINT.getRGB());
   }

   private void drawBody(SettingsView view, float[] r, int mx, int my, boolean hoverColumn) {
      float top = this.bodyTop(view, r);
      float h = this.bodyH(view, r);
      float x = r[0] + PAD;
      float w = r[2] - PAD * 2.0F;
      float content = view.layout(w);
      if (content <= 0.0F && view.preview == null) {
         DropdownFont font = DropdownStyle.label();
         String s = "This module has no settings";
         font.drawString(s, r[0] + (r[2] - font.getStringWidth(s)) / 2.0F, DropdownStyle.textY(font, top + h * 0.4F), DropdownStyle.TEXT_FAINT.getRGB());
         return;
      }

  // Loadout 小窗打开时：底部临时多留一段空白，并把卡片往上滚出放小窗的空间
      float maxScroll = Math.max(0.0F, content + view.loadoutReserve() - h + PAD);
      float roomScroll = view.takeLoadoutScroll(top, top + h);
      if (roomScroll != 0.0F) {
         view.cancelJump();
         view.scrollTarget = Math.max(view.scrollTarget, view.scroll) + roomScroll;
      }
      view.followJump(maxScroll);
      view.scrollTarget = Math.max(0.0F, Math.min(maxScroll, view.scrollTarget));
      view.scroll = Widgets.approach(view.scroll, view.scrollTarget, 18.0F, 0.05F);
      float navH = view.navHeight(w);
      if (navH > 0.0F) {
         float baseAlpha = DropdownStyle.alpha();
         float[] mo = this.unfold.motion(this.navTop(r) + navH / 2.0F);
         DropdownStyle.setAlpha(baseAlpha * mo[1]);
         try {
            view.drawNav(x, this.navTop(r) + mo[0], w, maxScroll, mx, my, hoverColumn);
         } finally {
            DropdownStyle.setAlpha(baseAlpha);
         }
      }
      if (hoverColumn) {
         DropdownStyle.setHoverClip(r[0], top, r[2], h);
      }

      this.page.gui.scissor(r[0], top, r[2], h);
      try {
         view.draw(this, x, top - view.scroll, w, top, top + h, mx, my, hoverColumn, this.unfold);
      } finally {
         RenderUtil.stopGlScissor();
         DropdownStyle.clearHoverClip();
      }

      if (maxScroll > 0.5F) {
         float trackTop = top + 3.0F;
         float trackH = h - 6.0F;
         float thumbH = Math.max(16.0F, trackH * (h / (content + PAD)));
         float thumbY = trackTop + (trackH - thumbH) * Math.max(0.0F, Math.min(1.0F, view.scroll / maxScroll));
         DropdownStyle.round(r[0] + r[2] - 3.5F, thumbY, 1.5F, thumbH, 0.75F, DropdownStyle.white(45));
      }
   }

   void mouseClicked(float[] r, int mx, int my, int button) {
      SettingsView view = this.view();
      if (view == null) {
         return;
      }

      Module m = view.module;
      float top = this.bodyTop(view, r);
      if (my >= this.navTop(r) && my < top) {
  // 分组跳转栏
         if (!this.unfold.settling()) {
            view.navClicked(r[0] + PAD, this.navTop(r), r[2] - PAD * 2.0F, mx, my, button);
         }

         return;
      }

      if (my < top) {
         float cy = r[1] + HEADER_H / 2.0F;
         float sx = this.switchX(r);
         if (button == 0 && Widgets.inside(sx - 2.0F, cy - 7.0F, Widgets.SWITCH_W + 4.0F, 14.0F, mx, my)) {
            m.toggle();
         } else {
            String bind = this.bindLabel(m);
            float bw = Widgets.chipWidth(bind);
            float chipRight = sx - 6.0F;
            if (Widgets.inside(chipRight - bw, cy - Widgets.CHIP_H / 2.0F, bw, Widgets.CHIP_H, mx, my)) {
               if (button == 0) {
                  this.page.binding = m;
               } else if (button == 1) {
  // 右键绑定胶囊 = 清除绑定
                  m.setKeyBind(0);
               }
            }
         }

         view.blurInputs();
         return;
      }

  // 卡片还在展开途中时不接收点击，避免点到正在滑过的控件
      if (this.unfold.settling()) {
         return;
      }

      float h = this.bodyH(view, r);
      view.mouseClicked(r[0] + PAD, top - view.scroll, r[2] - PAD * 2.0F, top, top + h, mx, my, button);
   }

   void mouseReleased(int mx, int my, int state) {
      SettingsView view = this.view();
      if (view != null) {
         view.mouseReleased(mx, my, state);
      }
   }

   void scroll(int mx, int my, int direction) {
      SettingsView view = this.view();
  // Loadout 小窗打开时：滚轮翻小窗内容，背景不滚
      if (view != null && view.loadoutOpen()) {
         view.scrollLoadout(mx, my, direction);
         return;
      }

  // 鼠标在饰品选择器的网格上：网格自己滚
      if (wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent.scrollHovered(direction)) {
         return;
      }

  // Shift / Ctrl + 滚轮在滑条上：微调数值，不滚动
      if (view != null && view.wheel(mx, my, direction)) {
         return;
      }

      if (view != null) {
         view.cancelJump();
         view.scrollTarget -= direction * 30.0F;
      }
   }

   void keyTyped(char typedChar, int keyCode) {
      SettingsView view = this.view();
      if (view != null) {
         view.keyTyped(typedChar, keyCode);
      }
   }

   boolean isTyping() {
      SettingsView view = this.view();
      return view != null && view.isTyping();
   }

  /** 有 Loadout 小窗打开。 */
   boolean loadoutOpen() {
      SettingsView view = this.view();
      return view != null && view.loadoutOpen();
   }

  /** gametest：滚到底。 */
   void testScrollToEnd() {
      SettingsView view = this.view();
      if (view != null) {
         view.testScrollToEnd();
      }
   }

  /** gametest：滚到命名分组。 */
   boolean testJumpToGroup(String title) {
      SettingsView view = this.view();
      return view != null && view.testJumpToGroup(title);
   }

  /** gametest：当前模块设置里的 Loadout 卡片。 */
   wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout() {
      SettingsView view = this.view();
      return view == null ? null : view.loadout();
   }

  /** 把点击直接投给小窗（小窗可能画在栏目正文之外，不走 view 的行内命中）。 */
   boolean clickPopup(int mx, int my, int button) {
      SettingsView view = this.view();
      return view != null && view.clickPopup(mx, my, button);
   }

  /** 点击是否落在 Loadout 小窗里（是的话这一下归它）。 */
   boolean popupConsumed(int mx, int my) {
      SettingsView view = this.view();
      return view != null && view.popupConsumed(mx, my);
   }

  /**
  * 弹窗层：必须在栏目的 scissor 之外、且不套栏目的 translate 调用，小窗才能超出栏宽显示。
  *
  * @param mx 虚拟坐标
  * @param my 虚拟坐标
  */
   void drawOverlay(int mx, int my) {
      SettingsView view = this.view();
      if (view != null && view.loadoutVisible()) {
         view.drawOverlay(mx, my);
      }
   }

  /** Ctrl+↑/↓：跳到上一组 / 下一组；没有跳转栏时返回 false（按键交给模块列表）。 */
   boolean jumpRelative(int dir) {
      SettingsView view = this.view();
      return view != null && view.jumpRelative(dir);
   }

   void blurInputs() {
      SettingsView view = this.view();
      if (view != null) {
         view.blurInputs();
      }
   }

   private void blurAll() {
      this.views.values().forEach(SettingsView::blurInputs);
   }
}
