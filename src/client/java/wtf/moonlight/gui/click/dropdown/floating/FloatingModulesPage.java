package wtf.moonlight.gui.click.dropdown.floating;

import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent;
import wtf.moonlight.gui.click.dropdown.modules.ModulesView;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 浮动分类面板版模块页（1.8.9 Dropdown 的模块页移植）。
 * 六个分类各一块面板，水平居中排在灵动岛下方；每块面板可拖动、可点标题栏展开收起、内部滚动，
 * 面板顺序固定按 Categor 枚举顺序，点击只改变叠放顺序（zOrder），不再重排布局。
 * 搜索沿用 DropdownGUI 的查询：有匹配的分类自动展开，没有匹配的收起并显示匹配数。
 */
public final class FloatingModulesPage implements ModulesView {
   private final DropdownGUI gui;
   /** 布局顺序（固定）：决定水平位置与开场错开。 */
   private final List<FloatingPanel> panels = new ArrayList<>();
   /** 叠放顺序（最后一个在最上层）：只用于绘制与点击命中。 */
   private final List<FloatingPanel> zOrder = new ArrayList<>();

   public FloatingModulesPage(DropdownGUI gui) {
      this.gui = gui;
      this.syncPanels();
   }

   /**
    * 面板按 Categor 枚举顺序排列；没有模块的分类不出面板（Scripts 等分类可能在脚本加载后才出现），
    * JS 脚本增删模块后由 DropdownGUI.refreshModules() 再次调用。
    */
   private void syncPanels() {
      List<FloatingPanel> next = new ArrayList<>();
      for (Categor category : Categor.values()) {
         if (category == Categor.Search || category == Categor.Config) {
            continue;
         }

         if (wtf.moonlight.Client.INSTANCE.getModuleManager().getModulesByCategory(category).isEmpty()) {
            continue;
         }

         FloatingPanel existing = null;
         for (FloatingPanel panel : this.panels) {
            if (panel.getCategory() == category) {
               existing = panel;
               break;
            }
         }

         next.add(existing != null ? existing : new FloatingPanel(category));
      }

      this.zOrder.removeIf(panel -> !next.contains(panel));
      this.panels.clear();
      this.panels.addAll(next);
      for (FloatingPanel panel : next) {
         if (!this.zOrder.contains(panel)) {
            this.zOrder.add(panel);
         }
      }
   }

   // ---------------------------------------------------------------- 布局

   private float layoutWidth() {
      int n = this.panels.size();
      return n * DropdownStyle.PANEL_W + Math.max(0, n - 1) * DropdownStyle.PANEL_GAP + DropdownStyle.MARGIN * 2.0F;
   }

   /** 未被手动拖动过的面板按固定顺序水平居中排开；拖动过的只确保仍在屏幕内。 */
   private void layoutPanels() {
      int n = this.panels.size();
      float total = n * DropdownStyle.PANEL_W + Math.max(0, n - 1) * DropdownStyle.PANEL_GAP;
      float startX = Math.max(DropdownStyle.MARGIN, (this.gui.getVirtualWidth() - total) / 2.0F);
      float x = startX;

      for (FloatingPanel panel : this.panels) {
         if (!panel.isMoved()) {
            panel.setX(x);
            panel.setY(this.gui.panelTop());
         }

         // 放不下时也不让面板跑出屏幕消失
         panel.clampTo(this.gui.getVirtualWidth(), this.gui.getVirtualHeight());
         x += DropdownStyle.PANEL_W + DropdownStyle.PANEL_GAP;
      }
   }

   private int layoutIndex(FloatingPanel panel) {
      return this.panels.indexOf(panel);
   }

   private FloatingPanel topmostAt(int mouseX, int mouseY) {
      for (int i = this.zOrder.size() - 1; i >= 0; i--) {
         FloatingPanel panel = this.zOrder.get(i);
         if (panel.contains(mouseX, mouseY)) {
            return panel;
         }
      }

      return null;
   }

   // ---------------------------------------------------------------- 绘制

   @Override
   public void draw(int mx, int my, boolean interactive, long now) {
      this.layoutPanels();
      FloatingPanel top = interactive ? this.topmostAt(mx, my) : null;
      // 按叠放顺序绘制（后画的在上面），位置与开场顺序仍由固定的布局顺序决定
      for (FloatingPanel panel : this.zOrder) {
         float[] motion = this.gui.columnMotion(this.layoutIndex(panel), now);
         float[] tab = this.gui.modulesTabMotion(panel.getX() + panel.getWidth() / 2.0F, now);
         float a = motion[0] * tab[0];
         if (a <= 0.01F) {
            continue;
         }

         DropdownStyle.setAlpha(a);
         this.gui.setDrawOffsetX(tab.length > 2 ? tab[2] : 0.0F);
         this.gui.setDrawOffsetY(motion[1] + tab[1]);
         GlStateManager.pushMatrix();
         GlStateManager.translate(this.gui.getDrawOffsetX(), this.gui.getDrawOffsetY(), 0.0F);
         panel.drawScreen(mx, my, panel == top);
         GlStateManager.popMatrix();
      }

      this.gui.setDrawOffsetX(0.0F);
      this.gui.setDrawOffsetY(0.0F);
      DropdownStyle.clearHoverClip();
   }


  // ---------------------------------------------------------------- Loadout 小窗

  /** 正在展开/收起的 Loadout 卡片：可能伸到面板外面，所以由本页统一画在最上层。 */
   private LoadoutComponent loadoutOverlay() {
      for (FloatingPanel panel : this.panels) {
         for (FloatingModule row : panel.getModuleComponents()) {
            if (!row.isOpened()) {
               continue;
            }

            LoadoutComponent loadout = row.loadout();
            if (loadout != null && loadout.popupAnimating()) {
               return loadout;
            }
         }
      }

      return null;
   }

  /** 小窗开着（含右键菜单）的 Loadout 卡片；点面板其他地方时要能把它收起。 */
   private LoadoutComponent openLoadout() {
      for (FloatingPanel panel : this.panels) {
         for (FloatingModule row : panel.getModuleComponents()) {
            if (!row.isOpened()) {
               continue;
            }

            LoadoutComponent loadout = row.loadout();
            if (loadout != null && loadout.overlayOpen()) {
               return loadout;
            }
         }
      }

      return null;
   }

  /** 点击落在某个 Loadout 小窗里：这一下归它，背景面板不再处理。 */
   private LoadoutComponent loadoutAt(int mouseX, int mouseY) {
      for (FloatingPanel panel : this.panels) {
         for (FloatingModule row : panel.getModuleComponents()) {
            if (!row.isOpened()) {
               continue;
            }

            LoadoutComponent loadout = row.loadout();
            if (loadout != null && loadout.popupContains(mouseX, mouseY)) {
               return loadout;
            }
         }
      }

      return null;
   }
   @Override
   public void drawOverlay(int mx, int my) {
      for (FloatingPanel panel : this.panels) {
         for (FloatingModule row : panel.getModuleComponents()) {
            if (!row.isOpened()) {
               continue;
            }

            LoadoutComponent loadout = row.loadout();
            if (loadout != null) {
               loadout.drawPopup(mx, my);
            }
         }
      }
   }

   @Override
   public boolean popupContains(int mx, int my) {
      return this.loadoutAt(mx, my) != null;
   }

   // ---------------------------------------------------------------- 输入

   @Override
   public boolean contains(int mx, int my) {
      for (FloatingPanel panel : this.zOrder) {
         if (panel.contains(mx, my)) {
            return true;
         }
      }

      return false;
   }

   @Override
   public void mouseClicked(int mx, int my, int button) {
      LoadoutComponent loadout = this.loadoutAt(mx, my);
      if (loadout != null) {
         loadout.mouseClicked(mx, my, button);
         return;
      }

      // 小窗开着时点面板其他地方 = 没吃到这一下，跟设置栏一样把它收起
      LoadoutComponent open = this.openLoadout();
      if (open != null) {
         open.beginClick();
      }

      FloatingPanel top = this.topmostAt(mx, my);
      if (top != null && this.zOrder.get(this.zOrder.size() - 1) != top) {
         // 点到的面板置顶（只改叠放顺序），保证重叠时绘制与点击顺序一致；布局顺序不动
         this.zOrder.remove(top);
         this.zOrder.add(top);
      }

      for (FloatingPanel panel : this.panels) {
         if (panel == top) {
            panel.mouseClicked(mx, my, button);
         } else {
            // 其他面板只收到“点在外面”，让输入框之类失去焦点
            panel.mouseClicked(Integer.MIN_VALUE / 2, Integer.MIN_VALUE / 2, button);
         }
      }

      if (open != null) {
         open.endClick();
      }
   }

   @Override
   public void mouseReleased(int mx, int my, int state) {
      this.panels.forEach(panel -> panel.mouseReleased(mx, my, state));
   }

   @Override
   public void scroll(int mx, int my, int direction) {
      for (FloatingPanel panel : this.panels) {
         for (FloatingModule row : panel.getModuleComponents()) {
            if (!row.isOpened()) {
               continue;
            }

            LoadoutComponent loadout = row.loadout();
            if (loadout != null && loadout.overlayOpen() && loadout.wheel(mx, my, direction)) {
               return;
            }
         }
      }

      FloatingPanel top = this.topmostAt(mx, my);
      if (top != null) {
         top.scroll(mx, my, direction);
      }
   }

   @Override
   public void testScrollToEnd() {
   }

   @Override
   public boolean testJumpToGroup(String title) {
      return false;
   }

   @Override
   public LoadoutComponent loadout() {
      return this.loadoutOverlay();
   }

   @Override
   public boolean isBinding() {
      return false;
   }

   @Override
   public boolean bindKey(int keyCode) {
      return false;
   }

   @Override
   public boolean isTyping() {
      for (FloatingPanel panel : this.panels) {
         if (panel.isTyping()) {
            return true;
         }
      }

      return false;
   }

   @Override
   public boolean escape() {
      LoadoutComponent loadout = this.loadoutOverlay();
      if (loadout != null) {
         loadout.dismiss();
         return true;
      }

      if (this.isTyping()) {
         this.blurInputs();
         return true;
      }

      return false;
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      this.panels.forEach(panel -> panel.keyTyped(typedChar, keyCode));
   }

   @Override
   public void blurInputs() {
      for (FloatingPanel panel : this.panels) {
         for (FloatingModule row : panel.getModuleComponents()) {
            LoadoutComponent loadout = row.loadout();
            if (loadout != null) {
               loadout.dismiss();
            }
         }
      }

      this.panels.forEach(FloatingPanel::blurInputs);
   }

   @Override
   public void refresh() {
      this.syncPanels();
      this.panels.forEach(FloatingPanel::refresh);
   }

   @Override
   public void reveal(Module module) {
      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() != module.getCategory()) {
            continue;
         }

         panel.setOpened(true);
         panel.scrollTo(module);
         // 置顶，保证被其它面板盖住时也能看到
         this.zOrder.remove(panel);
         this.zOrder.add(panel);
         return;
      }
   }

   @Override
   public int visibleCount() {
      int count = 0;
      for (FloatingPanel panel : this.panels) {
         for (FloatingModule row : panel.getModuleComponents()) {
            if (!this.gui.isFiltering() || this.gui.matches(row.getModule())) {
               count++;
            }
         }
      }

      return count;
   }

   @Override
   public float minWidth() {
      return this.layoutWidth();
   }

   @Override
   public float minHeight() {
      // 岛（约 40）+ 面板标题 + 几行模块 + 底部分段栏
      return 40.0F + DropdownStyle.HEADER_H + DropdownStyle.ROW_H * 3.0F + 20.0F + DropdownStyle.MARGIN * 2.0F + 10.0F;
   }

   @Override
   public int columnCount() {
      return this.panels.size();
   }

   /** gametest：展开第一个面板里第一个带设置的模块。 */
   public boolean testExpandFirst() {
      for (FloatingPanel panel : this.panels) {
         panel.setOpened(true);
         for (FloatingModule row : panel.getModuleComponents()) {
            if (row.hasVisibleSettings()) {
               row.setOpened(true);
               this.zOrder.remove(panel);
               this.zOrder.add(panel);
               return true;
            }
         }
      }

      return false;
   }

  /** gametest：展开某个分类面板与其中第一个带设置的模块。 */
   public boolean testExpandCategory(Categor category) {
      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() != category) {
            continue;
         }

         panel.setOpened(true);
         for (FloatingModule row : panel.getModuleComponents()) {
            if (row.hasVisibleSettings()) {
               row.setOpened(true);
               this.zOrder.remove(panel);
               this.zOrder.add(panel);
               return true;
            }
         }

         return false;
      }

      return false;
   }

  /** gametest：展开某分类里指定名字的模块行，返回它的 Loadout 卡片。 */
   public LoadoutComponent testOpenModule(Categor category, String moduleName) {
      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() != category) {
            continue;
         }

         panel.setOpened(true);
         for (FloatingModule row : panel.getModuleComponents()) {
            if (!row.getModule().getName().equals(moduleName)) {
               continue;
            }

            row.setOpened(true);
            panel.scrollTo(row.getModule());
            this.zOrder.remove(panel);
            this.zOrder.add(panel);
            return row.loadout();
         }
      }

      return null;
   }

  /** gametest：只找某模块行里的 Loadout 卡片（不展开、不滚面板）。 */
   public LoadoutComponent testFindLoadout(Categor category, String moduleName) {
      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() != category) {
            continue;
         }

         for (FloatingModule row : panel.getModuleComponents()) {
            if (row.getModule().getName().equals(moduleName)) {
               return row.loadout();
            }
         }
      }

      return null;
   }

  /** gametest：某分类已展开模块的饰品网格矩形 {x, y, w, h}。 */
   public float[] testCatalogGridRect(Categor category) {
      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() != category) {
            continue;
         }

         for (FloatingModule row : panel.getModuleComponents()) {
            if (!row.isOpened()) {
               continue;
            }

            float[] rect = row.testCatalogGridRect();
            if (rect != null) {
               return rect;
            }
         }
      }

      return null;
   }

  /** gametest：把一张 Loadout 卡片滚到面板可见区域顶部附近。 */
   public void testScrollCardIntoView(Categor category, LoadoutComponent card) {
      if (card == null) {
         return;
      }

      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() != category) {
            continue;
         }

         float bodyTop = panel.getY() + DropdownStyle.HEADER_H;
         panel.testScrollBy(card.getY() - bodyTop - 12.0F);
         return;
      }
   }

  /** gametest：某分类里第一个已展开模块的饰品网格中心（虚拟坐标）。 */
   public float[] testCatalogGridCenter(Categor category) {
      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() != category) {
            continue;
         }

         for (FloatingModule row : panel.getModuleComponents()) {
            if (!row.isOpened()) {
               continue;
            }

            float[] center = row.testCatalogGridCenter();
            if (center != null) {
               return center;
            }
         }
      }

      return null;
   }

  /** gametest：鼠标下最上层的面板名；没有时为 none。 */
   public String testTopmost(int mx, int my) {
      FloatingPanel top = this.topmostAt(mx, my);
      return top == null ? "none" : top.getCategory().getName();
   }

  /** gametest：面板位置/可见高度/内容的诊断串。 */
   public String testPanelState(Categor category) {
      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() == category) {
            return panel.testState();
         }
      }

      return "missing";
   }

  /** gametest：强制登记某分类饰品网格的悬停。 */
   public boolean testForceGridHover(Categor category) {
      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() != category) {
            continue;
         }

         for (FloatingModule row : panel.getModuleComponents()) {
            if (!row.isOpened()) {
               continue;
            }

            for (Component component : row.testSettings()) {
               if (component instanceof CatalogComponent catalog && catalog.isVisible()) {
                  catalog.testForceHover();
                  return true;
               }
            }
         }
      }

      return false;
   }

  /** gametest：某分类面板当前的滚动目标。 */
   public float testScrollTarget(Categor category) {
      for (FloatingPanel panel : this.panels) {
         if (panel.getCategory() == category) {
            return panel.testScrollTarget();
         }
      }

      return Float.NaN;
   }

   /** gametest：第一个面板的矩形 {x, y, w, h}，便于计算点击位置。 */   /** gametest：第一个面板的矩形 {x, y, w, h}，便于计算点击位置。 */
   public float[] testPanelRect(int index) {
      if (index < 0 || index >= this.zOrder.size()) {
         return null;
      }

      FloatingPanel panel = this.zOrder.get(index);
      return new float[]{panel.getX(), panel.getY(), panel.getWidth(), panel.getHeight()};
   }
}
