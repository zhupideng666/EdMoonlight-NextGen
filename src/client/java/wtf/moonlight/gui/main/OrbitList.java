// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main;



import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.display.Interface;

/**
 * 子界面里的"列表"：条目排在月亮右侧的一段轨道上，和主菜单的菜单项是同一种语言——
 * 轨道细线、每项一颗小点、文字跟在点的右边；悬停的点变大染成主题色，选中的点常亮。
 * 条目多时滚轮让整串条目沿轨道转动，靠近两端的条目渐隐。
 * 月亮还在飞来的路上时条目不出现；月亮到位后展开：离轨道中点最近的那颗点先出现并扩大，
 * 再从它向上下两端延伸出轨道细线，线经过哪颗点那颗点就弹出来，最后所有文字一起出现（同主菜单，见 MenuStyle.unfold*）。
 * 每帧先 {@link #layout} 再 {@link #draw}；条目内容由调用方的 {@link Painter} 画。
 */
public final class OrbitList {
   /** 画一个条目：x / cy 为文字左缘和中线，maxW 为可用宽度，emph 为悬停 / 选中的强调（0..1），alpha 为整体不透明度 */
   public interface Painter {
      void paint(int index, float x, float cy, float maxW, float emph, boolean selected, float alpha);
   }

   /** 相邻条目沿轨道的间距（GUI 像素）：两行的条目（世界、服务器）40，一行的（设置选项、按键）22 */
   private float SPACING = 40.0F;
   private static final float LABEL_GAP = 14.0F;
   /** 条目最大宽度 */
   private float MAX_ROW = 340.0F;
   /** 表头（分类名）：没有点、不能点 */
   private java.util.function.IntPredicate header = i -> false;
   /** 悬停时文字是否往外推一点（设置页的行是按钮，不推） */
   private boolean hoverNudge = true;
   /** 轨道上端 / 下端的最大张角（度）：两行的条目 70，一行的长列表 40（弧更平，两端的行不会贴到月亮上） */
   private double maxAngle = 70.0;
   /** 一行的条目：所有行的右缘对齐在同一条竖线上（值成一列），而不是跟着弧走 */
   private boolean alignRight;
   private float rowRight;
   /** 每一项能不能点（文字已出现、在轨道上；与靠近两端的渐隐无关） */
   private float[] click = new float[0];
   /** 月亮至少飞到这个进度（已缓动）才开始展开 */
   private static final float GATE = 0.55F;
   private static final long SWEEP_NS = 600_000_000L;
   private final String view;
   private float[] hover = new float[0];
   private float scroll;
   private float scrollTarget;
   private long lastFrame;
   /**
    * 扫开的开始时间：0 = 等月亮到位，-1 = 已扫开。每次镜头飞向这个界面（arrival < GATE）都会回到 0，
    * 所以从创建世界 / 添加服务器回来会再扫一次；弹出的确认框不换机位，回来时直接显示。
    */
   private long sweepStart;
   private int epoch = MenuSky.listEpoch();
   // 本帧布局
   private int count;
   private float cx;
   private float cy;
   private float orbit;
   private float step;
   private float half;
   private float labelRight;
   private float[] angle = new float[0];
   private float[] reveal = new float[0];
   private float[] dotReveal = new float[0];
   private float[] dotAlpha = new float[0];
   private float pivotAngle;
   private float sweep = 1.0F;
   private int hovered = -1;

   /** view 为这个界面在 MenuSky 里的机位名（"single" / "multi"）。 */
   public OrbitList(String view) {
      this.view = view;
   }

   /** 界面重新打开 / 改尺寸时调用：不重播扫开（从确认框回来不该再扫一次）。 */
   public void reset() {
      this.lastFrame = 0L;
   }

   /** 一行的条目：间距更紧、行宽更窄、悬停不推文字。 */
   public OrbitList compact(float spacing, float maxRow) {
      this.SPACING = spacing;
      this.MAX_ROW = maxRow;
      this.hoverNudge = false;
      this.maxAngle = 40.0;
      this.alignRight = true;
      return this;
   }

   /**
    * 第 i 项在轨道上的角度。条目按竖直方向等距排（每项相差 SPACING 像素高），再落到圆弧上：
    * 以前按弧长等距，越靠近两端弧越陡、行与行在竖直方向挤在一起，长列表两端的字会叠起来。
    */
   private float angleOf(float rel) {
      float y = rel * this.SPACING;
      return (float)Math.asin(Math.max(-1.0F, Math.min(1.0F, y / this.orbit)));
   }

   /** 可见范围的半高（像素） */
   private float halfY() {
      return (float)Math.sin(this.half) * this.orbit;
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

   /** 计算本帧的轨道几何、滚动和悬停。topY / bottomY 为轨道可用的竖直范围。 */
   public void layout(int count, int width, int height, float topY, float bottomY, int mouseX, int mouseY) {
      long now = System.nanoTime();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1.0E9F);
      this.lastFrame = now;
      this.count = count;
      if (this.hover.length != count) {
         this.hover = new float[count];
         this.angle = new float[count];
         this.reveal = new float[count];
         this.dotReveal = new float[count];
         this.dotAlpha = new float[count];
         this.click = new float[count];
      }

      MenuSky.syncView();
      float[] moon = MenuSky.moonAt(this.view, width, height);
      this.cx = moon[0];
      this.cy = moon[1];
      // 轨道半径：上下两端碰到可用范围，同时不小于月亮半径 + 一段间隙
      float reach = Math.min(this.cy - topY, bottomY - this.cy);
      this.orbit = Math.max(moon[2] + 30.0F, reach / (float)Math.sin(Math.toRadians(this.maxAngle)));
      this.step = SPACING / this.orbit;
      this.half = (float)Math.min(Math.toRadians(this.maxAngle), Math.asin(Math.min(1.0F, reach / this.orbit)));
      this.labelRight = width - 16.0F;
      // 一行的条目：右缘对齐在"最靠右的点 + 行宽"处（不超过屏幕）
      this.rowRight = Math.min(this.labelRight, this.cx + this.orbit + LABEL_GAP + MAX_ROW);
      // 滚动：可见的条目数以内不滚；条目多时把滚动夹在两端，第一项 / 最后一项停在轨道端点附近
      int perSide = (int)Math.floor(this.halfY() / SPACING + 1.0E-3F);
      float lo = Math.min(perSide, (count - 1) / 2.0F);
      float hi = Math.max(lo, count - 1 - perSide);
      this.scrollTarget = clamp(this.scrollTarget, lo, hi);
      if (dt == 0.0F) {
         this.scroll = this.scrollTarget;
      } else {
         this.scroll += (this.scrollTarget - this.scroll) * (1.0F - (float)Math.exp(-12.0F * dt));
      }

      // 镜头飞来时先不出现；月亮飞过一半、并且已经离开轨道上的点和文字所在的区域，就开始展开
      // （月亮还在最后一段减速，条目一边展开一边等它落定，不会从条目中间穿过去）
      // 取消连接 / 进入失败后回到这里：重新展开（月亮没动，arrival 一直是 1，下面的判断管不到）
      if (this.epoch != MenuSky.listEpoch()) {
         this.epoch = MenuSky.listEpoch();
         this.sweepStart = 0L;
      }

      float arrival = MenuSky.arrival();
      if (arrival < 0.5F) {
         // 镜头正在飞向这个界面（新的转场从 0 开始）：重新等
         this.sweepStart = 0L;
      }

      if (this.sweepStart == 0L && arrival >= GATE && this.moonClear(count, width, height)) {
         this.sweepStart = now;
      }

      // 线性进度，各段自己缓动
      float sweep = this.sweep = this.sweepStart <= 0L ? (this.sweepStart < 0L ? 1.0F : 0.0F) : clamp((now - this.sweepStart) / (float)SWEEP_NS, 0.0F, 1.0F);
      if (sweep >= 1.0F) {
         this.sweepStart = -1L;
      }

      this.hovered = -1;
      // 展开的起点：离轨道中点最近的那一项
      int pivot = Math.round(clamp(this.scroll, 0.0F, Math.max(0, count - 1)));
      this.pivotAngle = this.angleOf(pivot - this.scroll);
      float reachMax = this.half + 0.12F + Math.abs(this.pivotAngle);
      float front = MenuStyle.unfoldFront(sweep);
      for (int i = 0; i < count; i++) {
         float a = this.angleOf(i - this.scroll);
         float ry = (i - this.scroll) * SPACING;
         this.angle[i] = a;
         // 靠近轨道两端的渐隐：只有那一侧外面还有条目（可以继续滚）时才淡，提示"还有"；
         // 列表本身的第一项 / 最后一项不淡（以前会被淡到点不了）
         float hy = this.halfY();
         boolean moreBeyond = ry < 0.0F ? i > 0 && (i - 1 - this.scroll) * SPACING < -hy : i < count - 1 && (i + 1 - this.scroll) * SPACING > hy;
         float edge = moreBeyond ? Math.max(0.3F, clamp((hy - Math.abs(ry)) / (SPACING * 0.8F), 0.0F, 1.0F)) : 1.0F;
         boolean inside = Math.abs(ry) <= hy + 0.5F;
         // dotReveal 存点的大小倍数，reveal 存文字的出现程度；edge 是靠近轨道两端的渐隐
         float scale = i == pivot ? MenuStyle.unfoldCenterScale(sweep) : MenuStyle.unfoldPop(MenuStyle.unfoldReach(front, Math.abs(a - this.pivotAngle) / reachMax));
         this.dotReveal[i] = inside ? scale : 0.0F;
         this.dotAlpha[i] = inside ? edge * Math.min(1.0F, scale) : 0.0F;
         this.reveal[i] = inside ? edge * MenuStyle.unfoldLabel(sweep) : 0.0F;
         this.click[i] = inside && !this.header.test(i) ? MenuStyle.unfoldLabel(sweep) : 0.0F;
         if (this.click[i] > 0.6F) {
            float dx = this.dotX(i);
            float dy = this.dotY(i);
            float rowH = SPACING * 0.95F;
            float rx = this.alignRight ? this.rowRight : Math.min(this.labelRight, dx + LABEL_GAP + MAX_ROW);
            if (mouseX >= dx - 8.0F && mouseX <= rx && mouseY >= dy - rowH / 2.0F && mouseY < dy + rowH / 2.0F) {
               this.hovered = i;
            }
         }
      }

      float hk = dt == 0.0F ? 1.0F : 1.0F - (float)Math.exp(-14.0F * dt);
      for (int i = 0; i < count; i++) {
         this.hover[i] += ((i == this.hovered ? 1.0F : 0.0F) - this.hover[i]) * hk;
      }
   }

   /** 月亮是否已离开所有可见条目（点到文字区域的一段横线，文字按最大宽度算）。 */
   private boolean moonClear(int count, int width, int height) {
      float[] x0 = new float[count];
      float[] y = new float[count];
      float[] x1 = new float[count];
      int n = 0;
      for (int i = 0; i < count; i++) {
         if (Math.abs((i - this.scroll) * SPACING) > this.halfY() + 0.5F) {
            continue;
         }

         float a = this.angleOf(i - this.scroll);

         float dx = this.cx + (float)Math.cos(a) * this.orbit;
         x0[n] = dx - 4.0F;
         y[n] = this.cy + (float)Math.sin(a) * this.orbit;
         x1[n] = Math.min(this.labelRight, dx + LABEL_GAP + MAX_ROW);
         n++;
      }

      return MenuSky.moonClearOf(x0, y, x1, n, width, height, 10.0F);
   }

   private float dotX(int i) {
      return this.cx + (float)Math.cos(this.angle[i]) * this.orbit;
   }

   private float dotY(int i) {
      return this.cy + (float)Math.sin(this.angle[i]) * this.orbit;
   }

   public int hovered() {
      return this.hovered;
   }

   /** 滚轮：dir > 0 往后（下）滚。 */
   public void scroll(int dir) {
      this.scrollTarget += dir;
   }

   /** 键盘选中时把这一项转进可见范围。 */
   public void ensureVisible(int i) {
      if (i < 0) {
         return;
      }

      int perSide = Math.max(0, (int)Math.floor(this.halfY() / SPACING + 1.0E-3F) - 1);
      if (i < this.scrollTarget - perSide) {
         this.scrollTarget = i + perSide;
      } else if (i > this.scrollTarget + perSide) {
         this.scrollTarget = i - perSide;
      }

      int full = (int)Math.floor(this.halfY() / SPACING + 1.0E-3F);
      float lo = Math.min(full, (this.count - 1) / 2.0F);
      float hi = Math.max(lo, this.count - 1 - full);
      this.scrollTarget = clamp(this.scrollTarget, lo, hi);
   }

   /** 条目是否已完全出现、可以点击。 */
   public boolean interactive(int i) {
      return i >= 0 && i < this.count && this.click[i] > 0.6F;
   }

   /** 本帧这一项的位置（点的 x / y）和文字的出现程度，设置页按它摆放按钮。 */
   public float rowDotX(int i) {
      return this.dotX(i);
   }

   public float rowDotY(int i) {
      return this.dotY(i);
   }

   public float rowReveal(int i) {
      return i >= 0 && i < this.count ? this.reveal[i] : 0.0F;
   }

   public void draw(int selected, Painter painter) {
      Color accent = new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(0) | 0xFF000000, true);
      this.drawArc(MenuStyle.unfoldFront(this.sweep));
      for (int i = 0; i < this.count; i++) {
         float show = this.reveal[i];
         float dotScale = this.dotReveal[i];
         if (dotScale <= 0.0F || this.dotAlpha[i] <= 0.0F) {
            continue;
         }

         boolean sel = i == selected;
         float h = Math.max(this.hover[i], sel ? 1.0F : 0.0F);
         float dx = this.dotX(i);
         float dy = this.dotY(i);
         if (this.header.test(i)) {
            // 分类名：没有点，直接画字
            if (show > 0.0F) {
               GlStateManager.disableAlpha();
               float hx = dx + 2.0F - 10.0F * (1.0F - ease(show));
               painter.paint(i, hx, dy, this.alignRight ? this.rowRight - hx : Math.min(MAX_ROW, this.labelRight - dx), 0.0F, false, show);
               GlStateManager.enableAlpha();
            }

            continue;
         }

         Color dot = mix(new Color(150, 150, 160), accent, h);
         MenuSky.drawMoon(dx, dy, (1.6F + 1.4F * h) * dotScale, new float[]{0.0F, 0.0F, 1.0F}, 1.0F, dot, (0.55F + 0.45F * h) * this.dotAlpha[i], false, null);
         GlStateManager.enableTexture2D();
         if (show <= 0.0F) {
            continue;
         }

         // 文字从点的位置向外滑出来
         float tx = dx + LABEL_GAP + (this.hoverNudge ? 3.0F * this.hover[i] : 0.0F) - 10.0F * (1.0F - ease(show));
         // 宽屏上条目不拉到屏幕右缘：人数 / 状态点和名字保持在一起。
         // 关掉 alpha 测试：GUI 里默认丢弃不透明度 < 0.1 的像素，文字 / 图标 / 头像淡入时会从 10% 直接"跳"出来
         GlStateManager.disableAlpha();
         painter.paint(i, tx, dy, this.alignRight ? this.rowRight - tx : Math.min(MAX_ROW, this.labelRight - tx), h, sel, show);
         GlStateManager.enableAlpha();
      }

      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   /** 轨道细线：比可见范围略长一点，两端渐隐（同主菜单）；grow < 1 时从起点那颗点向两端延伸出来。 */
   private void drawArc(float grow) {
      if (grow <= 0.0F || this.count == 0) {
         return;
      }

      float full = this.half + 0.12F;
      float reach = (full + Math.abs(this.pivotAngle)) * grow;
      float start = Math.max(-full, this.pivotAngle - reach);
      float end = Math.min(full, this.pivotAngle + reach);
      MenuStyle.drawOrbitArc(this.cx, this.cy, this.orbit, -full, full, start, end, 1.0F);
   }

   private static Color mix(Color a, Color b, float t) {
      return new Color(
         (int)(a.getRed() + (b.getRed() - a.getRed()) * t), (int)(a.getGreen() + (b.getGreen() - a.getGreen()) * t), (int)(a.getBlue() + (b.getBlue() - a.getBlue()) * t)
      );
   }

   private static float clamp(float v, float lo, float hi) {
      return Math.max(lo, Math.min(hi, v));
   }

   private static float ease(float t) {
      float u = 1.0F - t;
      return 1.0F - u * u * u;
   }
}
