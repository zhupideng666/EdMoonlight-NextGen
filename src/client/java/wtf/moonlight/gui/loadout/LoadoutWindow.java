package wtf.moonlight.gui.loadout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.modules.Widgets;
import wtf.moonlight.module.impl.player.InvManager;
import wtf.moonlight.module.impl.player.loadout.tree.LoadoutTree;
import wtf.moonlight.module.impl.player.loadout.tree.TreeEval;
import wtf.moonlight.module.impl.player.loadout.tree.TreeNode;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.RenderContext;
import wtf.moonlight.util.render.legacy.LegacyScreen;

/**
 * InvManager 规则树的思维导图编辑器：浮在 ClickGUI 上的小窗口，拖标题栏移动、拖右下角改大小。
 * 窗口里左边是画布（滚轮缩放 / 拖动平移 / 拖动节点排序），右边是属性栏。坐标都用 ClickGUI 的虚拟坐标，
 * 绘制时把矩阵平移到窗口左上角，内部组件一律用窗口内坐标。
 * 每次修改先把整棵树的 JSON 压进撤销栈，再写回 InvManager 的隐藏值（随配置保存，求值立即生效）。
 */
public final class LoadoutWindow {
   private static final float DRAG_SLOP = 4.0F;
   /** 节点圆角（同设置分组卡片）。 */
   private static final float NODE_R = 5.0F;
   private static final int UNDO_MAX = 50;
   /** 两行标题栏（同模块页右栏 / HUD 设置卡片的标题高度）。 */
   static final float TITLE = 34.0F;
   /** 窗口内边距：画布和属性栏两张分组卡片离窗口边的距离。 */
   static final float PAD = 6.0F;
   private static final float GRIP = 12.0F;
   private static final float MIN_W = 200.0F;
   private static final float MIN_H = 190.0F;
   /** 和以前的 Loadout 小窗一样宽：至少能排下快捷栏 9 格。 */
   private static final float DEFAULT_W = 236.0F;
   private static final float DEFAULT_H = 250.0F;

   private static LoadoutWindow current;
   /** 正在播收起动画的窗口：只画不接收输入，动画播完清掉。 */
   private static LoadoutWindow closing;
   /**
    * 出现 / 收起动画（沿用旧版 Loadout 小窗）：窗口从点中的格子 / 胶囊"长"出来——位置、大小、圆角、底色都从那个格子插值到窗口，
    * 打开 280ms、收起 200ms，三次缓动；内容在过半后才淡入。prog 是线性进度，vis 是缓动后的可见度。
    */
   private boolean closingAnim;
   private float prog;
   private float vis;
   private long lastNanos;
   /** 切换主干时内容重新淡入（窗口本身不动）。 */
   private float contentFade = 1.0F;
   /** 每帧由快捷栏卡片登记的各主干入口矩形（格子 / Keep / Toss 胶囊），key 同 focusKey：动画从这里长出、收回到这里。 */
   private static final Map<String, float[]> SOURCES = new java.util.HashMap<>();
   /** 上次关闭时的位置和大小，下次打开沿用；NaN = 居中。 */
   private static float lastW = Float.NaN;
   private static float lastH = Float.NaN;
   /** 打开时挂在卡片下方：{x, y, w, h}，null = 居中。 */
   private float[] anchor;

   private final Minecraft mc = Minecraft.getInstance();
   private final InvManager inv;
   private String focusKey;
   private LoadoutTree tree;
   private final MapLayout layout = new MapLayout();
   private final MapUi ui = new MapUi();
   private final MapInspector inspector = new MapInspector(this);
   private final MapMenu menu = new MapMenu();
   private final ItemSearch search = new ItemSearch();
   private final Deque<String> undo = new ArrayDeque<>();
   private final Deque<String> redo = new ArrayDeque<>();

   // 窗口矩形（ClickGUI 虚拟坐标）
   private float x;
   private float y;
   private float width;
   private float height;
   private boolean focused = true;

   private float zoom = 1.0F;
   /** 平滑缩放：滚轮只改 zoomTarget，每帧逼近；缩放中保持锚点（滚轮时鼠标下的那一点）不动。 */
   private float zoomTarget = 1.0F;
   private float zoomAnchorX;
   private float zoomAnchorY;
   private float zoomWorldX;
   private float zoomWorldY;
   /** 拖边框改大小：按下时的边（EDGE_*）和窗口矩形。 */
   private int resizeEdges;
   private float[] pressRect;
   private static final int EDGE_L = 1;
   private static final int EDGE_R = 2;
   private static final int EDGE_T = 4;
   private static final int EDGE_B = 8;
   /** 边框可抓的宽度：框内 3、框外 4（虚拟单位）；角上放宽到 10。 */
   private static final float EDGE_IN = 3.0F;
   private static final float EDGE_OUT = 4.0F;
   private static final float CORNER = 10.0F;
   private float panX;
   private float panY;
   private boolean placed;
   private TreeNode selected;

   // 鼠标状态（窗口内坐标，移动 / 缩放窗口时用虚拟坐标）
   private static final int PRESS_CANVAS = 0;
   private static final int PRESS_MOVE = 1;
   private static final int PRESS_RESIZE = 2;
   private int pressMode;
   private int pressButton = -1;
   private int pressX;
   private int pressY;
   private int lastMx;
   private int lastMy;
   private TreeNode pressNode;
   private boolean dragging;
   private boolean panning;
   private boolean moved;

   /** 拖拽落点：target 前 / 里 / 后。 */
   private record Drop(TreeNode target, int where) {
      static final int BEFORE = 0;
      static final int INTO = 1;
      static final int AFTER = 2;
   }

   private LoadoutWindow(InvManager inv, String focusKey) {
      this.inv = inv;
      this.focusKey = focusKey;
      this.tree = inv.tree();
      this.width = lastW;
      this.height = lastH;
      this.x = Float.NaN;
      if (!Widgets.animated()) {
         this.prog = 1.0F;
         this.vis = 1.0F;
      }
   }

   /** 快捷栏卡片每帧登记入口位置（卡片会随设置栏滚动，所以收起时也要现查）。 */
   public static void source(String key, float x, float y, float w, float h) {
      SOURCES.put(key, new float[]{x, y, w, h});
   }

   /** 标题栏至少留 40 像素在屏幕里，免得拖丢。 */
   private void clampTo(int sw, int sh) {
      this.x = Math.max(40.0F - this.width, Math.min(sw - 40.0F, this.x));
      this.y = Math.max(0.0F, Math.min(sh - TITLE, this.y));
   }

   /**
    * 打开某条主干自己的面板：{@code key} = slot0..slot8 / keep / toss。窗口已开着时切到这条主干，位置和大小不变；
    * 再点同一个格子则关掉。
    */
   public static void open(InvManager inv, String key) {
      open(inv, key, null);
   }

   /** 同上；{@code anchor} 是点中的卡片矩形（ClickGUI 虚拟坐标），小窗第一次出现在它下方，放不下就放上方。 */
   public static void open(InvManager inv, String key, float[] anchor) {
      String k = key == null ? "slot0" : key;
      LoadoutWindow w = current;
      if (w != null && w.inv == inv) {
         if (k.equals(w.focusKey)) {
            close();
            return;
         }
         w.switchTo(k);
         return;
      }
      LoadoutWindow back = closing;
      if (back != null && back.inv == inv) {
         // 收起途中又点开：接着当前的可见度往回长，不从零开始
         closing = null;
         back.closingAnim = false;
         back.prog = Widgets.animated() ? 1.0F - (float)Math.cbrt(1.0F - back.vis) : 1.0F;
         if (!k.equals(back.focusKey)) {
            back.switchTo(k);
         }
         current = back;
         return;
      }
      close();
      closing = null;
      current = new LoadoutWindow(inv, k);
      current.anchor = anchor;
   }

   /** 当前面板对应的主干 key，没有窗口时为 null。 */
   public static String openKey() {
      return current == null ? null : current.focusKey;
   }

   private void switchTo(String key) {
      this.ui.commitField();
      this.menu.close();
      this.search.close();
      this.focusKey = key;
      this.placed = false;
      this.focused = true;
      this.contentFade = Widgets.animated() ? 0.0F : 1.0F;
   }

   /** 这个面板编辑的主干（撤销会换掉整棵树，所以每次现查）。 */
   private TreeNode branch() {
      TreeNode b = this.tree.branch(this.focusKey);
      return b != null ? b : this.tree.slot(0);
   }

   /** 当前打开的窗口，没有时为 null。 */
   public static LoadoutWindow current() {
      return current;
   }

   public static boolean isOpen() {
      return current != null;
   }

   /** 关闭窗口并提交正在输入的文本框；窗口播完收起动画再消失（期间不接收输入）。 */
   public static void close() {
      LoadoutWindow w = current;
      if (w != null) {
         w.ui.commitField();
         w.menu.close();
         w.search.close();
         lastW = w.width;
         lastH = w.height;
         current = null;
         w.closingAnim = true;
         w.prog = Widgets.animated() ? 1.0F - (float)Math.cbrt(Math.max(0.0F, w.vis)) : 1.0F;
         w.pressButton = -1;
         w.dragging = false;
         closing = w;
      }
   }

   /** 立即关闭，不播动画（ClickGUI 自己关掉时用，免得下次打开残留一帧）。 */
   public static void closeNow() {
      close();
      closing = null;
   }

   /** 画正在收起的窗口（DropdownGUI 在画完当前窗口后调用）。 */
   public static void drawClosing(int sw, int sh) {
      LoadoutWindow w = closing;
      if (w == null) {
         return;
      }
      w.ui.beginFrame(-10000, -10000);
      if (!w.render(-10000, -10000)) {
         closing = null;
      }
   }

   ItemSearch search() {
      return this.search;
   }

   MapUi ui() {
      return this.ui;
   }

   // ---------------------------------------------------------------- 编辑

   /** 一次修改：存撤销快照、执行、写回。 */
   void mutate(Runnable change) {
      this.undo.push(this.tree.toJson());
      while (this.undo.size() > UNDO_MAX) {
         this.undo.removeLast();
      }
      this.redo.clear();
      change.run();
      this.changed();
   }

   private void changed() {
      invalidate(this.tree);
      this.inv.saveTree(this.tree);
   }

   private static void invalidate(LoadoutTree tree) {
      for (TreeNode b : tree.branches()) {
         invalidate(b);
      }
   }

   private static void invalidate(TreeNode n) {
      n.invalidateCondition();
      for (TreeNode c : n.children) {
         invalidate(c);
      }
   }

   private void restore(String json) {
      String keep = this.selected == null ? null : this.selected.id;
      this.ui.cancelField();
      this.tree = LoadoutTree.fromJson(json);
      this.inv.saveTree(this.tree);
      this.selected = keep == null ? null : this.tree.find(keep);
   }

   private void undo() {
      if (!this.undo.isEmpty()) {
         this.redo.push(this.tree.toJson());
         this.restore(this.undo.pop());
      }
   }

   private void redo() {
      if (!this.redo.isEmpty()) {
         this.undo.push(this.tree.toJson());
         this.restore(this.redo.pop());
      }
   }

   void select(TreeNode node) {
      if (node != this.selected) {
         this.ui.commitField();
         this.selected = node;
         this.inspector.resetScroll();
      }
   }

   /** 在 parent 末尾加一个新节点并选中；物品节点加完马上弹出选物品。 */
   void addChild(TreeNode parent, TreeNode.Type type) {
      if (parent == null || !parent.acceptsChildren()) {
         return;
      }
      TreeNode node = new TreeNode(type);
      this.mutate(() -> {
         parent.add(node);
         parent.collapsed = false;
      });
      this.select(node);
      if (type == TreeNode.Type.MATCH) {
         this.search.open(m -> this.mutate(() -> node.matchers.add(m)));
      }
   }

   private void delete(TreeNode node) {
      if (node == null || node.isBranch() || node.parent == null) {
         return;
      }
      TreeNode parent = node.parent;
      this.mutate(() -> parent.children.remove(node));
      this.select(parent);
   }

   private void duplicate(TreeNode node) {
      if (node == null || node.isBranch() || node.parent == null) {
         return;
      }
      TreeNode parent = node.parent;
      TreeNode copy = node.copy();
      this.mutate(() -> parent.insert(parent.children.indexOf(node) + 1, copy));
      this.select(copy);
   }

   private void move(TreeNode node, Drop drop) {
      if (drop == null || node == null || node.parent == null) {
         return;
      }
      TreeNode target = drop.target();
      this.mutate(() -> {
         node.parent.children.remove(node);
         if (drop.where() == Drop.INTO) {
            target.add(node);
            target.collapsed = false;
         } else {
            TreeNode p = target.parent;
            int at = p.children.indexOf(target) + (drop.where() == Drop.AFTER ? 1 : 0);
            p.insert(at, node);
         }
      });
   }

   private List<MapMenu.Entry> menuFor(TreeNode node) {
      List<MapMenu.Entry> out = new ArrayList<>();
      if (node.acceptsChildren()) {
         out.addAll(this.addEntries(node));
      }
      List<MapMenu.Entry> edit = new ArrayList<>();
      if (!node.children.isEmpty()) {
         edit.add(new MapMenu.Entry(node.collapsed ? "Expand" : "Collapse", false, () -> this.mutate(() -> node.collapsed = !node.collapsed)));
      }
      if (!node.isBranch()) {
         edit.add(new MapMenu.Entry("Duplicate", "Ctrl+D", false, () -> this.duplicate(node)));
         edit.add(new MapMenu.Entry(node.enabled ? "Disable" : "Enable", false, () -> this.mutate(() -> node.enabled = !node.enabled)));
         edit.add(new MapMenu.Entry("Delete", "Del", true, () -> this.delete(node)));
      } else if (!node.children.isEmpty()) {
         edit.add(new MapMenu.Entry("Clear", true, () -> this.mutate(node.children::clear)));
      }
      if (!edit.isEmpty()) {
         out.add(MapMenu.Entry.header(node.isBranch() ? TreeNode.branchTitle(node.branchKey) : node.type.label()));
         out.addAll(edit);
      }
      return out;
   }

   // ---------------------------------------------------------------- 坐标

   // 小窗竖着分两块：上面画布，下面属性栏（窗口内坐标）

   private float canvasH() {
      return Math.max(60.0F, (this.height - TITLE - PAD * 2.0F - 4.0F) * 0.5F);
   }

   private float canvasBottom() {
      return TITLE + this.canvasH();
   }

   private boolean overCanvas(float mx, float my) {
      return mx >= PAD && mx <= this.width - PAD && my >= TITLE && my <= this.canvasBottom();
   }

   private boolean overInspector(float mx, float my) {
      return mx >= PAD && mx <= this.width - PAD && my > this.canvasBottom() + 2.0F && my <= this.height - PAD;
   }

   private float wx(float sx) {
      return (sx - this.panX) / this.zoom;
   }

   private float wy(float sy) {
      return (sy - this.panY) / this.zoom;
   }

   private float sx(float wx) {
      return this.panX + wx * this.zoom;
   }

   private float sy(float wy) {
      return this.panY + wy * this.zoom;
   }

   /** 缩放并平移，让世界坐标矩形 {x0, y0, x1, y1} 整个落在画布里（最大 1 倍，最小 0.6 倍，再小字看不清）。 */
   private void fit(float[] b) {
      float pad = 28.0F;
      float bw = Math.max(1.0F, b[2] - b[0] + 40.0F);
      float bh = Math.max(1.0F, b[3] - b[1]);
      // 原尺寸显示，看不全的部分拖动画布去看；纵向对准主干本身
      float ch = this.canvasH();
      this.zoom = 1.0F;
      this.zoomTarget = 1.0F;
      this.panX = PAD + 14.0F - b[0];
      float[] r = this.layout.rect(this.branch());
      this.panY = TITLE + ch / 2.0F - (r[1] + r[3] / 2.0F);
   }

   /** 节点和它所有子孙的包围盒。 */
   private float[] bounds(TreeNode node) {
      float[] r = this.layout.rect(node);
      float[] b = {r[0], r[1], r[0] + r[2], r[1] + r[3]};
      if (!node.collapsed) {
         for (TreeNode child : node.children) {
            float[] c = this.bounds(child);
            b[0] = Math.min(b[0], c[0]);
            b[1] = Math.min(b[1], c[1]);
            b[2] = Math.max(b[2], c[2]);
            b[3] = Math.max(b[3], c[3]);
         }
      }
      return b;
   }

   private void place(int sw, int sh) {
      if (Float.isNaN(this.width)) {
         // 第一次打开：约占屏幕六成，留出后面的 ClickGUI
         this.width = this.anchor == null ? DEFAULT_W : Math.max(DEFAULT_W, this.anchor[2]);
         this.height = DEFAULT_H;
      }
      this.width = Math.min(this.width, Math.max(MIN_W, sw - 8.0F));
      this.height = Math.min(this.height, Math.max(MIN_H, sh - 8.0F));
      if (Float.isNaN(this.x)) {
         if (this.anchor == null) {
            this.x = (sw - this.width) / 2.0F;
            this.y = (sh - this.height) / 2.0F;
         } else {
            float[] a = this.anchor;
            this.x = Math.max(4.0F, Math.min(sw - this.width - 4.0F, a[0] + (a[2] - this.width) / 2.0F));
            float below = a[1] + a[3] + 5.0F;
            this.y = below + this.height <= sh - 4.0F ? below : Math.max(4.0F, a[1] - 5.0F - this.height);
         }
      }
      this.clampTo(sw, sh);
      TreeNode branch = this.branch();
      branch.collapsed = false;
      this.layout.build(branch);
      if (this.placed) {
         return;
      }
      this.placed = true;
      this.selected = branch;
      this.inspector.resetScroll();
      this.fit(this.bounds(branch));
   }

   // ---------------------------------------------------------------- 绘制

   /** 窗口是否盖住这个点（虚拟坐标）；包括框外 EDGE_OUT 的一圈拖边区。 */
   public boolean contains(int mx, int my) {
      return mx >= this.x - EDGE_OUT && mx <= this.x + this.width + EDGE_OUT && my >= this.y - EDGE_OUT && my <= this.y + this.height + EDGE_OUT;
   }

   /** 窗口内坐标 (mx, my) 落在哪几条边上（EDGE_* 位或），不在边框上返回 0。 */
   private int edgesAt(float mx, float my) {
      float w = this.width;
      float h = this.height;
      if (mx < -EDGE_OUT || mx > w + EDGE_OUT || my < -EDGE_OUT || my > h + EDGE_OUT) {
         return 0;
      }
      int e = 0;
      boolean nearL = mx <= EDGE_IN;
      boolean nearR = mx >= w - EDGE_IN;
      boolean nearT = my <= EDGE_IN;
      boolean nearB = my >= h - EDGE_IN;
      // 角：沿边放宽，斜着拖更容易抓到
      boolean cornerX = mx <= CORNER || mx >= w - CORNER;
      boolean cornerY = my <= CORNER || my >= h - CORNER;
      if (nearL || cornerY && mx <= CORNER && (nearT || nearB)) {
         e |= mx <= w / 2.0F ? EDGE_L : 0;
      }
      if (nearR || cornerY && mx >= w - CORNER && (nearT || nearB)) {
         e |= mx > w / 2.0F ? EDGE_R : 0;
      }
      if (nearT || cornerX && my <= CORNER && (nearL || nearR)) {
         e |= my <= h / 2.0F ? EDGE_T : 0;
      }
      if (nearB || cornerX && my >= h - CORNER && (nearL || nearR)) {
         e |= my > h / 2.0F ? EDGE_B : 0;
      }
      // 右下角的拖拽柄
      if (mx >= w - GRIP && my >= h - GRIP && mx <= w + EDGE_OUT && my <= h + EDGE_OUT) {
         e = EDGE_R | EDGE_B;
      }
      return e;
   }

   /** 鼠标在边框上 / 正在拖边时换成对应的调整大小指针（MC 只有横、竖、四向三种）。 */
   private void requestResizeCursor(int edges) {
      var g = RenderContext.graphics();
      if (g == null || edges == 0) {
         return;
      }
      boolean h = (edges & (EDGE_L | EDGE_R)) != 0;
      boolean v = (edges & (EDGE_T | EDGE_B)) != 0;
      g.requestCursor(h && v ? com.mojang.blaze3d.platform.cursor.CursorTypes.RESIZE_ALL
         : h ? com.mojang.blaze3d.platform.cursor.CursorTypes.RESIZE_EW : com.mojang.blaze3d.platform.cursor.CursorTypes.RESIZE_NS);
   }

   private int lx(int vmx) {
      return (int)Math.floor(vmx - this.x);
   }

   private int ly(int vmy) {
      return (int)Math.floor(vmy - this.y);
   }

   /** 在 ClickGUI 最上层画窗口；mx/my、sw/sh 都是 ClickGUI 虚拟坐标。 */
   public void draw(int vmx, int vmy, int sw, int sh) {
      this.testDraws++;
      this.place(sw, sh);
      this.track(vmx, vmy, sw, sh);
      int mouseX = this.lx(vmx);
      int mouseY = this.ly(vmy);
      this.ui.beginFrame(mouseX, mouseY);
      this.stepZoom();
      this.render(mouseX, mouseY);
      boolean overlay = this.menu.isOpen() || this.search.isOpen();
      if (this.pressButton >= 0 && this.pressMode == PRESS_RESIZE) {
         this.requestResizeCursor(this.resizeEdges);
      } else if (this.pressButton < 0 && !overlay) {
         this.requestResizeCursor(this.edgesAt(mouseX, mouseY));
      }
   }

   private void stepZoom() {
      if (this.zoom == this.zoomTarget) {
         return;
      }
      this.zoom = Widgets.approach(this.zoom, this.zoomTarget, 20.0F, 0.0005F);
      this.panX = this.zoomAnchorX - this.zoomWorldX * this.zoom;
      this.panY = this.zoomAnchorY - this.zoomWorldY * this.zoom;
   }

   private float tick() {
      long now = System.nanoTime();
      float dt = this.lastNanos == 0L ? 0.016F : Math.max(0.0F, Math.min(0.08F, (now - this.lastNanos) / 1.0E9F));
      this.lastNanos = now;
      return dt;
   }

   /** 入口的圆角：格子 3，Keep / Toss 胶囊是全圆角。 */
   private float sourceRadius(float[] from) {
      return this.focusKey.startsWith("slot") ? 3.0F : Math.min(from[2], from[3]) / 2.0F;
   }

   /** 入口格子的底色（面板色里掺 28% 主题色），窗口刚长出来时是这个颜色，再过渡到面板色。 */
   private static java.awt.Color sourceColor() {
      java.awt.Color panel = new java.awt.Color(MapUi.panel() | 0xFF000000, true);
      return DropdownStyle.lerp(panel, DropdownStyle.accent(), 0.28F);
   }

   /** 画窗口（含动画）；收起动画播完返回 false。 */
   private boolean render(int mouseX, int mouseY) {
      float dt = this.tick();
      if (!Widgets.animated()) {
         this.vis = this.closingAnim ? 0.0F : 1.0F;
         this.prog = 1.0F;
      } else {
         this.prog = Math.min(1.0F, this.prog + dt * 1000.0F / (this.closingAnim ? 200.0F : 280.0F));
         float q = 1.0F - this.prog;
         this.vis = this.closingAnim ? q * q * q : 1.0F - q * q * q;
      }
      if (this.closingAnim && (this.prog >= 1.0F || this.vis < 0.004F)) {
         return false;
      }
      if (!Widgets.animated()) {
         this.contentFade = 1.0F;
      } else if (this.contentFade < 1.0F) {
         this.contentFade = Math.min(1.0F, this.contentFade + (1.0F - this.contentFade) * (1.0F - (float)Math.exp(-dt * 28.0F)) + 0.002F);
      }

      float x = this.x;
      float y = this.y;
      float w = this.width;
      float h = this.height;
      float e = this.vis;
      float[] from = SOURCES.getOrDefault(this.focusKey, new float[]{x + w / 2.0F, y, 0.0F, 0.0F});
      float fromR = this.sourceRadius(from);
      float radius = DropdownStyle.RADIUS + 2.0F;
      // 横向比纵向先展开一点，像从格子里"拉"出来
      float ew = 1.0F - (float)Math.pow(1.0F - e, 1.7F);
      float mx = from[0] + (x - from[0]) * ew;
      float my = from[1] + (y - from[1]) * e;
      float mw = from[2] + (w - from[2]) * ew;
      float mh = from[3] + (h - from[3]) * e;
      float r = Math.min(Math.min(mw, mh) / 2.0F, fromR + (radius - fromR) * e);
      float contentAlpha = smoothstep(Math.max(0.0F, Math.min(1.0F, (e - 0.4F) / 0.6F)));
      float bodyMix = smoothstep(Math.min(1.0F, e * 3.0F));
      java.awt.Color body = DropdownStyle.lerp(sourceColor(), new java.awt.Color(MapUi.panel() | 0xFF000000, true), bodyMix);

      float outer = DropdownStyle.alpha();
      DropdownStyle.setAlpha(outer * Math.min(1.0F, e * 6.0F));
      try {
         // 旧版的投影：两层向下偏的黑色圆角（越远越淡、越大），外加 0.5 的白色细边
         DropdownStyle.round(mx + 1.0F, my + 1.0F + 4.0F * e, mw, mh, r + 2.0F, DropdownStyle.black(Math.round(30.0F * e)));
         DropdownStyle.round(mx + 0.5F, my + 1.0F + 8.0F * e, mw - 1.0F, mh, r + 4.0F, DropdownStyle.black(Math.round(18.0F * e)));
         DropdownStyle.round(mx - 0.5F, my - 0.5F, mw + 1.0F, mh + 1.0F, r + 0.5F, DropdownStyle.white(Math.round(12.0F * bodyMix)));
         DropdownStyle.round(mx, my, mw, mh, r, body);
         if (contentAlpha > 0.01F) {
            var pose = RenderContext.graphics().pose();
            Draw2D.pushClip(mx, my, mw, mh, r);
            DropdownStyle.setAlpha(outer * contentAlpha * (0.2F + 0.8F * this.contentFade));
            pose.pushMatrix();
            // 内容不缩放，跟着正在长出来的框平移，框外的部分被裁掉
            pose.translate(mx, my);
            try {
               int ox = Math.round(mx - x);
               int oy = Math.round(my - y);
               this.drawBody(mouseX - ox, mouseY - oy, pose);
            } finally {
               pose.popMatrix();
               Draw2D.popClip();
            }
         }
      } finally {
         DropdownStyle.setAlpha(outer);
      }
      return true;
   }

   private static float smoothstep(float t) {
      return t * t * (3.0F - 2.0F * t);
   }

   private void drawBody(int mouseX, int mouseY, org.joml.Matrix3x2fStack pose) {
      float w = this.width;
      float h = this.height;
      // 窗口底和投影由 render() 按动画进度画（从格子长出来），这里只画内容

      // 当前每个格子选中的物品，以及链里"赢了"的那些物品节点（画绿点）
      Map<TreeNode, Boolean> winners = new IdentityHashMap<>();
      ItemStack[] planned = new ItemStack[LoadoutTree.SLOTS];
      if (this.mc.player != null) {
         Inventory inventory = this.mc.player.getInventory();
         int[] plan = new TreeEval(this.tree).planHotbar(inventory);
         for (int i = 0; i < LoadoutTree.SLOTS; i++) {
            if (plan[i] < 0) {
               continue;
            }
            ItemStack stack = inventory.getItem(plan[i]);
            planned[i] = stack;
            for (TreeEval.Tier tier : TreeEval.tiers(this.tree.slot(i))) {
               boolean hit = false;
               for (TreeNode m : tier.matches()) {
                  if (m.matches(stack)) {
                     winners.put(m, Boolean.TRUE);
                     hit = true;
                  }
               }
               if (hit) {
                  break;
               }
            }
         }
      }

      float ch = this.canvasH();
      MapUi.section(PAD, TITLE, w - PAD * 2.0F, ch);
      Draw2D.pushClip(PAD, TITLE, w - PAD * 2.0F, ch, 6.0F);
      pose.pushMatrix();
      pose.translate(this.panX, this.panY);
      pose.scale(this.zoom, this.zoom);
      float wmx = this.wx(mouseX);
      float wmy = this.wy(mouseY);
      boolean overlay = this.menu.isOpen() || this.search.isOpen();
      boolean inCanvas = this.overCanvas(mouseX, mouseY);
      boolean idle = !overlay && inCanvas && !(this.pressMode != PRESS_CANVAS && this.pressButton >= 0);
      TreeNode hover = idle ? this.layout.hit(wmx, wmy) : null;
      // 显示"+"/折叠钮的节点：鼠标在节点上，或在它右边的按钮区上
      TreeNode buttonsFor = idle ? this.layout.hitWithButtons(wmx, wmy, this.zoom) : null;
      Drop drop = this.dragging ? this.dropAt(wmx, wmy) : null;

      this.drawLinks();
      for (TreeNode node : this.layout.order) {
         this.drawNode(node, node == hover, winners.containsKey(node), node.isBranch() && node.branchKey.startsWith("slot")
            ? planned[Integer.parseInt(node.branchKey.substring(4))] : null);
      }
      if (drop != null) {
         this.drawDrop(drop);
      }
      if (this.dragging && this.pressNode != null) {
         float[] r = this.layout.rect(this.pressNode);
         Draw2D.round(wmx - r[2] / 2.0F, wmy - r[3] / 2.0F, r[2], r[3], NODE_R, DropdownStyle.fade(Widgets.accent(70).getRGB()));
      }
      pose.popMatrix();
      Draw2D.popClip();

      // 节点上的按钮（屏幕坐标登记点击区）
      if (!overlay && !this.dragging) {
         for (TreeNode node : this.layout.order) {
            this.nodeButtons(node, node == buttonsFor || node == this.selected);
         }
      }

      float iy = this.canvasBottom() + 4.0F;
      this.inspector.draw(this.ui, this.selected, PAD, iy, w - PAD * 2.0F, h - iy - PAD);
      this.drawTitle();
      this.drawGrip();
      // 弹层不再裁到窗口里：菜单靠近窗口边时阴影会被切成硬边
      this.menu.draw(this.ui, (int)w, (int)h);
      this.search.draw(this.ui, (int)w, (int)h);
   }

   /** 两行标题：主干名（Inter SemiBold 16）/ 一行淡色说明；右侧 撤销 · 重做 胶囊和关闭钮，排法同模块页右栏标题。 */
   private void drawTitle() {
      DropdownFont title = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      float cy = TITLE / 2.0F + 1.0F;
      float tx = PAD + 5.0F;
      float cx = this.width - PAD - 4.0F - DropdownStyle.CHIP_H / 2.0F;
      boolean hc = this.ui.roundButton(cx, cy, true, LoadoutWindow::close);
      float k = DropdownStyle.CHIP_H * 0.2F;
      int xc = DropdownStyle.fade((hc ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
      Draw2D.line(cx - k, cy - k, cx + k, cy + k, 1.1F, xc);
      Draw2D.line(cx - k, cy + k, cx + k, cy - k, 1.1F, xc);
      float right = cx - DropdownStyle.CHIP_H / 2.0F - 6.0F;
      right -= DropdownStyle.chipWidth("Redo");
      this.ui.chip(right, cy, "Redo", false, false, !this.redo.isEmpty(), this::redo);
      right -= 4.0F + DropdownStyle.chipWidth("Undo");
      this.ui.chip(right, cy, "Undo", false, false, !this.undo.isEmpty(), this::undo);
      float maxW = right - 8.0F - tx;
      String name = TreeNode.branchTitle(this.focusKey);
      title.drawString(DropdownStyle.trim(title, name, maxW), tx, DropdownStyle.textY(title, cy - 5.0F), MapUi.TEXT);
      String sub = switch (this.focusKey) {
         case "keep" -> "Never tossed as junk";
         case "toss" -> "Always tossed";
         default -> "Hotbar slot  ·  first match wins";
      };
      int n = this.branch().children.size();
      sub += "  ·  " + (n == 0 ? "No rules" : n + (n == 1 ? " rule" : " rules"));
      small.drawString(DropdownStyle.trim(small, sub, maxW), tx, DropdownStyle.textY(small, cy + 7.0F), MapUi.FAINT);
   }

   private void drawGrip() {
      float x = this.width - 4.0F;
      float y = this.height - 4.0F;
      int c = DropdownStyle.fade(this.pressMode == PRESS_RESIZE && this.pressButton >= 0 ? Widgets.accent(220).getRGB() : 0x40FFFFFF);
      Draw2D.line(x - 7.0F, y, x, y - 7.0F, 1.0F, c);
      Draw2D.line(x - 3.5F, y, x, y - 3.5F, 1.0F, c);
   }

   private void drawLinks() {
      for (TreeNode node : this.layout.order) {
         if (node.collapsed) {
            continue;
         }
         float[] a = this.layout.rect(node);
         for (TreeNode child : node.children) {
            this.link(a, this.layout.rect(child), child.enabled && node.enabled);
         }
      }
   }

   /**
    * 父节点右边中点到子节点左边中点的三次贝塞尔，画成一条连续的带子：相邻两段共用同一组顶点（按该点的切线求法线），
    * 半透明颜色不会在接缝处叠深，也没有折角缝隙；两侧再各加一圈约 1 个物理像素、透明度渐变到 0 的羽化边当抗锯齿。
    */
   private void link(float[] a, float[] b, boolean lit) {
      if (a == null || b == null) {
         return;
      }
      float x0 = a[0] + a[2];
      float y0 = a[1] + a[3] / 2.0F;
      float x3 = b[0];
      float y3 = b[1] + b[3] / 2.0F;
      float dx = (x3 - x0) * 0.5F;
      float x1 = x0 + dx;
      float x2 = x3 - dx;
      // 颜色先和画布底色混成不透明色：同一父节点出来的几条线起点重叠时不会叠亮
      java.awt.Color bg = DropdownStyle.lerp(new java.awt.Color(MapUi.panel() | 0xFF000000, true), java.awt.Color.WHITE, 7.0F / 255.0F);
      java.awt.Color mixed = lit ? DropdownStyle.lerp(bg, DropdownStyle.accent(), 130.0F / 255.0F) : DropdownStyle.lerp(bg, java.awt.Color.WHITE, 48.0F / 255.0F);
      int color = DropdownStyle.fade(mixed.getRGB() | 0xFF000000);
      int clear = color & 0x00FFFFFF;
      // 1 物理像素在画布坐标里的长度
      float px = 1.0F / Math.max(0.01F, DropdownGUI.currentPixelScale() * this.zoom);
      float width = Math.max(1.2F, px * 1.6F);
      float feather = px;
      float hw = Math.max(0.0F, (width - feather) / 2.0F);
      float ho = hw + feather;
      // 按弦长细分，每段约 3 个物理像素
      float chord = (float)Math.hypot(x3 - x0, y3 - y0);
      int seg = Math.max(12, Math.min(96, Math.round(chord / (px * 3.0F))));
      float[] xs = new float[seg + 1];
      float[] ys = new float[seg + 1];
      float[] nx = new float[seg + 1];
      float[] ny = new float[seg + 1];
      for (int i = 0; i <= seg; i++) {
         float t = i / (float)seg;
         float u = 1.0F - t;
         xs[i] = u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3;
         ys[i] = u * u * u * y0 + 3 * u * u * t * y0 + 3 * u * t * t * y3 + t * t * t * y3;
         // 解析切线 B'(t)
         float tx = 3 * u * u * (x1 - x0) + 6 * u * t * (x2 - x1) + 3 * t * t * (x3 - x2);
         float ty = 6 * u * t * (y3 - y0);
         float len = (float)Math.hypot(tx, ty);
         if (len < 1.0E-5F) {
            tx = 1.0F;
            ty = 0.0F;
            len = 1.0F;
         }
         nx[i] = -ty / len;
         ny[i] = tx / len;
      }
      for (int i = 0; i < seg; i++) {
         int j = i + 1;
         // 实心芯
         Draw2D.quad(xs[i] + nx[i] * hw, ys[i] + ny[i] * hw, xs[i] - nx[i] * hw, ys[i] - ny[i] * hw,
            xs[j] - nx[j] * hw, ys[j] - ny[j] * hw, xs[j] + nx[j] * hw, ys[j] + ny[j] * hw, color, color, color, color);
         // 两侧羽化
         Draw2D.quad(xs[i] + nx[i] * ho, ys[i] + ny[i] * ho, xs[i] + nx[i] * hw, ys[i] + ny[i] * hw,
            xs[j] + nx[j] * hw, ys[j] + ny[j] * hw, xs[j] + nx[j] * ho, ys[j] + ny[j] * ho, clear, color, color, clear);
         Draw2D.quad(xs[i] - nx[i] * hw, ys[i] - ny[i] * hw, xs[i] - nx[i] * ho, ys[i] - ny[i] * ho,
            xs[j] - nx[j] * ho, ys[j] - ny[j] * ho, xs[j] - nx[j] * hw, ys[j] - ny[j] * hw, color, clear, clear, color);
      }
   }

   /** 节点类型的标记色：画成节点左缘一段竖条，底色统一，类型只靠这一条和图标区分。 */
   private static int typeColor(TreeNode.Type type) {
      return switch (type) {
         case BRANCH -> Widgets.accent(255).getRGB();
         case GROUP -> 0xFF8CA0FF;
         case IF -> 0xFFFFD24A;
         case ELSE -> 0xFFFF9F4A;
         default -> 0;
      };
   }

   private void drawNode(TreeNode node, boolean hover, boolean winner, ItemStack planned) {
      float[] r = this.layout.rect(node);
      boolean sel = node == this.selected;
      // 底色同 ClickGUI 胶囊：白色低透明度，悬停 / 选中提亮；主干用主题色低透明度（同选中的分类标签）。
      // 先垫一层不透明面板色，连线不会从节点底下透出来
      Draw2D.round(r[0], r[1], r[2], r[3], NODE_R, MapUi.panel());
      java.awt.Color base = node.isBranch() ? Widgets.accent(sel ? 80 : hover ? 66 : 52) : DropdownStyle.white(sel ? 26 : hover ? 20 : 12);
      DropdownStyle.round(r[0], r[1], r[2], r[3], NODE_R, base);
      if (sel) {
         Draw2D.roundOutline(r[0], r[1], r[2], r[3], NODE_R, 1.0F, DropdownStyle.fade(Widgets.accent(200).getRGB()));
      }
      int type = typeColor(node.type);
      if (type != 0 && !node.isBranch()) {
         Draw2D.round(r[0] + 1.5F, r[1] + r[3] * 0.28F, 2.0F, r[3] * 0.44F, 1.0F, DropdownStyle.fade(type));
      }

      float tx = r[0] + 7.0F;
      if (node.type != TreeNode.Type.BRANCH || !node.children.isEmpty()) {
         this.item(node.icon(), r[0] + 5.0F, r[1] + (r[3] - 16.0F) / 2.0F, 1.0F);
         tx = r[0] + 25.0F;
      }
      DropdownFont font = DropdownStyle.small();
      String badge = "";
      if (node.amount > 0) {
         badge = "×" + node.amount;
      }
      boolean hasPlanned = planned != null && !planned.isEmpty();
      if (hasPlanned) {
         this.item(planned, r[0] + r[2] - 20.0F, r[1] + (r[3] - 16.0F) / 2.0F, 1.0F);
      }
      float right = r[0] + r[2] - 7.0F - (hasPlanned ? 20.0F : 0.0F);
      if (!badge.isEmpty()) {
         float bw = font.getStringWidth(badge);
         font.drawString(badge, right - bw, DropdownStyle.textY(font, r[1] + r[3] / 2.0F), MapUi.DIM);
         right -= bw + 4.0F;
      }
      String text = DropdownStyle.trim(font, node.summary(), right - tx);
      font.drawString(text, tx, DropdownStyle.textY(font, r[1] + r[3] / 2.0F), node.enabled ? (sel || hover ? MapUi.TEXT : MapUi.DIM) : MapUi.FAINT);

      // 链里的序号：主干 / 顺序组的直接子节点。小胶囊骑在左上角
      TreeNode p = node.parent;
      if (p != null && (p.isBranch() || p.type == TreeNode.Type.GROUP && !p.best)) {
         String n = String.valueOf(p.children.indexOf(node) + 1);
         float bh = 9.0F;
         float bw = Math.max(bh, font.getStringWidth(n) + 5.0F);
         float bx = r[0] - 3.0F;
         float by = r[1] - bh / 2.0F;
         Draw2D.round(bx, by, bw, bh, bh / 2.0F, MapUi.panel());
         DropdownStyle.round(bx, by, bw, bh, bh / 2.0F, DropdownStyle.white(20));
         font.drawString(n, bx + (bw - font.getStringWidth(n)) / 2.0F, DropdownStyle.textY(font, by + bh / 2.0F), MapUi.DIM);
      }
      if (winner) {
         Draw2D.circle(r[0] + r[2] - 4.0F, r[1] + 4.0F, 2.0F, DropdownStyle.fade(0xFF7EE08A));
      }
      if (!node.enabled) {
         Draw2D.round(r[0], r[1], r[2], r[3], NODE_R, DropdownStyle.fade(0x60000000));
      }
      if (node.collapsed && !node.children.isEmpty()) {
         float x = r[0] + r[2] + 3.0F;
         for (int i = 0; i < Math.min(3, node.children.size()); i++) {
            Draw2D.circle(x + i * 4.0F + 18.0F, r[1] + r[3] / 2.0F, 1.3F, DropdownStyle.fade(MapUi.DIM));
         }
      }
   }

   private void nodeButtons(TreeNode node, boolean show) {
      float[] r = this.layout.rect(node);
      // 按钮按屏幕像素排在节点右边；缩小时跟着地图等比缩，放大时大小不变
      float s = MapLayout.buttonScale(this.zoom);
      float rr = MapLayout.BTN_R * s;
      float right = this.sx(r[0] + r[2]);
      float midY = this.sy(r[1] + r[3] / 2.0F);
      if (!node.children.isEmpty()) {
         // 折叠钮固定在第二格（"+"右边），悬停时不会跳位
         float cx = right + MapLayout.buttonOffset(1, this.zoom);
         float cy = midY;
         if ((show || node.collapsed) && this.inCanvas(cx, cy)) {
            Draw2D.circle(cx, cy, rr, MapUi.panel());
            boolean h = this.ui.roundButton(cx, cy, rr, false, () -> this.mutate(() -> node.collapsed = !node.collapsed));
            DropdownStyle.drawChevron(cx, cy, 3.0F * s, node.collapsed ? 0.0F : 1.0F, h ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM);
         }
      }
      float cx = right + MapLayout.buttonOffset(0, this.zoom);
      float cy = midY;
      if (show && node.acceptsChildren() && this.inCanvas(cx, cy)) {
         boolean h = this.ui.hover(cx - rr, cy - rr, rr * 2, rr * 2);
         Draw2D.circle(cx, cy, rr, DropdownStyle.fade(Widgets.accent(h ? 255 : 200).getRGB()));
         int fg = DropdownStyle.fade(DropdownStyle.onAccent().getRGB());
         float arm = 2.5F * s;
         float th = Math.max(0.75F, s);
         Draw2D.rect(cx - arm, cy - th / 2.0F, arm * 2.0F, th, fg);
         Draw2D.rect(cx - th / 2.0F, cy - arm, th, arm * 2.0F, fg);
         this.ui.hit(cx - rr, cy - rr, rr * 2, rr * 2, () -> {
            this.select(node);
            this.menu.open(cx + rr, cy - rr, this.addEntries(node));
         });
      }
   }

   /** 物品图标不吃 DropdownStyle 的透明度：淡入 / 淡出到一半以下时不画，免得图标先于窗口整块出现。 */
   private void item(ItemStack stack, float x, float y, float scale) {
      if (DropdownStyle.alpha() > 0.55F) {
         RenderUtil.renderItemStack(stack, x, y, scale);
      }
   }

   private boolean inCanvas(float cx, float cy) {
      return cx >= PAD + 6.0F && cx <= this.width - PAD - 6.0F && cy >= TITLE + 6.0F && cy <= this.canvasBottom() - 6.0F;
   }

   private List<MapMenu.Entry> addEntries(TreeNode node) {
      List<MapMenu.Entry> out = new ArrayList<>();
      out.add(MapMenu.Entry.header("Add"));
      out.add(new MapMenu.Entry("Item", false, () -> this.addChild(node, TreeNode.Type.MATCH)));
      out.add(new MapMenu.Entry("Group", false, () -> this.addChild(node, TreeNode.Type.GROUP)));
      out.add(new MapMenu.Entry("Condition", false, () -> this.addChild(node, TreeNode.Type.IF)));
      out.add(new MapMenu.Entry("Else", false, () -> this.addChild(node, TreeNode.Type.ELSE)));
      return out;
   }

   private void drawDrop(Drop drop) {
      float[] r = this.layout.rect(drop.target());
      int c = DropdownStyle.fade(Widgets.accent(255).getRGB());
      switch (drop.where()) {
         case Drop.INTO -> Draw2D.roundOutline(r[0] - 2.0F, r[1] - 2.0F, r[2] + 4.0F, r[3] + 4.0F, NODE_R + 2.0F, 1.5F, c);
         case Drop.BEFORE -> Draw2D.round(r[0], r[1] - 5.0F, r[2], 2.0F, 1.0F, c);
         default -> Draw2D.round(r[0], r[1] + r[3] + 3.0F, r[2], 2.0F, 1.0F, c);
      }
   }

   // ---------------------------------------------------------------- 拖拽落点

   private Drop dropAt(float wx, float wy) {
      TreeNode dragged = this.pressNode;
      TreeNode target = this.layout.hit(wx, wy);
      if (target == null || dragged == null || target == dragged || dragged.isAncestorOf(target)) {
         return null;
      }
      if (target.isBranch()) {
         return new Drop(target, Drop.INTO);
      }
      float[] r = this.layout.rect(target);
      float t = (wy - r[1]) / r[3];
      if (target.acceptsChildren()) {
         return new Drop(target, t < 0.28F ? Drop.BEFORE : t > 0.72F ? Drop.AFTER : Drop.INTO);
      }
      return new Drop(target, t < 0.5F ? Drop.BEFORE : Drop.AFTER);
   }

   // ---------------------------------------------------------------- 输入（全部是 ClickGUI 虚拟坐标）

   /** 点在窗口外：失去焦点，收起菜单 / 选物品，提交输入框。 */
   public void clickOutside() {
      this.focused = false;
      this.menu.close();
      this.search.close();
      this.ui.commitField();
   }

   /** 窗口内的点击；调用方先用 {@link #contains} 判断。 */
   public void mouseClicked(int vmx, int vmy, int button) {
      this.focused = true;
      int mx = this.lx(vmx);
      int my = this.ly(vmy);
      this.ui.commitIfOutside(mx, my);
      if (this.search.isOpen() || this.menu.isOpen()) {
         this.ui.click(mx, my, button);
         return;
      }
      int edges = button == 0 ? this.edgesAt(mx, my) : 0;
      if (edges == 0 && this.ui.click(mx, my, button)) {
         return;
      }
      if (edges == 0 && (mx < 0 || my < 0 || mx > this.width || my > this.height)) {
         // 框外那圈拖边区之外的点（contains 放宽过）：不处理
         return;
      }
      this.pressButton = button;
      this.pressX = this.lastMx = vmx;
      this.pressY = this.lastMy = vmy;
      this.moved = false;
      this.dragging = false;
      this.panning = false;
      this.pressNode = null;
      if (edges != 0) {
         this.pressMode = PRESS_RESIZE;
         this.resizeEdges = edges;
         this.pressRect = new float[]{this.x, this.y, this.width, this.height};
         return;
      }
      if (button == 0 && my < TITLE) {
         this.pressMode = PRESS_MOVE;
         return;
      }
      this.pressMode = PRESS_CANVAS;
      if (this.ui.over(mx, my) || !this.overCanvas(mx, my)) {
         this.pressButton = -1;
         return;
      }
      this.pressNode = this.layout.hit(this.wx(mx), this.wy(my));
      if (button == 0) {
         if (this.pressNode != null) {
            this.select(this.pressNode);
         } else {
            // 空白处按下先只平移；松开时没拖动才算单击、取消选中
            this.panning = true;
         }
      } else {
         this.panning = true;
      }
   }

   /** 每帧跟随按住的鼠标：移动 / 缩放窗口、拖节点、平移画布。 */
   private void track(int vmx, int vmy, int sw, int sh) {
      if (this.pressButton < 0) {
         return;
      }
      int dx = vmx - this.lastMx;
      int dy = vmy - this.lastMy;
      this.lastMx = vmx;
      this.lastMy = vmy;
      if (Math.abs(vmx - this.pressX) > DRAG_SLOP || Math.abs(vmy - this.pressY) > DRAG_SLOP) {
         this.moved = true;
      }
      switch (this.pressMode) {
         case PRESS_MOVE -> {
            this.x += dx;
            this.y += dy;
            this.clampTo(sw, sh);
         }
         case PRESS_RESIZE -> this.resizeTo(vmx - this.pressX, vmy - this.pressY, sw, sh);
         default -> {
            if (this.pressButton == 0 && this.pressNode != null && !this.pressNode.isBranch()) {
               if (this.moved) {
                  this.dragging = true;
               }
            } else if (this.panning) {
               this.panX += dx;
               this.panY += dy;
               // 缩放动画还没停时，锚点跟着平移，免得下一帧被拉回去
               this.zoomAnchorX += dx;
               this.zoomAnchorY += dy;
            }
         }
      }
   }

   /** 按下时的矩形加上鼠标总位移：拖左 / 上边时对边不动，缩到最小尺寸就停在那里，也不拖出屏幕。 */
   private void resizeTo(float dx, float dy, int sw, int sh) {
      float[] r = this.pressRect;
      if (r == null) {
         return;
      }
      float left = r[0];
      float top = r[1];
      float right = r[0] + r[2];
      float bottom = r[1] + r[3];
      if ((this.resizeEdges & EDGE_L) != 0) {
         left = Math.max(0.0F, Math.min(right - MIN_W, left + dx));
      }
      if ((this.resizeEdges & EDGE_R) != 0) {
         right = Math.min(sw, Math.max(left + MIN_W, right + dx));
      }
      if ((this.resizeEdges & EDGE_T) != 0) {
         top = Math.max(0.0F, Math.min(bottom - MIN_H, top + dy));
      }
      if ((this.resizeEdges & EDGE_B) != 0) {
         bottom = Math.min(sh, Math.max(top + MIN_H, bottom + dy));
      }
      this.x = left;
      this.y = top;
      this.width = right - left;
      this.height = bottom - top;
   }

   public void mouseReleased(int vmx, int vmy, int button) {
      if (button != this.pressButton) {
         return;
      }
      int mx = this.lx(vmx);
      int my = this.ly(vmy);
      if (this.pressMode == PRESS_CANVAS) {
         if (this.dragging) {
            this.move(this.pressNode, this.dropAt(this.wx(mx), this.wy(my)));
         } else if (button == 0 && !this.moved && this.pressNode == null) {
            this.select(null);
         } else if (button == 1 && !this.moved && this.pressNode != null) {
            this.select(this.pressNode);
            this.menu.open(mx, my, this.menuFor(this.pressNode));
         }
      }
      this.pressButton = -1;
      this.pressNode = null;
      this.dragging = false;
      this.panning = false;
   }

   /** 滚轮；dir 为 +1 / -1。 */
   public void wheel(int vmx, int vmy, int dir) {
      int mx = this.lx(vmx);
      int my = this.ly(vmy);
      float delta = dir;
      if (this.search.isOpen()) {
         this.search.scroll((int)this.width, (int)this.height, delta);
      } else if (this.overInspector(mx, my)) {
         this.inspector.scroll(delta, this.height - this.canvasBottom() - 8.0F);
      } else if (!this.menu.isOpen() && this.overCanvas(mx, my)) {
         this.zoomAnchorX = mx;
         this.zoomAnchorY = my;
         this.zoomWorldX = this.wx(mx);
         this.zoomWorldY = this.wy(my);
         this.zoomTarget = Math.max(0.35F, Math.min(2.2F, this.zoomTarget * (float)Math.pow(1.12, delta)));
      }
   }

   /** 窗口有焦点时接管所有按键，返回 true = 已处理。Esc 逐层退出，最后关窗口。 */
   public boolean key(char c, int code) {
      if (!this.focused) {
         return false;
      }
      if (this.search.key(c, code)) {
         return true;
      }
      if (this.ui.key(c, code)) {
         return true;
      }
      if (code == 0) {
         return true;
      }
      boolean ctrl = LegacyScreen.isCtrlKeyDown();
      switch (code) {
         case GLFW.GLFW_KEY_ESCAPE -> {
            if (this.menu.isOpen()) {
               this.menu.close();
            } else {
               close();
            }
         }
         case GLFW.GLFW_KEY_Z -> {
            if (ctrl) {
               if (LegacyScreen.isShiftKeyDown()) {
                  this.redo();
               } else {
                  this.undo();
               }
            }
         }
         case GLFW.GLFW_KEY_Y -> {
            if (ctrl) {
               this.redo();
            }
         }
         case GLFW.GLFW_KEY_DELETE -> this.delete(this.selected);
         case GLFW.GLFW_KEY_D -> {
            if (ctrl) {
               this.duplicate(this.selected);
            }
         }
         default -> {
            // 其余按键（包括 Ctrl+1..4 切页）交还给 ClickGUI
            return false;
         }
      }
      return true;
   }

   /** 编辑器正在吃键盘输入（文本框 / 选物品），ClickGUI 不要拿按键开搜索。 */
   public boolean typing() {
      return this.focused && (this.ui.editing() || this.search.isOpen());
   }

   // ---------------------------------------------------------------- gametest

   public int testDraws;

   public String testRect() {
      return this.x + "," + this.y + " " + this.width + "x" + this.height + " draws=" + this.testDraws;
   }

   public LoadoutTree testTree() {
      return this.tree;
   }

   public void testMove(TreeNode node, TreeNode target, boolean before) {
      this.move(node, new Drop(target, before ? Drop.BEFORE : Drop.AFTER));
   }

   public void testUndo() {
      this.undo();
   }

   /** 选中主干的第一个子节点并在它旁边打开右键菜单（截图用）。 */
   public void testMenu() {
      TreeNode n = this.branch().children.isEmpty() ? this.branch() : this.branch().children.get(0);
      this.select(n);
      float[] r = this.layout.rect(n);
      if (r != null) {
         this.menu.open(this.sx(r[0] + 20.0F), this.sy(r[1] + r[3]), this.menuFor(n));
      }
   }

   public void testSearch() {
      this.menu.close();
      this.search.open(m -> { });
   }

   /** 打开物品搜索并输入查询。 */
   public void testSearch(String query) {
      this.testSearch();
      for (char c : query.toCharArray()) {
         this.search.key(c, 0);
      }
   }

   /** 模拟从左上角拖动 (dx, dy)：返回 {x, y, w, h}。 */
   public float[] testResizeTopLeft(float dx, float dy, int sw, int sh) {
      this.resizeEdges = EDGE_L | EDGE_T;
      this.pressRect = new float[]{this.x, this.y, this.width, this.height};
      this.resizeTo(dx, dy, sw, sh);
      return new float[]{this.x, this.y, this.width, this.height};
   }

   /** 窗口内坐标处的边框（EDGE_* 位或）。 */
   public int testEdgesAt(float mx, float my) {
      return this.edgesAt(mx, my);
   }

   /** 每个节点的"+"和折叠钮中心都应归到这个节点（按钮在节点外面，悬停不能丢）。 */
   public boolean testButtonsReachable() {
      for (float z : new float[]{0.5F, 1.0F, 1.6F}) {
         for (TreeNode n : this.layout.order) {
            float[] r = this.layout.rect(n);
            float right = r[0] + r[2];
            float cy = r[1] + r[3] / 2.0F;
            float rr = MapLayout.BTN_R * MapLayout.buttonScale(z);
            for (int slot = 0; slot < 2; slot++) {
               // 圆钮中心和边缘（屏幕距离换成世界距离）都要归到这个节点
               float c = MapLayout.buttonOffset(slot, z);
               for (float d : new float[]{-rr + 0.5F, 0.0F, rr - 0.5F}) {
                  if (this.layout.hitWithButtons(right + (c + d) / z, cy, z) != n) {
                     return false;
                  }
               }
            }
         }
      }
      // 两个按钮不重叠，且离节点有间隙
      if (MapLayout.buttonOffset(0, 1.0F) - MapLayout.BTN_R < 2.0F
         || MapLayout.buttonOffset(1, 1.0F) - MapLayout.buttonOffset(0, 1.0F) < MapLayout.BTN_R * 2.0F + 2.0F) {
         return false;
      }
      return !this.layout.order.isEmpty();
   }

   /** 直接设到某个缩放，并选中第一个有子节点的节点（选中时显示"+"和折叠钮），用于截图。 */
   public void testZoomWithButtons(float z) {
      this.zoom = z;
      this.zoomTarget = z;
      for (TreeNode n : this.layout.order) {
         if (!n.children.isEmpty() && n.acceptsChildren()) {
            this.select(n);
            break;
         }
      }
   }

   /**
    * 在画布空白处按下：拖动（平移）后松开选中保留，原地单击松开才取消选中。
    * 坐标是窗口内坐标，按虚拟坐标传给鼠标处理。
    */
   public boolean testPanKeepsSelection(int sw, int sh) {
      TreeNode first = this.layout.order.isEmpty() ? null : this.layout.order.get(0);
      if (first == null) {
         return false;
      }
      int ex = -1;
      int ey = -1;
      for (int my = (int)TITLE + 4; my < this.height - 4 && ex < 0; my += 3) {
         for (int mx = 4; mx < this.width - 4; mx += 3) {
            if (this.overCanvas(mx, my) && !this.ui.over(mx, my) && this.layout.hitWithButtons(this.wx(mx), this.wy(my), this.zoom) == null) {
               ex = mx;
               ey = my;
               break;
            }
         }
      }
      if (ex < 0) {
         return false;
      }
      int vx = (int)this.x + ex;
      int vy = (int)this.y + ey;
      float px = this.panX;
      float py = this.panY;
      this.select(first);
      this.mouseClicked(vx, vy, 0);
      this.track(vx + 20, vy + 10, sw, sh);
      this.mouseReleased(vx + 20, vy + 10, 0);
      boolean kept = this.selected == first;
      this.panX = px;
      this.panY = py;
      this.zoomAnchorX -= 20;
      this.zoomAnchorY -= 10;
      this.mouseClicked(vx, vy, 0);
      this.track(vx, vy, sw, sh);
      this.mouseReleased(vx, vy, 0);
      boolean cleared = this.selected == null;
      this.select(first);
      return kept && cleared;
   }

   /** 物品搜索的结果（不打开搜索窗）。 */
   public static java.util.List<net.minecraft.world.item.ItemStack> testSearchResults(String query) {
      return ItemSearch.search(query);
   }

   public void testCloseOverlays() {
      this.menu.close();
      this.search.close();
   }
}
