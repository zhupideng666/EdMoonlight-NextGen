package wtf.moonlight.util.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 一个进度条数据源（AutoGapple / BackTrack / Timer / Blink 各持有一个），每帧 submit 一次；
 * 由 ProgressBarWidget 统一画成 "fill-the-pill"：整行胶囊就是轨道，主题色从左往右填满，文字直接压在上面。
 * 动画状态（展开程度 appear、显示进度 fill）由控件每帧推进，不用 ContinualAnimation：
 * 它每帧都会重启一段 smoothstep（起始斜率为 0），持续调用时展开/收起会一直慢吞吞地爬、收不干净。
 */
public class ProgressBarRenderer {
   public static final float WIDTH = 120.0F;
   /** 卡片内边距；卡片圆角 = 行圆角 + 内边距，内外圆角同心 */
   public static final float PAD = 4.0F;
   public static final float ROW_HEIGHT = 16.0F;
   public static final float ROW_GAP = 3.0F;
   public static final float RADIUS = ROW_HEIGHT / 2.0F + PAD;
   /** 文字到胶囊左右边缘的距离 */
   public static final float TEXT_INSET = 7.0F;
   /** 展开 / 收起时长 */
   public static final int SHOW_MS = 240;
   public static final int HIDE_MS = 200;
   public static final int FADE_MS = HIDE_MS;
   /** 超过这么久没 submit 就当作已关闭，开始收起 */
   public static final long STALE_MS = 100L;
   private static final List<ProgressBarRenderer> REGISTRY = new ArrayList<>();
   private static long nextSeq;
   private final int priority;
   public String title = "";
   public String valueText;
   public float progress;
   public boolean show;
   public long lastRenderTime;
   public long seq;
   /** 展开程度 0..1（按时间缓动，控件每帧调用 tick 推进） */
   public float appear;
   /** 显示中的进度（向 progress 指数逼近） */
   public float fill;
   private boolean target;
   private float animFrom;
   private long animStart;

   public ProgressBarRenderer(int priority) {
      this.priority = priority;
      REGISTRY.add(this);
      REGISTRY.sort(Comparator.comparingInt(r -> -r.priority));
   }

   /** 不进注册表的行：HUD 编辑器里没有模块开启时用来预览样式。 */
   public ProgressBarRenderer(String title, float progress) {
      this.priority = 0;
      this.title = title;
      this.progress = progress;
      this.fill = progress;
      this.appear = 1.0F;
   }

   /** 当前是在展开（true）还是收起（false）。 */
   public boolean isShowing() {
      return this.target;
   }

   public void submit(String title, float progress, String valueText, boolean show) {
      long now = System.currentTimeMillis();
      // 只有彻底收起后再回来才重发序号，保证“谁先开启谁在上面”，短暂停顿/快速重开不会改变顺序
      if (show && this.appear <= 0.001F && !this.target) {
         this.seq = ++nextSeq;
      }

      this.title = title;
      this.progress = Float.isNaN(progress) ? 0.0F : Math.max(0.0F, Math.min(1.0F, progress));
      this.valueText = valueText;
      this.show = show;
      this.lastRenderTime = now;
   }

   /** 本行此刻是否应当显示（最近 submit 过且 show=true）。 */
   public boolean isActive(long now) {
      return this.show && now - this.lastRenderTime < STALE_MS;
   }

   /** 每帧推进动画；k 为本帧指数逼近系数（进度用）。 */
   public void tick(long now, float k) {
      boolean active = this.isActive(now);
      if (active != this.target) {
         // 目标变化时从当前值起步，中途反向也连续
         this.target = active;
         this.animFrom = this.appear;
         this.animStart = now;
         if (active && this.appear <= 0.001F) {
            // 新出现的行从 0 开始填充，不沿用上次残留的进度
            this.fill = 0.0F;
         }
      }

      float duration = active ? SHOW_MS : HIDE_MS;
      float t = Math.min(1.0F, (now - this.animStart) / duration);
      float to = active ? 1.0F : 0.0F;
      // 展开 ease-out（快出慢停），收起 ease-in-out
      float eased = active ? 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t) : (t < 0.5F ? 4.0F * t * t * t : 1.0F - (float)Math.pow(-2.0F * t + 2.0F, 3.0) / 2.0F);
      this.appear = this.animFrom + (to - this.animFrom) * eased;
      if (active) {
         this.fill = Math.abs(this.progress - this.fill) < 0.001F ? this.progress : this.fill + (this.progress - this.fill) * k;
      }
   }

   public static List<ProgressBarRenderer> getRenderers() {
      return REGISTRY;
   }
}
