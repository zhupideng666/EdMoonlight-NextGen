package wtf.moonlight.gui.click.dropdown.component.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.modules.Widgets;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.impl.player.loadout.FilterList;
import wtf.moonlight.module.impl.player.loadout.ItemFilter;
import wtf.moonlight.module.impl.player.loadout.LoadoutRule;
import wtf.moonlight.module.impl.player.loadout.RuleCondition;
import wtf.moonlight.module.values.impl.LoadoutValue;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.Ease;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.legacy.GlStateManager;

/**
 * Inline Loadout card for ChestStealer inside the ClickGUI settings column — no separate screen.
 *
 * The card shows the two rule lists as lanes (Take first = whitelist, Never take = blacklist), each previewing its
 * first rules. The two lists are exclusive for the same rule: adding a rule to one side takes the identical rule out
 * of the other, and a rule that fights an entry of the opposite side is flagged in red (the runtime checks the
 * blacklist first, so an unmarked clash would silently do nothing).
 *
 * The picker is a "grown out of the clicked lane" sheet: on click its final rect is fixed once (never re-placed
 * while it stays open, never outside the ClickGUI body) and it animates in by growing out of that lane. The body
 * scrolls with the mouse wheel when it does not fit.
 *
 * Dragging: press applies on release, so rules can be dragged. A ghost icon follows the mouse and the drop target
 * lights up. Dropping on a lane adds to that list, dragging a rule out of "In list" removes it, dragging a rule
 * onto another rule merges them into a folder, and dragging inside a list reorders it.
 */
public class LoadoutComponent extends Component {
  // ---- card metrics
   private static final float LABEL_H = 14.0F;
   private static final float CELL_GAP = 3.0F;
   private static final float CHIP_GAP = 4.0F;
   private static final float BOTTOM = 3.0F;
   private static final float PREVIEW_H = 14.0F;

  // ---- picker metrics
   private static final float POP_PAD = 8.0F;
   private static final float POP_BOTTOM = 8.0F;
   private static final float POP_TITLE_H = 34.0F;
   private static final float SEC_GAP = 5.0F;
   private static final float SEC_TITLE_H = 11.0F;
   private static final float GAP = 5.0F;
   private static final int MAX_COLS = 12;
   private static final float ROW = 18.0F;
   private static final float MIN_POP_H = 96.0F;

  // ---- timing（指数逼近的速率，单位 1/s：24 ≈ 125ms 到 95%）
  /** 展开 / 收起时长（按时间走的曲线，不是指数逼近：收尾干净，不会拖一条长尾巴）。 */
   private static final float OPEN_MS = 280.0F;
   private static final float CLOSE_MS = 200.0F;
   private static final float HEIGHT_MS = 130.0F;
  /** 展开时内容从锚点一侧滑入的距离。 */
   private static final float POP_RISE = 8.0F;
  /** ChestStealer 名单卡片：标题行 + 一行图标。 */
   private static final float LANE_HEAD = 13.0F;
   private static final float LANE_H = LANE_HEAD + PREVIEW_H + 5.0F;
   private static final float LANE_R = 6.0F;
   private static final float DRAG_SLOP = 3.0F;

   private static final int CHEST_BLACK = 0;
   private static final int CHEST_WHITE = 1;

   private static final Color DANGER = new Color(255, 96, 88);

   private final LoadoutValue setting;

  // ---- picker state
   private boolean open;
   private boolean closing;
   private int active = -1;
  /** 进出场的显示值 0..1（曲线输出）。 */
   private float vis;
  /** 进出场的时间进度 0..1；换方向时按当前显示值反解，曲线不跳。 */
   private float prog;
  /** gametest：把进出场定格在某个进度截中间帧（&lt; 0 = 不定格）。 */
   private float testVis = -1.0F;
  /** 切换到别的格子时内容淡入 0..1；小窗本身不重新弹出。 */
   private float contentFade = 1.0F;
  /** 小窗当前画在的 y（换格子时从旧位置滑到新位置）。 */
   private float drawY;
  /** 打开时定下的矩形 {x, y, w, cap}：出来之后不再挪位置，只有高度和下边界会变。 */
   private float[] frame;
   private float[] anchor;
   private float[] panel;
   /** "In list" 分区的矩形：拖进来 = 加入名单。 */
   private float[] inListRect;
   /** In list 网格 {x, y, 格子边长, 列数, 条目数}：在里面拖动 = 改顺序。 */
   private float[] inListGrid;
   private final List<Hit> hits = new ArrayList<>();
   private boolean consumed;
   private List<Section> frameSections = List.of();
  /** 小窗格子的位置补间 {x, y, appear}，相对小窗左上角、不含滚动；增删条目时其余条目滑过去。 */
   private final Map<String, float[]> slides = new HashMap<>();
   private boolean slidesFresh = true;
  // ---- settings column interplay
   private float clipTop = -1.0E6F;
   private float clipBottom;
   private float pendingScroll;
   private float reserveH;
   private boolean forceDown;
  /** 换格子时小窗从旧位置滑过来的剩余偏移。 */
   private float slideOff;
  /** 小窗图标的可见度（进场 × 内容淡入），图标用缩放代替透明度。 */
   private float iconVis = 1.0F;

  // ---- picker body
   private float contentH = 120.0F;
   private float height = -1.0F;
   private float heightFrom;
   private float heightTo;
   private long heightSince;
   private float scroll;
   private float scrollTarget;
   private float gridCell = 15.0F;
   private int gridCols = 8;

  // ---- press / drag
   private Runnable pressAction;
   private ItemFilter pressFilter;
   private LoadoutRule pressRule;
   private int pressList = -1;
   private ItemStack pressIcon = ItemStack.EMPTY;
   private float pressX;
   private float pressY;
  /** 按下的那个格子（按压反馈：图标缩一下）。 */
   private float[] pressRect;
   private boolean dragging;
   private float ghostX;
   private float ghostY;

  // ---- animation state
   private final Map<String, Float> eased = new HashMap<>();
   private final Map<String, Long> popAt = new HashMap<>();
   private final Map<String, String> popKey = new HashMap<>();
  /** 卡片层 / 小窗层各一个时钟：两层同一帧各画一次，共用一个时钟会让小窗层只拿到零点几毫秒的 dt。 */
   private final long[] clocks = new long[2];
   private float frameDt = 0.016F;

   public LoadoutComponent(LoadoutValue setting) {
      this.setting = setting;
   }

  /** 小窗里的一个可点区域；filter/list/slot 只用于拖拽（普通按钮全为空）。 */
  // ---- search picker state
  /** Focused search field; only one component at a time receives typed characters. */
   private static LoadoutComponent typing;
   private boolean pickerOpen;
   private String pickerQuery = "";
  /** null = the picked item becomes its own rule; otherwise it is merged into this rule. */
   private LoadoutRule pickerTarget;
  /** 打开的文件夹（合并组）的规则 id；增删物品后 id 会变，跟着更新。null = 没打开。 */
   private String folderId;
   private String pickerCacheKey = "\u0000";
   private List<Cell> pickerCache = List.of();

   private record Hit(float x, float y, float w, float h, int list, ItemFilter filter, LoadoutRule rule, ItemStack icon, Runnable action) {
      Hit(float x, float y, float w, float h, int list, ItemFilter filter, ItemStack icon, Runnable action) {
         this(x, y, w, h, list, filter, null, icon, action);
      }
   }

  // ---------------------------------------------------------------- data

   private ChestStealer chest() {
      return (ChestStealer)this.setting.module();
   }

   /** 身上带的所有东西（快捷栏 0-8 + 背包 9-35 + 副手），按规则去重：同一种物品只出现一次。 */
   private List<ItemStack> carried() {
      List<ItemStack> out = new ArrayList<>();
      if (this.mc.player == null) {
         return out;
      }
      Set<String> seen = new HashSet<>();
      for (int i = 0; i < 36; i++) {
         ItemStack stack = this.mc.player.getInventory().getItem(i);
         if (stack != null && !stack.isEmpty() && seen.add(ItemFilter.of(stack.getItem()).key())) {
            out.add(stack);
         }
      }
      ItemStack offhand = this.offhandStack();
      if (!offhand.isEmpty() && seen.add(ItemFilter.of(offhand.getItem()).key())) {
         out.add(offhand);
      }
      return out;
   }

   private ItemStack offhandStack() {
      if (this.mc.player == null) {
         return ItemStack.EMPTY;
      }
      ItemStack stack = this.mc.player.getInventory().getItem(Inventory.SLOT_OFFHAND);
      return stack == null ? ItemStack.EMPTY : stack;
   }

   private static ItemStack iconOf(ItemFilter filter) {
      return filter == null ? ItemStack.EMPTY : new ItemStack(filter.icon());
   }

   private FilterList listFor(int index) {
      return index == CHEST_WHITE ? this.chest().takeRules : this.chest().skipRules;
   }

  /** 名单卡片 i（0 = Never take / Blacklist，1 = Take first / Whitelist）对应的名单 id。 */
   private int chipListId(int chip) {
      return chip == CHEST_WHITE ? CHEST_WHITE : CHEST_BLACK;
   }

  // ---------------------------------------------------------------- 成对名单（黑 / 白名单）互斥

  /** 成对名单：黑 / 白名单互为对家；其它返回 -1。 */
   private int oppositeList(int list) {
      if (list == CHEST_BLACK) {
         return CHEST_WHITE;
      }
      return list == CHEST_WHITE ? CHEST_BLACK : -1;
   }

   private FilterList oppositeOf(int list) {
      int other = this.oppositeList(list);
      return other < 0 ? null : this.listFor(other);
   }

  /**
  * 这条规则会不会和对家名单打架：同一条规则两边都有（运行时黑名单先判，白名单那条永远不生效），
  * 或者对家的某条规则也会命中它（例如白名单 SWORD + 黑名单某把具体的剑）。
  */
   private boolean conflicts(int list, ItemFilter filter) {
      FilterList other = this.oppositeOf(list);
      if (other == null || filter == null || other.isEmpty()) {
         return false;
      }
      if (other.contains(filter)) {
         return true;
      }
      ItemStack probe = iconOf(filter);
      return !probe.isEmpty() && other.matches(probe);
   }

  /** 一整条规则（合并组的每一项）和对家名单打架。 */
   private boolean conflictsRule(int list, LoadoutRule rule) {
      if (rule == null) {
         return false;
      }
      for (ItemFilter filter : rule.filters()) {
         if (this.conflicts(list, filter)) {
            return true;
         }
      }
      return false;
   }

  /** 名单里有几条和对家打架（卡片和小窗上用红色提示；不自动改配置，点一下那条规则就移过去）。 */
   private int conflictsIn(int list) {
      FilterList mine = this.listFor(list);
      FilterList other = this.oppositeOf(list);
      if (mine == null || other == null || other.isEmpty() || mine.isEmpty()) {
         return 0;
      }
      int n = 0;
      for (ItemFilter filter : mine.get()) {
         if (filter == null) {
            continue;
         }
         if (other.contains(filter) || other.matches(iconOf(filter))) {
            n++;
         }
      }
      return n;
   }

  /** 两条名单加起来几条打架（同一条规则两边都有只算一次；状态行用）。 */
   private int conflicts() {
      Set<String> keys = new HashSet<>();
      int[] pair = new int[]{CHEST_BLACK, CHEST_WHITE};
      for (int list : pair) {
         FilterList mine = this.listFor(list);
         if (mine == null) {
            continue;
         }
         for (ItemFilter filter : mine.get()) {
            if (filter != null && this.conflicts(list, filter)) {
               keys.add(filter.key());
            }
         }
      }
      return keys.size();
   }

  /** 加一条规则：黑 / 白名单对同一条规则互斥，进了这边就从另一边拿走。 */
   private void addRule(int list, ItemFilter filter) {
      FilterList target = this.listFor(list);
      if (target == null || filter == null) {
         return;
      }
      target.addExclusive(filter, this.oppositeOf(list));
   }

  /** 点规则格子：已经在名单里就移除，否则加进来（并从对家名单里拿走），一个开关管两边。 */
   private void toggleRule(int list, ItemFilter filter) {
      FilterList target = this.listFor(list);
      if (target == null || filter == null) {
         return;
      }
      if (target.contains(filter)) {
         target.remove(filter);
         return;
      }
      this.addRule(list, filter);
   }

  // ---------------------------------------------------------------- animation primitives

  /** 每层每帧一次的时钟（0 = 卡片层，1 = 小窗层）。 */
   private float tick(int layer) {
      long now = System.nanoTime();
      long last = this.clocks[layer];
      this.frameDt = last == 0L ? 0.016F : Math.max(0.0F, Math.min(0.08F, (now - last) / 1.0E9F));
      this.clocks[layer] = now;
      return this.frameDt;
   }

   private float step(float rate) {
      return 1.0F - (float)Math.exp(-this.frameDt * rate);
   }

  /** 按时间常数逼近目标 0/1；与帧率无关，静止后吸附。 */
   private float ease(String key, boolean on) {
      return this.ease(key, on, 30.0F);
   }

   private float ease(String key, boolean on, float rate) {
      float target = on ? 1.0F : 0.0F;
      if (!Widgets.animated()) {
         this.eased.put(key, target);
         return target;
      }
      float value = this.eased.getOrDefault(key, target);
      value += (target - value) * this.step(rate);
      if (Math.abs(target - value) < 0.003F) {
         value = target;
      }
      this.eased.put(key, value);
      return value;
   }

  /** 内容变化时图标弹一下（1.0 → 1.12 → 1.0），避免换规则时像硬切。 */
   private float pop(String key, String content) {
      if (!Widgets.animated()) {
         return 1.0F;
      }
      String previous = this.popKey.put(key, content);
      long now = System.nanoTime();
      if (previous == null || !previous.equals(content)) {
         this.popAt.put(key, now);
      }
      Long at = this.popAt.get(key);
      if (at == null) {
         return 1.0F;
      }
      float t = (now - at) / 2.2E8F;
      if (t >= 1.0F) {
         this.popAt.remove(key);
         return 1.0F;
      }
      return 1.0F + 0.12F * (1.0F - Ease.easeOutCubic(t));
   }

  // ---------------------------------------------------------------- card layout

   private float innerX() {
      return this.getX() + DropdownStyle.SET_PAD;
   }

   private float innerW() {
      return Math.max(40.0F, this.getWidth() - DropdownStyle.SET_PAD * 2.0F);
   }

  /** 小窗 / 拖影的图标边长：卡片宽度按 9 格铺满一行时一格的大小。 */
   private float cellSize() {
      return Math.max(9.0F, Math.min(30.0F, (this.innerW() - CELL_GAP * 8.0F) / 9.0F));
   }

   @Override
   public float getHeight() {
      return LABEL_H + LANE_H + BOTTOM;
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }

  // ---------------------------------------------------------------- card draw

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      this.tick(0);
      this.updateDrag(mouseX, mouseY);
  // 小窗盖住的地方、拖拽中：卡片不响应悬停（落点高亮在小窗层画）
      if (this.dragging || this.popupContains(mouseX, mouseY)) {
         mouseX = -10000;
         mouseY = -10000;
      }
      DropdownFont small = DropdownStyle.small();
      float labelCy = this.getY() + LABEL_H / 2.0F + 0.5F;
      float dot = 3.0F;
      DropdownStyle.round(this.innerX(), labelCy - dot / 2.0F, dot, dot, dot / 2.0F, Widgets.accent(200));
      small.drawString("Loadout", this.innerX() + dot + 4.0F, DropdownStyle.textY(small, labelCy), DropdownStyle.TEXT_DIM.getRGB());
      this.drawStatus(small, labelCy);

      this.drawLanes(small, mouseX, mouseY);
   }

   private boolean pressedAt(float x, float y) {
      return this.pressAction != null && !this.dragging && this.pressRect != null
         && Math.abs(this.pressRect[0] - x) < 0.5F && Math.abs(this.pressRect[1] - y) < 0.5F;
   }

  /** 圆角细描边（和底色同一个圆角），盖在图标上面也不挡图标。 */
   private static void outline(float x, float y, float w, float h, float radius, Color color) {
      if (DropdownStyle.alpha() <= 0.01F || color.getAlpha() <= 0) {
         return;
      }
      Draw2D.roundOutline(x, y, w, h, Math.min(radius, Math.min(w, h) / 2.0F), 1.0F, DropdownStyle.fade(color).getRGB());
   }

  /** 拖拽时把落点圈出来：格子 / 芯片 / 小窗的 In list 分区（画在小窗层，盖在最上面）。 */
   private void drawDropTarget(int mouseX, int mouseY) {
      float t = this.ease("drop", this.dragging, 40.0F);
      if (t < 0.01F) {
         return;
      }
  // 拖着 In list 里的规则停在网格上：圈出它要落的那一格
      if (this.dragging && this.pressList == this.active) {
         int index = this.inListIndex(mouseX, mouseY);
         if (index >= 0 && this.inListGrid != null) {
            float size = this.inListGrid[2];
            int cols = (int)this.inListGrid[3];
            float dx = this.inListGrid[0] + (index % cols) * (size + GAP);
            float dy = this.inListGrid[1] + (index / cols) * (size + GAP);
            DropdownStyle.round(dx - 1.0F, dy - 1.0F, size + 2.0F, size + 2.0F, 4.0F, Widgets.accent(Math.round(70.0F * t)));
            outline(dx - 1.0F, dy - 1.0F, size + 2.0F, size + 2.0F, 4.0F, Widgets.accent(Math.round(220.0F * t)));
            return;
         }
      }
      float[] r = null;
      float pad = 2.0F;
      float radius = 3.0F;
      if (this.dropIntoList(mouseX, mouseY)) {
         r = this.inListRect;
         pad = 0.0F;
         radius = 6.0F;
      } else if (!(this.popupOpen() && this.panel != null && Widgets.inside(this.panel, mouseX, mouseY))) {
         int chip = this.chipAt(mouseX, mouseY);
         if (chip >= 0) {
            r = this.laneRects().get(chip);
            pad = 1.0F;
            radius = LANE_R;
         }
      }
      if (r == null) {
         return;
      }
      DropdownStyle.round(r[0] - pad, r[1] - pad, r[2] + pad * 2.0F, r[3] + pad * 2.0F, radius + pad, Widgets.accent(Math.round(55.0F * t)));
      outline(r[0] - pad, r[1] - pad, r[2] + pad * 2.0F, r[3] + pad * 2.0F, radius + pad, Widgets.accent(Math.round(220.0F * t)));
   }

  /** 拖着一条外来的规则停在 In list 分区上。 */
   private boolean dropIntoList(int mouseX, int mouseY) {
      return this.dragging && this.pressFilter != null && this.popupOpen() && this.inListRect != null
         && this.pressList != this.active && Widgets.inside(this.inListRect, mouseX, mouseY);
   }

   private void drawStatus(DropdownFont small, float cy) {
      int clash = this.conflicts();
      int count = this.chest().skipRules.size() + this.chest().takeRules.size();
      String text = count == 0 ? "No rules" : count + (count == 1 ? " rule" : " rules");
      if (clash > 0) {
         text = text + "  ·  " + clash + (clash == 1 ? " clash" : " clashes");
      }
      Color color = clash > 0 ? DANGER : count == 0 ? DropdownStyle.TEXT_FAINT : Widgets.accent(190);
      small.drawString(text, this.innerX() + this.innerW() - small.getStringWidth(text), DropdownStyle.textY(small, cy), color.getRGB());
   }

  // ---------------------------------------------------------------- chest list preview

  /**
  * 两条名单并排：左 Take first（Whitelist，主题色），右 Never take（Blacklist，红色）。返回值按名单 id 排
  * （0 = Blacklist，1 = Whitelist），和 chipListId / anchorRect 一致。
  */
   private List<float[]> laneRects() {
      float w = (this.innerW() - CHIP_GAP) / 2.0F;
      float y = this.getY() + LABEL_H;
      float left = this.innerX();
      float right = left + w + CHIP_GAP;
      return List.of(new float[]{right, y, w, LANE_H}, new float[]{left, y, w, LANE_H});
   }

   private FilterList laneList(int id) {
      return id == CHEST_WHITE ? this.chest().takeRules : this.chest().skipRules;
   }

   private Color laneTint(int id) {
      return id == CHEST_WHITE ? DropdownStyle.accent() : DANGER;
   }

   private static Color withAlpha(Color c, float a) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, Math.round(a))));
   }

  /** 一条名单里放得下几个图标（放不下时最后一格让给 +N）。 */
   private int laneFit(float[] lane) {
      return Math.max(1, (int)Math.floor((lane[2] - 10.0F + 2.0F) / (PREVIEW_H + 2.0F)));
   }

   private List<Preview> previews() {
      List<Preview> out = new ArrayList<>();
      List<float[]> lanes = this.laneRects();
      for (int id = 0; id < 2; id++) {
         float[] lane = lanes.get(id);
         List<LoadoutRule> rules = this.laneList(id).rules();
         int fit = this.laneFit(lane);
         int shown = rules.size() > fit ? fit - 1 : rules.size();
         float x = lane[0] + 5.0F;
         float y = lane[1] + LANE_HEAD;
         for (int i = 0; i < shown; i++) {
            out.add(new Preview(new float[]{x, y, PREVIEW_H, PREVIEW_H}, id, rules.get(i)));
            x += PREVIEW_H + 2.0F;
         }
      }
      return out;
   }

   private void drawLanes(DropdownFont small, int mouseX, int mouseY) {
      List<float[]> lanes = this.laneRects();
      List<Preview> previews = this.previews();
      for (int id = 0; id < 2; id++) {
         float[] r = lanes.get(id);
         Color tint = this.laneTint(id);
         boolean hover = Widgets.inside(r, mouseX, mouseY);
         float hov = this.ease("lane" + id, hover);
         float sel = this.ease("laneSel" + id, this.open && !this.closing && this.active == id);

  // 底：只有一块名单颜色的淡底，悬停 / 选中时整块变亮（不画描边）
         DropdownStyle.round(r[0], r[1], r[2], r[3], LANE_R, withAlpha(tint, 14.0F + 12.0F * hov + 26.0F * sel));

  // 标题行：色点 + 名字 + 数量
         FilterList list = this.laneList(id);
         float hy = r[1] + LANE_HEAD / 2.0F + 1.0F;
         float d = 4.0F;
         DropdownStyle.round(r[0] + 6.0F, hy - d / 2.0F, d, d, d / 2.0F, withAlpha(tint, 200.0F + 55.0F * Math.max(hov, sel)));
         String name = id == CHEST_WHITE ? "Take first" : "Never take";
         String count = String.valueOf(list.size());
         float countW = small.getStringWidth(count);
         Color nameColor = DropdownStyle.lerp(DropdownStyle.TEXT_DIM, Color.WHITE, Math.max(hov, sel));
         small.drawString(DropdownStyle.trim(small, name, r[2] - countW - 22.0F), r[0] + 6.0F + d + 4.0F, DropdownStyle.textY(small, hy), nameColor.getRGB());
         Color countColor = list.size() == 0 ? DropdownStyle.TEXT_FAINT : DropdownStyle.lerp(tint, Color.WHITE, sel);
         small.drawString(count, r[0] + r[2] - 6.0F - countW, DropdownStyle.textY(small, hy), countColor.getRGB());
   // 和对家名单打架的条目数：红色小点，提醒这条规则在运行时其实不生效
         int clash = this.conflictsIn(id);
         if (clash > 0) {
            float cd = 3.2F;
            DropdownStyle.round(r[0] + r[2] - 6.0F - countW - cd - 3.0F, hy - cd / 2.0F, cd, cd, cd / 2.0F,
               withAlpha(DANGER, 200.0F + 55.0F * Math.max(hov, sel)));
         }

  // 图标行
         float iy = r[1] + LANE_HEAD;
         if (list.size() == 0) {
  // 虚位：一个空的圆角格 + 加号，告诉用户这里能放东西
            float pw = PREVIEW_H;
            float px = r[0] + 5.0F;
            DropdownStyle.round(px, iy, pw, pw, 3.0F, DropdownStyle.white(Math.round(8.0F + 8.0F * hov)));
            float pcx = px + pw / 2.0F;
            float pcy = iy + pw / 2.0F;
            Color plus = withAlpha(tint, 110.0F + 100.0F * hov);
            DropdownStyle.round(pcx - 3.0F, pcy - 0.5F, 6.0F, 1.0F, 0.5F, plus);
            DropdownStyle.round(pcx - 0.5F, pcy - 3.0F, 1.0F, 6.0F, 0.5F, plus);
            String hint = hover ? "Click to add" : "Empty";
            Color hintColor = DropdownStyle.lerp(DropdownStyle.TEXT_FAINT, DropdownStyle.TEXT_DIM, hov);
            small.drawString(DropdownStyle.trim(small, hint, r[2] - pw - 16.0F), px + pw + 5.0F, DropdownStyle.textY(small, pcy), hintColor.getRGB());
            continue;
         }
         int shown = 0;
         for (Preview pv : previews) {
            if (pv.list() != id) {
               continue;
            }
            shown++;
            float[] pr = pv.rect();
            String key = id + ":" + pv.rule().id();
            float ph = this.ease("prev" + key, Widgets.inside(pr, mouseX, mouseY));
            float pp = this.ease("prevPress" + key, this.pressedAt(pr[0], pr[1]), 40.0F);
            DropdownStyle.round(pr[0], pr[1], pr[2], pr[3], 3.0F, withAlpha(tint, 24.0F + 56.0F * ph));
            if (this.conflictsRule(id, pv.rule())) {
               outline(pr[0], pr[1], pr[2], pr[3], 3.0F, withAlpha(DANGER, 150.0F + 90.0F * ph));
            }
            float s = 0.75F * (1.0F + 0.06F * ph) * (1.0F - 0.14F * pp);
            if (pv.rule().size() > 1) {
               float fs = Math.min(pr[2], pr[3]) * (0.9F + 0.06F * ph) * (1.0F - 0.1F * pp);
               this.drawFolder(pv.rule(), pr[0] + (pr[2] - fs) / 2.0F, pr[1] + (pr[3] - fs) / 2.0F, fs, 1.0F);
            } else {
               RenderUtil.renderItemStack(ruleIcon(pv.rule()), pr[0] + (pr[2] - 16.0F * s) / 2.0F, pr[1] + (pr[3] - 16.0F * s) / 2.0F, s);
            }
            String badge = amountBadge(pv.rule());
            if (badge != null) {
               drawBadge(badge, pr[0] + pr[2] + 1.0F, pr[1] + pr[3] + 1.0F);
            }
         }
         int more = list.size() - shown;
         if (more > 0) {
            String m = "+" + more;
            float mx = r[0] + 5.0F + shown * (PREVIEW_H + 2.0F);
            float mw = Math.max(PREVIEW_H, small.getStringWidth(m) + 6.0F);
            DropdownStyle.round(mx, iy, mw, PREVIEW_H, PREVIEW_H / 2.0F, DropdownStyle.white(Math.round(10.0F + 8.0F * hov)));
            small.drawString(m, mx + (mw - small.getStringWidth(m)) / 2.0F, DropdownStyle.textY(small, iy + PREVIEW_H / 2.0F), DropdownStyle.TEXT_DIM.getRGB());
         }
      }
   }

  // ---------------------------------------------------------------- press / drag

  /**
  * 按下：不带规则的按钮（芯片、空格子、关闭……）按下立刻生效；带规则的格子要分辨点击和拖拽，
  * 松开才算，按下时只给按压反馈。
  */
   private void press(Runnable action, int list, ItemFilter filter, ItemStack icon, float[] rect, int mouseX, int mouseY) {
      this.press(action, list, filter, null, icon, rect, mouseX, mouseY);
   }

   private void press(Runnable action, int list, ItemFilter filter, LoadoutRule rule, ItemStack icon, float[] rect, int mouseX, int mouseY) {
  // 规则格 / 空按钮：没有图标可拖时按下立刻生效（+ 格、芯片、关闭……）
      if (filter == null && rule == null) {
         this.clearPress();
         action.run();
         return;
      }
      this.pressAction = action;
      this.pressList = list;
      this.pressFilter = filter;
      this.pressRule = rule;
      this.pressIcon = icon == null ? ItemStack.EMPTY : icon;
      this.pressRect = rect;
      this.pressX = mouseX;
      this.pressY = mouseY;
      this.ghostX = mouseX;
      this.ghostY = mouseY;
      this.dragging = false;
   }

   private void clearPress() {
      this.pressAction = null;
      this.pressList = -1;
      this.pressFilter = null;
      this.pressRule = null;
      this.pressIcon = ItemStack.EMPTY;
      this.pressRect = null;
      this.dragging = false;
   }

   private void updateDrag(int mouseX, int mouseY) {
      if (this.pressAction == null) {
         return;
      }
      if (!this.dragging) {
         float dx = mouseX - this.pressX;
         float dy = mouseY - this.pressY;
  // 小窗保持打开（拖拽时变淡），可以直接拖进 In list 或拖回来取消
         this.dragging = dx * dx + dy * dy > DRAG_SLOP * DRAG_SLOP;
         if (this.dragging) {
            this.eased.put("ghostLift", 0.0F);
         }
      }
  // 拖影直接贴着鼠标，不做滞后
      this.ghostX = mouseX;
      this.ghostY = mouseY;
   }

   private int chipAt(float mouseX, float mouseY) {
      List<float[]> rects = this.laneRects();
      for (int i = 0; i < rects.size(); i++) {
         if (Widgets.inside(rects.get(i), (int)mouseX, (int)mouseY)) {
            return i;
         }
      }
      return -1;
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouse) {
      this.clearPress();
      // 菜单开着：点菜单里 = 菜单的按钮；点外面 = 只收起菜单（右键外面则收起后照常处理，好直接换一条规则）
      boolean hadMenu = this.menuOpen();
      if (this.clickMenu(mouseX, mouseY, mouse)) {
         boolean inside = this.menuRect != null && Widgets.inside(this.menuRect, mouseX, mouseY);
         if (inside || mouse != 1 || !hadMenu) {
            return;
         }
      }
      if (mouse == 1 && this.rightClick(mouseX, mouseY)) {
         this.consumed = true;
         return;
      }
      if (mouse != 0) {
         if (this.open) {
            this.close();
         }
         return;
      }

      if (this.clickPopup(mouseX, mouseY)) {
         return;
      }

      for (Preview pv : this.previews()) {
         if (Widgets.inside(pv.rect(), mouseX, mouseY)) {
            this.consumed = true;
  // 按下就打开名单；同时可以直接把这条规则拖走（拖到另一条名单 = 移过去）
            this.activate(pv.list());
            LoadoutRule pr = pv.rule();
            this.press(() -> {
               if (pr.size() > 1) {
                  this.folderId = pr.id();
               }
            }, pv.list(), pv.rule().primary(), pv.rule(), ruleIcon(pv.rule()), pv.rect(), mouseX, mouseY);
            return;
         }
      }

      List<float[]> chips = this.laneRects();
      for (int i = 0; i < chips.size(); i++) {
         if (Widgets.inside(chips.get(i), mouseX, mouseY)) {
            this.consumed = true;
            int id = this.chipListId(i);
            this.press(() -> this.activate(id), id, null, ItemStack.EMPTY, chips.get(i), mouseX, mouseY);
            return;
         }
      }

      if (this.open) {
         this.close();
      }
   }

  /** 右键：名单里的规则 / 小窗里能加进名单的格子 / 卡片上的名单图标 → 详细菜单。返回是否命中。 */
   private boolean rightClick(int mouseX, int mouseY) {
      if (this.popupOpen() && this.panel != null && Widgets.inside(this.panel, mouseX, mouseY)) {
         for (Hit hit : this.hits) {
            if (hit.filter() != null && Widgets.inside(hit.x(), hit.y(), hit.w(), hit.h(), mouseX, mouseY)) {
               FilterList list = this.listFor(this.active);
               if (list != null) {
                  // 背包 / 搜索里还没加的：先加进来，再出菜单
                  if (!list.contains(hit.filter())) {
                     this.addRule(this.active, hit.filter());
                  }
                  this.openMenu(hit.rule(), this.active, mouseX, mouseY);
               }
               return true;
            }
         }
         return true;
      }
      for (Preview pv : this.previews()) {
         if (Widgets.inside(pv.rect(), mouseX, mouseY)) {
            this.openMenu(pv.rule(), pv.list(), mouseX, mouseY);
            return true;
         }
      }
      return false;
   }

   @Override
   public void mouseReleased(int mouseX, int mouseY, int state) {
      if (this.pressAction == null) {
         return;
      }
      Runnable action = this.pressAction;
      int list = this.pressList;
      ItemFilter filter = this.pressFilter;
      LoadoutRule rule = this.pressRule;
      boolean moved = this.dragging;
      this.clearPress();

      if (!moved) {
         action.run();
         return;
      }

      FilterList sourceList = list >= 0 ? this.listFor(list) : null;

  // 跨名单把一条规则拖到另一条规则上 = 合并成一组（组沿用落点那条的数量和条件）。
  // 同一名单里的规则之间拖动仍然是排序（合并同一名单的两条规则走菜单里的 "Add items…"）。
      if (this.popupOpen() && list >= 0 && rule != null) {
         Hit target = this.ruleHitAt(mouseX, mouseY);
         if (target != null && target.rule() != null && !target.rule().equals(rule)) {
            FilterList mine = this.listFor(this.active);
            if (mine != null && mine.merge(rule, target.rule())) {
  // 合并动画：源规则的小图标从鼠标沿弧线飞进落点格子，落定后那格弹一下
               this.mergeFly(rule, target, mouseX, mouseY);
               this.pulse(target.rule().merged(rule).id(), FLY_MS);
               this.closeMenu();
               return;
            }
         }
      }
  // 背包 / 类型里的物品拖到规则格上 = 并进这一组
      if (this.popupOpen() && list == this.active && rule == null && filter != null) {
         Hit target = this.ruleHitAt(mouseX, mouseY);
         if (target != null && target.rule() != null) {
            FilterList mine = this.listFor(this.active);
            if (mine != null) {
               mine.addToRule(target.rule(), filter);
               this.pulse(target.rule().plus(filter).id(), 0L);
               return;
            }
         }
      }

  // 外来规则拖进小窗的 In list = 加入这个名单（黑 / 白名单互斥，另一边的同一条规则会跟着移走）
      boolean intoList = this.popupOpen() && this.inListRect != null && list != this.active && Widgets.inside(this.inListRect, mouseX, mouseY);
      if (intoList) {
         if (rule != null) {
            for (ItemFilter part : rule.filters()) {
               this.addRule(this.active, part);
            }
         } else {
            this.addRule(this.active, filter);
         }
         if (sourceList != null) {
            if (rule != null) {
               sourceList.removeRule(rule);
            } else {
               sourceList.remove(filter);
            }
         }
         return;
      }

  // 在 In list 里拖动 = 改顺序：放在第几格就排第几（拖着往外松手仍然是移除）
      if (this.popupOpen() && list == this.active && rule != null) {
         int target = this.inListIndex(mouseX, mouseY);
         FilterList mine = this.listFor(this.active);
         if (target >= 0 && mine != null) {
            mine.moveTo(rule, target);
            return;
         }
      }
  // 卡片上的名单图标拖到另一个图标 = 改顺序（跨名单时顺手移过去）
      if (list >= 0 && rule != null) {
         int[] at = this.previewSlotAt(mouseX, mouseY);
         if (at != null) {
            FilterList target = this.listFor(at[0]);
            if (at[0] != list) {
               for (ItemFilter part : rule.filters()) {
                  this.addRule(at[0], part);
               }
               if (sourceList != null) {
                  sourceList.removeRule(rule);
               }
            }
            if (target != null) {
               target.moveTo(rule, at[1]);
            }
            return;
         }
      }
  // 拖回小窗里松手 = 取消（被小窗盖住的芯片也不算落点）
      if (this.popupOpen() && this.panel != null && Widgets.inside(this.panel, mouseX, mouseY)) {
         return;
      }
      int targetChip = this.chipAt(mouseX, mouseY);
      int targetList = targetChip < 0 ? -1 : this.chipListId(targetChip);

  // 规则拖到芯片 = 加进这个名单（从别的名单拖过来时顺手移走）
      if (targetList >= 0 && (filter != null || rule != null)) {
         if (rule != null) {
            for (ItemFilter part : rule.filters()) {
               this.addRule(targetList, part);
            }
         } else {
            this.addRule(targetList, filter);
         }
         if (sourceList != null && list != targetList) {
            if (rule != null) {
               sourceList.removeRule(rule);
            } else {
               sourceList.remove(filter);
            }
         }
         return;
      }
  // 名单里的规则拖到空白 = 移除
      if (sourceList != null) {
         if (rule != null) {
            sourceList.removeRule(rule);
         } else if (filter != null) {
            sourceList.remove(filter);
         }
      }
   }

  /** 指针下的小窗规则格（用于合并 / 并入）；没有返回 null。 */
   private Hit ruleHitAt(float mouseX, float mouseY) {
      for (Hit hit : this.hits) {
         if (hit.rule() != null && Widgets.inside(hit.x(), hit.y(), hit.w(), hit.h(), (int)mouseX, (int)mouseY)) {
            return hit;
         }
      }
      return null;
   }

   private void activate(int index) {
      if (this.open && !this.closing && this.active == index) {
         this.close();
         return;
      }
      boolean wasClosing = this.closing;
      boolean wasShown = this.open && !wasClosing && this.vis > 0.05F && this.frame != null;
      float oldY = this.drawY;
      this.closing = false;
      this.open = true;
      this.active = index;
      this.folderId = null;
      this.anchor = this.anchorRect();
      this.slides.clear();
      this.slidesFresh = true;
      this.scroll = 0.0F;
      this.scrollTarget = 0.0F;
      if (!wasShown) {
         this.height = -1.0F;
      }
      this.requestRoom();
      this.placeFrame();
      if (wasShown) {
  // 已经开着：小窗不重新弹出，只滑到新位置、内容淡入
         this.contentFade = Widgets.animated() ? 0.0F : 1.0F;
         this.slideOff = Widgets.animated() ? oldY - this.frame[1] : 0.0F;
      } else {
  // 收到一半又点开：从当前展开程度接着展开（反解进度），不先缩回去再弹
         float v = wasClosing ? this.vis : 0.0F;
         this.vis = Widgets.animated() ? v : 1.0F;
         this.prog = Widgets.animated() ? 1.0F - (float)Math.cbrt(1.0F - v) : 1.0F;
         this.contentFade = 1.0F;
         this.slideOff = 0.0F;
      }
      this.drawY = this.frame[1] + this.slideOff;
   }

   private float topLimit() {
      DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
      return (gui == null ? 0.0F : gui.panelTop()) + 4.0F;
   }

   private float bottomLimit() {
      DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
  // 小窗是浮层：可以盖住底部的分段切换，一直伸到屏幕底边
      return (gui == null ? 320.0F : gui.getVirtualHeight()) - 6.0F;
   }

   private void measure() {
      float w = this.popupWidth();
      this.gridCols = this.popupCols(w);
      this.gridCell = (w - POP_PAD * 2.0F - (this.gridCols - 1) * GAP) / this.gridCols;
      this.contentH = this.popupHeight(this.sections());
   }

  /**
  * 下面放不下整个小窗时，让设置栏往上滚，把卡片带上去腾出空间（最多滚到卡片顶贴住栏目顶），
  * 而不是把小窗挤成一小条。设置栏滚动时小窗每帧跟着卡片走。
  */
   private void requestRoom() {
      this.measure();
      this.forceDown = false;
      this.reserveH = 0.0F;
      float[] a = this.anchorRect();
      float need = this.contentH;
      float spaceBelow = this.bottomLimit() - (a[1] + a[3] + 5.0F);
      if (spaceBelow >= need) {
         return;
      }
      float top = this.clipTop > -1.0E5F ? this.clipTop : this.topLimit();
  // "Loadout" 小标题可以滚出栏目，快捷栏 / 芯片要留在可见范围里当拖放目标
      float room = Math.max(0.0F, this.getY() + LABEL_H - top - 1.0F);
      float delta = Math.min(need - spaceBelow, room);
      float spaceAbove = a[1] - 5.0F - this.topLimit();
      boolean fits = spaceBelow + delta >= need;
      if (delta < 1.0F || !fits && spaceBelow + delta < spaceAbove - delta) {
         return;
      }
      this.pendingScroll += delta;
      this.reserveH = need;
      this.forceDown = true;
   }

  /** 每帧按卡片当前位置定小窗矩形 {x, y, w, cap}：卡片随设置栏滚动时小窗贴着它走。 */
   private void placeFrame() {
      DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
      float vw = gui == null ? 320.0F : gui.getVirtualWidth();
      float topLimit = this.topLimit();
      float bottomLimit = this.bottomLimit();
      float margin = DropdownStyle.MARGIN * 0.5F;

      this.anchor = this.anchorRect();
      float[] anchorRect = this.anchor;
      float w = this.popupWidth();
      this.measure();

      float x = Math.max(margin, Math.min(vw - margin - w, this.getX() - DropdownStyle.SET_PAD));
      float below = anchorRect[1] + anchorRect[3] + 5.0F;
      float spaceBelow = bottomLimit - below;
      float spaceAbove = anchorRect[1] - 5.0F - topLimit;
      boolean down = this.forceDown || spaceBelow >= spaceAbove;
      float cap = Math.max(MIN_POP_H, down ? spaceBelow : spaceAbove);
      float y = down ? below : Math.max(topLimit, anchorRect[1] - 5.0F - Math.min(this.contentH, cap));
      if (y + Math.min(this.contentH, cap) > bottomLimit) {
         y = Math.max(topLimit, bottomLimit - Math.min(this.contentH, cap));
      }
      this.frame = new float[]{x, y, w, cap};
   }

  // ---------------------------------------------------------------- settings column hooks

  /** SettingsPane 每帧告诉卡片设置栏正文的可见范围。 */
   public void setClip(float top, float bottom) {
      this.clipTop = top;
      this.clipBottom = bottom;
   }

  /** 取走这次打开要求设置栏多滚的距离（一次性）。 */
   public float takeScrollRequest() {
      float d = this.pendingScroll;
      this.pendingScroll = 0.0F;
      return d;
   }

  /** 小窗开着时设置栏底部额外留的空白，卡片在最后几行也能被滚上去。 */
   public float reserve() {
      return this.popupOpen() ? this.reserveH : 0.0F;
   }

  // ---------------------------------------------------------------- picker state

   public boolean popupOpen() {
      return this.open && !this.closing;
   }

  /** 收回动画 / 拖拽中仍然要画：弹窗层按这个值决定是否继续调用 {@link #drawPopup}。 */
   public boolean popupAnimating() {
      return this.open || this.pressAction != null || this.menuRule != null;
   }

   public void close() {
      this.closeMenu();
      if (!this.open || this.closing) {
         return;
      }
      if (!Widgets.animated()) {
         this.finishClose();
         return;
      }
      this.closing = true;
  // 收起曲线 vis = (1 - q)^3：从当前展开程度反解 q，开到一半关掉也不跳
      this.prog = 1.0F - (float)Math.cbrt(Math.max(0.0F, this.vis));
   }

   private void finishClose() {
      this.open = false;
      this.closing = false;
      this.active = -1;
      this.vis = 0.0F;
      this.prog = 0.0F;
      this.panel = null;
      this.frame = null;
      this.anchor = null;
      this.inListRect = null;
      this.inListGrid = null;
      this.pickerOpen = false;
      this.pickerTarget = null;
      this.pickerQuery = "";
      this.folderId = null;
      if (typing == this) {
         typing = null;
      }
      this.slides.clear();
      this.forceDown = false;
      this.reserveH = 0.0F;
      this.pendingScroll = 0.0F;
      this.height = -1.0F;
      this.scroll = 0.0F;
      this.scrollTarget = 0.0F;
      this.hits.clear();
   }

  /** SettingsView tells us a click happened in the pane: an unused click closes the picker. */
   public void beginClick() {
      this.consumed = false;
   }

   public void endClick() {
      if (this.open && !this.consumed) {
         this.close();
      }
   }

  /** True when the picker covers the point (so the pane must not route that click to other rows). */
   public boolean popupContains(int mouseX, int mouseY) {
      if (this.menuOpen()) {
         return true;
      }
      return this.popupOpen() && this.panel != null && Widgets.inside(this.panel, mouseX, mouseY);
   }

  /** 滚轮翻小窗内容；鼠标不在小窗上返回 false（交给设置栏自己滚）。 */
   public boolean wheel(int mouseX, int mouseY, int direction) {
      // 右键菜单开着：鼠标在菜单上滚轮调数量，其余地方的滚轮吃掉（菜单是钉在屏幕上的，背景滚走会脱节）
      if (this.menuOpen()) {
         if (this.menuRect != null && Widgets.inside(this.menuRect, mouseX, mouseY)) {
            this.bumpAmount(direction > 0 ? 1 : -1);
         }
         return true;
      }
      if (!this.popupOpen() || this.panel == null || !Widgets.inside(this.panel, mouseX, mouseY)) {
         return false;
      }
      float visible = this.height - POP_TITLE_H;
      float max = Math.max(0.0F, this.contentH - POP_TITLE_H - visible);
      this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget - direction * 26.0F));
      return true;
   }

  /** 小窗宽度 = 整栏宽度：和设置卡片左右对齐。 */
   private float popupWidth() {
      DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
      float vw = gui == null ? 320.0F : gui.getVirtualWidth();
      float w = this.getWidth() + DropdownStyle.SET_PAD * 2.0F;
      // 浮动分类面板的设置栏只有 ~100 宽：小窗至少给到能排下 9 格的宽度，否则缩略图/名单挤成一团
      if (w < 200.0F) {
         w = 236.0F;
      }

      return Math.max(120.0F, Math.min(w, vw - DropdownStyle.MARGIN));
   }

  /** 列数按快捷栏格子大小排满宽度（格子尺寸和快捷栏一致）。 */
   private int popupCols(float w) {
      float inner = w - POP_PAD * 2.0F;
      float cell = this.cellSize();
      int cols = (int)Math.floor((inner + GAP) / (cell + GAP));
      return Math.max(4, Math.min(MAX_COLS, cols));
   }

  /** 打开时所在名单卡片的矩形；小窗从它那里放大出来。 */
   private float[] anchorRect() {
      List<float[]> lanes = this.laneRects();
      float[] r = lanes.get(Math.max(0, Math.min(lanes.size() - 1, this.active)));
      return new float[]{r[0], r[1], r[2], r[3]};
   }

  // ---------------------------------------------------------------- picker layout

  /** Rows of icons; each entry is one cell in the picker grid. */
   private record Cell(ItemStack stack, boolean on, boolean removable, String key, ItemFilter filter, Runnable action, String badge,
      boolean selected, LoadoutRule rule, boolean add) {
      Cell(ItemStack stack, boolean on, boolean removable, String key, ItemFilter filter, Runnable action) {
         this(stack, on, removable, key, filter, action, null, false, null, false);
      }

      Cell(ItemStack stack, boolean on, boolean removable, String key, ItemFilter filter, Runnable action, String badge,
         boolean selected) {
         this(stack, on, removable, key, filter, action, badge, selected, null, false);
      }
   }

   private record Section(String title, List<Cell> cells, int rows, boolean inList, boolean search) {
      Section(String title, List<Cell> cells, int rows, boolean inList) {
         this(title, cells, rows, inList, false);
      }
   }

   private record Preview(float[] rect, int list, LoadoutRule rule) {
   }

   private static final float SEARCH_H = 16.0F;
  /** 合并图标飞行时长 / 落定后格子弹跳时长。 */
   private static final int FLY_MS = 240;
   private static final int PULSE_MS = 320;

   private float sectionH(Section s) {
      if (s.search()) {
         return SEC_TITLE_H + 3.0F + SEARCH_H;
      }
      float content = s.rows() > 0 ? s.rows() * (this.gridCell + GAP) - GAP : this.gridCell;
      return SEC_TITLE_H + 3.0F + content;
   }

  /** 行数按内容算：只有一项时不占满一段空白。 */
   private int rowsFor(int cells, int max) {
      return Math.max(1, Math.min(max, (cells + this.gridCols - 1) / this.gridCols));
   }

   private List<Section> sections() {
      if (this.pickerOpen) {
         return this.pickerSections();
      }
      if (this.folderRule() != null) {
         return this.folderSections();
      }
      List<Section> out = new ArrayList<>();
      FilterList list = this.listFor(this.active);
      if (list == null) {
         return out;
      }
      List<Cell> inList = new ArrayList<>();
      boolean amounts = this.amountList(this.active);
      for (LoadoutRule rule : list.rules()) {
         // 左键移除；右键出详细菜单（数量 / 条件 / 加到这条 / 优先级 / 移到对家 / 移除）
         String badge = amounts ? amountBadge(rule) : null;
         // 合并组 = 文件夹：左键打开看里面；单个物品照旧左键移除
         Runnable click = rule.size() > 1 ? () -> this.openFolder(rule) : () -> list.removeRule(rule);
         inList.add(new Cell(ruleIcon(rule), true, true, rule.id(), rule.primary(), click, badge, false, rule, false));
      }
  // 末尾的 + ：打开搜索，按名字或物品 ID 加原版物品（加载不出来也能直接写 ID）
      inList.add(this.addCell(null));
      out.add(new Section("In list", inList, rowsFor(inList.size(), 3), true));
      int listId = this.active;
      List<Cell> bag = new ArrayList<>();
      for (ItemStack stack : this.carried()) {
         ItemFilter filter = ItemFilter.of(stack.getItem());
         bag.add(new Cell(stack, list.contains(filter), false, filter.key(), filter, () -> this.toggleRule(listId, filter)));
      }
      out.add(new Section("Inventory", bag, rowsFor(bag.size(), 4), false));
      return out;
   }

  // ---------------------------------------------------------------- 搜索（原版物品 / 任意 ID）

  /** 空查询时先给一排常用物品，省得每次都要打字。 */
   private static final List<Item> COMMON_ITEMS = List.of(
      Items.DIAMOND_SWORD, Items.NETHERITE_SWORD, Items.IRON_SWORD, Items.DIAMOND_AXE, Items.DIAMOND_PICKAXE,
      Items.IRON_PICKAXE, Items.BOW, Items.CROSSBOW, Items.ARROW, Items.SHIELD, Items.TRIDENT, Items.MACE,
      Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS,
      Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS,
      Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS,
      Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.ENDER_PEARL, Items.TOTEM_OF_UNDYING,
      Items.COOKED_BEEF, Items.COOKED_PORKCHOP, Items.BREAD, Items.WATER_BUCKET, Items.LAVA_BUCKET,
      Items.COBWEB, Items.OBSIDIAN, Items.CRYING_OBSIDIAN, Items.ANVIL, Items.FIRE_CHARGE, Items.SNOWBALL,
      Items.EGG, Items.WIND_CHARGE, Items.FISHING_ROD, Items.GOLDEN_PICKAXE, Items.ELYTRA);

  // ---------------------------------------------------------------- 文件夹（合并组展开）

  /** 当前打开的文件夹；规则被删 / 拆开 / 拖走后自动视为关闭。 */
   private LoadoutRule folderRule() {
      if (this.folderId == null) {
         return null;
      }
      FilterList list = this.listFor(this.active);
      LoadoutRule rule = list == null ? null : list.ruleById(this.folderId);
      if (rule == null || rule.size() < 2) {
         this.folderId = null;
         return null;
      }
      return rule;
   }

  /**
   * 像手机桌面点开文件夹：里面的物品从文件夹格子的位置飞出来，排到网格上。
   * 起点取这一帧的格子 hit（还没重画），换算成小窗相对坐标给 slide 当初值。
   */
   private void openFolder(LoadoutRule rule) {
      float[] from = null;
      for (Hit hit : this.hits) {
         if (hit.rule() != null && hit.rule().id().equals(rule.id())) {
            from = new float[]{hit.x(), hit.y(), hit.w()};
            break;
         }
      }
      this.folderId = rule.id();
      this.scrollTarget = 0.0F;
      if (from != null && this.panel != null && Widgets.animated()) {
         int cols = rule.size() <= 4 ? 2 : 3;
         float slot = from[2] / (cols + 1.0F);
         List<ItemFilter> filters = rule.filters();
         for (int i = 0; i < filters.size(); i++) {
            int k = Math.min(i, cols * cols - 1);
            float sx = from[0] + slot * 0.5F + (k % cols) * slot - this.gridCell / 2.0F + slot / 2.0F;
            float sy = from[1] + slot * 0.5F + (k / cols) * slot - this.gridCell / 2.0F + slot / 2.0F;
            this.slides.put("p0:fold:" + filters.get(i).key(), new float[]{sx - this.panel[0], sy - this.panel[1] + this.scroll, 0.0F});
         }
      }
   }

   private void closeFolder() {
      if (this.folderId != null) {
         this.pulse(this.folderId, 0L);
      }
      this.folderId = null;
      this.scrollTarget = 0.0F;
   }

   public boolean folderOpen() {
      return this.folderRule() != null;
   }

  /** 文件夹里拿掉一个物品；只剩一个时文件夹解散（和手机一样），回到名单。 */
   private void removeFromFolder(LoadoutRule rule, ItemFilter filter) {
      FilterList list = this.listFor(this.active);
      if (list == null || !list.remove(filter)) {
         return;
      }
      LoadoutRule left = rule.without(filter);
      if (left.size() < 2) {
         this.folderId = null;
         if (left.size() == 1) {
            this.pulse(left.id(), 0L);
         }
      } else {
         this.folderId = left.id();
      }
   }

   private List<Section> folderSections() {
      LoadoutRule rule = this.folderRule();
      List<Section> out = new ArrayList<>();
      List<Cell> cells = new ArrayList<>();
      for (ItemFilter filter : rule.filters()) {
  // 点击时再取一次当前规则：同一帧里连点两下时，格子里存的规则可能已经过期
         cells.add(new Cell(filter.iconStack(), false, true, "fold:" + filter.key(), filter,
            () -> {
               LoadoutRule now = this.folderRule();
               if (now != null) {
                  this.removeFromFolder(now, filter);
               }
            }, null, false, null, false));
      }
      cells.add(new Cell(new ItemStack(Items.PAPER), false, false, "add:" + rule.id(), null,
         () -> this.openPicker(this.folderRule()), null, false, null, true));
      out.add(new Section("In this folder", cells, rowsFor(cells.size(), 4), false));
      return out;
   }

   private String folderTitle(LoadoutRule rule) {
      String first = rule.primary() == null ? "Folder" : rule.primary().shortName();
      return first + " +" + (rule.size() - 1);
   }

   private Cell addCell(LoadoutRule target) {
      return new Cell(new ItemStack(Items.PAPER), false, false, "add:" + (target == null ? "" : target.id()),
         null, () -> this.openPicker(target), null, false, null, true);
   }

   private void openPicker(LoadoutRule target) {
      this.pickerOpen = true;
      this.pickerTarget = target;
      this.pickerQuery = "";
      this.pickerCacheKey = "\u0000";
      this.scrollTarget = 0.0F;
  // 打开就能直接打字，不用再点一下输入框
      typing = this;
   }

   private void closePicker() {
      if (this.pendingPulse != null) {
         this.pulse(this.pendingPulse, 0L);
         this.pendingPulse = null;
      }
      this.pickerOpen = false;
      this.pickerTarget = null;
      this.pickerQuery = "";
      if (typing == this) {
         typing = null;
      }
   }

   private static ItemStack ruleIcon(LoadoutRule rule) {
      if (rule == null || rule.primary() == null) {
         return ItemStack.EMPTY;
      }
      return rule.primary().iconStack();
   }

   private List<Section> pickerSections() {
      List<Section> out = new ArrayList<>();
      out.add(new Section("search", List.of(), 0, false, true));
      List<Cell> results = this.pickerResults();
      String title = this.pickerTarget == null ? "Add to list" : "Add to group";
      out.add(new Section(title, results, rowsFor(Math.max(1, results.size()), 6), false));
      return out;
   }

  /** Registry search. Cached: browsing the frame loop must not rescan ~1400 items every frame. */
   private List<Cell> pickerResults() {
      FilterList list = this.listFor(this.active);
      String cacheKey = this.active + "\u0000" + this.pickerQuery + "\u0000" + (this.pickerTarget == null ? "" : this.pickerTarget.id())
         + "\u0000" + (list == null ? "" : list.raw());
      if (cacheKey.equals(this.pickerCacheKey)) {
         return this.pickerCache;
      }
      String query = this.pickerQuery.trim().toLowerCase(Locale.ROOT);
      List<Item> items = new ArrayList<>();
      if (query.isEmpty()) {
         items.addAll(COMMON_ITEMS);
      } else {
         for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) {
               continue;
            }
            Identifier id = BuiltInRegistries.ITEM.getKey(item);
            String name = new ItemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT);
            if (id.toString().contains(query) || id.getPath().contains(query) || name.contains(query)) {
               items.add(item);
            }
         }
         items.sort((a, b) -> Double.compare(this.matchScore(b, query), this.matchScore(a, query)));
      }
      if (items.size() > 120) {
         items = new ArrayList<>(items.subList(0, 120));
      }
      List<Cell> cells = new ArrayList<>();
      for (Item item : items) {
         ItemFilter filter = ItemFilter.of(item);
         boolean on = list != null && list.contains(filter);
         cells.add(new Cell(new ItemStack(item), on, false, "pick:" + filter.key(), filter, () -> this.pickFilter(filter), null, false, null, false));
      }
  // 本地注册表没有、但看起来是个合法 ID：放在最前面，点一下就能加（图标用屏障）。
  // 只在一个结果都没有时补这一格，否则搜 "golden" 会先冒出一个不存在的 minecraft:golden。
      ItemFilter raw = items.isEmpty() ? this.rawIdFilter(query) : null;
      if (raw != null) {
         boolean on = list != null && list.contains(raw);
         cells.add(0, new Cell(raw.iconStack(), on, false, "pick:" + raw.key(), raw, () -> this.pickFilter(raw), null, false, null, false));
      }
      this.pickerCacheKey = cacheKey;
      this.pickerCache = cells;
      return cells;
   }

   private double matchScore(Item item, String query) {
      Identifier id = BuiltInRegistries.ITEM.getKey(item);
      String full = id.toString();
      if (full.equals(query) || id.getPath().equals(query)) {
         return 5.0;
      }
      if (full.startsWith(query) || id.getPath().startsWith(query)) {
         return 4.0;
      }
      if (full.contains(query) || id.getPath().contains(query)) {
         return 3.0;
      }
      String name = new ItemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT);
      if (name.startsWith(query)) {
         return 2.0;
      }
      return name.contains(query) ? 1.0 : 0.0;
   }

  /** A typed id the registry doesn't know (custom server item): keep it so the rule still saves. */
   private ItemFilter rawIdFilter(String query) {
      if (query.isEmpty() || query.length() < 3 || !query.matches("[a-z0-9_.:/-]+")) {
         return null;
      }
      ItemFilter filter = ItemFilter.ofId(query);
      return filter != null && filter.isUnknown() ? filter : null;
   }

   private void pickFilter(ItemFilter filter) {
      FilterList list = this.listFor(this.active);
      if (list == null || filter == null) {
         return;
      }
      FilterList other = this.oppositeOf(this.active);
      if (this.pickerTarget != null) {
         LoadoutRule target = list.ruleById(this.pickerTarget.id());
         if (target != null) {
  // 同一个物品只能属于一组：先把它从别的组 / 名单里拿出来，再并进这一组
            list.remove(filter);
            other.remove(filter);
            list.addToRule(target, filter);
            this.pendingPulse = target.plus(filter).id();
            if (target.id().equals(this.folderId)) {
               this.folderId = target.plus(filter).id();
            }
            return;
         }
      }
      if (other != null) {
         other.remove(filter);
      }
      list.add(filter);
   }

   private float popupHeight(List<Section> sections) {
      float h = POP_TITLE_H;
      for (Section section : sections) {
         h += SEC_GAP + this.sectionH(section);
      }
      return h + POP_BOTTOM;
   }

  // ---------------------------------------------------------------- picker animation

  /** 高度补间：新加一行时很快到位，不再指数拖尾。 */
   private void animateHeight(float target) {
      long now = System.currentTimeMillis();
      if (!Widgets.animated() || this.height < 0.0F) {
         this.height = target;
         this.heightFrom = target;
         this.heightTo = target;
         this.heightSince = now;
         return;
      }
      if (Math.abs(target - this.heightTo) > 0.2F) {
         this.heightFrom = this.height;
         this.heightTo = target;
         this.heightSince = now;
      }
      float t = Math.min(1.0F, (now - this.heightSince) / HEIGHT_MS);
      this.height = this.heightFrom + (this.heightTo - this.heightFrom) * Ease.easeOutCubic(t);
   }

  // ---------------------------------------------------------------- popup draw

   public void drawPopup(int mouseX, int mouseY) {
      this.tick(1);
      this.updateDrag(mouseX, mouseY);
      if (this.open) {
         this.drawPanel(mouseX, mouseY);
      }
      this.drawDropTarget(mouseX, mouseY);
      this.drawMergeFly();
      this.drawGhost(mouseX, mouseY);
      this.drawMenu(mouseX, mouseY);
      this.drawPickerTooltip(mouseX, mouseY);
   }

  /** 左键合并时那一下：源图标从松手处弧线飞向落点格子（200ms），到点后由 {@link #pulse} 接管弹跳。 */
   private void drawMergeFly() {
      if (this.mergeFlyIcon.isEmpty()) {
         return;
      }
      if (!Widgets.animated()) {
         this.mergeFlyIcon = ItemStack.EMPTY;
         return;
      }
      long dt = System.currentTimeMillis() - this.mergeFlyAt;
      float t = this.testFlyT >= 0.0F ? this.testFlyT : Math.min(1.0F, dt / (float)FLY_MS);
      float e = Ease.easeInOutCubic(t);
      float midX = (this.mergeFromX + this.mergeToX) / 2.0F;
      float midY = Math.min(this.mergeFromY, this.mergeToY) - 26.0F;
      float a = 1.0F - e;
      float x = a * a * this.mergeFromX + 2.0F * a * e * midX + e * e * this.mergeToX;
      float y = a * a * this.mergeFromY + 2.0F * a * e * midY + e * e * this.mergeToY;
      float scale = (this.cellSize() - 2.0F) / 16.0F * (1.0F - 0.35F * e);
      float size = 16.0F * scale;
      float lift = 1.0F - e;
      DropdownStyle.round(x - size / 2.0F - 2.0F, y - size / 2.0F - 2.0F, size + 4.0F, size + 4.0F, 4.0F,
         DropdownStyle.white(Math.round(24.0F * lift)));
      RenderUtil.renderItemStack(this.mergeFlyIcon, x - size / 2.0F, y - size / 2.0F, scale);
      if (t >= 1.0F && this.testFlyT < 0.0F) {
         this.mergeFlyIcon = ItemStack.EMPTY;
      }
   }

  /** gametest：定格合并飞行进度（0..1，&lt; 0 恢复），用于截图。 */
   public void testFreezeFly(float t) {
      this.testFlyT = t;
   }

  /** 落定 / 加入新物品后：目标格子弹一下 + 主题色光圈扩散。 */
   private void pulse(String ruleId, long delay) {
      if (!Widgets.animated()) {
         return;
      }
      this.pulseRule = ruleId;
      this.pulseAt = System.currentTimeMillis() + Math.max(0L, delay);
   }

   private float pulsePhase(LoadoutRule rule) {
      if (rule == null || this.pulseRule == null || !this.pulseRule.equals(rule.id())) {
         return -1.0F;
      }
      long dt = System.currentTimeMillis() - this.pulseAt;
      if (dt < 0L) {
         return -1.0F;
      }
      if (dt > PULSE_MS) {
         this.pulseRule = null;
         return -1.0F;
      }
      return dt / (float)PULSE_MS;
   }

   private void mergeFly(LoadoutRule from, Hit target, int mouseX, int mouseY) {
      if (!Widgets.animated() || from == null || from.primary() == null) {
         return;
      }
      this.mergeFlyIcon = from.primary().iconStack();
      this.mergeFromX = mouseX;
      this.mergeFromY = mouseY;
      this.mergeToX = target.x() + target.w() / 2.0F;
      this.mergeToY = target.y() + target.h() / 2.0F;
      this.mergeFlyAt = System.currentTimeMillis();
   }

  /**
  * 搜索结果悬停提示：原版物品 = 名字 + 注册表 ID；注册表没有的 ID = 红色说明"按输入原样添加"，
  * 免得用户看着一个屏障图标不知道自己加进去的是什么。
  */
   private void drawPickerTooltip(int mouseX, int mouseY) {
      this.testTooltipText = null;
      if (!this.pickerOpen || this.dragging || !this.open || this.closing || this.menuRule != null) {
         return;
      }
      int mx = this.testHoverPoint != null ? Math.round(this.testHoverPoint[0]) : mouseX;
      int my = this.testHoverPoint != null ? Math.round(this.testHoverPoint[1]) : mouseY;
      Hit hover = null;
      for (Hit hit : this.hits) {
         if (hit.filter() != null && hit.list() < 0 && Widgets.inside(hit.x(), hit.y(), hit.w(), hit.h(), mx, my)) {
            hover = hit;
            break;
         }
      }
      if (hover == null) {
         return;
      }
      ItemFilter filter = hover.filter();
      boolean unknown = filter.isUnknown();
      String title = filter.shortName();
      String sub = unknown ? "Not in this version · added as typed" : String.valueOf(filter.itemId());
      this.testTooltipText = title + " | " + sub;
      DropdownFont head = DropdownStyle.label();
      DropdownFont line = DropdownStyle.small();
      float w = Math.min(Math.max(head.getStringWidth(title), line.getStringWidth(sub)) + 15.0F, 220.0F);
      float h = 27.0F;
      DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
      float vw = gui == null ? 320.0F : gui.getVirtualWidth();
      float vh = gui == null ? 240.0F : gui.getVirtualHeight();
      float x = mx + 12.0F;
      float y = my - h - 9.0F;
      if (x + w > vw - 4.0F) {
         x = mx - 12.0F - w;
      }
      if (y < 4.0F) {
         y = my + 15.0F;
      }
      x = Math.max(4.0F, x);
      y = Math.max(4.0F, Math.min(y, vh - h - 4.0F));
      DropdownStyle.round(x + 1.0F, y + 3.0F, w, h, 6.0F, DropdownStyle.black(36));
      DropdownStyle.round(x - 0.5F, y - 0.5F, w + 1.0F, h + 1.0F, 6.5F, DropdownStyle.white(14));
      DropdownStyle.round(x, y, w, h, 6.0F, DropdownStyle.panel());
      head.drawString(DropdownStyle.trim(head, title, w - 13.0F), x + 6.5F, DropdownStyle.textY(head, y + 9.5F),
         DropdownStyle.TEXT.getRGB());
      line.drawString(DropdownStyle.trim(line, sub, w - 13.0F), x + 6.5F, DropdownStyle.textY(line, y + 19.5F),
         (unknown ? DANGER : DropdownStyle.TEXT_FAINT).getRGB());
   }

   private void drawPanel(int mouseX, int mouseY) {
  // 进出场按时间走：展开 280ms / 收起 200ms，都是 ease-out cubic（先快后稳，贴进格子时不顿）
      if (!Widgets.animated()) {
         this.vis = this.closing ? 0.0F : 1.0F;
         this.prog = 1.0F;
      } else {
         this.prog = Math.min(1.0F, this.prog + this.frameDt * 1000.0F / (this.closing ? CLOSE_MS : OPEN_MS));
         float q = 1.0F - this.prog;
         this.vis = this.closing ? q * q * q : 1.0F - q * q * q;
      }
      if (this.testVis >= 0.0F) {
         this.vis = this.testVis;
      }
      if (this.closing && (this.prog >= 1.0F || this.vis < 0.004F)) {
         this.finishClose();
         return;
      }
      if (this.frame == null) {
         return;
      }

      DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
  // 收回时小窗矩形不再重排，但缩回的目标格子跟着卡片走（设置栏可能正在滚回去）
      if (!this.closing) {
         this.placeFrame();
      } else {
         this.anchor = this.anchorRect();
      }
      float x = this.frame[0];
      this.slideOff = Widgets.animated() ? this.slideOff * (1.0F - this.step(26.0F)) : 0.0F;
      if (Math.abs(this.slideOff) < 0.2F) {
         this.slideOff = 0.0F;
      }
      this.drawY = this.frame[1] + this.slideOff;
      float y = this.drawY;
      float w = this.frame[2];
      float cap = this.frame[3];

      this.gridCols = this.popupCols(w);
      this.gridCell = (w - POP_PAD * 2.0F - (this.gridCols - 1) * GAP) / this.gridCols;
      this.frameSections = this.sections();
      this.contentH = this.popupHeight(this.frameSections);
      float targetH = Math.max(MIN_POP_H, Math.min(this.contentH, cap));
      this.animateHeight(targetH);
      float h = this.height;

  // 滚轮：内容比窗口高时才有得滚（带一点缓动）
      float maxScroll = Math.max(0.0F, this.contentH - POP_TITLE_H - (h - POP_TITLE_H));
      this.scrollTarget = Math.max(0.0F, Math.min(maxScroll, this.scrollTarget));
      this.scroll += (this.scrollTarget - this.scroll) * this.step(36.0F);
      if (Math.abs(this.scrollTarget - this.scroll) < 0.2F) {
         this.scroll = this.scrollTarget;
      }

      this.panel = new float[]{x, y, w, h};
      if (!Widgets.animated()) {
         this.contentFade = 1.0F;
      } else if (this.contentFade < 1.0F) {
         this.contentFade = Math.min(1.0F, this.contentFade + (1.0F - this.contentFade) * this.step(28.0F) + 0.002F);
      }

  // 进场：被点的那个格子 / 名单自己"长"成窗口 —— 矩形、圆角、底色都从格子插值到小窗，
  // 收起时原路缩回格子。内容在后半程才淡入，并被当前矩形裁剪，不缩放（字不发虚）。
      float e = this.vis;
      float[] from = this.anchor == null ? new float[]{x + w / 2.0F, y, 0.0F, 0.0F} : this.anchor;
      float fromR = this.anchorRadius();
  // 横向先铺开、纵向随后落下：像格子"掉"出一张卡片，而不是一个方块等比放大
      float ew = 1.0F - (float)Math.pow(1.0F - e, 1.7F);
      float mx = from[0] + (x - from[0]) * ew;
      float my = from[1] + (y - from[1]) * e;
      float mw = from[2] + (w - from[2]) * ew;
      float mh = from[3] + (h - from[3]) * e;
      float radius = Math.min(Math.min(mw, mh) / 2.0F, fromR + (10.0F - fromR) * e);
  // 物品图标没法半透明：后半程随内容一起缩放出现
      float contentAlpha = Ease.smoothstep(Math.max(0.0F, Math.min(1.0F, (e - 0.4F) / 0.6F)));
      this.iconVis = Math.min(contentAlpha, this.contentFade);
  // 刚离开格子的一瞬间：用格子的颜色起步，很快过渡到小窗底色
      float bodyMix = Ease.smoothstep(Math.min(1.0F, e * 3.0F));
      Color body = DropdownStyle.lerp(this.anchorColor(), DropdownStyle.panel(), bodyMix);

      float outer = DropdownStyle.alpha();
      DropdownStyle.setAlpha(outer * Math.min(1.0F, e * 6.0F));
      try {
  // 阴影随展开逐渐出现（格子本身没有阴影）
         DropdownStyle.round(mx + 1.0F, my + 1.0F + 4.0F * e, mw, mh, radius + 2.0F, DropdownStyle.black(Math.round(30.0F * e)));
         DropdownStyle.round(mx + 0.5F, my + 1.0F + 8.0F * e, mw - 1.0F, mh, radius + 4.0F, DropdownStyle.black(Math.round(18.0F * e)));
         DropdownStyle.round(mx - 0.5F, my - 0.5F, mw + 1.0F, mh + 1.0F, radius + 0.5F, DropdownStyle.white(Math.round(12.0F * bodyMix)));
         DropdownStyle.round(mx, my, mw, mh, radius, body);

         if (contentAlpha > 0.01F) {
            boolean clip = gui != null;
            if (clip) {
               gui.scissor(mx, my, mw, mh);
            }
            try {
  // 拖拽中小窗不抢悬停：落点高亮由上层统一画
               int hx = this.dragging ? -10000 : mouseX;
               int hy = this.dragging ? -10000 : mouseY;
               DropdownStyle.setAlpha(outer * contentAlpha * (0.2F + 0.8F * this.contentFade));
  // 内容钉在变形矩形的左上角，跟着窗口一起出来（被矩形裁剪），到位时偏移归零
               float ox = mx - x;
               float oy = my - y;
               boolean moved = Math.abs(ox) > 0.01F || Math.abs(oy) > 0.01F;
               if (moved) {
                  GlStateManager.pushMatrix();
                  GlStateManager.translate(ox, oy, 0.0F);
               }
               try {
                  this.layoutAndDraw(x, y, w, h, moved ? hx - Math.round(ox) : hx, moved ? hy - Math.round(oy) : hy);
               } finally {
                  if (moved) {
                     GlStateManager.popMatrix();
                  }
               }
            } finally {
               if (clip) {
                  RenderUtil.stopGlScissor();
               }
            }
         } else {
            this.hits.clear();
         }
      } finally {
         DropdownStyle.setAlpha(outer);
      }
   }

  /** 锚点（被点的名单卡片）的圆角，变形从这个圆角起步。 */
   private float anchorRadius() {
      return LANE_R;
   }

  /** 锚点当前的底色，变形的第一帧和格子看起来是同一块。 */
   private Color anchorColor() {
      Color tint = this.laneTint(this.active);
      Color panel = DropdownStyle.panel();
      Color mixed = DropdownStyle.lerp(withAlpha(panel, 255.0F), withAlpha(tint, 255.0F), 0.28F);
      return withAlpha(mixed, panel.getAlpha());
   }

  /** 拖拽时跟着鼠标的图标：贴着鼠标，拿起时略放大。 */
   private void drawGhost(int mouseX, int mouseY) {
      if (!this.dragging || this.pressIcon == null || this.pressIcon.isEmpty()) {
         return;
      }
      float lift = this.ease("ghostLift", true, 30.0F);
      float scale = (this.cellSize() - 2.0F) / 16.0F * (1.0F + 0.12F * lift);
      float size = 16.0F * scale;
      float gx = this.ghostX - size / 2.0F;
      float gy = this.ghostY - size / 2.0F;
      DropdownStyle.round(gx - 3.0F, gy - 1.0F + 2.0F * lift, size + 6.0F, size + 6.0F, 5.0F, DropdownStyle.black(Math.round(60.0F * lift)));
      DropdownStyle.round(gx - 2.0F, gy - 2.0F, size + 4.0F, size + 4.0F, 4.0F, DropdownStyle.panel());
      outline(gx - 2.0F, gy - 2.0F, size + 4.0F, size + 4.0F, 4.0F, Widgets.accent(200));
      RenderUtil.renderItemStack(this.pressIcon, gx, gy, scale);
   }

   private void layoutAndDraw(float x, float y, float w, float h, int mouseX, int mouseY) {
      this.hits.clear();
      this.inListRect = null;
      DropdownFont label = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      float base = DropdownStyle.alpha();

      String title = this.popupTitle();
      float textLimit = w - POP_PAD * 2.0F - 18.0F;
      label.drawString(DropdownStyle.trim(label, title, textLimit), x + POP_PAD, DropdownStyle.textY(label, y + 12.0F), DropdownStyle.TEXT.getRGB());
      small.drawString(DropdownStyle.trim(small, this.popupSubtitle(), textLimit), x + POP_PAD, DropdownStyle.textY(small, y + 23.0F), DropdownStyle.TEXT_FAINT.getRGB());

      float cs = 13.0F;
      float cx = x + w - POP_PAD - cs;
      float cy = y + (POP_TITLE_H - 4.0F - cs) / 2.0F;
      boolean overClose = Widgets.inside(cx, cy, cs, cs, mouseX, mouseY);
      float closeHov = this.ease("close", overClose);
      DropdownStyle.round(cx, cy, cs, cs, cs / 2.0F, DropdownStyle.lerp(DropdownStyle.white(14), Widgets.accent(140), closeHov));
      small.drawString("x", cx + (cs - small.getStringWidth("x")) / 2.0F, DropdownStyle.textY(small, cy + cs / 2.0F),
         (closeHov > 0.4F ? Color.WHITE : DropdownStyle.TEXT_DIM).getRGB());
      this.hits.add(new Hit(cx - 2.0F, cy - 2.0F, cs + 4.0F, cs + 4.0F, -1, null, ItemStack.EMPTY,
         () -> {
            if (this.pickerOpen) {
               this.closePicker();
            } else if (this.folderOpen()) {
               this.closeFolder();
            } else {
               this.close();
            }
         }));

      float ruleY = y + POP_TITLE_H - 3.0F;
      DropdownStyle.rect(x + POP_PAD, ruleY, w - POP_PAD * 2.0F, 1.0F, DropdownStyle.white(12).getRGB());
      DropdownStyle.round(x + POP_PAD, ruleY, 22.0F, 1.0F, 0.5F, Widgets.accent(110));

      float bodyTop = y + POP_TITLE_H;
      float bodyY = bodyTop - this.scroll;

      int si = 0;
      for (Section section : this.frameSections) {
         bodyY += SEC_GAP;
         this.drawSection(x, bodyY, w, section, si, mouseX, mouseY);
         bodyY += this.sectionH(section);
         si++;
      }

      this.slidesFresh = false;

  // 还能往下滚时画一条很淡的提示条
      if (maxScrollHint(h)) {
         DropdownStyle.round(x + w / 2.0F - 10.0F, y + h - 4.0F, 20.0F, 2.0F, 1.0F, DropdownStyle.white(40));
      }
      DropdownStyle.setAlpha(base);
   }

   private boolean maxScrollHint(float h) {
      return this.contentH - POP_TITLE_H > h - POP_TITLE_H + 1.0F;
   }

   private void drawSection(float x, float y, float w, Section section, int si, int mouseX, int mouseY) {
      DropdownFont small = DropdownStyle.small();
      if (section.search()) {
         this.drawSearchField(x, y, w, mouseX, mouseY);
         return;
      }
      small.drawString(section.title().toUpperCase(Locale.ROOT), x + POP_PAD, DropdownStyle.textY(small, y + SEC_TITLE_H / 2.0F + 0.5F), DropdownStyle.TEXT_FAINT.getRGB());
      String count = String.valueOf(section.cells().size());
      small.drawString(count, x + w - POP_PAD - small.getStringWidth(count), DropdownStyle.textY(small, y + SEC_TITLE_H / 2.0F + 0.5F),
         DropdownStyle.TEXT_FAINT.getRGB());

      float size = this.gridCell;
      int cols = this.gridCols;
      float gx = x + (w - (cols * size + (cols - 1) * GAP)) / 2.0F;
      float gy = y + SEC_TITLE_H + 3.0F;
      int max = Math.max(section.rows(), 0) * cols;
      if (section.inList()) {
         float rows = Math.max(1, section.rows());
         this.inListRect = new float[]{x + POP_PAD - 3.0F, y - 2.0F, w - POP_PAD * 2.0F + 6.0F, SEC_TITLE_H + 5.0F + rows * (size + GAP) - GAP + 2.0F};
         this.inListGrid = new float[]{gx, gy, size, cols, section.cells().size()};
      }
      float px = this.panel == null ? x : this.panel[0];
      float py = this.panel == null ? y : this.panel[1];
      if (!this.pickerOpen && si == 0 && this.folderId != null) {
  // 文件夹展开后的底板：比小窗亮一档的大圆角，像手机上点开的文件夹
         int rows = Math.max(1, section.rows());
         float pw = cols * size + (cols - 1) * GAP + 10.0F;
         float ph = rows * (size + GAP) - GAP + 10.0F;
         DropdownStyle.round(gx - 5.0F, gy - 5.0F, pw, ph, 8.0F, DropdownStyle.white(14));
         outline(gx - 5.0F, gy - 5.0F, pw, ph, 8.0F, DropdownStyle.white(18));
      }
   // 这条规则和对家名单打架：格子画红边（运行时黑名单先判，白名单那边等于空写）
      boolean checkClash = this.oppositeList(this.active) >= 0;
      for (int i = 0; i < section.cells().size() && i < max; i++) {
         Cell entry = section.cells().get(i);
         float rx = gx + (i % cols) * (size + GAP);
         float ry = gy + (i / cols) * (size + GAP);
         String key = "p" + si + ":" + entry.key();
  // 位置补间存相对小窗、去掉滚动的坐标：滚动 / 小窗滑动时不拖尾，只有增删条目时其余格子滑过去
         float[] s = this.slide(key, rx - px, ry - py + this.scroll);
         float[] drawn = new float[]{px + s[0], py + s[1] - this.scroll, s[2]};
         boolean clash = checkClash && this.conflicts(this.active, entry.filter());
         this.drawPopupCell(entry, rx, ry, drawn, clash, key, mouseX, mouseY);
         int list = section.inList() ? this.active : -1;
         this.hits.add(new Hit(rx, ry, size, size, list, entry.filter(), entry.rule(), entry.stack(), entry.action()));
      }

      if (section.cells().isEmpty()) {
         String hint = section.inList() ? "Empty  ·  pick below to add" : "Nothing carried";
         small.drawString(DropdownStyle.trim(small, hint, w - POP_PAD * 2.0F), x + POP_PAD, DropdownStyle.textY(small, gy + size / 2.0F), DropdownStyle.TEXT_FAINT.getRGB());
      }
   }

  /** 格子位置补间 {x, y, appear}；换内容后的第一帧直接到位，之后新出现的条目缩放弹入。 */
   private float[] slide(String key, float tx, float ty) {
      float[] p = this.slides.get(key);
      if (p == null) {
         p = new float[]{tx, ty, this.slidesFresh || !Widgets.animated() ? 1.0F : 0.0F};
         this.slides.put(key, p);
         return p;
      }
      if (!Widgets.animated()) {
         p[0] = tx;
         p[1] = ty;
         p[2] = 1.0F;
         return p;
      }
      float k = this.step(30.0F);
      p[0] += (tx - p[0]) * k;
      p[1] += (ty - p[1]) * k;
      p[2] += (1.0F - p[2]) * this.step(26.0F);
      if (Math.abs(tx - p[0]) < 0.05F) {
         p[0] = tx;
      }
      if (Math.abs(ty - p[1]) < 0.05F) {
         p[1] = ty;
      }
      if (1.0F - p[2] < 0.003F) {
         p[2] = 1.0F;
      }
      return p;
   }

  /** hit 区域 = 目标位置（点哪儿算哪儿）；画在补间后的位置 drawn（{x, y, appear}）。 */
   private void drawPopupCell(Cell cell, float rx, float ry, float[] drawn, boolean clash, String key, int mouseX, int mouseY) {
      float size = this.gridCell;
      float dx = drawn[0];
      float dy = drawn[1];
      float appear = drawn[2];
      boolean hover = Widgets.inside(rx, ry, size, size, mouseX, mouseY);
      float hov = this.ease(key, hover, 34.0F);
      float press = this.ease("pr" + key, this.pressedAt(rx, ry), 40.0F);
      float on = this.ease("on" + key, cell.on(), 26.0F);

  // 底色：已选 = 主题色淡底；悬停 = 稍亮一点 + 细描边（不再是两圈发光）
      Color idle = DropdownStyle.lerp(DropdownStyle.white(10), Widgets.accent(48), on);
      Color lit = DropdownStyle.lerp(DropdownStyle.white(24), Widgets.accent(78), on);
      Color bg = DropdownStyle.lerp(idle, lit, hov);
      if (cell.removable() && hov > 0.0F) {
         bg = DropdownStyle.lerp(bg, new Color(DANGER.getRed(), DANGER.getGreen(), DANGER.getBlue(), 60), hov * 0.8F);
      }
      float a = Ease.easeOutCubic(appear);
      float grow = 0.6F + 0.4F * a;
      float pulse = this.pulsePhase(cell.rule());
      if (pulse >= 0.0F) {
         grow *= 1.0F + 0.28F * (1.0F - Ease.easeOutCubic(pulse));
      }
      float cs = size * grow;
      float cx = dx + (size - cs) / 2.0F;
      float cy = dy + (size - cs) / 2.0F;
      DropdownStyle.round(cx, cy, cs, cs, 3.0F, bg);
      if (pulse >= 0.0F) {
  // 合并落定：一圈主题色往里收，提示"这组刚刚变了"
         float rp = Ease.easeOutCubic(pulse);
         float ex = cs * (1.0F + 0.55F * rp);
         outline(cx + (cs - ex) / 2.0F, cy + (cs - ex) / 2.0F, ex, ex, 3.0F + 3.0F * rp,
            Widgets.accent(Math.round(170.0F * (1.0F - pulse))));
      }
      if (clash) {
   // 和对家名单打架：常亮的红边（悬停时更亮），点一下这条规则就移到另一边
         outline(cx, cy, cs, cs, 3.0F, new Color(DANGER.getRed(), DANGER.getGreen(), DANGER.getBlue(),
            Math.round(140.0F + 90.0F * hov)));
      } else if (hov > 0.01F) {
         Color edge = cell.removable() ? DANGER : DropdownStyle.accent();
         outline(cx, cy, cs, cs, 3.0F, new Color(edge.getRed(), edge.getGreen(), edge.getBlue(), Math.round(150.0F * hov)));
      }

      float iv = this.iconVis * a;
      if (cell.add()) {
  // 末尾的 + ：中间一个加号，提示这里能加规则
         Color plus = DropdownStyle.lerp(DropdownStyle.TEXT_DIM, Color.WHITE, Math.max(hov, on));
         float c = dx + size / 2.0F;
         float m = dy + size / 2.0F;
         float arm = size * 0.22F;
         DropdownStyle.round(c - arm, m - 0.5F, arm * 2.0F, 1.0F, 0.5F, plus);
         DropdownStyle.round(c - 0.5F, m - arm, 1.0F, arm * 2.0F, 0.5F, plus);
      } else if (!cell.stack().isEmpty() && iv > 0.25F) {
         LoadoutRule rule = cell.rule();
         int extra = rule == null ? 0 : rule.size() - 1;
         float base = Math.max(0.8F, (size - 3.0F) / 16.0F) * (0.7F + 0.3F * iv) * (1.0F + 0.06F * hov) * (1.0F - 0.14F * press);
         if (extra > 0) {
  // 合并组 = 手机桌面的文件夹：一块稍亮的圆角底板，里面 2×2 / 3×3 排小图标
            float fs = size * (0.92F + 0.06F * hov) * (1.0F - 0.1F * press) * (0.8F + 0.2F * iv);
            this.drawFolder(rule, dx + (size - fs) / 2.0F, dy + (size - fs) / 2.0F, fs, iv);
         } else {
            RenderUtil.renderItemStack(cell.stack(), dx + (size - 16.0F * base) / 2.0F, dy + (size - 16.0F * base) / 2.0F, base);
         }
         if (rule != null && !rule.enabled()) {
  // 规则被关掉：压暗 + 一道斜杠
            DropdownStyle.round(dx, dy, size, size, 3.0F, DropdownStyle.black(130));
            DropdownStyle.round(dx + size * 0.22F, dy + size * 0.5F - 0.5F, size * 0.56F, 1.0F, 0.5F,
               DropdownStyle.white(190));
         }
      }
      if (cell.badge() != null && a > 0.6F) {
         drawBadge(cell.badge(), dx + size - 0.5F, dy + size - 0.5F);
      }

      if (on > 0.01F || cell.removable()) {
         float d = 3.0F * (cell.removable() ? 1.0F : on);
         Color dot = cell.removable()
            ? new Color(DANGER.getRed(), DANGER.getGreen(), DANGER.getBlue(), Math.round(90.0F + 130.0F * hov))
            : Widgets.accent(200);
         DropdownStyle.round(dx + size - 3.0F - 1.5F + (3.0F - d) / 2.0F, dy + 1.5F + (3.0F - d) / 2.0F, d, d, d / 2.0F, dot);
      }
   }

  /**
   * 文件夹图标：毛玻璃似的浅色圆角底板 + 小图标网格（2–4 个 = 2×2，5 个以上 = 3×3，最多 9 个）。
   * 和 iOS 桌面文件夹一样，图标按阅读顺序排，格子不够时只显示前几个。
   */
   private void drawFolder(LoadoutRule rule, float x, float y, float size, float alpha) {
      java.util.List<ItemFilter> filters = rule.filters();
      int n = filters.size();
      int cols = n <= 4 ? 2 : 3;
      int shown = Math.min(n, cols * cols);
      float radius = size * 0.24F;
      DropdownStyle.round(x, y, size, size, radius, DropdownStyle.white(Math.round(30.0F * alpha)));
      outline(x, y, size, size, radius, DropdownStyle.white(Math.round(22.0F * alpha)));
      float pad = size * (cols == 2 ? 0.14F : 0.11F);
      float gap = size * 0.05F;
      float slot = (size - pad * 2.0F - gap * (cols - 1)) / cols;
      float scale = slot / 16.0F;
      for (int i = 0; i < shown; i++) {
         float sx = x + pad + (i % cols) * (slot + gap);
         float sy = y + pad + (i / cols) * (slot + gap);
         RenderUtil.renderItemStack(filters.get(i).iconStack(), sx, sy, scale);
      }
   }

  /** 搜索框：点一下获得焦点，键入按名字 / 物品 ID 过滤整个注册表。 */
   private void drawSearchField(float x, float y, float w, int mouseX, int mouseY) {
      float fx = x + POP_PAD;
      float fy = y + SEC_TITLE_H + 3.0F;
      float fw = w - POP_PAD * 2.0F;
      boolean focused = typing == this;
      boolean hover = Widgets.inside(fx, fy, fw, SEARCH_H, mouseX, mouseY);
      DropdownStyle.round(fx, fy, fw, SEARCH_H, 3.0F, DropdownStyle.white(focused ? 26 : hover ? 20 : 12));
      DropdownStyle.drawMagnifier(fx + 8.0F, fy + SEARCH_H / 2.0F, 6.0F, focused ? DropdownStyle.TEXT : DropdownStyle.TEXT_FAINT);
      DropdownFont font = DropdownStyle.small();
      float tx = fx + 19.0F;
      float ty = DropdownStyle.textY(font, fy + SEARCH_H / 2.0F);
      String shown = this.pickerQuery;
      while (!shown.isEmpty() && font.getStringWidth(shown) > fw - 28.0F) {
         shown = shown.substring(1);
      }
      if (shown.isEmpty() && !focused) {
         font.drawString("Search name or item id", tx, ty, DropdownStyle.TEXT_FAINT.getRGB());
      } else {
         font.drawString(shown, tx, ty, DropdownStyle.TEXT.getRGB());
         if (focused) {
            float cx = tx + font.getStringWidth(shown) + 0.5F;
            if (System.currentTimeMillis() / 530L % 2L == 0L) {
               DropdownStyle.rect(cx, fy + 4.0F, 0.75F, SEARCH_H - 8.0F, DropdownStyle.TEXT.getRGB());
               GlStateManager.resetColor();
            }
         }
      }
      this.hits.add(new Hit(fx, fy, fw, SEARCH_H, -1, null, null, ItemStack.EMPTY, () -> typing = this));
   }

   private String popupTitle() {
      if (this.pickerOpen) {
         return this.pickerTarget == null ? "Add items" : "Add to group";
      }
      LoadoutRule folder = this.folderRule();
      if (folder != null) {
         return this.folderTitle(folder);
      }
      return this.active == CHEST_WHITE ? "Take first" : "Never take";
   }

   private String popupSubtitle() {
      if (this.pickerOpen) {
         return "Search by name or item id  ·  any id can be typed";
      }
      LoadoutRule folder = this.folderRule();
      if (folder != null) {
         return folder.size() + " items  ·  click one to take it out  ·  + adds";
      }
      String base = this.active == CHEST_WHITE ? "Whitelist  ·  right-click a rule for options" : "Blacklist  ·  drag a rule in or out";
      return base + this.clashSuffix(this.active);
   }

  /** 小窗副标题后面那句"和对家名单打架"。 */
   private String clashSuffix(int list) {
      int clash = this.conflictsIn(list);
      return clash == 0 ? "" : "  ·  " + clash + (clash == 1 ? " clash" : " clashes");
   }

  // ---------------------------------------------------------------- right-click rule menu

   private static final float MENU_W = 148.0F;
   private static final float MENU_PAD = 6.0F;
   private static final float MENU_HEAD = 26.0F;
   private static final float MENU_ROW = 18.0F;
   private static final float MENU_OPEN_MS = 140.0F;
   private static final float MENU_CLOSE_MS = 90.0F;

   /** 菜单编辑的规则和它所在的名单；null = 菜单没开。 */
   private LoadoutRule menuRule;
   private final java.util.Map<String, Runnable> menuActions = new java.util.LinkedHashMap<>();
   private float[] testHoverPoint;
   private String testTooltipText;
   private ItemStack mergeFlyIcon = ItemStack.EMPTY;
   private float mergeFromX;
   private float mergeFromY;
   private float mergeToX;
   private float mergeToY;
   private long mergeFlyAt;
   private String pulseRule;
   private long pulseAt;
   private String pendingPulse;
   private float testFlyT = -1.0F;
   private int menuList = -1;
   private float menuX;
   private float menuY;
   /** 进出场 0..1（按时间走）；收起时 menuRule 留着画最后几帧。 */
   private float menuVis;
   private boolean menuClosing;
   private float[] menuRect;
   private final List<Hit> menuHits = new ArrayList<>();
   /** gametest：[−] / [+] 按钮中心。 */
   private final float[][] menuButtons = new float[2][];

   /** 这个名单的规则能不能设数量：只有 Take first（拿到几个为止）。 */
   private boolean amountList(int list) {
      return list == CHEST_WHITE;
   }

   private boolean menuOpen() {
      return this.menuRule != null && !this.menuClosing;
   }

   /** 小窗或右键菜单开着：Esc / 滚轮 / 点击都先归 Loadout。 */
   public boolean overlayOpen() {
      return this.popupOpen() || this.menuOpen();
   }

   public static boolean isTyping() {
      return typing != null;
   }

   /** Esc / 失焦：先收菜单，再收搜索，最后收小窗。 */
   public void dismiss() {
      if (this.menuOpen()) {
         this.closeMenu();
      } else if (this.pickerOpen) {
         this.closePicker();
      } else if (this.folderOpen()) {
         this.closeFolder();
      } else {
         this.close();
      }
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      if (!this.pickerOpen || typing != this) {
         return;
      }
      if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_BACK) {
         if (!this.pickerQuery.isEmpty()) {
            this.pickerQuery = this.pickerQuery.substring(0, this.pickerQuery.length() - 1);
         }
         return;
      }
      if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_RETURN || keyCode == wtf.moonlight.util.input.Keyboard.KEY_ESCAPE) {
         typing = null;
         if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_ESCAPE) {
            this.closePicker();
         }
         return;
      }
      if (net.minecraft.util.StringUtil.isAllowedChatCharacter(typedChar) && this.pickerQuery.length() < 48) {
         this.pickerQuery += Character.toLowerCase(typedChar);
      }
   }

   private void openMenu(LoadoutRule rule, int list, int mouseX, int mouseY) {
      FilterList target = this.listFor(list);
      if (rule == null || target == null) {
         return;
      }
      boolean reopen = this.menuRule != null && !this.menuClosing;
      this.menuRule = rule;
      this.menuList = list;
      this.menuClosing = false;
      if (!reopen) {
         this.menuVis = Widgets.animated() ? 0.0F : 1.0F;
      }
      DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
      float vw = gui == null ? 320.0F : gui.getVirtualWidth();
      float vh = gui == null ? 240.0F : gui.getVirtualHeight();
      float h = this.menuHeight();
      float x = mouseX + 2.0F;
      float y = mouseY + 2.0F;
      if (x + MENU_W > vw - 4.0F) {
         x = mouseX - 2.0F - MENU_W;
      }
      if (y + h > vh - 4.0F) {
         y = mouseY - 2.0F - h;
      }
      this.menuX = Math.max(4.0F, x);
      this.menuY = Math.max(4.0F, y);
   }

   public String testFolder() {
      LoadoutRule rule = this.folderRule();
      return rule == null ? null : rule.id();
   }

   public void testOpenFolder(int index) {
      FilterList list = this.listFor(this.active);
      if (list != null && index < list.rules().size()) {
         this.openFolder(list.rules().get(index));
      }
   }

   public boolean testFolderClick(String key) {
      for (Hit hit : this.hits) {
         if (hit.filter() != null && hit.filter().key().equals(key) && hit.rule() == null && hit.action() != null) {
            hit.action().run();
            return true;
         }
      }
      return false;
   }

  /** gametest：点文件夹里的 + 格（打开搜索，目标 = 这个文件夹）。 */
   public boolean testFolderAdd() {
      for (Hit hit : this.hits) {
         if (hit.filter() == null && hit.rule() == null && hit.list() < 0 && hit.action() != null && hit.w() == this.gridCell) {
            hit.action().run();
            return this.pickerOpen;
         }
      }
      return false;
   }

   public boolean testPickResult(int index) {
      int n = 0;
      for (Hit hit : this.hits) {
         if (this.pickerOpen && hit.filter() != null && hit.list() < 0 && n++ == index) {
            hit.action().run();
            return true;
         }
      }
      return false;
   }

   public void testClosePicker() {
      this.closePicker();
   }

   public void testCloseFolder() {
      this.closeFolder();
   }

   public void testCloseMenu() {
      this.closeMenu();
   }

   private void closeMenu() {
      if (this.menuRule == null || this.menuClosing) {
         return;
      }
      if (!Widgets.animated()) {
         this.menuRule = null;
      } else {
         this.menuClosing = true;
      }
   }

   private boolean menuHasPriority() {
      FilterList list = this.listFor(this.menuList);
      return list != null && list.size() > 1;
   }

   private float menuHeight() {
      float h = MENU_PAD + MENU_HEAD;
      if (this.amountList(this.menuList)) {
         h += MENU_ROW;
      }
  // 取哪几个（条件）+ 往这一组里加物品 + 启用开关
      h += MENU_ROW + MENU_ROW + MENU_ROW;
  // 合并过的一组多一行 "Split group"
      if (this.menuRule != null && this.menuRule.filters().size() > 1) {
         h += MENU_ROW;
      }
      if (this.menuHasPriority()) {
         h += MENU_ROW;
      }
      return h + 4.0F + MENU_ROW * 2.0F + MENU_PAD;
   }

   private String listName(int list) {
      return list == CHEST_WHITE ? "Take first" : "Never take";
   }

   private int oppositeId(int list) {
      return list == CHEST_WHITE ? CHEST_BLACK : CHEST_WHITE;
   }

   /** 可选的数量：不能叠的按个（1-9），能叠的按 1 / 2 / 4 … 一组 … 九组。0 = 不限。 */
   private static int[] amountSteps(LoadoutRule rule) {
      int max = new ItemStack(rule == null || rule.primary() == null ? Items.AIR : rule.primary().icon()).getMaxStackSize();
      if (max <= 1) {
         return new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9};
      }
      if (max <= 16) {
         return new int[]{1, 2, 4, 8, 16, 32, 48, 64, 96, 128, 144};
      }
      return new int[]{1, 2, 4, 8, 16, 32, 64, 128, 192, 256, 320, 384, 448, 512, 576};
   }

   /** 往上一档 / 往下一档；不限再往下是最大的一档，最大一档再往上是不限，最小停在 1。 */
   private static int stepAmount(LoadoutRule rule, int current, int dir) {
      int[] steps = amountSteps(rule);
      if (current <= 0) {
         return dir < 0 ? steps[steps.length - 1] : 0;
      }
      if (dir > 0) {
         for (int step : steps) {
            if (step > current) {
               return step;
            }
         }
         return 0;
      }
      for (int i = steps.length - 1; i >= 0; i--) {
         if (steps[i] < current) {
            return steps[i];
         }
      }
      return steps[0];
   }

   private void bumpAmount(int dir) {
      FilterList list = this.listFor(this.menuList);
      if (list == null || this.menuRule == null || !this.amountList(this.menuList)) {
         return;
      }
      list.setAmount(this.menuRule, stepAmount(this.menuRule, list.amount(this.menuRule), dir));
   }

   /** 格子角标：设了数量才有。 */
   private static String amountBadge(LoadoutRule rule) {
      int amount = rule == null ? 0 : rule.amount();
      return amount <= 0 ? null : String.valueOf(amount);
   }

   private String amountSummary(LoadoutRule rule, int amount) {
      if (amount <= 0) {
         return "No limit";
      }
      int max = new ItemStack(rule == null || rule.primary() == null ? Items.AIR : rule.primary().icon()).getMaxStackSize();
      if (max > 1 && amount >= max && amount % max == 0) {
         int stacks = amount / max;
         return stacks + (stacks == 1 ? " stack" : " stacks");
      }
      return amount + (amount == 1 ? " item" : " items");
   }

   /** 菜单里的点击：返回 true = 菜单接住了（点在菜单外也算，顺便把菜单收起）。 */
   private boolean clickMenu(int mouseX, int mouseY, int button) {
      if (!this.menuOpen()) {
         return false;
      }
      this.consumed = true;
      if (this.menuRect == null || !Widgets.inside(this.menuRect, mouseX, mouseY)) {
         this.closeMenu();
         return true;
      }
      if (button != 0) {
         return true;
      }
      for (Hit hit : this.menuHits) {
         if (Widgets.inside(hit.x(), hit.y(), hit.w(), hit.h(), mouseX, mouseY)) {
            hit.action().run();
            return true;
         }
      }
      return true;
   }

   private void drawMenu(int mouseX, int mouseY) {
      if (this.menuRule == null) {
         return;
      }
      if (!Widgets.animated()) {
         this.menuVis = this.menuClosing ? 0.0F : 1.0F;
      } else {
         float rate = this.frameDt * 1000.0F / (this.menuClosing ? MENU_CLOSE_MS : MENU_OPEN_MS);
         this.menuVis = this.menuClosing ? Math.max(0.0F, this.menuVis - rate) : Math.min(1.0F, this.menuVis + rate);
      }
      FilterList list = this.listFor(this.menuList);
      if (this.menuClosing && this.menuVis <= 0.0F || list == null || !this.menuClosing && !list.contains(this.menuRule)) {
         this.menuRule = null;
         this.menuClosing = false;
         this.menuRect = null;
         this.menuHits.clear();
         return;
      }

      float e = this.menuClosing ? this.menuVis * this.menuVis : 1.0F - (1.0F - this.menuVis) * (1.0F - this.menuVis) * (1.0F - this.menuVis);
      float h = this.menuHeight();
      float x = this.menuX;
      float y = this.menuY;
      this.menuRect = new float[]{x, y, MENU_W, h};
      this.menuHits.clear();
      if (this.menuClosing) {
         mouseX = -10000;
         mouseY = -10000;
      }

      float outer = DropdownStyle.alpha();
      float rise = (1.0F - e) * -4.0F;
      DropdownStyle.setAlpha(outer * e);
      GlStateManager.pushMatrix();
      GlStateManager.translate(0.0F, rise, 0.0F);
      try {
         DropdownStyle.round(x + 1.0F, y + 4.0F, MENU_W, h, 9.0F, DropdownStyle.black(36));
         DropdownStyle.round(x - 0.5F, y - 0.5F, MENU_W + 1.0F, h + 1.0F, 8.5F, DropdownStyle.white(14));
         DropdownStyle.round(x, y, MENU_W, h, 8.0F, DropdownStyle.panel());
         this.drawMenuBody(list, x, y, mouseX, mouseY, e);
      } finally {
         GlStateManager.popMatrix();
         DropdownStyle.setAlpha(outer);
      }
   }

   private void drawMenuBody(FilterList list, float x, float y, int mouseX, int mouseY, float e) {
      DropdownFont small = DropdownStyle.small();
      DropdownFont label = DropdownStyle.label();
      LoadoutRule rule = this.menuRule;
  // 菜单里的规则对象是打开时的那一份：数量 / 条件 / 开关改完要读回最新值，否则界面停在旧状态
      LoadoutRule fresh = list.ruleById(rule.id());
      if (fresh != null) {
         rule = fresh;
      }
      final LoadoutRule fr = rule;
      int list0 = this.menuList;
      Color tint = this.laneTint(list0);
      float ix = x + MENU_PAD;
      float iw = MENU_W - MENU_PAD * 2.0F;

      // 标题：图标 + 名字 + 所在名单（带颜色点）
      float hy = y + MENU_PAD;
      DropdownStyle.round(ix, hy + 2.0F, 20.0F, 20.0F, 5.0F, withAlpha(tint, 40.0F));
      if (e > 0.6F) {
         RenderUtil.renderItemStack(ruleIcon(rule), ix + 2.0F, hy + 4.0F, 1.0F);
      }
      float tx = ix + 26.0F;
      label.drawString(DropdownStyle.trim(label, rule.label(false), iw - 26.0F), tx, DropdownStyle.textY(label, hy + 8.0F), DropdownStyle.TEXT.getRGB());
      int index = list.rules().indexOf(rule);
      String kind = rule.size() == 1 ? "item" : rule.size() + " items";
      String where = this.listName(list0) + "  ·  " + kind + "  ·  #" + (index + 1);
      DropdownStyle.round(tx, hy + 17.5F - 1.5F, 3.0F, 3.0F, 1.5F, withAlpha(tint, 220.0F));
      small.drawString(DropdownStyle.trim(small, where, iw - 32.0F), tx + 6.0F, DropdownStyle.textY(small, hy + 17.5F), DropdownStyle.TEXT_FAINT.getRGB());
      float ry = y + MENU_PAD + MENU_HEAD;

      // 数量：[−] 512 [+]，下面一行灰字说明（几组）
      if (this.amountList(list0)) {
         int amount = list.amount(rule);
         float cy = ry + MENU_ROW / 2.0F;
         small.drawString("Take up to", ix + 2.0F, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_DIM.getRGB());
         float bs = 14.0F;
         String value = amount <= 0 ? "All" : String.valueOf(amount);
         float valueW = Math.max(26.0F, label.getStringWidth(value) + 6.0F);
         float plusX = ix + iw - bs;
         float valueX = plusX - valueW;
         float minusX = valueX - bs;
         this.menuStep(minusX, cy - bs / 2.0F, bs, -1, mouseX, mouseY);
         label.drawString(value, valueX + (valueW - label.getStringWidth(value)) / 2.0F, DropdownStyle.textY(label, cy),
            (amount <= 0 ? DropdownStyle.TEXT_DIM : Color.WHITE).getRGB());
         this.menuStep(plusX, cy - bs / 2.0F, bs, 1, mouseX, mouseY);
         String sum = this.amountSummary(rule, amount);
         float sw = small.getStringWidth(sum);
         // 说明字写在数字左边、标签右边的空档里，放不下就不写
         float free = minusX - 4.0F - (ix + 2.0F + small.getStringWidth("Take up to") + 6.0F);
         if (sw <= free) {
            small.drawString(sum, minusX - 4.0F - sw, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
         }
         ry += MENU_ROW;
      }

      // 条件：数量满的时候留哪几个（Auto / 最佳 / 等级 / 数量 / 耐久 / 槽位），点一下换下一个
      float ccy = ry + MENU_ROW / 2.0F;
      small.drawString("Keep by", ix + 2.0F, DropdownStyle.textY(small, ccy), DropdownStyle.TEXT_DIM.getRGB());
      this.menuPill(ix + iw - 46.0F, ccy - 6.5F, 46.0F, 13.0F, rule.condition().displayName(false), true,
         () -> list.setCondition(fr, fr.condition().next()), "mCond", mouseX, mouseY);
      ry += MENU_ROW;

      // 往这条规则里再加物品（可以搜原版物品 / 直接写 ID）
      this.menuRow(ix, ry, iw, "Add items…", DropdownStyle.TEXT_DIM, Widgets.accent(220), "mAdd", () -> {
         this.openPicker(fr);
         this.closeMenu();
      }, mouseX, mouseY);
      ry += MENU_ROW;

      // 启用开关
      boolean on = rule.enabled();
      this.menuRow(ix, ry, iw, on ? "Enabled" : "Disabled", on ? DropdownStyle.TEXT_DIM : DropdownStyle.TEXT_FAINT,
         on ? DANGER : Widgets.accent(220), "mOn", () -> list.setEnabled(fr, !fr.enabled()), mouseX, mouseY);
      if (!on) {
         small.drawString("off", ix + iw - 4.0F - small.getStringWidth("off"), DropdownStyle.textY(small, ry + MENU_ROW / 2.0F),
            DANGER.getRGB());
      }
      ry += MENU_ROW;

      // 优先级：列表顺序 = 匹配 / 拿取的先后
      if (this.menuHasPriority()) {
         float cy = ry + MENU_ROW / 2.0F;
         small.drawString("Priority", ix + 2.0F, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_DIM.getRGB());
         float pw = 30.0F;
         float downX = ix + iw - pw;
         float upX = downX - 3.0F - pw;
         this.menuPill(upX, cy - 6.5F, pw, 13.0F, "Up", index > 0, () -> list.move(fr, -1), "mUp", mouseX, mouseY);
         this.menuPill(downX, cy - 6.5F, pw, 13.0F, "Down", index < list.rules().size() - 1, () -> list.move(fr, 1), "mDown", mouseX, mouseY);
         ry += MENU_ROW;
      }

  // 合并过的一组：拆回每个物品一条规则（位置不变，第一项保留数量）
      if (fr.filters().size() > 1) {
         this.menuRow(ix, ry, iw, "Split group", DropdownStyle.TEXT_DIM, Widgets.accent(220), "mSplit", () -> {
            list.split(fr);
            this.closeMenu();
         }, mouseX, mouseY);
         ry += MENU_ROW;
      }

      // 分隔线 + 两个整行按钮
      ry += 2.0F;
      DropdownStyle.rect(ix, ry, iw, 1.0F, DropdownStyle.white(12).getRGB());
      ry += 2.0F;
      int other = this.oppositeId(list0);
      this.menuRow(ix, ry, iw, "Move to " + this.listName(other), DropdownStyle.TEXT_DIM, DropdownStyle.accent(), "mMove", () -> {
         for (ItemFilter part : fr.filters()) {
            this.addRule(other, part);
         }
         list.removeRule(fr);
         this.closeMenu();
      }, mouseX, mouseY);
      ry += MENU_ROW;
      this.menuRow(ix, ry, iw, "Remove", DANGER, DANGER, "mRemove", () -> {
         list.removeRule(fr);
         this.closeMenu();
      }, mouseX, mouseY);
   }

   private void menuStep(float x, float y, float size, int dir, int mouseX, int mouseY) {
      boolean over = Widgets.inside(x, y, size, size, mouseX, mouseY);
      float h = this.ease(dir < 0 ? "mMinus" : "mPlus", over);
      DropdownStyle.round(x, y, size, size, size / 2.0F, DropdownStyle.lerp(DropdownStyle.white(16), Widgets.accent(150), h));
      float c = x + size / 2.0F;
      float m = y + size / 2.0F;
      Color glyph = DropdownStyle.lerp(DropdownStyle.TEXT_DIM, Color.WHITE, h);
      DropdownStyle.round(c - 3.0F, m - 0.5F, 6.0F, 1.0F, 0.5F, glyph);
      if (dir > 0) {
         DropdownStyle.round(c - 0.5F, m - 3.0F, 1.0F, 6.0F, 0.5F, glyph);
      }
      this.menuHits.add(new Hit(x - 1.0F, y - 1.0F, size + 2.0F, size + 2.0F, -1, null, ItemStack.EMPTY, () -> this.bumpAmount(dir)));
      this.menuButtons[dir < 0 ? 0 : 1] = new float[]{x + size / 2.0F, y + size / 2.0F};
   }

   private void menuPill(float x, float y, float w, float h, String text, boolean enabled, Runnable action, String key, int mouseX, int mouseY) {
      if (key != null && enabled) {
         this.menuActions.put(key, action);
      }
      DropdownFont small = DropdownStyle.small();
      boolean over = enabled && Widgets.inside(x, y, w, h, mouseX, mouseY);
      float t = this.ease(key, over);
      Color bg = enabled ? DropdownStyle.lerp(DropdownStyle.white(14), Widgets.accent(140), t) : DropdownStyle.white(6);
      DropdownStyle.round(x, y, w, h, h / 2.0F, bg);
      Color fg = enabled ? DropdownStyle.lerp(DropdownStyle.TEXT_DIM, Color.WHITE, t) : DropdownStyle.TEXT_FAINT;
      small.drawString(text, x + (w - small.getStringWidth(text)) / 2.0F, DropdownStyle.textY(small, y + h / 2.0F), fg.getRGB());
      if (enabled) {
         this.menuHits.add(new Hit(x, y, w, h, -1, null, ItemStack.EMPTY, action));
      }
   }

   private void menuRow(float x, float y, float w, String text, Color idle, Color hot, String key, Runnable action, int mouseX, int mouseY) {
      if (key != null) {
         this.menuActions.put(key, action);
      }
      DropdownFont small = DropdownStyle.small();
      boolean over = Widgets.inside(x, y, w, MENU_ROW, mouseX, mouseY);
      float t = this.ease(key, over);
      if (t > 0.01F) {
         DropdownStyle.round(x, y + 1.0F, w, MENU_ROW - 2.0F, 5.0F, withAlpha(hot, 40.0F * t));
      }
      small.drawString(text, x + 4.0F, DropdownStyle.textY(small, y + MENU_ROW / 2.0F), DropdownStyle.lerp(idle, Color.WHITE, t * 0.6F).getRGB());
      this.menuHits.add(new Hit(x, y, w, MENU_ROW, -1, null, ItemStack.EMPTY, action));
   }

   /** 角标：右下角一个深色小胶囊 + 数字。 */
   private static void drawBadge(String text, float right, float bottom) {
      DropdownFont small = DropdownStyle.small();
      float tw = small.getStringWidth(text);
      float bh = 7.0F;
      float bw = Math.max(bh, tw + 3.0F);
      DropdownStyle.round(right - bw, bottom - bh, bw, bh, bh / 2.0F, DropdownStyle.black(170));
      small.drawString(text, right - bw + (bw - tw) / 2.0F, DropdownStyle.textY(small, bottom - bh / 2.0F), Color.WHITE.getRGB());
   }

  /** 拖着 In list 里的规则停在网格上：返回要放进去的位置（-1 = 不在网格上）。 */
   private int inListIndex(float mouseX, float mouseY) {
      if (this.inListGrid == null || this.inListRect == null || !Widgets.inside(this.inListRect, (int)mouseX, (int)mouseY)) {
         return -1;
      }
      float size = this.inListGrid[2];
      int cols = (int)this.inListGrid[3];
      int count = (int)this.inListGrid[4];
      if (cols <= 0 || count <= 0) {
         return -1;
      }
      int col = Math.max(0, Math.min(cols - 1, (int)Math.floor((mouseX - this.inListGrid[0]) / (size + GAP))));
      int row = Math.max(0, (int)Math.floor((mouseY - this.inListGrid[1]) / (size + GAP)));
      return Math.max(0, Math.min(count - 1, row * cols + col));
   }

  /** 拖着图标停在名单的第几个图标上：返回 {名单, 序号}，不在图标上返回 null。 */
   private int[] previewSlotAt(float mouseX, float mouseY) {
      Map<Integer, Integer> seen = new HashMap<>();
      for (Preview pv : this.previews()) {
         int i = seen.merge(pv.list(), 1, Integer::sum) - 1;
         if (Widgets.inside(pv.rect(), (int)mouseX, (int)mouseY)) {
            return new int[]{pv.list(), i};
         }
      }
      return null;
   }

  // ---------------------------------------------------------------- test hooks (-Pgametest=loadout)

  /** gametest：小窗名单里第 i 条规则格子的中心点。 */
   public float[] testListCell(int index) {
      int n = 0;
      for (Hit hit : this.hits) {
         if (hit.list() >= 0 && hit.filter() != null) {
            if (n++ == index) {
               return new float[]{hit.x() + hit.w() / 2.0F, hit.y() + hit.h() / 2.0F};
            }
         }
      }
      return new float[]{-1000.0F, -1000.0F};
   }

  /** gametest：ChestStealer 卡片上某条名单第 i 个图标的中心。 */
   public float[] testPreview(int list, int index) {
      int n = 0;
      for (Preview pv : this.previews()) {
         if (pv.list() == list && n++ == index) {
            return new float[]{pv.rect()[0] + pv.rect()[2] / 2.0F, pv.rect()[1] + pv.rect()[3] / 2.0F};
         }
      }
      return new float[]{-1000.0F, -1000.0F};
   }

  /** gametest：把 In list 里第 from 条规则拖到第 to 格（直接走 press → drag → release）。 */
   public boolean testDragRule(int from, int to) {
      List<Hit> cells = new ArrayList<>();
      for (Hit hit : this.hits) {
         if (hit.list() >= 0 && hit.filter() != null) {
            cells.add(hit);
         }
      }
      if (from < 0 || from >= cells.size() || this.inListGrid == null) {
         return false;
      }
      int cols = (int)this.inListGrid[3];
      int count = (int)this.inListGrid[4];
      if (cols <= 0 || to < 0 || to >= count) {
         return false;
      }
      float size = this.inListGrid[2];
      Hit hit = cells.get(from);
      int fx = (int)(hit.x() + hit.w() / 2.0F);
      int fy = (int)(hit.y() + hit.h() / 2.0F);
      int tx = (int)(this.inListGrid[0] + (to % cols) * (size + GAP) + size / 2.0F);
      int ty = (int)(this.inListGrid[1] + (to / cols) * (size + GAP) + size / 2.0F);
      this.mouseClicked(fx, fy, 0);
      this.dragging = true;
      this.mouseReleased(tx, ty, 0);
      return true;
   }

  /** gametest：右键菜单矩形（没开时为空数组）。 */
   public float[] testMenu() {
      return this.menuRect == null || !this.menuOpen() ? new float[0] : this.menuRect.clone();
   }

  /** gametest：菜单里 [−] / [+] 的中心。 */
   public float[] testMenuButton(int dir) {
      float[] p = this.menuButtons[dir < 0 ? 0 : 1];
      return p == null || !this.menuOpen() ? new float[]{-1000.0F, -1000.0F} : p.clone();
   }

  /** gametest：菜单里第 i 个可点的东西（按画的顺序）的中心。 */
   public float[] testMenuHit(int index) {
      if (!this.menuOpen() || index < 0 || index >= this.menuHits.size()) {
         return new float[]{-1000.0F, -1000.0F};
      }
      Hit hit = this.menuHits.get(index);
      return new float[]{hit.x() + hit.w() / 2.0F, hit.y() + hit.h() / 2.0F};
   }

   public int testMenuHitCount() {
      return this.menuOpen() ? this.menuHits.size() : 0;
   }

  /** gametest：直接执行菜单里某一行的动作（mSplit / mMove / mRemove …）。 */
   public boolean testMenuAction(String key) {
      Runnable action = this.menuActions.get(key);
      if (action == null) {
         return false;
      }
      action.run();
      return true;
   }

   public LoadoutRule testMenuRule() {
      return this.menuOpen() ? this.menuRule : null;
   }

  /** gametest：直接点第 index 个芯片（不依赖卡片是否滚到可见处）。 */
   public void testOpenChip(int index) {
      List<float[]> chips = this.laneRects();
      if (chips.isEmpty()) {
         return;
      }

      float[] r = chips.get(Math.max(0, Math.min(chips.size() - 1, index)));
      this.mouseClicked(Math.round(r[0] + r[2] / 2.0F), Math.round(r[1] + r[3] / 2.0F), 0);
   }

  /** 名单卡片的中心点（0 = Never take / Blacklist，1 = Take first / Whitelist）。 */
   public float[] testChip(int index) {
      List<float[]> chips = this.laneRects();
      if (chips.isEmpty()) {
         return new float[]{this.getX(), this.getY()};
      }

      float[] r = chips.get(Math.max(0, Math.min(chips.size() - 1, index)));
      return new float[]{r[0] + r[2] / 2.0F, r[1] + r[3] / 2.0F};
   }

   public int testHitCount() {
      return this.hits.size();
   }

  /** 小窗里第 i 个可点区域的中心点；需要先画过一帧（hits 在绘制时登记）。 */
   public float[] testHit(int index) {
      if (this.hits.isEmpty()) {
         return new float[]{-1000.0F, -1000.0F};
      }

      Hit hit = this.hits.get(Math.max(0, Math.min(this.hits.size() - 1, index)));
      return new float[]{hit.x() + hit.w() / 2.0F, hit.y() + hit.h() / 2.0F};
   }

  /** gametest：小窗里第一个完整露出来的物品格子（中心点）；没有时返回屏幕外坐标。 */
   public float[] testPickable() {
      for (Hit hit : this.hits) {
         if (hit.filter() != null && this.panel != null
            && hit.y() >= this.panel[1] + POP_TITLE_H && hit.y() + hit.h() <= this.panel[1] + this.panel[3]) {
            return new float[]{hit.x() + hit.w() / 2.0F, hit.y() + hit.h() / 2.0F};
         }
      }
      return new float[]{-1000.0F, -1000.0F};
   }

  /** gametest：定格进出场进度（&lt; 0 恢复）。 */
   public void testFreeze(float v) {
      this.testVis = v;
   }

  /** 小窗当前矩形（未打开时为空数组）。 */
   public float[] testPopup() {
      return this.panel == null ? new float[0] : this.panel.clone();
   }

  /** 小窗里某一类可点区域的名字，便于日志（首个 label 命中的项）。 */
   public String testHitLabel() {
      return this.popupTitle();
   }

  /** gametest：In list 末尾 "+" 格的中心。 */
   public float[] testAddCell() {
      for (Hit hit : this.hits) {
         if (hit.list() == this.active && hit.filter() == null && hit.rule() == null && hit.action() != null) {
            return new float[]{hit.x() + hit.w() / 2.0F, hit.y() + hit.h() / 2.0F};
         }
      }
      return new float[]{-1000.0F, -1000.0F};
   }

   public boolean testPickerOpen() {
      return this.pickerOpen;
   }

  /** gametest：把鼠标"悬停"到第 index 个搜索结果上（只影响 tooltip，不动真实光标）。 */
   public void testHoverResult(int index) {
      float[] p = this.testPickerResult(index);
      this.testHoverPoint = p[0] < 0.0F ? null : p;
   }

   public void testClearHover() {
      this.testHoverPoint = null;
   }

   public String testTooltipText() {
      return this.testTooltipText;
   }

   public boolean testMergeFly() {
      return !this.mergeFlyIcon.isEmpty();
   }

   public String testDragDebug() {
      StringBuilder sb = new StringBuilder();
      int cells = 0;
      for (Hit hit : this.hits) {
         sb.append(hit.list()).append(':').append(hit.filter() == null ? "null" : hit.filter().key())
            .append('@').append(Math.round(hit.y())).append(' ');
         if (hit.list() >= 0 && hit.filter() != null) {
            cells++;
         }
      }
      return "cells=" + cells + " hits=" + this.hits.size() + " grid=" + java.util.Arrays.toString(this.inListGrid)
         + " open=" + this.popupOpen() + " picker=" + this.pickerOpen + " keys=" + sb;
   }

   public String testPulseRule() {
      return this.pulseRule;
   }

  /** gametest：把某名单第 index 条规则的预览图标拖到当前打开名单的第一条规则上（跨名单合并）。 */
   public boolean testMergeDrag(int fromList, int index) {
      Preview source = null;
      int n = 0;
      for (Preview pv : this.previews()) {
         if (pv.list() == fromList && n++ == index) {
            source = pv;
            break;
         }
      }
      Hit target = null;
      for (Hit hit : this.hits) {
         if (hit.list() == this.active && hit.rule() != null) {
            target = hit;
            break;
         }
      }
      if (source == null || target == null) {
         return false;
      }
      float[] r = source.rect();
      int fx = (int)(r[0] + r[2] / 2.0F);
      int fy = (int)(r[1] + r[3] / 2.0F);
      this.mouseClicked(fx, fy, 0);
      this.dragging = true;
      this.mouseReleased((int)(target.x() + target.w() / 2.0F), (int)(target.y() + target.h() / 2.0F), 0);
      return true;
   }

  /** gametest：搜索里第 i 个结果的中心。 */
   public float[] testPickerResult(int index) {
      int n = 0;
      for (Hit hit : this.hits) {
         if (this.pickerOpen && hit.filter() != null && hit.list() < 0) {
            if (n++ == index) {
               return new float[]{hit.x() + hit.w() / 2.0F, hit.y() + hit.h() / 2.0F};
            }
         }
      }
      return new float[]{-1000.0F, -1000.0F};
   }

  /** gametest：像真实键盘一样往搜索框里打字。 */
   public void testType(String text) {
      if (!this.pickerOpen || text == null) {
         return;
      }
      typing = this;
      for (int i = 0; i < text.length(); i++) {
         this.keyTyped(text.charAt(i), 0);
      }
   }

  /** Returns true when the click was inside the picker (consumed). */
   private boolean clickPopup(int mouseX, int mouseY) {
      if (!this.popupOpen() || this.panel == null) {
         return false;
      }
      if (!Widgets.inside(this.panel, mouseX, mouseY)) {
         return false;
      }
      this.consumed = true;
      for (Hit hit : this.hits) {
         if (Widgets.inside(hit.x(), hit.y(), hit.w(), hit.h(), mouseX, mouseY)) {
            this.press(hit.action(), hit.list(), hit.filter(), hit.rule(), hit.icon(), new float[]{hit.x(), hit.y(), hit.w(), hit.h()}, mouseX, mouseY);
            return true;
         }
      }
      return true;
   }
}
