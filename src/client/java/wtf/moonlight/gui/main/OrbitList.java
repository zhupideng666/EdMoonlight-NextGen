package wtf.moonlight.gui.main;

import wtf.moonlight.util.render.MoonDraw;
import java.awt.Color;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.legacy.GlStateManager;
import static wtf.moonlight.util.render.animations.Ease.easeOutCubic;
import static wtf.moonlight.util.render.ColorUtil.mixRgb;
import static wtf.moonlight.util.render.ColorUtil.withAlpha;

/**
 * 子界面里的列表（2026-11-30 版，与主菜单同一种排法）：条目竖排在屏幕左侧一列（{@link MenuStyle#columnX}），
 * 月亮在右侧（MenuSky 的机位）。两行的条目（世界、服务器、小号）前面有编号，悬停 / 选中时编号染成主题色、
 * 前面长出一小段主题色短线、文字右移一点；一行的条目（设置选项、表单）只有短线，值右对齐成一列。
 * 条目多时滚轮让整列上下滚动，靠近上下两端、外面还有条目时渐隐。
 * 月亮还在飞来的路上时条目不出现；月亮到位、离开这一列后从上到下依次淡入（同主菜单）。
 * 每帧先 {@link #layout} 再 {@link #draw}；条目内容由调用方的 {@link Painter} 画。
 *
 * <p>类名沿用旧的"轨道"版（以前条目排在月亮右侧的圆弧上），调用方不用改。
 */
public final class OrbitList {
  /** 画一个条目：x / cy 为文字左缘和中线，maxW 为可用宽度，emph 为悬停 / 选中的强调（0..1），alpha 为整体不透明度 */
   public interface Painter {
      void paint(int index, float x, float cy, float maxW, float emph, boolean selected, float alpha);
   }

  /** 编号列的宽度（文字从这里开始）：与主菜单同一个数 */
   private static final float INDEX_W = MenuStyle.INDEX_W;
  /** 相邻条目的间距：两行的条目 {@link MenuStyle#spacingTwo()}，一行的 {@link MenuStyle#spacingOne()} */
   private float spacing = Float.NaN;
   private float MAX_ROW = 340.0F;
   private java.util.function.IntPredicate header = i -> false;
   private boolean hoverNudge = true;
  /** 一行的条目：右缘对齐在同一条竖线上（值成一列），不画编号 */
   private boolean alignRight;
  /** 一行的条目但要编号（设置首页的分类）：编号和文字在同一条中线上 */
   private boolean singleLine;
  /** 表单（输入框）：不编号，文字从行首开始 */
   private boolean plain;
   private float[] click = new float[0];
   private static final float GATE = 0.55F;
   private static final long SWEEP_NS = 650_000_000L;
   private final String view;
   private float[] hover = new float[0];
   private float scroll;
   private float scrollTarget;
   private long lastFrame;
  /** 展开的开始时间：0 = 等月亮到位，-1 = 已展开 */
   private long sweepStart;
   private int epoch = MenuSky.listEpoch();
  // 本帧布局
   private int count;
   private float x0;
   private float midY;
   private float halfH;
   private float labelRight;
   private float rowRight;
   private float[] rowY = new float[0];
   private float[] reveal = new float[0];
   private float sweep = 1.0F;
   private int hovered = -1;

  /** view 为这个界面在 MenuSky 里的机位名（"single" / "multi" …）。 */
   public OrbitList(String view) {
      this.view = view;
   }

  /** 界面重新打开 / 改尺寸时调用：不重播展开（从确认框回来不该再来一次）。 */
   public void reset() {
      this.lastFrame = 0L;
   }

  /** 一行的条目：间距更紧、行宽更窄、悬停不推文字、值右对齐。spacing 是未缩放的基准（传 {@link MenuStyle#SPACING_ONE}），每帧乘界面缩放。 */
   public OrbitList compact(float spacing, float maxRow) {
      this.spacing = spacing;
      this.MAX_ROW = maxRow;
      this.hoverNudge = false;
      this.alignRight = true;
      return this;
   }

  /** 两行条目（标题 + 说明）的行距，统一取 {@link MenuStyle#spacingTwo()}。 */
   public OrbitList twoLine() {
      this.spacing = Float.NaN;
      return this;
   }

  /** 本帧实际用的行距：没显式给就用两行条目的默认值（随界面缩放）。 */
   private float spacing() {
      return (Float.isNaN(this.spacing) ? MenuStyle.SPACING_TWO : this.spacing) * MenuStyle.scale();
   }

  /** 编号对齐单行文字的中线（默认对齐两行条目的第一行）。 */
   public OrbitList singleLine() {
      this.singleLine = true;
      return this;
   }

  /** 表单行：不画编号。 */
   public OrbitList plain() {
      this.plain = true;
      return this;
   }

   public OrbitList headers(java.util.function.IntPredicate header) {
      this.header = header;
      return this;
   }

  /** 回到这个界面时（从子页面返回）重新展开一次。 */
   public void replay() {
      this.sweepStart = 0L;
   }

   public float maxRow() {
      return this.MAX_ROW;
   }

   public int count() {
      return this.count;
   }

  /** 可见范围的半高（条目中线到两端） */
   private float halfY() {
      return Math.max(0.0F, this.halfH - this.spacing() * 0.5F);
   }

  /** 计算本帧的列几何、滚动和悬停。topY / bottomY 为可用的竖直范围。 */
   public void layout(int count, int width, int height, float topY, float bottomY, int mouseX, int mouseY) {
      long now = System.nanoTime();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1.0E9F);
      this.lastFrame = now;
      this.count = count;
      if (this.hover.length != count) {
         this.hover = new float[count];
         this.rowY = new float[count];
         this.reveal = new float[count];
         this.click = new float[count];
      }

      MenuSky.syncView();
      float[] moon = MenuSky.moonAt(this.view, width, height);
      this.x0 = MenuStyle.columnX(width);
  // 文字不压到月亮上：右缘停在月亮左缘前；窄屏至少留 200
      float moonLeft = moon[0] - moon[2] - 22.0F;
      this.labelRight = Math.max(this.x0 + INDEX_W + 200.0F, Math.min(width - 16.0F, moonLeft));
      this.rowRight = Math.min(this.labelRight, this.x0 + INDEX_W + this.MAX_ROW);
      this.midY = (topY + bottomY) / 2.0F;
      this.halfH = (bottomY - topY) / 2.0F;
  // 条目少时整列垂直居中；多时可滚，第一项 / 最后一项停在两端
      int perSide = (int)Math.floor(this.halfY() / this.spacing() + 1.0E-3F);
      float lo = Math.min(perSide, (count - 1) / 2.0F);
      float hi = Math.max(lo, count - 1 - perSide);
      this.scrollTarget = clamp(this.scrollTarget, lo, hi);
      if (dt == 0.0F) {
         this.scroll = this.scrollTarget;
      } else {
         this.scroll += (this.scrollTarget - this.scroll) * (1.0F - (float)Math.exp(-12.0F * dt));
      }

      if (this.epoch != MenuSky.listEpoch()) {
         this.epoch = MenuSky.listEpoch();
         this.sweepStart = 0L;
      }
      if (MenuSky.arrival() < 0.5F) {
         this.sweepStart = 0L;
      }
      if (this.sweepStart == 0L && MenuSky.arrival() >= GATE && this.moonClear(count, width, height)) {
         this.sweepStart = now;
      }
      float sweep = this.sweep = this.sweepStart <= 0L ? (this.sweepStart < 0L ? 1.0F : 0.0F) : clamp((now - this.sweepStart) / (float)SWEEP_NS, 0.0F, 1.0F);
      if (sweep >= 1.0F) {
         this.sweepStart = -1L;
      }

      this.hovered = -1;
      float hy = this.halfY();
      int order = 0;
      for (int i = 0; i < count; i++) {
         float ry = (i - this.scroll) * this.spacing();
         this.rowY[i] = this.midY + ry;
         boolean inside = Math.abs(ry) <= hy + 0.5F;
  // 只有那一侧外面还有条目时才淡，提示"还有"
         boolean moreBeyond = ry < 0.0F ? i > 0 && (i - 1 - this.scroll) * this.spacing() < -hy : i < count - 1 && (i + 1 - this.scroll) * this.spacing() > hy;
         float edge = moreBeyond ? Math.max(0.3F, clamp((hy - Math.abs(ry)) / (this.spacing() * 0.8F), 0.0F, 1.0F)) : 1.0F;
  // 从上到下依次淡入（同主菜单）
         float stagger = inside ? easeOutCubic(clamp(sweep * 1.8F - 0.07F * order++, 0.0F, 1.0F)) : 0.0F;
         this.reveal[i] = inside ? edge * stagger : 0.0F;
         this.click[i] = inside && !this.header.test(i) ? stagger : 0.0F;
         if (this.click[i] > 0.6F) {
            float rx = this.alignRight ? this.rowRight : this.labelRight;
            float rowH = this.spacing() * 0.95F;
            if (mouseX >= this.x0 - 12.0F && mouseX <= rx && mouseY >= this.rowY[i] - rowH / 2.0F && mouseY < this.rowY[i] + rowH / 2.0F) {
               this.hovered = i;
            }
         }
      }

      float hk = dt == 0.0F ? 1.0F : 1.0F - (float)Math.exp(-14.0F * dt);
      for (int i = 0; i < count; i++) {
         this.hover[i] += ((i == this.hovered ? 1.0F : 0.0F) - this.hover[i]) * hk;
      }
   }

  /** 月亮是否已离开所有可见条目（每一行是一段从编号到文字右缘的横线）。 */
   private boolean moonClear(int count, int width, int height) {
      float[] xa = new float[count];
      float[] y = new float[count];
      float[] xb = new float[count];
      int n = 0;
      for (int i = 0; i < count; i++) {
         float ry = (i - this.scroll) * this.spacing();
         if (Math.abs(ry) > this.halfY() + 0.5F) {
            continue;
         }
         xa[n] = this.x0 - 14.0F;
         y[n] = this.midY + ry;
         xb[n] = this.alignRight ? this.rowRight : this.labelRight;
         n++;
      }
      return MenuSky.moonClearOf(xa, y, xb, n, width, height, 10.0F);
   }

   public int hovered() {
      return this.hovered;
   }

  /** 滚轮：dir > 0 往后（下）滚。 */
   public void scroll(int dir) {
      this.scrollTarget += dir;
   }

  /** 键盘选中时把这一项滚进可见范围。 */
   public void ensureVisible(int i) {
      if (i < 0) {
         return;
      }
      int perSide = Math.max(0, (int)Math.floor(this.halfY() / this.spacing() + 1.0E-3F) - 1);
      if (i < this.scrollTarget - perSide) {
         this.scrollTarget = i + perSide;
      } else if (i > this.scrollTarget + perSide) {
         this.scrollTarget = i - perSide;
      }
      int full = (int)Math.floor(this.halfY() / this.spacing() + 1.0E-3F);
      float lo = Math.min(full, (this.count - 1) / 2.0F);
      float hi = Math.max(lo, this.count - 1 - full);
      this.scrollTarget = clamp(this.scrollTarget, lo, hi);
   }

  /** 条目是否已完全出现、可以点击。 */
   public boolean interactive(int i) {
      return i >= 0 && i < this.count && this.click[i] > 0.6F;
   }

  /** 本帧这一项的位置（行首 x / 中线 y）和出现程度，设置页按它摆放按钮。 */
   public float rowDotX(int i) {
      return this.x0;
   }

   public float rowDotY(int i) {
      return i >= 0 && i < this.count ? this.rowY[i] : this.midY;
   }

   public float rowReveal(int i) {
      return i >= 0 && i < this.count ? this.reveal[i] : 0.0F;
   }

   public void draw(int selected, Painter painter) {
      Color accent = new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(0) | 0xFF000000, true);
      int number = 0;
      for (int i = 0; i < this.count; i++) {
         boolean head = this.header.test(i);
         if (!head) {
            number++;
         }
         float show = this.reveal[i];
         if (show <= 0.0F) {
            continue;
         }
         float slide = 10.0F * (1.0F - show);
         float cy = this.rowY[i];
  // 关掉 alpha 测试：GUI 里默认丢弃不透明度 < 0.1 的像素，淡入时会从 10% 直接"跳"出来
         GlStateManager.disableAlpha();
         if (head) {
            float hx = this.x0 - slide;
            painter.paint(i, hx, cy, (this.alignRight ? this.rowRight : this.labelRight) - hx, 0.0F, false, show);
            GlStateManager.enableAlpha();
            continue;
         }
         boolean sel = i == selected;
         float h = Math.max(this.hover[i], sel ? 1.0F : 0.0F);
         float x = this.x0 - slide;
  // 悬停 / 选中：行首前长出一段主题色短线（同主菜单）
         if (h > 0.01F) {
            Draw2D.rect(x - 14.0F * h, cy - 0.5F, 9.0F * h, 1.0F, withAlpha(accent.getRGB(), 0.9F * h * show));
         }
         float tx;
         if (this.alignRight || this.plain) {
            tx = x;
         } else {
            String idx = String.format("%02d", number);
            Color c = mixRgb(new Color(150, 150, 160), accent, 0.3F + 0.7F * h);
            float a = (0.5F + 0.5F * h) * show;
            if (a >= 0.01F) {
               float idxSize = MenuStyle.indexSize();
               wtf.moonlight.gui.font.FontRenderer f = wtf.moonlight.gui.font.Fonts.interMedium.get(idxSize);
               float idxDy = this.singleLine ? 0.0F : MenuStyle.ROW_TITLE_DY * MenuStyle.scale();
               f.drawString(idx, x, cy + idxDy + MoonDraw.textOffset(idxSize), withAlpha(c.getRGB(), a));
            }
  // 编号列宽随界面缩放，与主菜单的文字起点同一条竖线
            float sc = MenuStyle.scale();
            tx = x + INDEX_W * sc + (this.hoverNudge ? 4.0F * sc * this.hover[i] : 0.0F);
         }
         float maxW = this.alignRight ? this.rowRight - tx : Math.min(this.MAX_ROW, this.labelRight - tx);
         painter.paint(i, tx, cy, maxW, h, sel, show);
         GlStateManager.enableAlpha();
      }
      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static float clamp(float v, float lo, float hi) {
      return Math.max(lo, Math.min(hi, v));
   }

}
