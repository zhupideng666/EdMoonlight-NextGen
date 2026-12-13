package wtf.moonlight.gui.click.dropdown.modules;



import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownSpring;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.component.Settings;
import wtf.moonlight.gui.click.dropdown.modules.preview.PreviewCard;
import wtf.moonlight.gui.click.dropdown.component.impl.BooleanComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.ColorPickerComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.CatalogComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.LabelComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.MessageListComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.ModeComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.MultiBooleanComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.SliderComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.StringComponent;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 一个模块在右栏里的设置视图（按模块缓存，切回来时滚动位置、展开状态、颜色选择器状态都保留）。
 * Brisk registerGroup 的显式分组优先；其他模块设置多时（Group Settings 打开且可见项 ≥ 7）按类型分组成
 * 可折叠卡片：Modes / Toggles / Values / Colors / Text，组内保持模块里声明的顺序；设置少时只有一张不带标题的卡片。
 *
 * 调参辅助（设置多的模块尤其需要）：
 * - 灵动岛搜索同时匹配设置名：命中设置时只显示一张 Matches 卡，里面是所有匹配的可见设置；
 * - 有两个以上分组时，卡片上方固定分组跳转栏（胶囊按宽度自动换行，全部分组都显示）：点胶囊展开并滚到该组，当前所在组高亮；Ctrl+↑/↓ 切到上一组 / 下一组；
 * - 右键改过的设置行还原为默认值（不画常驻标记，悬停时标题栏副标题给淡色提示）；
 * - 右键分组标题：只展开这一组；它已经是唯一展开的组时，再右键展开全部；
 * - 悬停在滑条上按住 Shift 或 Ctrl 滚轮按步长微调（两个都按 ×10），点数值直接输入。
 */
final class SettingsView {
   static final float SECTION_GAP = 4.0F;
   static final float SECTION_HEADER_H = 16.0F;
   static final float CARD_PAD = 3.0F;
   private static final int GROUP_THRESHOLD = 7;
   private static final String[] GROUPS = {"Modes", "Toggles", "Values", "Colors", "Text"};
  /** 分组折叠状态（键 = 模块名|组名）：切模块、重开 ClickGUI 都保持；没记录时全展开。 */
   private static final Map<String, Boolean> GROUP_OPEN = new HashMap<>();

   final Module module;
   final List<Component> components = new ArrayList<>();
   private final List<Section> groups = new ArrayList<>();
   private final List<Section> declaredGroups = new ArrayList<>();
   private final Section flat = new Section(null);
  /** 搜索命中设置时的唯一卡片（每次 sections() 重建内容）。 */
   private final Section matches = new Section("Matches");
  /** 组件 → 它的设置值（还原默认值、改动标记、搜索用）。 */
   private final Map<Component, Value> valueOf = new IdentityHashMap<>();
  /** 上一帧实际画出来的组件（滚轮微调按它们的位置找悬停项）。 */
   private final List<Component> drawn = new ArrayList<>();
  /** 灵动岛搜索词（已小写、去空格）；空 = 不过滤。由 SettingsPane 每帧设置。 */
   String filter = "";
  /** 上一帧鼠标下的已改动设置（标题栏提示"右键还原"）。 */
   Value hoveredChanged;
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
  // 分组标题（LabelValue）不是可调项，计数时跳过
            if (c.isVisible() && !(c instanceof LabelComponent)) {
               n++;
            }
         }

         return n;
      }
   }

  /** 建立时模块的设置数量（变了就重建）。 */
   final int valueCount;

  /** 折叠状态的记忆键：模块名 + 分组标题。 */
   private String groupKey(String title) {
      return this.module.getName() + '|' + title;
   }

  /** 记下某个组当前的折叠意图（点击标题、右键 solo 之后调用）。 */
   private void remember(Section section) {
      if (section.title != null) {
         GROUP_OPEN.put(this.groupKey(section.title), section.open.getTarget() > 0.5F);
      }
   }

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
         this.valueOf.put(c, value);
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

  // 分组只做归类，不藏设置：默认全部展开；只有用户自己收起过的组才恢复为收起。
      for (Section section : this.declaredGroups) {
         Boolean saved = section.title == null ? null : GROUP_OPEN.get(this.groupKey(section.title));
         if (saved != null && !saved) {
            section.open.setTarget(false);
            section.open.reset(0.0F);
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

  /** 模块标题栏的 "N settings"：只数真正可调的项，分组标题不算。 */
   int visibleCount() {
      int n = 0;
      for (Component c : this.flat.items) {
         if (c.isVisible() && !(c instanceof LabelComponent)) {
            n++;
         }
      }

      return n;
   }

  /** 当前要显示的分组（空组不显示）。Brisk 的显式分组不能再按控件类型拆开。 */
   List<Section> sections() {
      List<Section> out = new ArrayList<>();
      if (!this.filter.isEmpty()) {
  // 搜索词命中了设置名：只列出命中的可见设置；只命中模块名时照常显示全部设置
         this.matches.items.clear();
         for (Component c : this.flat.items) {
            Value v = this.valueOf.get(c);
            if (v != null && !(c instanceof LabelComponent) && DropdownGUI.settingMatches(v, this.filter)) {
               this.matches.items.add(c);
            }
         }

         if (this.matches.visibleCount() > 0) {
            this.matches.open.setTarget(true);
            out.add(this.matches);
            return out;
         }
      }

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
      this.drawn.clear();
      this.hoveredChanged = null;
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
         String count = String.valueOf(s.visibleCount());
         float chevronX = x + w - 9.0F;
         float countX = chevronX - 7.0F - small.getStringWidth(count);
         small.drawString(DropdownStyle.trim(small, s.title.toUpperCase(), countX - 6.0F - (x + 8.0F)), x + 8.0F, DropdownStyle.textY(small, cy),
            (overHeader ? DropdownStyle.TEXT_DIM : DropdownStyle.TEXT_FAINT).getRGB());
         small.drawString(count, countX, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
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
               this.drawn.add(c);
  // 不画常驻标记；只记下鼠标下的已改动设置，标题栏副标题给一行淡色的"右键还原"提示
               Value v = this.valueOf.get(c);
               if (hover && v != null && resettable(c) && !v.isDefault()
                  && DropdownStyle.hovered(c.getX(), cy, c.getWidth(), resetZone(c, h), mx, my)) {
                  this.hoveredChanged = v;
               }
            }

            cy += h;
         }
      } finally {
         RenderUtil.stopGlScissor();
      }
   }

  // ---------------------------------------------------------------- 分组跳转栏

   private static final float NAV_CHIP_H = 13.0F;
   private static final float NAV_GAP = 3.0F;
  /** 跳转栏与下方卡片的间距。 */
   private static final float NAV_BOTTOM = 5.0F;
   private static final float NAV_PAD_X = 5.0F;
  /** 上一帧的当前组（Ctrl+↑/↓ 从它出发）。 */
   private Section navActive;
  /** 点了跳转后等目标组展开完成：展开过程中内容变高，期间每帧把滚动目标重新对准它。 */
   private Section pendingJump;
  /**
  * 最近一次点胶囊 / Ctrl+↑↓ 选中的组：在用户自己滚动之前一直算"当前组"。
  * 最后几组的标题滚不到顶，滚到底后按位置推算只会得到最后一组，倒数第二组等就再也选不中了。
  */
   private Section pinned;

  /** 跳转栏里的分组：只要有两个以上带标题的组就显示（显式分组和按类型自动分组都算）；搜索结果视图不显示。 */
   private List<Section> navSections() {
      List<Section> out = new ArrayList<>();
      for (Section s : this.sections()) {
         if (s.title != null && s != this.matches) {
            out.add(s);
         }
      }

      return out.size() >= 2 ? out : List.of();
   }

  /** 胶囊按宽度自动换行，所有分组都放得下；每个元素为 {x, y, w, h}。 */
   private static List<float[]> navLayout(List<Section> nav, float x, float y, float w) {
      DropdownFont font = DropdownStyle.small();
      List<float[]> rects = new ArrayList<>(nav.size());
      float cx = x;
      float cy = y;
      for (Section s : nav) {
         float cw = Math.min(font.getStringWidth(s.title) + NAV_PAD_X * 2.0F, w);
         if (cx > x && cx + cw > x + w) {
            cx = x;
            cy += NAV_CHIP_H + NAV_GAP;
         }

         rects.add(new float[]{cx, cy, cw, NAV_CHIP_H});
         cx += cw + NAV_GAP;
      }

      return rects;
   }

  /** 跳转栏总高度（含与卡片的间距）；宽度变窄时自动多换几行。没有跳转栏为 0。 */
   float navHeight(float w) {
      List<Section> nav = this.navSections();
      if (nav.isEmpty()) {
         return 0.0F;
      }

      List<float[]> rects = navLayout(nav, 0.0F, 0.0F, w);
      float[] last = rects.get(rects.size() - 1);
      return last[1] + last[3] + NAV_BOTTOM;
   }

  /** 当前组：刚跳转选中的组优先；否则 = 顶部已经滚过它标题的最后一组，滚到底时取最后一组。 */
   private Section activeSection(List<Section> nav, float maxScroll) {
      if (this.pinned != null && nav.contains(this.pinned)) {
         return this.pinned;
      }

      if (maxScroll > 0.5F && this.scroll >= maxScroll - 1.0F) {
         return nav.get(nav.size() - 1);
      }

      Section active = nav.get(0);
      for (Section s : nav) {
         if (s.y <= this.scroll + 2.0F) {
            active = s;
         }
      }

      return active;
   }

  /**
  * 每帧布局后调用：跳转中的组还在展开时持续对准它的标题。
  * 目标按 maxScroll 夹住：最后几组的标题滚不到顶，否则永远"没到位"，每帧都把滚动拉回去，滚轮就滚不上去了。
  */
   void followJump(float maxScroll) {
      Section s = this.pendingJump;
      if (s == null) {
         return;
      }

      this.scrollTarget = Math.max(0.0F, Math.min(maxScroll, s.y));
      if (!Widgets.animated() || s.open.get() > 0.98F && Math.abs(this.scroll - this.scrollTarget) < 1.0F) {
         this.pendingJump = null;
      }
   }

  /** 用户自己滚动：放弃还没完成的跳转，不再抢滚动位置；当前组改回按滚动位置推算。 */
   void cancelJump() {
      this.pendingJump = null;
      this.pinned = null;
   }

  /** 跳到某组：展开它（记住），滚到它的标题。 */
   private void jumpTo(Section s) {
      s.open.setTarget(true);
      this.remember(s);
      this.pendingJump = s;
      this.pinned = s;
      this.scrollTarget = s.y;
      this.blurInputs();
   }

  /**
  * 文字纵坐标对齐物理像素。字体用 GL_NEAREST 采样，落在半像素上时字形会丢一行像素（g、y、p 的下伸部最明显）。
  * 面板的纵向动画平移（drawOffsetY）也要算进去。
  */
   private static float pixelY(float y) {
      float ps = DropdownGUI.currentPixelScale();
      if (ps <= 0.0F) {
         return y;
      }

      float off = DropdownGUI.currentOffsetY();
      return Math.round((y + off) * ps) / ps - off;
   }

  /** 画跳转栏：自动换行的胶囊，当前组高亮。 */
   void drawNav(float x, float y, float w, float maxScroll, int mx, int my, boolean hover) {
      List<Section> nav = this.navSections();
      if (nav.isEmpty()) {
         return;
      }

      Section active = this.activeSection(nav, maxScroll);
      this.navActive = active;
      DropdownFont font = DropdownStyle.small();
      List<float[]> rects = navLayout(nav, x, y, w);
      for (int i = 0; i < nav.size(); i++) {
         Section s = nav.get(i);
         float[] r = rects.get(i);
  // the pane's hover clip is not set yet while the nav is drawn; hover already limits it to this column
         boolean over = hover && Widgets.inside(r[0], r[1], r[2], r[3], mx, my);
         boolean on = s == active;
         DropdownStyle.round(r[0], r[1], r[2], r[3], r[3] / 2.0F, on ? Widgets.accent(52) : DropdownStyle.white(over ? 20 : 9));
         String shown = DropdownStyle.trim(font, s.title, r[2] - NAV_PAD_X * 2.0F + 1.0F);
         float tx = r[0] + (r[2] - font.getStringWidth(shown)) / 2.0F;
         font.drawString(shown, tx, pixelY(DropdownStyle.textY(font, r[1] + r[3] / 2.0F)),
            (on || over ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
      }
   }

  /** 点跳转栏：返回是否点中了某个分组。 */
   boolean navClicked(float x, float y, float w, int mx, int my, int button) {
      List<Section> nav = this.navSections();
      if (nav.isEmpty() || button != 0) {
         return false;
      }

      List<float[]> rects = navLayout(nav, x, y, w);
      for (int i = 0; i < nav.size(); i++) {
         float[] r = rects.get(i);
         if (Widgets.inside(r[0], r[1], r[2], r[3], mx, my)) {
            this.jumpTo(nav.get(i));
            return true;
         }
      }

      return false;
   }

  /** 键盘切组：dir = 1 下一组，-1 上一组。返回是否有跳转栏可用。 */
   boolean jumpRelative(int dir) {
      List<Section> nav = this.navSections();
      if (nav.isEmpty()) {
         return false;
      }

      int i = this.navActive == null ? 0 : Math.max(0, nav.indexOf(this.navActive));
      this.jumpTo(nav.get(Math.max(0, Math.min(nav.size() - 1, i + dir))));
      return true;
   }

  /** 点击：先看分组标题（折叠），再转发给落在可见区域内的组件；其余组件只失去输入焦点。 */
   void mouseClicked(float x, float top, float w, float clipTop, float clipBottom, int mx, int my, int button) {
      boolean inView = my >= clipTop && my <= clipBottom;
  // 有按键按钮在等键：这一下归它（键盘 / 鼠标键直接成为绑定），别让滑条、分组标题跟着动
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent key && key.isListening()) {
            key.mouseClicked(mx, my, button);
            return;
         }
      }

      if (inView && this.preview != null && this.preview.mouseClicked(mx, my, button)) {
         return;
      }

      List<Section> sections = this.sections();
      for (Section s : sections) {
         float y = top + s.y;
         if (s.title != null && inView && Widgets.inside(x, y, w, SECTION_HEADER_H, mx, my)) {
            if (button == 0) {
               s.open.setTarget(s.open.getTarget() < 0.5F);
               this.remember(s);
            } else if (button == 1) {
               this.solo(sections, s);
               for (Section other : sections) {
                  this.remember(other);
               }
            }

            this.blurInputs();
            return;
         }
      }

      if (inView && button == 1 && this.resetAt(sections, top, clipTop, clipBottom, mx, my)) {
         return;
      }

      wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent picker = this.loadoutPopup();
      if (picker != null) {
         picker.beginClick();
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
      if (picker != null) {
         picker.endClick();
      }
   }

  /** 右键分组标题：只展开这一组；它已经是唯一展开的组时展开全部。 */
   private void solo(List<Section> sections, Section target) {
      boolean onlyThis = target.open.getTarget() > 0.5F;
      for (Section s : sections) {
         if (s != target && s.title != null && s.open.getTarget() > 0.5F) {
            onlyThis = false;
            break;
         }
      }

      for (Section s : sections) {
         if (s.title != null) {
            s.open.setTarget(onlyThis || s == target);
         }
      }
   }

  /** 右键可还原的组件：有输入框 / 自己处理右键的组件除外。 */
   private static boolean resettable(Component c) {
      return !(c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent
         || c instanceof LabelComponent || c instanceof CatalogComponent || c instanceof MessageListComponent
         || c instanceof wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent
         || c instanceof wtf.moonlight.gui.click.dropdown.component.impl.ButtonComponent);
   }

  /** 右键还原的命中高度：取色器展开后下面是色盘，只认标题那一行。 */
   private static float resetZone(Component c, float h) {
      return c instanceof ColorPickerComponent ? Math.min(h, DropdownStyle.SET_ROW_H + 2.0F) : h;
   }

  /** 右键设置行：还原默认值。返回是否命中了某一行。 */
   private boolean resetAt(List<Section> sections, float top, float clipTop, float clipBottom, int mx, int my) {
      for (Section s : sections) {
         float y = top + s.y;
         float bodyY = y + (s.title == null ? 0.0F : SECTION_HEADER_H);
         if (my < Math.max(bodyY, clipTop) || my > Math.min(clipBottom, y + s.h) || s.title != null && s.open.get() <= 0.7F) {
            continue;
         }

         for (Component c : s.items) {
            if (!c.isVisible() || !resettable(c)) {
               continue;
            }

            float h = c.getHeight();
            if (Widgets.inside(c.getX(), c.getY(), c.getWidth(), resetZone(c, h), mx, my)) {
               Value v = this.valueOf.get(c);
               if (v != null && !v.isDefault()) {
                  v.reset();
                  this.blurInputs();
                  return true;
               }

               return false;
            }
         }
      }

      return false;
   }

  /** 滚轮：悬停在滑条上且按住 Shift / Ctrl 时按步长微调。返回是否消费了这次滚动。 */
   boolean wheel(int mx, int my, int direction) {
      Minecraft mc = Minecraft.getInstance();
      boolean shift = mc.hasShiftDown();
      boolean ctrl = mc.hasControlDown();
      if (!shift && !ctrl) {
         return false;
      }

      for (Component c : this.drawn) {
         if (c instanceof SliderComponent slider && c.isVisible() && Widgets.inside(c.getX(), c.getY(), c.getWidth(), c.getHeight(), mx, my)) {
            slider.nudge(direction * (shift && ctrl ? 10 : 1));
            return true;
         }
      }

      return false;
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
      if (this.loadoutOpen()) {
         return true;
      }
      for (Component c : this.components) {
         if (c instanceof StringComponent s && s.isInputting()) {
            return true;
         }

         if (c instanceof SliderComponent s && s.isEditing()) {
            return true;
         }

         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent k && k.isListening()) {
            return true;
         }
      }

      return MessageListComponent.isTyping() || CatalogComponent.isTyping()
         || wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent.isTyping();
   }

  /** 有按键按钮正在等键（标题栏据此换提示文字）。 */
   boolean isBinding() {
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent k && k.isListening()) {
            return true;
         }
      }

      return false;
   }

   void blurInputs() {
      this.components.forEach(SettingsView::blur);
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout && loadout.overlayOpen()) {
            loadout.dismiss();
         }
      }
   }

  /** Loadout 小窗要求的额外底部留白（开着时才有）。 */
   float loadoutReserve() {
      float pad = 0.0F;
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout) {
            pad = Math.max(pad, loadout.reserve());
         }
      }
      return pad;
   }

  /** Loadout 小窗打开时为了腾出空间要求设置栏多滚的距离（一次性取走）。 */
   float takeLoadoutScroll(float clipTop, float clipBottom) {
      float d = 0.0F;
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout) {
            loadout.setClip(clipTop, clipBottom);
            d += loadout.takeScrollRequest();
         }
      }
      return d;
   }

  /** 有 Loadout 小窗打开：背景滚动 / Esc 都先归它（收回动画期间已算关闭，点击不再被吃）。 */
   boolean loadoutOpen() {
      return this.loadoutPopup() != null;
   }

  /** 滚轮：小窗打开时归它翻内容。 */
   void scrollLoadout(int mx, int my, int direction) {
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout
            && loadout.overlayOpen() && loadout.wheel(mx, my, direction)) {
            return;
         }
      }
   }

  /** 小窗还占着画面（含收回动画）：弹窗层据此决定这一帧要不要画。 */
   boolean loadoutVisible() {
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout && loadout.popupAnimating()) {
            return true;
         }
      }
      return false;
   }

   wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadoutPopup() {
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout && loadout.overlayOpen()) {
            return loadout;
         }
      }
      return null;
   }

  /** 点击落在任何一个小窗上：说明这次点击不该再传给后面的行。 */
   boolean popupConsumed(int mx, int my) {
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout && loadout.popupContains(mx, my)) {
            return true;
         }
      }
      return false;
   }

  /** gametest：直接把设置栏滚到底（卡片在最下面时点击才落得到）。 */
   void testScrollToEnd() {
      this.scrollTarget = 1.0E6F;
      this.scroll = 1.0E6F;
   }

  /** gametest：滚到并展开命名分组（分组标题）；返回是否找到，没找到时滚动位置不动。 */
   boolean testJumpToGroup(String title) {
      for (Section section : this.sections()) {
         if (section.title != null && section.title.equalsIgnoreCase(title)) {
            this.jumpTo(section);
            return true;
         }
      }
      return false;
   }

  /** gametest：这一栏里的 Loadout 卡片。 */
   wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout() {
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout) {
            return loadout;
         }
      }
      return null;
   }

  /** 把点击直接给小窗（它可能超出正文的可点区域）。 */
   boolean clickPopup(int mx, int my, int button) {
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout && loadout.popupContains(mx, my)) {
            loadout.mouseClicked(mx, my, button);
            return true;
         }
      }
      return false;
   }

  /** 弹窗层：在栏目的 scissor 之外画，所以不会被裁掉。 */
   void drawOverlay(int mx, int my) {
      for (Component c : this.components) {
         if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent loadout) {
            loadout.drawPopup(mx, my);
         }
      }
   }

   private static void blur(Component c) {
      if (c instanceof StringComponent s) {
         s.blur();
      } else if (c instanceof SliderComponent s) {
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
