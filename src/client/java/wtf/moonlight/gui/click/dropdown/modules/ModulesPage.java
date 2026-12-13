package wtf.moonlight.gui.click.dropdown.modules;



import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import static wtf.moonlight.gui.click.dropdown.modules.Widgets.inside;

/**
 * 模块页：三栏布局。左 = 分类导航，中 = 当前分类的模块列表，右 = 选中模块的设置。
 * 整体是三张同样圆角、同样底色的卡片，居中排在灵动岛下方；尺寸随虚拟画布伸缩，有最小/最大宽度，
 * 画布放不下最小宽度时由 DropdownGUI 的 Fit Screen 整体缩小（见 {@link #minWidth()}）。
 * 所有坐标是 Dropdown 的虚拟坐标。
 */
public final class ModulesPage implements ModulesView {
   static final float GAP = 8.0F;
   static final float NAV_MIN = 92.0F;
   static final float NAV_MAX = 112.0F;
   static final float LIST_MIN = 150.0F;
   static final float LIST_MAX = 190.0F;
   static final float PANE_MIN = 196.0F;
   static final float PANE_MAX = 300.0F;
   static final float MIN_H = 220.0F;
   static final float MAX_H = 330.0F;
  /** 列数：开关动画按列错开。 */
   public static final int COLUMNS = 3;

   final DropdownGUI gui;
   final List<Categor> categories = new ArrayList<>();
   final Map<Categor, List<Module>> modules = new EnumMap<>(Categor.class);
   private final Map<Categor, Module> lastSelected = new EnumMap<>(Categor.class);
   final NavColumn nav;
   final ModuleList list;
   final SettingsPane pane;
   Categor category;
   Module selected;
  /** 正在等待按键绑定的模块（null = 没有）。 */
   Module binding;
  // 三栏的矩形：{x, y, w, h}
   final float[] navRect = new float[4];
   final float[] listRect = new float[4];
   final float[] paneRect = new float[4];

   public ModulesPage(DropdownGUI gui) {
      this.gui = gui;
      for (Categor c : Categor.values()) {
         if (c == Categor.Search || c == Categor.Config) {
            continue;
         }

         List<Module> list = new ArrayList<>(Client.INSTANCE.getModuleManager().getModulesByCategory(c));
         this.categories.add(c);
         this.modules.put(c, list);
      }

      this.category = this.categories.isEmpty() ? null : this.categories.get(0);
      List<Module> first = this.category == null ? null : this.modules.get(this.category);
      this.selected = first == null || first.isEmpty() ? null : first.get(0);
      this.nav = new NavColumn(this);
      this.list = new ModuleList(this);
      this.pane = new SettingsPane(this);
   }

  /** 三栏放得下所需的最小虚拟宽度（含两侧边距），Fit Screen 据此缩小。 */
   public static float minWidthLayout() {
      return NAV_MIN + LIST_MIN + PANE_MIN + GAP * 2.0F + DropdownStyle.MARGIN * 2.0F;
   }

  /** 最小虚拟高度：岛（约 40）+ 卡片 + 底部分段栏。 */
   public static float minHeightLayout() {
      return 40.0F + MIN_H + 20.0F + DropdownStyle.MARGIN * 2.0F + 10.0F;
   }

   @Override
   public float minWidth() {
      return minWidthLayout();
   }

   @Override
   public float minHeight() {
      return minHeightLayout();
   }

   @Override
   public int columnCount() {
      return COLUMNS;
   }

  // ---------------------------------------------------------------- 布局

   private void layout() {
      columns(this.gui.getVirtualWidth(), this.gui.panelTop(), this.gui.getBodyLimitY(), this.navRect, this.listRect, this.paneRect);
   }

  /** 三栏的矩形（{x, y, w, h}）；Music 页用同一套几何，两页尺寸完全一致。 */
   public static void columns(float vw, float top, float bottom, float[] navRect, float[] listRect, float[] paneRect) {
  // 放不下 MIN_H 时（Fit Screen 关闭的小窗口）就用全部可用高度，各栏内部滚动
      float h = Math.max(60.0F, Math.min(MAX_H, bottom - top));
      float avail = vw - DropdownStyle.MARGIN * 2.0F;
      float nav = NAV_MIN;
      float list = LIST_MIN;
      float pane = PANE_MIN;
      float extra = avail - (nav + list + pane + GAP * 2.0F);
      if (extra > 0.0F) {
  // 多出来的宽度：右栏拿一半，中栏三成，左栏两成，各自到上限为止
         float p = Math.min(PANE_MAX - pane, extra * 0.5F);
         float l = Math.min(LIST_MAX - list, extra * 0.3F);
         float n = Math.min(NAV_MAX - nav, extra * 0.2F);
         pane += p;
         list += l;
         nav += n;
         float rest = extra - p - l - n;
         pane += Math.min(PANE_MAX - pane, Math.max(0.0F, rest));
      } else if (extra < 0.0F) {
  // Fit Screen 关闭且画布太窄：三栏按比例压缩，不溢出屏幕
         float k = Math.max(0.5F, (avail - GAP * 2.0F) / (nav + list + pane));
         nav *= k;
         list *= k;
         pane *= k;
      }

      float total = nav + list + pane + GAP * 2.0F;
      float x = Math.max(DropdownStyle.MARGIN * 0.5F, (vw - total) / 2.0F);
  // 竖直方向：在岛与底栏之间略偏上居中
      float y = top + Math.max(0.0F, (bottom - top - h) * 0.4F);
      set(navRect, x, y, nav, h);
      set(listRect, x + nav + GAP, y, list, h);
      set(paneRect, x + nav + GAP + list + GAP, y, pane, h);
   }

   private static void set(float[] r, float x, float y, float w, float h) {
      r[0] = x;
      r[1] = y;
      r[2] = w;
      r[3] = h;
   }

  // ---------------------------------------------------------------- 绘制

  /**
  * @param interactive 是否给悬停反馈（开关/切页动画中为 false）
  */
   public void draw(int mx, int my, boolean interactive, long now) {
      this.layout();
      this.syncSelection();
      float[][] rects = {this.navRect, this.listRect, this.paneRect};
      for (int i = 0; i < COLUMNS; i++) {
         float[] r = rects[i];
         float[] motion = this.gui.columnMotion(i, now);
  // 切页：各列横向推入，离被点的分段越近越先到位
         float[] tab = this.gui.modulesTabMotion(r[0] + r[2] / 2.0F, now);
         float a = motion[0] * tab[0];
         if (a <= 0.01F) {
            continue;
         }

         DropdownStyle.setAlpha(a);
         this.gui.setDrawOffsetX(tab.length > 2 ? tab[2] : 0.0F);
         this.gui.setDrawOffsetY(motion[1] + tab[1]);
         GlStateManager.pushMatrix();
         GlStateManager.translate(this.gui.getDrawOffsetX(), this.gui.getDrawOffsetY(), 0.0F);
         DropdownStyle.round(r[0], r[1], r[2], r[3], DropdownStyle.RADIUS + 2.0F, DropdownStyle.panel());
         boolean hover = interactive && inside(r, mx, my);
         switch (i) {
            case 0 -> this.nav.draw(r, mx, my, hover);
            case 1 -> this.list.draw(r, mx, my, hover);
            default -> this.pane.draw(r, mx, my, hover);
         }

         DropdownStyle.clearHoverClip();
         GlStateManager.popMatrix();
      }

      this.gui.setDrawOffsetX(0.0F);
      this.gui.setDrawOffsetY(0.0F);
   }

  /** Loadout 小窗：由 DropdownGUI 在底部分段切换之后画（栏目 scissor / translate 之外，能盖住切换条）。 */
   public void drawOverlay(int mx, int my) {
      this.pane.drawOverlay(mx, my);
   }

  /** 点击落在 Loadout 小窗上。 */
   public boolean popupContains(int mx, int my) {
      return this.pane.popupConsumed(mx, my);
   }

  // ---------------------------------------------------------------- 输入

   public boolean contains(int mx, int my) {
      return inside(this.navRect, mx, my) || inside(this.listRect, mx, my) || inside(this.paneRect, mx, my);
   }

   public void mouseClicked(int mx, int my, int button) {
      if (this.binding != null) {
  // 等待按键时点哪里都只是取消绑定
         this.binding = null;
         return;
      }

  // Loadout 小窗可能会伸到栏目外面，先让它吃掉这一下
      if (this.pane.clickPopup(mx, my, button)) {
         return;
      }

      boolean inPane = inside(this.paneRect, mx, my);
      if (!inPane) {
         this.pane.blurInputs();
      }

      if (inside(this.navRect, mx, my)) {
         this.nav.mouseClicked(this.navRect, mx, my, button);
      } else if (inside(this.listRect, mx, my)) {
         this.list.mouseClicked(this.listRect, mx, my, button);
      } else if (inPane) {
         this.pane.mouseClicked(this.paneRect, mx, my, button);
      }
   }

   public void mouseReleased(int mx, int my, int state) {
      this.pane.mouseReleased(mx, my, state);
   }

   public void scroll(int mx, int my, int direction) {
      if (inside(this.listRect, mx, my)) {
         this.list.scroll(direction);
      } else if (inside(this.paneRect, mx, my)) {
         this.pane.scroll(mx, my, direction);
      }
   }

  /** gametest：右栏滚到底。 */
   public void testScrollToEnd() {
      this.pane.testScrollToEnd();
   }

  /** gametest：右栏滚到命名分组，返回是否找到。 */
   public boolean testJumpToGroup(String title) {
      return this.pane.testJumpToGroup(title);
   }

  /** gametest：右栏（当前模块）的 Loadout 卡片。 */
   public wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout() {
      return this.pane.loadout();
   }

   public boolean isBinding() {
      return this.binding != null;
   }

  /** 绑定中的按键；返回是否消费。 */
   public boolean bindKey(int keyCode) {
      if (this.binding == null) {
         return false;
      }

      if (keyCode == Keyboard.KEY_ESCAPE) {
         this.binding = null;
      } else if (keyCode == Keyboard.KEY_BACK || keyCode == Keyboard.KEY_DELETE) {
         this.binding.setKeyBind(0);
         this.binding = null;
      } else if (keyCode > 0) {
         this.binding.setKeyBind(keyCode);
         this.binding = null;
      }

      return true;
   }

   public boolean isTyping() {
      return this.pane.isTyping();
   }

  /** Esc：先退出设置里的输入框；返回是否消费。 */
   public boolean escape() {
      if (this.pane.loadoutOpen()) {
         this.pane.blurInputs();
         return true;
      }

      if (this.pane.isTyping()) {
         this.pane.blurInputs();
         return true;
      }

      return false;
   }

   public void keyTyped(char typedChar, int keyCode) {
      if (this.pane.isTyping()) {
         this.pane.keyTyped(typedChar, keyCode);
         return;
      }

      if ((keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_DOWN)
         && net.minecraft.client.Minecraft.getInstance().hasControlDown()
         && this.pane.jumpRelative(keyCode == Keyboard.KEY_DOWN ? 1 : -1)) {
  // Ctrl+↑/↓：右栏切到上一组 / 下一组
      } else if (keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_DOWN) {
         this.list.move(keyCode == Keyboard.KEY_DOWN ? 1 : -1);
      } else if (keyCode == Keyboard.KEY_RETURN && this.selected != null) {
         this.selected.toggle();
      } else {
         this.pane.keyTyped(typedChar, keyCode);
      }
   }

   public void blurInputs() {
      this.pane.blurInputs();
      this.binding = null;
   }

  /** 模块表变了（JS 脚本加载 / 卸载 / 重载）：重新取列表，选中的模块没了就换成同名的新实例或分类第一个。 */
   public void refresh() {
      for (Categor c : this.categories) {
         this.modules.put(c, new ArrayList<>(Client.INSTANCE.getModuleManager().getModulesByCategory(c)));
      }

      this.lastSelected.values().removeIf(m -> !this.modules.getOrDefault(m.getCategory(), List.of()).contains(m));
      this.binding = null;
      if (this.selected != null && !this.modules.getOrDefault(this.selected.getCategory(), List.of()).contains(this.selected)) {
         Module same = Client.INSTANCE.getModuleManager().getModule(this.selected.getName());
         List<Module> list = this.category == null ? null : this.modules.get(this.category);
         Module next = same != null ? same : list == null || list.isEmpty() ? null : list.get(0);
         this.selected = null;
         if (next != null) {
            this.select(next);
         } else {
            this.pane.onSelect(Float.NaN);
         }
      }
   }

  // ---------------------------------------------------------------- 选择

  /** 不带动画地选中（搜索自动跳转、定位）。 */
   void select(Module module) {
      this.select(module, Float.NaN);
   }

  /** anchorY：右栏从这个高度展开（被点的那一行的中心，虚拟坐标）；NaN = 直接到位。 */
   void select(Module module, float anchorY) {
      if (module == null || module == this.selected) {
         return;
      }

      this.selected = module;
      this.binding = null;
      this.lastSelected.put(module.getCategory(), module);
      this.pane.onSelect(anchorY);
   }

  /** anchorY：被点的分类行中心；中栏和右栏都从这里展开。 */
   void selectCategory(Categor c, float anchorY) {
      if (this.gui.isFiltering()) {
         this.gui.clearSearch();
      }

      if (c == this.category) {
         return;
      }

      this.category = c;
      this.binding = null;
      this.list.onCategoryChanged(anchorY);
      List<Module> list = this.modules.get(c);
      Module remembered = this.lastSelected.get(c);
      this.select(remembered != null ? remembered : list == null || list.isEmpty() ? null : list.get(0), anchorY);
   }

  /** 定位到某个模块（.killsay edit 用）：切到它的分类并选中。 */
   public void reveal(Module module) {
      if (module.getCategory() != this.category && this.modules.containsKey(module.getCategory())) {
         this.category = module.getCategory();
         this.list.onCategoryChanged(Float.NaN);
      }

      this.select(module);
      this.list.scrollToSelected();
   }

  /** 搜索中选中项不再匹配时，跳到第一个匹配项，右栏跟着刷新。 */
   private void syncSelection() {
      if (!this.gui.isFiltering() || this.selected != null && this.gui.matches(this.selected)) {
         return;
      }

      for (Module m : this.visibleModules()) {
         this.select(m);
         return;
      }
   }

  /** 搜索匹配总数（灵动岛搜索胶囊显示）。 */
   public int visibleCount() {
      return this.visibleModules().size();
   }

  /** 中栏当前显示的模块（搜索时为所有分类的匹配项，按分类顺序）。 */
   List<Module> visibleModules() {
      List<Module> out = new ArrayList<>();
      if (this.gui.isFiltering()) {
         for (Categor c : this.categories) {
            for (Module m : this.modules.get(c)) {
               if (this.gui.matches(m)) {
                  out.add(m);
               }
            }
         }
      } else if (this.category != null) {
         out.addAll(this.modules.get(this.category));
      }

      return out;
   }

  /** 每个分类的 {开启数, 总数, 搜索匹配数}。 */
   Map<Categor, int[]> stats() {
      Map<Categor, int[]> map = new LinkedHashMap<>();
      boolean filtering = this.gui.isFiltering();
      for (Categor c : this.categories) {
         int on = 0;
         int match = 0;
         List<Module> list = this.modules.get(c);
         for (Module m : list) {
            if (m.isEnabled()) {
               on++;
            }

            if (filtering && this.gui.matches(m)) {
               match++;
            }
         }

         map.put(c, new int[]{on, list.size(), match});
      }

      return map;
   }
}
