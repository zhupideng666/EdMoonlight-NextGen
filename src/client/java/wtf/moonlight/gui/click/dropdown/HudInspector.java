package wtf.moonlight.gui.click.dropdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.component.Settings;
import wtf.moonlight.gui.click.dropdown.component.impl.ColorPickerComponent;
import wtf.moonlight.gui.click.dropdown.component.impl.StringComponent;
import wtf.moonlight.gui.hud.HudItem;
import wtf.moonlight.gui.hud.HudManager;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.util.render.RenderUtil;
import static wtf.moonlight.util.render.animations.Ease.easeOutBack;

/**
 * 选中 HUD 的设置卡片：与模块页三栏同样的卡片，停靠在被选中元素的旁边（右侧优先，放不下换左侧 / 上下），
 * 选中时从元素那一侧弹出；拖动元素时卡片原地不动，松开后滑到新位置。灵动岛不再参与。
 */
public final class HudInspector {
   private static final float W = 196.0F;
   private static final float PAD = 8.0F;
   private static final float HEADER_H = 34.0F;
   private static final float ACTIONS_H = 20.0F;
  /** 设置卡片的内边距（与模块页右栏的卡片一致）。 */
   private static final float CARD_PAD = 3.0F;
  /** 卡片与元素之间的间距。 */
   private static final float GAP = 10.0F;
   private final Minecraft mc = Minecraft.getInstance();
   private final HudEditor editor;
   private final Map<String, List<Component>> components = new HashMap<>();
   private final Map<String, List<Value>> componentValues = new HashMap<>();
   private final DropdownSpring knob = new DropdownSpring(22.0F, 0.8F, true);
   private String shownId;
   private long shownAt;
   private float scroll;
   private float scrollTarget;
  /** 本帧卡片在虚拟坐标里的位置 {x, y, w, h}（命中用）。 */
   private float[] rect;
   private float cardX;
   private float cardY;
  /** 卡片停靠位置（动画中）与当前高度。 */
   private float[] dock;
   private float cardH;
  /** 拖动元素时卡片收起：当前是否收起、状态切换的时刻、收起时朝向元素的方向（收起途中元素会动，方向固定在开始那一刻）。 */
   private boolean hidden;
   private long hiddenAt;
  /** 取消选中后卡片还要播完收起动画：期间继续画最后一个选中的元素。 */
   private HudItem lastItem;
   private boolean closing;
  /** 收起时圆收回的那一点（收起途中元素会动，固定在开始那一刻）。 */
   private float[] hideAnchor = {0.0F, 0.0F};
  /** 收起时卡片相对元素左上角的位置（虚拟坐标）：拖动中卡片跟着元素走。null = 元素没有区域，原地收起。 */
   private float[] followOffset;
  /** 开始收起时卡片已展开的程度（还没完全出现就开始拖时，从当时的程度往回收，不跳）。 */
   private float hideFrom = 1.0F;
  /** 展开 / 收起时长：收起比展开略快。 */
   private static final float SHOW_MS = 340.0F;
   private static final float HIDE_MS = 260.0F;

   HudInspector(HudEditor editor) {
      this.editor = editor;
   }

   private HudItem selected() {
      return this.editor.selectedId == null ? null : HudManager.get().find(this.editor.selectedId);
   }

   String id() {
      return this.editor.selectedId;
   }

   private List<Component> componentsFor(HudItem item) {
      List<Value> values = item.settings();
      List<Value> cached = this.componentValues.get(item.id());
      boolean same = cached != null && cached.size() == values.size();
      for (int i = 0; same && i < values.size(); i++) {
         same = cached.get(i) == values.get(i);
      }

      if (!same) {
         List<Component> list = new ArrayList<>();
         for (Value v : values) {
            Component c = Settings.componentFor(v);
            if (c != null) {
               list.add(c);
            }
         }

         this.components.put(item.id(), list);
         this.componentValues.put(item.id(), new ArrayList<>(values));
      }

      return this.components.get(item.id());
   }

   private float compW() {
      return W - PAD * 2.0F - CARD_PAD * 2.0F;
   }

   private float compX(float cardX) {
      return cardX + PAD + CARD_PAD;
   }

  /**
  * 内容高度。target=true 时用组件的最终高度（颜色选择器展开到一半也按展开完算）：
  * 岛的尺寸用它，岛的弹簧只朝一个固定目标运动一次，不会每帧追着组件自己的展开动画跑。
  */
   private float contentHeight(HudItem item, boolean target) {
      float h = this.componentsHeight(item, target);
      return (h > 0.0F ? h + CARD_PAD * 2.0F : 0.0F) + (item.custom() ? ACTIONS_H : 0.0F) + PAD;
   }

   private float componentsHeight(HudItem item, boolean target) {
      float h = 0.0F;
      for (Component c : this.componentsFor(item)) {
         if (c.isVisible()) {
            c.setWidth(this.compW());
            h += target && c instanceof ColorPickerComponent picker ? picker.getTargetHeight() : c.getHeight();
         }
      }

      return h;
   }

   private float contentHeight(HudItem item) {
      return this.contentHeight(item, false);
   }

  /** 虚拟坐标 → HUD 坐标 的比例。 */
   private float k(DropdownGUI gui) {
      return gui.getPixelScale() / new ScaledResolution(this.mc).getScaleFactor();
   }

   private float maxBodyH(DropdownGUI gui) {
      return gui.getVirtualHeight() * 0.62F - HEADER_H;
   }

  // ---------------------------------------------------------------- 绘制

  /**
  * 卡片停靠位置（虚拟坐标 {x, y}）：优先放在元素右侧，放不下放左侧，再不行放在元素下方 / 上方；
  * 竖直方向与元素顶边对齐并限制在内容区内。没有区域的元素（岛、计分板等固定元素）停在屏幕右上。
  */
   private float[] dockTarget(DropdownGUI gui, HudItem item, float cardH) {
      float k = this.k(gui);
      float vw = gui.getVirtualWidth();
      float top = gui.panelTop();
      float bottom = gui.getBodyLimitY();
      float margin = DropdownStyle.MARGIN;
      float[] b = item.bounds();
      if (b == null || !item.movable()) {
         return new float[]{vw - margin - W, top};
      }

      float bx = (b[0] - 2.0F) / k;
      float by = (b[1] - 2.0F) / k;
      float bw = (b[2] + 4.0F) / k;
      float bh = (b[3] + 4.0F) / k;
      float x;
      float y;
      if (bx + bw + GAP + W <= vw - margin) {
         x = bx + bw + GAP;
         y = by;
      } else if (bx - GAP - W >= margin) {
         x = bx - GAP - W;
         y = by;
      } else {
  // 元素很宽：放在它下方（下方放不下就放上方），水平对齐元素中心
         x = bx + bw / 2.0F - W / 2.0F;
         y = by + bh + GAP + cardH <= bottom ? by + bh + GAP : by - GAP - cardH;
      }

      x = Math.max(margin, Math.min(vw - margin - W, x));
      y = Math.max(top, Math.min(bottom - cardH, y));
      return new float[]{x, y};
   }

  /** 卡片当前的展开程度 0..1（出现 / 收起动画中的值）。 */
   private float progress(long now, boolean animate) {
      if (!animate) {
         return this.hidden ? 0.0F : 1.0F;
      }

      if (this.hidden) {
         return this.hideFrom * (1.0F - Math.min(1.0F, (now - this.hiddenAt) / HIDE_MS));
      }

      return Math.min(1.0F, (now - this.shownAt) / SHOW_MS);
   }

  /** 开始收起（拖动元素 / 取消选中），从当前展开程度往回收。 */
   private void startHide(DropdownGUI gui, HudItem item, long now, boolean animate) {
      this.hideFrom = this.progress(now, animate);
      this.hiddenAt = now;
      this.followOffset = null;
      if (this.dock == null) {
         this.hideAnchor = new float[]{0.0F, 0.0F};
      } else {
  // 收回原点固定为开始收起时“离元素最近的那一点”，记成相对卡片的位置；卡片相对元素的位置也记下来，之后跟着元素走
         float[] near = this.anchor(gui, item.bounds(), this.dock[0], this.dock[1], this.cardH);
         this.hideAnchor = new float[]{near[0] - this.dock[0], near[1] - this.dock[1]};
         float[] eb = item.bounds();
         if (eb != null) {
            float k = this.k(gui);
            this.followOffset = new float[]{this.dock[0] - eb[0] / k, this.dock[1] - eb[1] / k};
         }
      }

      this.hidden = true;
   }

   void draw(DropdownGUI gui, int mx, int my, float alpha, boolean interactive) {
      boolean animate = DropdownStyle.setting().dropdownAnimations.get();
      long now = System.currentTimeMillis();
      HudItem item = this.selected();
      if (item == null) {
  // 点空白 / Esc / 删除 取消了选中：不直接消失，用最后一个元素播完收起动画
         if (this.lastItem == null || this.dock == null) {
            this.rect = null;
            this.shownId = null;
            return;
         }

         if (!this.closing) {
            this.closing = true;
            if (!this.hidden) {
               this.startHide(gui, this.lastItem, now, animate);
            }
         }

         item = this.lastItem;
         if (this.progress(now, animate) <= 0.001F) {
            this.lastItem = null;
            this.closing = false;
            this.hidden = false;
            this.shownId = null;
            this.rect = null;
            return;
         }
      } else if (this.closing) {
  // 收起途中又选中了：同一个元素就从当前程度接着展开，换了元素按新元素出现
         float f = this.progress(now, animate);
         this.closing = false;
         this.hidden = false;
         this.shownAt = now - (long)(f * SHOW_MS);
         this.lastItem = item;
      } else {
         this.lastItem = item;
      }

      float maxBody = Math.max(40.0F, Math.min(this.maxBodyH(gui), gui.getBodyLimitY() - gui.panelTop() - HEADER_H));
      float targetH = HEADER_H + Math.min(this.contentHeight(item, true), maxBody);
      boolean fresh = !item.id().equals(this.shownId);
      if (fresh) {
         this.shownId = item.id();
         this.shownAt = System.currentTimeMillis();
         this.scroll = this.scrollTarget = 0.0F;
         this.knob.reset(item.visible() ? 1.0F : 0.0F);
      }

      float[] b = item.bounds();
  // 拖动元素（真的移动了）时卡片收起，松开后在新位置重新弹出
      boolean moving = this.closing || this.editor.isMoving() && item.id().equals(this.editor.selectedId);
      if (moving != this.hidden) {
         if (moving) {
            this.startHide(gui, item, now, animate);
         } else {
            this.hidden = false;
  // 重新出现：直接停到新位置，再按出现动画弹出
            this.dock = this.dockTarget(gui, item, targetH);
            this.shownAt = now;
         }
      }

      if (this.hidden && this.followOffset != null && b != null && this.dock != null) {
  // 收起途中跟着元素走：保持开始收起时卡片与元素的相对位置
         float k = this.k(gui);
         this.dock[0] = b[0] / k + this.followOffset[0];
         this.dock[1] = b[1] / k + this.followOffset[1];
      }

      if (!this.hidden) {
         float[] target = this.dockTarget(gui, item, targetH);
         if (fresh || this.dock == null || !animate) {
            this.dock = target;
            this.cardH = targetH;
         } else {
            this.dock[0] = approach(this.dock[0], target[0]);
            this.dock[1] = approach(this.dock[1], target[1]);
         }
      }

  // 高度跟随内容（颜色选择器展开等）平滑变化，内容按当前高度裁剪
      this.cardH = animate ? approach(this.cardH, targetH) : targetH;
  // 展开程度 f：0 = 完全收起，1 = 完全展开
      float f = this.progress(now, animate);
  // 第一帧就处于收起状态（打开编辑器时正好在关闭/拖动）时 dock 还没算过
      if (this.dock == null) {
         this.dock = this.dockTarget(gui, item, targetH);
      }

      float cardX = this.dock[0];
      float cardY = this.dock[1];
      float cardH = this.cardH;
      this.cardX = cardX;
      this.cardY = cardY;
  // 收起中 / 还没展开到位时不接收点击、不挡住元素的悬停
      this.rect = this.hidden || f < 0.85F ? null : new float[]{cardX, cardY, W, cardH};
      if (f <= 0.001F || alpha <= 0.02F) {
         return;
      }

  // 弹出：卡片以“离元素最近的那一点”为原点从 0 放大到 1，同时淡入；收起倒放，缩回那一点。
  // 只用矩阵缩放 + 透明度（圆形揭开依赖模板缓冲，主帧缓冲没有模板时整张卡片都不显示）。
  // 拖动中收起时卡片跟着元素走（相对位置不变，中间始终隔着间距），所以不会压到元素上
      float[] o = this.hidden ? new float[]{cardX + this.hideAnchor[0], cardY + this.hideAnchor[1]} : this.anchor(gui, b, cardX, cardY, cardH);
  // 从离元素最近的那一点完整地冒出来：0 → 1（结尾轻轻回弹）；收起是同一条曲线倒放（先微微鼓一下再缩回那一点）
      float scale = Math.max(0.001F, easeOutBack(f, 1.4F));
      float in = Math.min(1.0F, f / 0.3F);
      in = in * in * (3.0F - 2.0F * in);
      float prev = DropdownStyle.alpha();
      DropdownStyle.setAlpha(prev * alpha * in);
      boolean scaled = Math.abs(scale - 1.0F) > 0.001F;
      GlStateManager.pushMatrix();
      if (scaled) {
         GlStateManager.translate(o[0], o[1], 0.0F);
         GlStateManager.scale(scale, scale, 1.0F);
         GlStateManager.translate(-o[0], -o[1], 0.0F);
      }

  // 裁剪按缩放后的卡片矩形（裁剪是屏幕坐标，不吃矩阵）
      float sx = o[0] + (cardX - o[0]) * scale;
      float sy = o[1] + (cardY - o[1]) * scale;
      DropdownStyle.round(cardX, cardY, W, cardH, DropdownStyle.RADIUS + 2.0F, DropdownStyle.panel());
      gui.scissor(sx, sy, W * scale, cardH * scale);
      try {
         this.drawHeader(item, cardX, cardY, mx, my, interactive && f >= 1.0F);
         this.drawBody(gui, item, cardX, cardY + HEADER_H, cardH - HEADER_H, mx, my, interactive && f >= 1.0F);
      } finally {
         RenderUtil.stopGlScissor();
         GlStateManager.popMatrix();
         DropdownStyle.setAlpha(prev);
         DropdownStyle.clearHoverClip();
      }
   }

  /**
  * 弹出的原点：卡片边框上离元素中心最近的点（卡片在元素右边 → 左边缘上与元素同高的点，依此类推）。
  * 没有区域的固定元素从卡片右上角弹出。
  */
   private float[] anchor(DropdownGUI gui, float[] b, float cardX, float cardY, float cardH) {
      if (b == null) {
         return new float[]{cardX + W, cardY};
      }

      float k = this.k(gui);
      float ix = (b[0] + b[2] / 2.0F) / k;
      float iy = (b[1] + b[3] / 2.0F) / k;
      float px = Math.max(cardX, Math.min(cardX + W, ix));
      float py = Math.max(cardY, Math.min(cardY + cardH, iy));
  // 元素中心落在卡片里（极少见）：从卡片中心弹出
      if (px > cardX && px < cardX + W && py > cardY && py < cardY + cardH) {
         return new float[]{cardX + W / 2.0F, cardY + cardH / 2.0F};
      }

      return new float[]{px, py};
   }

   private static float approach(float v, float target) {
      return Math.abs(v - target) < 0.05F ? target : RenderUtil.animate(v, target, 16.0F);
   }

   private float switchX(float cardX) {
      return cardX + W - PAD - 4.0F - DropdownStyle.SWITCH_W;
   }

  /** 与模块页右栏同样的两行标题：名称 / 类型与缩放；右侧主题色开关（不能隐藏的元素显示 Fixed / Auto 胶囊）。 */
   private void drawHeader(HudItem item, float cardX, float cardY, int mx, int my, boolean interactive) {
      DropdownFont title = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      float cy = cardY + HEADER_H / 2.0F + 1.0F;
      float tx = cardX + PAD + 3.0F;
      float right;
      if (item.toggleable()) {
         this.knob.setTarget(item.visible());
         boolean hover = interactive && this.overSwitch(cardX, cardY, mx, my);
         float tt = Math.max(0.0F, Math.min(1.0F, this.knob.get()));
         DropdownStyle.drawSwitch(this.switchX(cardX), cy - DropdownStyle.SWITCH_H / 2.0F, tt, hover);
         right = this.switchX(cardX);
      } else {
         String tag = item.movable() ? "Auto" : "Fixed";
         float chipRight = cardX + W - PAD - 4.0F;
         right = chipRight - DropdownStyle.drawChip(chipRight, cy, tag, false, false, false);
      }

      float maxW = right - 8.0F - tx;
      title.drawString(DropdownStyle.trim(title, item.title(), maxW), tx, DropdownStyle.textY(title, cy - 5.0F), DropdownStyle.TEXT.getRGB());
      String sub = item.subtitle();
      String scale = HudEditor.scaleText(item);
      if (!scale.isEmpty()) {
         sub = sub.isEmpty() ? scale : sub + "  ·  " + scale;
      }

      if (sub.isEmpty()) {
         sub = item.custom() ? "Custom HUD" : "Built-in";
      }

      small.drawString(DropdownStyle.trim(small, sub, maxW), tx, DropdownStyle.textY(small, cy + 7.0F), DropdownStyle.TEXT_FAINT.getRGB());
   }

   private boolean overSwitch(float cardX, float cardY, int mx, int my) {
      float swx = this.switchX(cardX);
      float cy = cardY + HEADER_H / 2.0F + 1.0F;
      return mx >= swx - 3.0F && mx <= swx + DropdownStyle.SWITCH_W + 3.0F && my >= cy - 7.0F && my <= cy + 7.0F;
   }

   private void drawBody(DropdownGUI gui, HudItem item, float cardX, float bodyY, float bodyH, int mx, int my, boolean interactive) {
      float content = this.contentHeight(item);
      float maxScroll = Math.max(0.0F, content - bodyH);
      this.scrollTarget = Math.max(0.0F, Math.min(maxScroll, this.scrollTarget));
      this.scroll = Math.abs(this.scroll - this.scrollTarget) < 0.05F ? this.scrollTarget : RenderUtil.animate(this.scroll, this.scrollTarget, 18.0F);
      float bx = this.compX(cardX);
      float bw = this.compW();
      gui.scissor(cardX, bodyY, W, bodyH);
      if (interactive && this.rect != null) {
         float top = Math.max(bodyY, this.rect[1]);
         float bottom = Math.min(bodyY + bodyH, this.rect[1] + this.rect[3]);
         DropdownStyle.setHoverClip(cardX, top, W, Math.max(0.0F, bottom - top));
      } else {
         DropdownStyle.clearHoverClip();
      }

      float cardTop = bodyY - this.scroll;
      float compsH = this.componentsHeight(item, false);
      if (compsH > 0.0F) {
  // 设置放在一张淡色圆角卡片里，与模块页右栏一致
         DropdownStyle.round(cardX + PAD, cardTop, W - PAD * 2.0F, compsH + CARD_PAD * 2.0F, 6.0F, DropdownStyle.white(7));
      }

      float cy = cardTop + (compsH > 0.0F ? CARD_PAD : 0.0F);
      for (Component c : this.componentsFor(item)) {
         if (c.isVisible()) {
            c.setX(bx);
            c.setY(cy);
            c.setWidth(bw);
            float h = c.getHeight();
            if (cy < bodyY + bodyH && cy + h > bodyY) {
               c.drawScreen(mx, my);
            }

            cy += h;
         }
      }

      if (compsH > 0.0F) {
         cy += CARD_PAD;
      }

      if (item.custom()) {
         this.drawActions(cardX, cy, mx, my);
      }

      RenderUtil.stopGlScissor();
      if (maxScroll > 0.5F) {
         float thumbH = Math.max(12.0F, bodyH * bodyH / (bodyH + maxScroll));
         float thumbY = bodyY + 2.0F + (bodyH - thumbH - 4.0F) * (this.scroll / maxScroll);
         DropdownStyle.round(cardX + W - 4.5F, thumbY, 1.5F, thumbH, 0.75F, DropdownStyle.white(50));
      }
   }

  /** 卡片下方右对齐的两个胶囊：Duplicate / Delete。返回 {dupX, dupW, delX, delW, 中心 y}。 */
   private float[] actionRects(float cardX, float cy) {
      float delW = DropdownStyle.chipWidth("Delete");
      float dupW = DropdownStyle.chipWidth("Duplicate");
      float delX = cardX + W - PAD - delW;
      float dupX = delX - 4.0F - dupW;
      return new float[]{dupX, dupW, delX, delW, cy + ACTIONS_H / 2.0F};
   }

   private void drawActions(float cardX, float cy, int mx, int my) {
      float[] r = this.actionRects(cardX, cy);
      float top = r[4] - DropdownStyle.CHIP_H / 2.0F;
      boolean dupHover = DropdownStyle.hovered(r[0], top, r[1], DropdownStyle.CHIP_H, mx, my);
      boolean delHover = DropdownStyle.hovered(r[2], top, r[3], DropdownStyle.CHIP_H, mx, my);
      DropdownStyle.drawChip(r[0] + r[1], r[4], "Duplicate", false, false, dupHover);
      DropdownStyle.drawChip(r[2] + r[3], r[4], "Delete", false, true, delHover);
   }

  // ---------------------------------------------------------------- 交互

   boolean contains(int mx, int my) {
      return this.rect != null && mx >= this.rect[0] && mx <= this.rect[0] + this.rect[2] && my >= this.rect[1] && my <= this.rect[1] + this.rect[3];
   }

  /** 返回是否点在卡片上。 */
   boolean mouseClicked(int mx, int my, int button) {
      HudItem item = this.selected();
      if (item == null || !this.contains(mx, my)) {
         this.blurInputs();
         return false;
      }

      float cardX = this.cardX;
      float cardY = this.cardY;

      if (my < cardY + HEADER_H) {
         if (button == 0 && item.toggleable() && this.overSwitch(cardX, cardY, mx, my)) {
            item.setVisible(!item.visible());
            HudEditor.save();
         }

         this.blurInputs();
         return true;
      }

      float bx = this.compX(cardX);
      float bw = this.compW();
      boolean hasComps = this.componentsHeight(item, false) > 0.0F;
      float cy = cardY + HEADER_H - this.scroll + (hasComps ? CARD_PAD : 0.0F);
      for (Component c : this.componentsFor(item)) {
         if (c.isVisible()) {
            c.setX(bx);
            c.setY(cy);
            c.setWidth(bw);
            c.mouseClicked(mx, my, button);
            cy += c.getHeight();
         }
      }

      if (hasComps) {
         cy += CARD_PAD;
      }

      if (item.custom() && button == 0) {
         float[] r = this.actionRects(cardX, cy);
         float top = r[4] - DropdownStyle.CHIP_H / 2.0F;
         if (my >= top && my <= top + DropdownStyle.CHIP_H) {
            if (mx >= r[0] && mx <= r[0] + r[1]) {
               this.editor.duplicate(item);
            } else if (mx >= r[2] && mx <= r[2] + r[3]) {
               this.editor.delete(item);
            }
         }
      }

      HudEditor.save();
      return true;
   }

   void mouseReleased(int mx, int my, int state) {
      for (List<Component> list : this.components.values()) {
         for (Component c : list) {
            c.mouseReleased(mx, my, state);
         }
      }

      if (state == 0 && this.editor.selectedId != null) {
         HudEditor.save();
      }
   }

   void scroll(int direction) {
      this.scrollTarget -= direction * 30.0F;
   }

   boolean isTyping() {
      for (List<Component> list : this.components.values()) {
         for (Component c : list) {
            if (c instanceof StringComponent s && s.isInputting()) {
               return true;
            }

            if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent k && k.isListening()) {
               return true;
            }
         }
      }

      return false;
   }

   void blurInputs() {
      for (List<Component> list : this.components.values()) {
         for (Component c : list) {
            if (c instanceof StringComponent s) {
               s.blur();
            } else if (c instanceof wtf.moonlight.gui.click.dropdown.component.impl.KeyComponent k) {
               k.blur();
            }
         }
      }
   }

   void forget(String id) {
      this.components.remove(id);
      this.componentValues.remove(id);
   }

  /** 返回是否消费了按键（输入框、删除、方向键微调）。 */
   boolean keyTyped(char c, int keyCode) {
      HudItem item = this.selected();
      if (item == null) {
         return false;
      }

      if (this.isTyping()) {
         for (Component comp : this.componentsFor(item)) {
            comp.keyTyped(c, keyCode);
         }

         HudEditor.save();
         return true;
      }

      if (keyCode == Keyboard.KEY_DELETE && item.custom()) {
         this.editor.delete(item);
         return true;
      }

      float step = Minecraft.getInstance().hasShiftDown() ? 10.0F : 1.0F;
      float[] b = item.bounds();
      if (b != null && item.movable()) {
         float dx = keyCode == Keyboard.KEY_LEFT ? -step : keyCode == Keyboard.KEY_RIGHT ? step : 0.0F;
         float dy = keyCode == Keyboard.KEY_UP ? -step : keyCode == Keyboard.KEY_DOWN ? step : 0.0F;
         if (dx != 0.0F || dy != 0.0F) {
            item.moveTo(b[0] + dx, b[1] + dy);
            HudEditor.save();
            return true;
         }
      }

      return false;
   }
}
