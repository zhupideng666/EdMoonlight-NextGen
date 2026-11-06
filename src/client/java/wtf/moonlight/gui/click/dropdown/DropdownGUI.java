package wtf.moonlight.gui.click.dropdown;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import net.minecraft.client.Minecraft;

import net.minecraft.client.gui.screens.Screen;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.gui.click.dropdown.component.impl.MessageListComponent;
import wtf.moonlight.gui.click.dropdown.modules.ModulesPage;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.display.island.impl.IslandRenderer;
import wtf.moonlight.module.impl.visual.ClickGUI;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.EaseOutSine;

/**
 * EdMoonlight ClickGUI（唯一的 ClickGUI 界面）。四个页面：Modules（三栏：分类 / 模块 / 设置）、HUD Editor、Config、Music。
 * 自己维护一套与 MC GUI 缩放解耦的虚拟坐标：1 虚拟单位 = pixelScale 个物理像素（默认 2，与 GUI 缩放 2 一致，字体像素对齐），
 * 窗口放不下三栏的最小尺寸时自动缩小。所有面板、组件、鼠标坐标都在这套坐标里。
 */
public class DropdownGUI extends LegacyScreen {
   private static float drawingPixelScale = 2.0F;
   private final Animation openingAnimation = new EaseOutSine(350, 1.0);
   private boolean closing;
   /** 模块页（三栏）；第一次用到时创建，此时模块管理器已就绪。 */
   private ModulesPage modulesPage;
   private static final boolean DEBUG = Boolean.getBoolean("moonlight.dropdown.debug");
   private float pixelScale = 0.0F;
   private float targetPixelScale = 2.0F;
   private float virtualWidth;
   private float virtualHeight;
   private int lastDisplayWidth = -1;
   private int lastDisplayHeight = -1;
   private float lastUserScale = -1.0F;
   private boolean lastFit;
   private float lastIslandBottom = -2.0F;
   private String searchQuery = "";
   private boolean searching;

   public DropdownGUI() {
      this.openingAnimation.setDirection(Direction.BACKWARDS);
   }

   /** 运行时模块变了（Lua 脚本加载 / 卸载）：模块页重新取各分类的模块列表。 */
   public void refreshModules() {
      if (this.modulesPage != null) {
         this.modulesPage.refresh();
      }
   }

   private ModulesPage modules() {
      if (this.modulesPage == null) {
         this.modulesPage = new ModulesPage(this);
      }

      return this.modulesPage;
   }

   /** -Dmoonlight.dropdown.debug=true 时，每次打开输出缩放与字体光栅信息。 */
   private void debugLog() {
      if (!DEBUG) {
         return;
      }

      wtf.moonlight.Client.LOGGER.info(
         "[Dropdown] display={}x{} virtual={}x{} pixelScale={} textScale={} header={} module={} label={} small={}",
         Minecraft.getInstance().getWindow().getWidth(), Minecraft.getInstance().getWindow().getHeight(), Math.round(this.virtualWidth), Math.round(this.virtualHeight), this.targetPixelScale, textScale,
         DropdownStyle.header().describe(), DropdownStyle.module().describe(), DropdownStyle.label().describe(), DropdownStyle.small().describe()
      );
   }

   /**
    * 字体光栅倍率 = 目标缩放 / 2。用目标值而不是过渡中的值或开场动画值，
    * 否则每帧都会生成新字号的纹理；过渡/开场的那几百毫秒里文字有轻微缩放，停下后就是像素对齐的。
    */
   public static float textScale() {
      return textScale;
   }

   private static float textScale = 1.0F;

   /** 组件里画线宽等需要知道当前 1 虚拟单位对应多少物理像素。 */
   public static float currentPixelScale() {
      return drawingPixelScale;
   }

   /** 当前面板绘制矩阵上的纵向平移（开关/切页动画），图标对齐物理像素时要算进去。 */
   public static float currentOffsetY() {
      DropdownGUI gui = wtf.moonlight.Client.INSTANCE.getDropdownGUI();
      return gui == null ? 0.0F : gui.drawOffsetY;
   }

   // 开关动画：面板从岛下方依次淡入落下（左到右错开），关闭时反向更快地上收淡出
   private static final float OPEN_MS = 340.0F;
   private static final float CLOSE_MS = 190.0F;
   private static final float OPEN_STAGGER_MS = 28.0F;
   private static final float CLOSE_STAGGER_MS = 16.0F;
   private static final float OPEN_RISE = 14.0F;
   private static final float CLOSE_RISE = 8.0F;
   private long openedAt;
   private long closedAt;
   private boolean shown;
   private float drawOffsetY;
   // 页面：0 模块 / 1 HUD 编辑 / 2 配置。底部分段切换，切换时淡入淡出交叉过渡
   public static final int TAB_MODULES = 0;
   public static final int TAB_HUD = 1;
   public static final int TAB_CONFIG = 2;
   public static final int TAB_MUSIC = 3;
   private static final String[] TAB_NAMES = new String[]{"Modules", "HUD Editor", "Config", "Music"};
   private static final float TAB_H = 20.0F;
   /** 切页过渡的总时长（弹簧 + 列错开），期间不给悬停反馈。 */
   private static final float TAB_MS = 420.0F;
   private float tabAnchorX;
   private int tab = TAB_MODULES;
   private int prevTab = -1;
   private long tabChangedAt;
   private float tabHighlightX = Float.NaN;
   private float tabHighlightW;
   private final HudEditor hudEditor = new HudEditor();
   private final HudInspector hudInspector = new HudInspector(this.hudEditor);
   private final HudMenu hudMenu = new HudMenu(this.hudEditor);

   /**
    * 以前灵动岛会长成选中 HUD 的设置卡片；现在设置卡片停靠在元素旁边，岛在 HUD 编辑页只显示标题胶囊，恒为 null。
    * 保留方法让 IslandRenderer 的调用不变。
    */
   public float[] inspectorSize() {
      return null;
   }

   public String inspectorId() {
      return this.hudInspector.id();
   }

   /** HUD 编辑页的 Esc：先关菜单，再退出输入框，再取消选中（岛收回）；返回是否消费。 */
   private boolean hudEscape() {
      if (this.hudMenu.isOpen()) {
         this.hudMenu.close();
         return true;
      }

      if (this.hudInspector.isTyping()) {
         this.hudInspector.blurInputs();
         return true;
      }

      if (this.hudEditor.selectedId != null) {
         this.hudEditor.selectedId = null;
         return true;
      }

      return false;
   }
   private final ConfigPage configPage = new ConfigPage();
   private final MusicPage musicPage = new MusicPage();

   public int getTab() {
      return this.tab;
   }

   public boolean isHudEditing() {
      return this.tab == TAB_HUD && !this.closing;
   }

   public String configLabel() {
      return this.configPage.currentLabel();
   }

   /** 打开 ClickGUI 并切到某一页。 */
   public void openTab(int tab) {
      // 从未显示过时 this.mc 还是 null（GuiScreen.setWorldAndResolution 才赋值）
      Minecraft.getInstance().gui.setScreen(this);
      this.setTab(tab);
   }

   private void setTab(int tab) {
      if (tab == this.tab) {
         return;
      }

      this.hudEditor.cancel();
      this.hudInspector.blurInputs();
      this.hudMenu.close();
      this.configPage.blur();
      this.musicPage.blur();
      this.searching = false;
      this.modules().blurInputs();
      this.prevTab = this.tab;
      this.tab = tab;
      this.tabChangedAt = System.currentTimeMillis();
      this.tabAnchorX = this.segmentCenter(tab);
      if (tab == TAB_CONFIG) {
         this.configPage.refresh();
      } else if (tab == TAB_HUD) {
         // 进 HUD Editor 时检查：没有水印实例就建一个 EdMoonlight 的
         wtf.moonlight.gui.hud.HudManager.get().ensureWatermark();
      }
   }

   /**
    * 阻尼弹簧从 0 到 1 的阶跃响应（解析解，按经过的秒数求值，与帧率无关）；ζ<1 时略微过冲再回落。
    */
   public static float springStep(float seconds, float omega, float zeta) {
      if (seconds <= 0.0F) {
         return 0.0F;
      }

      double wd = omega * Math.sqrt(Math.max(1.0E-4, 1.0 - zeta * zeta));
      double e = Math.exp(-zeta * omega * seconds);
      double v = 1.0 - e * (Math.cos(wd * seconds) + zeta * omega / wd * Math.sin(wd * seconds));
      return (float)v;
   }

   /**
    * 切页：新页面从底部分段栏“升起”（弹簧，带一点过冲），旧页面沉回分段栏并很快淡掉——
    * 页面像是从 Dock 里被拉出来、又收回去，而不是原地交叉淡化。
    * delayMs：模块页按列与被点分段的水平距离错开，离分段近的列先起来。
    * 返回 {透明度, 纵向偏移}。
    */
   private float[] tabMotion(int t, long now, float delayMs) {
      if (!this.animations() || this.prevTab < 0) {
         return new float[]{t == this.tab ? 1.0F : 0.0F, 0.0F};
      }

      float elapsed = now - this.tabChangedAt;
      if (t == this.tab) {
         float s = (elapsed - delayMs) / 1000.0F;
         if (s <= 0.0F) {
            return new float[]{0.0F, TAB_RISE};
         }

         float p = springStep(s, 17.0F, 0.68F);
         return new float[]{smooth(s * 1000.0F / 170.0F), TAB_RISE * (1.0F - p)};
      }

      if (t == this.prevTab) {
         float p = Math.min(1.0F, elapsed / TAB_OUT_MS);
         return new float[]{1.0F - smooth(p), TAB_SINK * p * p};
      }

      return new float[]{0.0F, 0.0F};
   }

   private static final float TAB_RISE = 22.0F;
   private static final float TAB_SINK = 12.0F;
   private static final float TAB_OUT_MS = 130.0F;

   /** 页面 t 当前的透明度。进入中的页面至少 0.02，保证它会被绘制（模块页的各列再按自己的错开时间算透明度）。 */
   private float tabAlpha(int t, long now) {
      float a = this.tabMotion(t, now, 0.0F)[0];
      return t == this.tab ? Math.max(a, 0.02F) : a;
   }

   /** 第 i 个分段的中心 x（虚拟坐标）。 */
   private float segmentCenter(int index) {
      float x = this.tabBarX() + 2.0F;
      for (int i = 0; i < index; i++) {
         x += this.segmentW(i);
      }

      return x + this.segmentW(index) / 2.0F;
   }

   private float tabOffset(int t, long now) {
      return this.tabMotion(t, now, 0.0F)[1];
   }

   /** 模块页第 column 列的切页 {透明度, 偏移}：被点的分段在哪边，哪边的列先升起。 */
   public float[] modulesTabMotion(float columnCenterX, long now) {
      float dx = Math.abs(columnCenterX - this.tabAnchorX);
      return this.tabMotion(TAB_MODULES, now, this.tab == TAB_MODULES ? Math.min(90.0F, dx * 0.35F) : 0.0F);
   }

   /** Music 页第 column 列的切页 {透明度, 偏移}，与模块页同一套错开规则。 */
   public float[] musicTabMotion(float columnCenterX, long now) {
      float dx = Math.abs(columnCenterX - this.tabAnchorX);
      return this.tabMotion(TAB_MUSIC, now, this.tab == TAB_MUSIC ? Math.min(90.0F, dx * 0.35F) : 0.0F);
   }

   private boolean tabTransition(long now) {
      return this.animations() && this.prevTab >= 0 && now - this.tabChangedAt < TAB_MS;
   }

   // ---------------------------------------------------------------- 底部分段切换

   private float segmentW(int i) {
      return DropdownStyle.label().getStringWidth(TAB_NAMES[i]) + 22.0F;
   }

   private float tabBarW() {
      float w = 4.0F;
      for (int i = 0; i < TAB_NAMES.length; i++) {
         w += this.segmentW(i);
      }

      return w;
   }

   private float tabBarX() {
      return (this.virtualWidth - this.tabBarW()) / 2.0F;
   }

   private float tabBarY() {
      return this.virtualHeight - DropdownStyle.MARGIN - TAB_H;
   }

   private int tabAt(int mx, int my) {
      float y = this.tabBarY();
      if (my < y || my > y + TAB_H) {
         return -1;
      }

      float x = this.tabBarX() + 2.0F;
      for (int i = 0; i < TAB_NAMES.length; i++) {
         float w = this.segmentW(i);
         if (mx >= x && mx <= x + w) {
            return i;
         }

         x += w;
      }

      return -1;
   }

   private void drawTabBar(int mx, int my, boolean interactive) {
      float x = this.tabBarX();
      float y = this.tabBarY();
      float w = this.tabBarW();
      DropdownStyle.round(x, y, w, TAB_H, TAB_H / 2.0F, DropdownStyle.panel());
      float sx = x + 2.0F;
      float targetX = sx;
      for (int i = 0; i < this.tab; i++) {
         targetX += this.segmentW(i);
      }

      float targetW = this.segmentW(this.tab);
      if (Float.isNaN(this.tabHighlightX)) {
         this.tabHighlightX = targetX;
         this.tabHighlightW = targetW;
      }

      // 选中块像一滴水移过去：朝向目标的那条边先走，另一条边后跟，中途拉长再收回
      float left = this.tabHighlightX;
      float right = this.tabHighlightX + this.tabHighlightW;
      boolean toRight = targetX > left + 0.05F;
      left = RenderUtil.animate(left, targetX, toRight ? 9.0F : 22.0F);
      right = RenderUtil.animate(right, targetX + targetW, toRight ? 22.0F : 9.0F);
      this.tabHighlightX = left;
      this.tabHighlightW = Math.max(4.0F, right - left);
      if (Math.abs(this.tabHighlightX - targetX) < 0.05F && Math.abs(this.tabHighlightW - targetW) < 0.05F || !this.animations()) {
         this.tabHighlightX = targetX;
         this.tabHighlightW = targetW;
      }

      float hh = TAB_H - 4.0F;
      DropdownStyle.round(this.tabHighlightX, y + 2.0F, this.tabHighlightW, hh, hh / 2.0F, DropdownStyle.white(30));
      DropdownFont font = DropdownStyle.label();
      int hover = interactive ? this.tabAt(mx, my) : -1;
      for (int i = 0; i < TAB_NAMES.length; i++) {
         float sw = this.segmentW(i);
         Color c = i == this.tab ? DropdownStyle.TEXT : i == hover ? DropdownStyle.lerp(DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, 0.5F) : DropdownStyle.TEXT_DIM;
         font.drawString(TAB_NAMES[i], sx + (sw - font.getStringWidth(TAB_NAMES[i])) / 2.0F, DropdownStyle.textY(font, y + TAB_H / 2.0F), c.getRGB());
         sx += sw;
      }
   }

   @Override
   public void initGui() {
      // 窗口尺寸变化也会调用 initGui：只有真正打开时才重播开场动画，也不清空搜索内容
      boolean opening = !this.shown || this.closing;
      if (opening) {
         this.openedAt = System.currentTimeMillis();
      }

      this.shown = true;
      this.closing = false;
      this.updateScale(true);
      if (opening) {
         this.debugLog();
      }

      super.initGui();
   }

   /** ClickGUI > Animations 关闭时：开关、切页、切换都直接到位。 */
   private boolean animations() {
      return this.setting().dropdownAnimations.get();
   }

   /** 第 column 列（0 左 / 1 中 / 2 右）当前的 {透明度, 纵向偏移}：开场从岛下方依次落下，关闭反向上收。 */
   public float[] columnMotion(int column, long now) {
      return this.panelMotion(column, now);
   }

   public void setDrawOffsetY(float y) {
      this.drawOffsetY = y;
   }

   public float getDrawOffsetY() {
      return this.drawOffsetY;
   }

   private static float smooth(float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      return t * t * (3.0F - 2.0F * t);
   }

   private static float easeOutCubic(float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      float f = 1.0F - t;
      return 1.0F - f * f * f;
   }

   /** 第 index 个面板当前的 {透明度, 纵向偏移}。 */
   private float[] panelMotion(int index, long now) {
      if (!this.animations()) {
         return new float[]{1.0F, 0.0F};
      }

      if (this.closing) {
         int reverse = ModulesPage.COLUMNS - 1 - index;
         float t = (now - this.closedAt - reverse * CLOSE_STAGGER_MS) / CLOSE_MS;
         float p = Math.max(0.0F, Math.min(1.0F, t));
         // 从当前已打开的程度往回收，避免打开一半就关时跳变
         float from = this.openProgress(index, this.closedAt);
         float alpha = smooth(Math.min(1.0F, from * 1.6F)) * (1.0F - smooth(p));
         float rise = -CLOSE_RISE * (p * p) - OPEN_RISE * (1.0F - easeOutCubic(from));
         return new float[]{alpha, rise};
      }

      float p = this.openProgress(index, now);
      return new float[]{smooth(Math.min(1.0F, p * 1.6F)), -OPEN_RISE * (1.0F - easeOutCubic(p))};
   }

   private float openProgress(int index, long now) {
      return Math.max(0.0F, Math.min(1.0F, (now - this.openedAt - index * OPEN_STAGGER_MS) / OPEN_MS));
   }

   private boolean closeFinished(long now) {
      return !this.animations() || now - this.closedAt >= CLOSE_MS + CLOSE_STAGGER_MS * (ModulesPage.COLUMNS - 1);
   }

   private void startClosing() {
      if (!this.closing) {
         this.closing = true;
         this.closedAt = System.currentTimeMillis();
         this.searching = false;
         this.hudEditor.cancel();
         this.configPage.blur();
         this.musicPage.blur();
         this.hudInspector.blurInputs();
         this.hudMenu.close();
         this.modules().blurInputs();
      }
   }

   @Override
   public boolean GuiInvMove() {
      // 搜索框 / 输入框获得焦点、或正在等待绑定按键时暂停 InvMove，避免输入 WASD 时人物跟着走
      return this.searching
         || this.configPage.isTyping()
         || this.musicPage.isTyping()
         || this.hudInspector.isTyping()
         || MessageListComponent.isTyping()
         || wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent.isTyping()
         || this.modules().isTyping()
         || this.modules().isBinding();
   }

   private ClickGUI setting() {
      return DropdownStyle.setting();
   }


   private void updateScale(boolean force) {
      if (Minecraft.getInstance().getWindow().getWidth() <= 0 || Minecraft.getInstance().getWindow().getHeight() <= 0) {
         return;
      }

      float userScale = this.setting().dropdownScale.getValue();
      boolean fit = this.setting().dropdownFit.get();
      // 拖动 Scale 滑条时不立即缩放：缩放会改变鼠标的虚拟坐标，反过来又改变滑条值，形成来回抽搐；松开后再应用
      if (!force && Mouse.isButtonDown(0) && this.lastUserScale > 0.0F) {
         userScale = this.lastUserScale;
      }
      float islandBottom = IslandRenderer.INSTANCE.dropdownBottom();
      if (!force
         && Minecraft.getInstance().getWindow().getWidth() == this.lastDisplayWidth
         && Minecraft.getInstance().getWindow().getHeight() == this.lastDisplayHeight
         && userScale == this.lastUserScale
         && fit == this.lastFit
         && islandBottom == this.lastIslandBottom) {
         return;
      }

      this.lastIslandBottom = islandBottom;

      this.lastDisplayWidth = Minecraft.getInstance().getWindow().getWidth();
      this.lastDisplayHeight = Minecraft.getInstance().getWindow().getHeight();
      this.lastUserScale = userScale;
      this.lastFit = fit;
      float scale = 2.0F * userScale;
      if (fit) {
         // 连续缩小到三栏的最小尺寸刚好放下（宽、高都要满足；取整会在两个整数倍之间跳变）
         float fitScale = Math.min(Minecraft.getInstance().getWindow().getWidth() / ModulesPage.minWidth(), Minecraft.getInstance().getWindow().getHeight() / ModulesPage.minHeight());
         scale = Math.min(scale, fitScale);
      }

      this.targetPixelScale = Math.max(0.5F, scale);
      textScale = this.targetPixelScale / 2.0F;
      if (force || this.pixelScale <= 0.0F) {
         this.applyPixelScale(this.targetPixelScale);
      } else {
         // 窗口尺寸 / 岛位置变化：按当前缩放立即重排，缩放本身再平滑过渡
         this.applyPixelScale(this.pixelScale);
      }
   }

   /** 缩放向目标平滑过渡，避免松开滑条时整体跳一下。 */
   private void stepPixelScale() {
      if (Math.abs(this.pixelScale - this.targetPixelScale) < 0.002F) {
         if (this.pixelScale != this.targetPixelScale) {
            this.applyPixelScale(this.targetPixelScale);
         }

         return;
      }

      this.applyPixelScale(RenderUtil.animate(this.pixelScale, this.targetPixelScale, 14.0F));
   }

   private void applyPixelScale(float scale) {
      // 三栏每帧按虚拟画布重新布局，这里只更新画布尺寸
      this.pixelScale = scale;
      this.virtualWidth = Minecraft.getInstance().getWindow().getWidth() / this.pixelScale;
      this.virtualHeight = Minecraft.getInstance().getWindow().getHeight() / this.pixelScale;
   }

   /** 内容顶边：灵动岛显示时排在岛下方（岛在 HUD 层，面板盖上去会把它遮住一半），否则贴近顶部。 */
   public float panelTop() {
      float top = DropdownStyle.MARGIN + 8.0F;
      if (this.bottomSearch()) {
         // 岛关闭时搜索框放在顶部正中（底部给分段切换）
         top = Math.max(top, this.searchY() + DropdownStyle.SEARCH_H + 10.0F);
      }

      if (this.lastIslandBottom > 0.0F) {
         float islandBottom = this.lastIslandBottom * new ScaledResolution(this.mc).getScaleFactor() / this.pixelScale;
         top = Math.max(top, islandBottom + 10.0F);
      }

      return top;
   }

   /** 鼠标（虚拟坐标）是否在岛上。 */
   private boolean overIsland(int mouseX, int mouseY) {
      if (!IslandRenderer.INSTANCE.handlesSearch()) {
         return false;
      }

      float k = this.pixelScale / new ScaledResolution(this.mc).getScaleFactor();
      // 岛不参与开场缩放，按未缩放的虚拟坐标换算
      float cx = this.virtualWidth / 2.0F;
      float cy = this.virtualHeight / 2.0F;
      float vx = cx + (mouseX - cx) * this.openScale();
      float vy = cy + (mouseY - cy) * this.openScale();
      return IslandRenderer.INSTANCE.hit(vx * k, vy * k);
   }

   /** 独立搜索框（顶部）只在岛不显示时出现；只属于模块页。 */
   private boolean bottomSearch() {
      return this.setting().dropdownSearch.get() && !IslandRenderer.INSTANCE.inDropdown();
   }

   public float getVirtualWidth() {
      return this.virtualWidth;
   }

   public float getVirtualHeight() {
      return this.virtualHeight;
   }

   public float getPixelScale() {
      return this.pixelScale;
   }

   /** 面板内容区允许的最大底边（虚拟坐标），给底部搜索框留出空间。 */
   public float getBodyLimitY() {
      // 底部留给分段切换
      return this.virtualHeight - DropdownStyle.MARGIN - TAB_H - 10.0F;
   }

   /** 开场不再整体缩放（缩放会让文字发糊），恒为 1；保留以便坐标换算代码不变。 */
   private float openScale() {
      return 1.0F;
   }

   private float toVirtualX(float physicalX) {
      float cx = this.virtualWidth / 2.0F;
      return cx + (physicalX / this.pixelScale - cx) / this.openScale();
   }

   private float toVirtualY(float physicalYTop) {
      float cy = this.virtualHeight / 2.0F;
      return cy + (physicalYTop / this.pixelScale - cy) / this.openScale();
   }

   /** 以虚拟坐标开启裁剪，自动换算开场缩放动画；与 RenderUtil 的裁剪栈共用，用 RenderUtil.stopGlScissor 结束。 */
   public void scissor(float x, float y, float w, float h) {
      float s = this.openScale() * this.pixelScale;
      float cx = this.virtualWidth / 2.0F;
      float cy = this.virtualHeight / 2.0F;
      float left = (cx + (x - cx) * this.openScale()) * this.pixelScale;
      // 动画中面板整体有纵向偏移（GL 平移），裁剪框跟着偏
      float top = (cy + (y + this.drawOffsetY - cy) * this.openScale()) * this.pixelScale;
      int px = (int)Math.floor(left);
      int pTop = (int)Math.floor(top);
      int pw = (int)Math.ceil(left + Math.max(0.0F, w) * s) - px;
      int ph = (int)Math.ceil(top + Math.max(0.0F, h) * s) - pTop;
      RenderUtil.startGlScissorPhysical(px, Minecraft.getInstance().getWindow().getHeight() - pTop - ph, pw, ph);
   }

   @Override
   public void drawScreen(int unusedX, int unusedY, float partialTicks) {
      this.updateScale(false);
      this.stepPixelScale();
      int mouseX = (int)Math.floor(this.toVirtualX(Mouse.getX()));
      int mouseY = (int)Math.floor(this.toVirtualY(Minecraft.getInstance().getWindow().getHeight() - Mouse.getY() - 1));
      boolean modules = this.tab == TAB_MODULES;
      if (Mouse.hasWheel()) {
         int wheel = Mouse.getDWheel();
         if (wheel != 0) {
            if (modules) {
               this.modules().scroll(mouseX, mouseY, wheel > 0 ? 1 : -1);
            } else if (this.tab == TAB_CONFIG && this.configPage.contains(mouseX, mouseY)) {
               this.configPage.scroll(wheel > 0 ? 1 : -1);
            } else if (this.tab == TAB_HUD && this.hudInspector.contains(mouseX, mouseY)) {
               this.hudInspector.scroll(wheel > 0 ? 1 : -1);
            } else if (this.tab == TAB_MUSIC && this.musicPage.contains(mouseX, mouseY)) {
               this.musicPage.scroll(mouseX, mouseY, wheel > 0 ? 1 : -1);
            }
         }
      }

      long now = System.currentTimeMillis();
      if (this.closing && this.closeFinished(now)) {
         Minecraft.getInstance().gui.setScreen(null);
         return;
      }

      // 动画进行中不给悬停反馈，避免面板滑过鼠标时闪高亮
      boolean animating = this.closing
         || this.animations() && now - this.openedAt < OPEN_MS + OPEN_STAGGER_MS * ModulesPage.COLUMNS
         || this.tabTransition(now);
      float[] first = this.panelMotion(0, now);
      // HUD 编辑页：画在 HUD 坐标系里（与元素实际位置一致，字体也按 HUD 的缩放对齐）
      float hudAlpha = this.tabAlpha(TAB_HUD, now) * first[0];
      if (hudAlpha > 0.01F) {
         // 鼠标在岛上的设置卡片或右键菜单上时，屏幕上的元素不响应悬停
         boolean overUi = this.hudInspector.contains(mouseX, mouseY) || this.hudMenu.contains(mouseX, mouseY) || this.hudMenu.isOpen();
         this.hudEditor.draw(
            Mouse.getX(), Minecraft.getInstance().getWindow().getHeight() - Mouse.getY() - 1, hudAlpha, this.tab == TAB_HUD && !animating && !this.overTabBar(mouseX, mouseY) && !overUi
         );
      }

      drawingPixelScale = this.pixelScale;
      ScaledResolution sr = new ScaledResolution(this.mc);
      GlStateManager.pushMatrix();
      float toVirtual = this.pixelScale / sr.getScaleFactor();
      GlStateManager.scale(toVirtual, toVirtual, 1.0F);

      try {
         float modulesAlpha = this.tabAlpha(TAB_MODULES, now);
         // 背景：自岛下方开始向下渐暗（不压暗岛），三栏浮在暗夜上；HUD 编辑页不压暗，方便看清元素
         float dim = Math.min(1.0F, Math.max(Math.max(this.tabMotion(TAB_MODULES, now, 0.0F)[0], this.tabMotion(TAB_CONFIG, now, 0.0F)[0]),
            this.tabMotion(TAB_MUSIC, now, 0.0F)[0])) * first[0];
         if (this.setting().dropdownBackdrop.get() && dim > 0.01F) {
            DropdownStyle.setAlpha(dim);
            float from = Math.max(0.0F, this.panelTop() - 14.0F);
            DropdownStyle.gradientRect(0.0, from, this.virtualWidth, this.virtualHeight - from, false, 0x0105060C, 0x8C05060C);
         }

         if (modulesAlpha > 0.01F) {
            this.modules().draw(mouseX, mouseY, !animating && this.tab == TAB_MODULES, now);
            this.drawOffsetY = 0.0F;
            DropdownStyle.clearHoverClip();
            if (this.bottomSearch()) {
               DropdownStyle.setAlpha(first[0] * modulesAlpha);
               this.drawSearch(mouseX, mouseY);
            }
         }

         float configAlpha = this.tabAlpha(TAB_CONFIG, now) * first[0];
         if (configAlpha > 0.01F) {
            DropdownStyle.setAlpha(configAlpha);
            this.drawOffsetY = first[1] + this.tabOffset(TAB_CONFIG, now);
            this.configPage.layout(this.virtualWidth, this.panelTop(), this.getBodyLimitY());
            GlStateManager.pushMatrix();
            GlStateManager.translate(0.0F, this.drawOffsetY, 0.0F);
            this.configPage.draw(this, mouseX, mouseY, this.getBodyLimitY(), this.tab == TAB_CONFIG && !animating);
            GlStateManager.popMatrix();
            this.drawOffsetY = 0.0F;
         }

         float musicAlpha = this.tabAlpha(TAB_MUSIC, now) * first[0];
         if (musicAlpha > 0.01F) {
            // 三栏各自按开场 / 切页动画淡入升起（与模块页同一套），透明度与偏移由 MusicPage 逐列设置
            this.musicPage.layout(this.virtualWidth, this.panelTop(), this.getBodyLimitY());
            this.musicPage.draw(this, mouseX, mouseY, this.tab == TAB_MUSIC && !animating, now);
            this.drawOffsetY = 0.0F;
         }

         // 选中 HUD 的设置：画在灵动岛里（岛不显示时画在同一位置的卡片里）
         if (hudAlpha > 0.01F) {
            // 元素名称标签：用三栏同一套字体与胶囊，画在设置卡片下面
            DropdownStyle.setAlpha(hudAlpha);
            this.hudEditor.drawOverlay(this.pixelScale / sr.getScaleFactor(), this.virtualWidth);
            DropdownStyle.setAlpha(1.0F);
            this.hudInspector.draw(this, mouseX, mouseY, hudAlpha, this.tab == TAB_HUD && !animating && !this.hudMenu.isOpen());
            DropdownStyle.setAlpha(hudAlpha);
            this.hudMenu.draw(mouseX, mouseY);
         }

         // 底部分段切换：随开关动画一起出现，不随页面切换
         float[] bar = this.panelMotion(ModulesPage.COLUMNS / 2, now);
         DropdownStyle.setAlpha(bar[0]);
         GlStateManager.pushMatrix();
         // 从下方升起（开场时面板是落下，这里方向相反，像从底部 Dock 出来）
         GlStateManager.translate(0.0F, -bar[1], 0.0F);
         this.drawTabBar(mouseX, mouseY, !animating || this.tabTransition(now));
         GlStateManager.popMatrix();
      } finally {
         DropdownStyle.setAlpha(1.0F);
         this.drawOffsetY = 0.0F;
      }

      GlStateManager.popMatrix();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      super.drawScreen(unusedX, unusedY, partialTicks);
   }

   private float searchX() {
      return (this.virtualWidth - DropdownStyle.SEARCH_W) / 2.0F;
   }

   private float searchY() {
      return DropdownStyle.MARGIN;
   }

   private void drawSearch(int mouseX, int mouseY) {
      float x = this.searchX();
      float y = this.searchY();
      float w = DropdownStyle.SEARCH_W;
      float h = DropdownStyle.SEARCH_H;
      boolean hover = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
      Color bg = DropdownStyle.panel();
      if (this.searching || hover) {
         bg = DropdownStyle.lerp(bg, DropdownStyle.white(bg.getAlpha()), this.searching ? 0.07F : 0.04F);
      }

      DropdownStyle.round(x, y, w, h, h / 2.0F, bg);
      boolean active = this.searching || !this.searchQuery.isEmpty();
      DropdownStyle.drawMagnifier(x + 11.0F, y + h / 2.0F, 7.0F, active ? DropdownStyle.TEXT : DropdownStyle.TEXT_FAINT);
      DropdownFont font = DropdownStyle.label();
      float textX = x + 21.0F;
      float textY = DropdownStyle.textY(font, y + h / 2.0F);
      float maxText = w - 21.0F - 10.0F;
      if (this.searchQuery.isEmpty() && !this.searching) {
         font.drawString("Search  (Ctrl+F)", textX, textY, DropdownStyle.TEXT_FAINT.getRGB());
      } else {
         // 文本过长时只显示末尾
         String shown = this.searchQuery;
         while (shown.length() > 0 && font.getStringWidth(shown) > maxText) {
            shown = shown.substring(1);
         }

         font.drawString(shown, textX, textY, DropdownStyle.TEXT.getRGB());
         if (this.searching) {
            // 局内输入法：组合串/候选条贴在光标处
            wtf.moonlight.ingameime.TextInputs.report(this, textX + (shown.isEmpty() ? 0.0F : font.getStringWidth(shown)), y + 5.0F);
         }

         if (this.searching && System.currentTimeMillis() / 530L % 2L == 0L) {
            float caretX = textX + (shown.isEmpty() ? 0.0F : font.getStringWidth(shown)) + 0.5F;
            // 细光标用普通矩形；圆角着色器在过细的形状上会变淡
            DropdownStyle.rect(caretX, y + 5.0F, 0.75F, h - 10.0F, DropdownStyle.TEXT.getRGB());
            GlStateManager.resetColor();
         }
      }
   }

   private boolean overSearch(int mouseX, int mouseY) {
      if (this.overIsland(mouseX, mouseY)) {
         return true;
      }

      return this.bottomSearch()
         && mouseX >= this.searchX()
         && mouseX <= this.searchX() + DropdownStyle.SEARCH_W
         && mouseY >= this.searchY()
         && mouseY <= this.searchY() + DropdownStyle.SEARCH_H;
   }

   private int eventX() {
      return (int)Math.floor(this.toVirtualX(Mouse.getEventX()));
   }

   private int eventY() {
      return (int)Math.floor(this.toVirtualY(Minecraft.getInstance().getWindow().getHeight() - Mouse.getEventY() - 1));
   }

   @Override
   public void mouseClicked(int unusedX, int unusedY, int mouseButton) {
      if (this.closing) {
         return;
      }

      int mouseX = this.eventX();
      int mouseY = this.eventY();
      if (this.tab == TAB_MODULES && this.modules().isBinding()) {
         // 等待按键绑定时，任何点击都只取消绑定
         this.modules().mouseClicked(mouseX, mouseY, mouseButton);
         return;
      }

      // 底部分段切换优先
      int clickedTab = this.tabAt(mouseX, mouseY);
      if (clickedTab >= 0) {
         if (mouseButton == 0) {
            this.setTab(clickedTab);
         }

         return;
      }

      if (this.overTabBar(mouseX, mouseY)) {
         return;
      }

      if (this.tab == TAB_HUD) {
         // 右键菜单打开时：点菜单项执行，点别处只关闭菜单
         if (this.hudMenu.isOpen()) {
            this.hudMenu.mouseClicked(mouseX, mouseY, mouseButton);
            return;
         }

         // 灵动岛里的设置卡片
         if (this.hudInspector.mouseClicked(mouseX, mouseY, mouseButton)) {
            return;
         }

         int rawX = Mouse.getEventX();
         int rawY = Minecraft.getInstance().getWindow().getHeight() - Mouse.getEventY() - 1;
         if (mouseButton == 1) {
            // 右键：元素上 = 元素菜单；空白处 = 新建 HUD 菜单
            String id = this.hudEditor.idAt(rawX, rawY);
            wtf.moonlight.gui.hud.HudItem item = id == null ? null : wtf.moonlight.gui.hud.HudManager.get().find(id);
            float k = this.pixelScale / new ScaledResolution(this.mc).getScaleFactor();
            this.hudMenu.open(mouseX, mouseY, mouseX * k, mouseY * k, item, this.virtualWidth, this.virtualHeight - TAB_H - DropdownStyle.MARGIN);
            return;
         }

         // 左键：点中元素 = 选中（岛弹出设置）并可拖动；点空白 = 取消选中
         this.hudEditor.mouseClicked(rawX, rawY, mouseButton);
         return;
      }

      if (this.tab == TAB_CONFIG) {
         this.configPage.mouseClicked(this.getBodyLimitY(), mouseX, mouseY, mouseButton);
         return;
      }

      if (this.tab == TAB_MUSIC) {
         this.musicPage.mouseClicked(mouseX, mouseY, mouseButton);
         return;
      }

      // 岛（或顶部独立搜索框）= 搜索；三栏在岛下方，不会重叠
      if (this.overSearch(mouseX, mouseY) && !this.modules().contains(mouseX, mouseY)) {
         if (mouseButton == 0) {
            this.setSearching(true);
         } else if (mouseButton == 1) {
            this.searchQuery = "";
         }

         return;
      }

      this.searching = false;
      this.modules().mouseClicked(mouseX, mouseY, mouseButton);
   }

   @Override
   protected void mouseReleased(int unusedX, int unusedY, int state) {
      int mouseX = this.eventX();
      int mouseY = this.eventY();
      if (state == 0) {
         this.hudEditor.mouseReleased();
         if (this.tab == TAB_HUD) {
            this.hudInspector.mouseReleased(mouseX, mouseY, state);
         } else {
            this.hudInspector.blurInputs();
            this.hudMenu.close();
         }
      }

      if (state == 0) {
         this.musicPage.mouseReleased();
      }

      this.modules().mouseReleased(mouseX, mouseY, state);
   }

   private boolean overTabBar(int mx, int my) {
      float x = this.tabBarX();
      float y = this.tabBarY();
      return mx >= x && mx <= x + this.tabBarW() && my >= y && my <= y + TAB_H;
   }

   private void setSearching(boolean searching) {
      this.searching = searching;
      if (searching) {
         // 搜索框与设置里的文本框互斥
         this.modules().blurInputs();
      }
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) {
      // 等待绑定：这个按键就是要绑定的键（Esc 取消，Backspace/Delete 清除）
      if (this.tab == TAB_MODULES && this.modules().bindKey(keyCode)) {
         return;
      }

      if (keyCode == Keyboard.KEY_ESCAPE) {
         if (MessageListComponent.isTyping()) {
            // 消息列表正在输入：Esc 只放弃这次输入
            MessageListComponent.cancelTyping();
         } else if (wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent.isTyping()) {
            // 饰品搜索框：Esc 只退出输入
            wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent.cancelTyping();
         } else if (this.configPage.isTyping()) {
            this.configPage.blur();
         } else if (this.tab == TAB_MUSIC && this.musicPage.escape()) {
            // 音乐页：先退出输入 / 收起二维码 / 从歌单返回
         } else if (this.tab == TAB_HUD && !this.hudEditor.isDragging() && this.hudEscape()) {
            // 菜单 / 输入框 / 选中 依次退出
         } else if (this.hudEditor.isDragging()) {
            this.hudEditor.cancel();
         } else if (this.tab == TAB_MODULES && this.modules().escape()) {
            // 设置里的文本框：Esc 先退出输入
         } else if (this.tab == TAB_MODULES && (this.searching || !this.searchQuery.isEmpty())) {
            // 第一次 Esc 先清空搜索，再按一次才关闭
            this.searching = false;
            this.searchQuery = "";
         } else {
            this.startClosing();
         }

         return;
      }

      // Ctrl+1/2/3/4 切换页面
      if (Minecraft.getInstance().hasControlDown() && keyCode >= Keyboard.KEY_1 && keyCode <= Keyboard.KEY_4) {
         this.setTab(keyCode - Keyboard.KEY_1);
         return;
      }

      if (this.setting().dropdownSearch.get() && keyCode == Keyboard.KEY_F && Minecraft.getInstance().hasControlDown()) {
         // 在其他页面按 Ctrl+F 直接回到模块页开始搜索
         if (this.tab != TAB_MODULES) {
            this.setTab(TAB_MODULES);
            this.setSearching(true);
         } else {
            this.setSearching(!this.searching);
         }

         return;
      }

      if (this.tab == TAB_CONFIG) {
         this.configPage.keyTyped(typedChar, keyCode);
         return;
      }

      if (this.tab == TAB_HUD) {
         this.hudInspector.keyTyped(typedChar, keyCode);
         return;
      }

      if (this.tab == TAB_MUSIC) {
         this.musicPage.keyTyped(typedChar, keyCode);
         return;
      }

      if (this.tab != TAB_MODULES) {
         return;
      }

      if (this.searching) {
         if (keyCode == Keyboard.KEY_BACK) {
            if (!this.searchQuery.isEmpty()) {
               this.searchQuery = Minecraft.getInstance().hasControlDown() ? "" : this.searchQuery.substring(0, this.searchQuery.length() - 1);
            }
         } else if (keyCode == Keyboard.KEY_RETURN) {
            this.searching = false;
         } else if (net.minecraft.util.StringUtil.isAllowedChatCharacter(typedChar) && this.searchQuery.length() < 32) {
            this.searchQuery = this.searchQuery + typedChar;
         }

         return;
      }

      this.modules().keyTyped(typedChar, keyCode);
   }

   /** 打开前调用：切到模块页，选中这个模块（右栏显示它的设置，.killsay edit 用）。 */
   /** 打开前调用：直接停在 Music 页（M 键）。 */
   public void revealMusic() {
      this.tab = TAB_MUSIC;
      this.prevTab = -1;
      this.searching = false;
   }

   /** 打开前调用：停在 Music 页并直接显示扫码二维码（.music login）。 */
   public void revealMusicLogin() {
      this.revealMusic();
      this.musicPage.startLogin();
   }

   public void reveal(Module module) {
      this.tab = TAB_MODULES;
      this.prevTab = -1;
      this.searching = false;
      this.searchQuery = "";
      this.modules().reveal(module);
   }

   /** 清空搜索（点左栏分类时）。 */
   public void clearSearch() {
      this.searching = false;
      this.searchQuery = "";
   }

   /** 搜索时模块是否匹配（忽略大小写与空格）。 */
   public boolean matches(Module module) {
      String query = this.normalizedQuery();
      return query.isEmpty() || module.getName().toLowerCase().replace(" ", "").contains(query);
   }

   public String getSearchQuery() {
      return this.searchQuery;
   }

   public boolean isSearching() {
      return this.searching;
   }

   /** 所有分类里匹配搜索的模块数。 */
   public int matchTotal() {
      return this.modules().visibleCount();
   }

   public boolean isFiltering() {
      return !this.normalizedQuery().isEmpty();
   }

   private String normalizedQuery() {
      return this.searchQuery.toLowerCase().replace(" ", "");
   }

   @Override
   public void onGuiClosed() {
      this.shown = false;
      this.closing = false;
      this.hudEditor.cancel();
      this.configPage.blur();
      this.musicPage.blur();
      this.hudInspector.blurInputs();
      this.hudMenu.hide();
      this.prevTab = -1;
      this.searching = false;
      this.searchQuery = "";
      this.modules().blurInputs();
      super.onGuiClosed();
   }

   @Override
   public boolean doesGuiPauseGame() {
      return false;
   }

   public Animation getOpeningAnimation() {
      return this.openingAnimation;
   }
}
