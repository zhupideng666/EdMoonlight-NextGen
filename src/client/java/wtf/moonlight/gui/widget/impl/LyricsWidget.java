package wtf.moonlight.gui.widget.impl;

import wtf.moonlight.util.render.MoonDraw;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector2f;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.click.dropdown.HudEditor;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.display.LyricsHud;
import wtf.moonlight.music.core.MusicCore;
import wtf.moonlight.music.core.lyric.LyricStore;
import wtf.moonlight.music.core.lyric.Lyrics;
import wtf.moonlight.music.core.player.PlaybackState;
import wtf.moonlight.music.core.player.Spectrum;
import wtf.moonlight.music.render.TextureBridge;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.RenderContext;
import wtf.moonlight.util.render.legacy.GlStateManager;
import static wtf.moonlight.util.MathUtil.clamp01;
import static wtf.moonlight.util.render.animations.Ease.easeOutCubic;
import static wtf.moonlight.util.render.animations.Ease.smoothstep;
import static wtf.moonlight.util.render.ColorUtil.withAlpha;

/**
 * 双行紧凑歌词条：
 * <pre>
 * ╭──────────────────────────────╮
 * │ ┌──┐ 当前句（逐字填亮）  │
 * │ └──┘ 翻译 / 下一句（小、淡）  │
 * │  ━━━━━━━━────────────  │  ← 文字下方的圆角细条是进度
 * ╰──────────────────────────────╯
 * </pre>
 * <ul>
 *  <li>换句时整组两行向上滑出淡出，新的一组从下面滑进来；</li>
 *  <li>有逐字时间（YRC）时按字从左往右填亮，唱过的字微微上浮；</li>
 *  <li>切歌后头几秒、歌词还没到或没有歌词时显示歌名 / 歌手；前奏和长间奏显示三个呼吸的圆点；</li>
 *  <li>暂停时封面压暗、盖两道竖条；没有封面时是一张会转的小黑胶。</li>
 * </ul>
 * 只读 PlaybackState 快照和 LyricStore；HUD 编辑器里没在放歌时用一段示例歌词预览。
 */
public class LyricsWidget extends Widget {
   private static final float PAD = 6.0F;
   private static final float RADIUS = 8.0F;
   private static final float COVER = 26.0F;
   private static final float COVER_RADIUS = 5.0F;
   private static final float COVER_GAP = 7.0F;
  /** 两行文字的竖直中心（相对内容区顶部）。 */
   private static final float ROW1_Y = 8.0F;
   private static final float ROW2_Y = 19.5F;
  /** 开着进度条时两行的位置：整体上移，给底部的进度条留出位置。 */
   private static final float ROW1_Y_BAR = 6.5F;
   private static final float ROW2_Y_BAR = 16.0F;
   private static final float MAIN_SIZE = 15.0F;
   private static final float SUB_SIZE = 11.5F;
   private static final float BAR_H = 2.0F;
  /** 当前句里还没唱到的字 / 第二行的透明度。 */
   private static final float UNSUNG = 0.42F;
   private static final float SUB_ALPHA = 0.55F;
  /** 换句动画：时长、滑动距离。 */
   private static final float SWAP_MS = 320.0F;
   private static final float SWAP_SHIFT = 7.0F;
  /** 切歌后显示歌名的时长。 */
   private static final long TITLE_MS = 2500L;
  /** 行切换提前一点，滑入动画走完时刚好开唱。 */
   private static final long LEAD_MS = 160L;
  /** 前奏 / 逐字歌词的行间空白超过这么长就插入间奏圆点。 */
   private static final long PRELUDE_MS = 2500L;
   private static final long INTERLUDE_MS = 4500L;
   private static final int COVER_PX = 128;
  /** 第二行 / 第一行显示的是歌名卡片（不是某一句歌词）。 */
   private static final int TITLE = -2;
   private static final int NONE = Integer.MIN_VALUE;

  /** 一个槽位：歌词行，或 line == null 的间奏圆点。 */
   private record Item(long start, long end, Lyrics.Line line) {
   }

  /** 这一帧要画的内容。 */
   private record Content(long songId, String title, String artist, String cover, long position, long duration,
                          boolean paused, LyricStore.Status status, Lyrics lyrics) {
   }

   private Content content;
   private long builtSong = Long.MIN_VALUE;
   private Lyrics builtLyrics;
   private List<Item> items = List.of();
   private long songShownAt;
  /** 正在显示 / 正在滑出的那一组（items 下标或 TITLE）。 */
   private int shown = NONE;
   private int leaving = NONE;
   private long swappedAt;
   private float visibility;
   private float pauseFade;
   private long lastNanos;
  /** 无封面时那张小唱片的转角（度），播放时转、暂停时停。 */
   private float spin;
  /** 本帧是否不画背景（文字加阴影）。 */
   private boolean bare;
  /** 背景频谱：引擎给的原始电平、平滑后的显示电平、平滑后的激昂度（0..1）。 */
   private final float[] vizRaw = new float[Spectrum.VIZ_BANDS];
   private final float[] vizTarget = new float[Spectrum.VIZ_BANDS];
   private final float[] vizLevels = new float[Spectrum.VIZ_BANDS];
   private final float[] vizBars = new float[Spectrum.VIZ_BANDS * 5];
   private float arousal = 0.4F;
  /** 本帧两行文字的竖直中心（相对内容区顶部）。 */
   private float row1Y = ROW1_Y;
   private float row2Y = ROW2_Y;

   public LyricsWidget() {
      super("Lyrics", 16);
      this.x = 0.5F;
      this.y = 0.8F;
      this.width = 200.0F;
      this.height = COVER + PAD * 2.0F;
   }

   private LyricsHud hud() {
      return INSTANCE.getModuleManager().getModule(LyricsHud.class);
   }

  // ---------------------------------------------------------------- 状态

   private static Content live() {
      MusicCore core = MusicCore.get();
      if (core == null) {
         return null;
      }

      PlaybackState s = core.player().snapshot();
      if (!s.hasTrack()) {
         return null;
      }

      long id = s.song().id();
      LyricStore.Entry e = core.lyrics().current(id);
      if (e.status() == LyricStore.Status.NONE) {
         core.lyrics().request(id);
         e = new LyricStore.Entry(id, LyricStore.Status.LOADING, Lyrics.EMPTY);
      }

      boolean paused = s.status() != PlaybackState.Status.PLAYING;
      String cover = s.song().album() == null ? null : s.song().album().picUrl();
      return new Content(id, s.song().name(), s.song().artistText(), cover, s.positionMs(), s.durationMs(), paused, e.status(), e.lyrics());
   }

   private void tick() {
      long now = System.nanoTime();
      float dt = this.lastNanos == 0L ? 0.0F : Math.min(0.1F, (now - this.lastNanos) / 1.0E9F);
      this.lastNanos = now;
      Content c = live();
      if (c == null && HudEditor.isEditing()) {
         c = Demo.content();
      }

  // 歌停了：留着最后一帧内容淡出
      boolean wanted = c != null;
      if (c != null) {
         this.content = c;
      }

      this.visibility = approach(this.visibility, wanted ? 1.0F : 0.0F, dt * 6.0F);
      if (this.content == null) {
         return;
      }

      c = this.content;
      long nowMs = System.currentTimeMillis();
      if (c.songId() != this.builtSong) {
  // 换歌：旧歌的那组不滑出（数据已经换了），新歌从歌名卡片开始
         this.builtSong = c.songId();
         this.songShownAt = nowMs;
         this.shown = NONE;
         this.leaving = NONE;
      }

      if (c.lyrics() != this.builtLyrics) {
         this.builtLyrics = c.lyrics();
         this.items = buildItems(c.lyrics());
      }

      this.pauseFade = approach(this.pauseFade, c.paused() ? 1.0F : 0.0F, dt * 6.0F);
      if (wanted && !c.paused()) {
         this.spin = (this.spin + dt * 90.0F) % 360.0F;
      }

      this.stepViz(c, wanted, dt);
      int key = this.keyFor(c, nowMs);
      if (key != this.shown) {
         this.leaving = this.shown;
         this.shown = key;
         this.swappedAt = nowMs;
      }
   }

  /**
  * 背景频谱和激昂度：按播放位置取引擎算好的那一段（和出声同步），条上升快、回落慢；激昂度约 1.2 秒平滑，颜色缓慢过渡。
  * 暂停 / 没取到数据时条落回去，激昂度保持不变。HUD 编辑器预览里用正弦假装在放，激昂度约 18 秒走一个来回，能看到颜色变化。
  */
   private void stepViz(Content c, boolean wanted, float dt) {
      java.util.Arrays.fill(this.vizTarget, 0.0F);
      float targetArousal = -1.0F;
      if (wanted && !c.paused()) {
         if (c.songId() < 0L) {
            double t = System.currentTimeMillis() / 1000.0;
            for (int b = 0; b < this.vizTarget.length; b++) {
               float tilt = 1.0F - 0.45F * b / this.vizTarget.length;
               this.vizTarget[b] = tilt * (0.25F + 0.6F * (float)Math.abs(Math.sin(t * 1.9 + b * 0.55) * Math.sin(t * 0.7 + b * 0.21)));
            }

            targetArousal = 0.5F + 0.5F * (float)Math.sin(t * 0.35);
         } else {
            MusicCore core = MusicCore.get();
            Spectrum sp = core == null ? null : core.player().spectrum();
            float a = sp == null ? -1.0F : sp.vizAt(c.position() * 1000L, this.vizRaw);
            if (a >= 0.0F) {
               System.arraycopy(this.vizRaw, 0, this.vizTarget, 0, this.vizRaw.length);
               targetArousal = a;
            }
         }
      }

      float up = 1.0F - (float)Math.exp(-dt * 30.0F);
      float down = 1.0F - (float)Math.exp(-dt * 8.0F);
      for (int b = 0; b < this.vizLevels.length; b++) {
         float target = this.vizTarget[b];
         this.vizLevels[b] += (target - this.vizLevels[b]) * (target > this.vizLevels[b] ? up : down);
      }

      if (targetArousal >= 0.0F) {
         this.arousal += (targetArousal - this.arousal) * (1.0F - (float)Math.exp(-dt / 1.2F));
      }
   }

  /** 现在该显示哪一组：切歌头几秒、还没到第一句、没有歌词时是歌名卡片，否则是当前槽位。 */
   private int keyFor(Content c, long nowMs) {
      if (this.items.isEmpty() || nowMs - this.songShownAt < TITLE_MS && c.songId() >= 0L) {
         return TITLE;
      }

      int cur = indexAt(this.items, c.position() + LEAD_MS);
      return cur < 0 ? TITLE : cur;
   }

   private static List<Item> buildItems(Lyrics lyrics) {
      List<Lyrics.Line> lines = lyrics.lines();
      List<Item> out = new ArrayList<>(lines.size() + 4);
      if (lines.isEmpty()) {
         return out;
      }

      if (lines.get(0).start() > PRELUDE_MS) {
         out.add(new Item(0L, lines.get(0).start(), null));
      }

      for (int i = 0; i < lines.size(); i++) {
         Lyrics.Line line = lines.get(i);
         out.add(new Item(line.start(), line.end(), line));
  // 只有逐字歌词知道一行在哪结束
         if (line.timedWords() && i + 1 < lines.size() && lines.get(i + 1).start() - line.end() > INTERLUDE_MS) {
            out.add(new Item(line.end(), lines.get(i + 1).start(), null));
         }
      }

      return out;
   }

   private static int indexAt(List<Item> items, long pos) {
      int lo = 0;
      int hi = items.size() - 1;
      int found = -1;
      while (lo <= hi) {
         int mid = (lo + hi) >>> 1;
         if (items.get(mid).start() <= pos) {
            found = mid;
            lo = mid + 1;
         } else {
            hi = mid - 1;
         }
      }

      return found;
   }

   @Override
   protected void updateSize() {
      this.tick();
      this.width = this.hud().width.getValue();
      this.height = COVER + PAD * 2.0F;
   }

   @Override
   public boolean shouldRender() {
      LyricsHud hud = this.hud();
      if (hud == null || !hud.isEnabled()) {
         return false;
      }

  // 淡出也在 updateSize 里推进：只要还有内容，或者有歌 / 正在编辑，就继续画
      return this.visibility > 0.004F || live() != null || HudEditor.isEditing();
   }

  // ---------------------------------------------------------------- 绘制

   @Override
   public void onShader(Shader2DEvent event) {
      if (this.content == null || this.visibility <= 0.004F) {
         return;
      }

      String bg = this.hud().background.getValue();
      if (bg.equals("None") || bg.equals("Dark") && event.getShaderType() == Shader2DEvent.ShaderType.BLUR) {
         return;
      }

      RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, RADIUS, new Color(0, 0, 0, Math.round(255 * this.visibility)));
   }

   @Override
   public void render() {
      Content c = this.content;
      float a = this.visibility;
      if (c == null || a <= 0.004F) {
         return;
      }

      LyricsHud hud = this.hud();
      float x = this.renderX;
      float y = this.renderY;
      float w = this.width;
      float h = this.height;
      String bg = hud.background.getValue();
      this.bare = bg.equals("None");
      if (bg.equals("Blur")) {
         Draw2D.round(x, y, w, h, RADIUS, withAlpha(0x0C0C10, 0.38F * a));
      } else if (bg.equals("Dark")) {
         Draw2D.round(x, y, w, h, RADIUS, withAlpha(0x0E0E12, 0.82F * a));
      }

      if (!this.bare) {
         Draw2D.roundOutline(x, y, w, h, RADIUS, 0.6F, withAlpha(0xFFFFFF, 0.07F * a));
      }

  // 全屏模式由 LyricsBackdropWidget 画在其它 HUD 下面
      if (hud.visualizer.get() && !hud.fullscreenViz.get()) {
         this.drawViz(hud, x, y, w, h, a);
      }

      float top = y + PAD;
      float textX = x + PAD;
      if (hud.cover.get()) {
         this.drawCover(c, x + PAD, top, COVER, COVER_RADIUS, a);
         textX += COVER + COVER_GAP;
      }

      float textW = x + w - PAD - textX;
      boolean progress = hud.progress.get();
  // 有进度条时两行文字上移，进度条的底边和封面底边对齐
      this.row1Y = progress ? ROW1_Y_BAR : ROW1_Y;
      this.row2Y = progress ? ROW2_Y_BAR : ROW2_Y;
      float rowsH = progress ? COVER - BAR_H - 2.5F : COVER;
      this.drawRows(c, hud, textX, top, textW, rowsH, a);
      if (progress) {
         this.drawProgress(c, textX, top + COVER - BAR_H, textW, a);
      }
   }

  /**
  * 背景频谱：VIZ_BANDS 根圆头条从卡片底边升起，裁剪在卡片圆角里，画在封面和文字下面。
  * 每根条下浓上淡；颜色要么跟着激昂度在平缓色 → 激昂色之间走（按色相插值，中间不发灰），要么是固定色。
  */
  /** 频谱颜色（0xRRGGBB）：跟着激昂度在平缓色 → 激昂色之间走，或固定色。 */
   int vizRgb(LyricsHud hud) {
      return hud.arousalColor.get()
         ? lerpHue(hud.calmColor.get().getRGB(), hud.intenseColor.get().getRGB(), smoothstep(clamp01(this.arousal)))
         : hud.vizColor.get().getRGB() & 0xFFFFFF;
   }

  /** 给全屏频谱读：平滑后的电平（只读，别改）。 */
   float[] vizLevels() {
      return this.vizLevels;
   }

  /** 卡片的淡入淡出（全屏频谱跟着一起出现、消失）。 */
   float visibility() {
      return this.visibility;
   }

   private void drawViz(LyricsHud hud, float x, float y, float w, float h, float a) {
      float opacity = hud.vizOpacity.getValue() * a;
      if (opacity <= 0.004F) {
         return;
      }

      int rgb = this.vizRgb(hud);
      int n = this.vizLevels.length;
      float gap = 1.5F;
      float inset = RADIUS * 0.5F;
      float bw = (w - inset * 2.0F - gap * (n - 1)) / n;
      if (bw <= 0.5F) {
         return;
      }

      float maxH = h - 6.0F;
      float bottom = y + h;
      int topColor = withAlpha(rgb, opacity * 0.25F);
      int baseColor = withAlpha(rgb, opacity);
      Draw2D.pushClip(x, y, w, h, RADIUS);
      try {
         float bx = x + inset;
         float r = bw / 2.0F;
         int count = 0;
         for (int b = 0; b < n; b++) {
            float bh = maxH * clamp01(this.vizLevels[b]);
            if (bh >= 0.8F) {
  // 往下多画一个圆头：底端的圆角被卡片下沿裁掉，看起来是从边上长出来的
               int o = count++ * 5;
               this.vizBars[o] = bx;
               this.vizBars[o + 1] = bottom - bh;
               this.vizBars[o + 2] = bw;
               this.vizBars[o + 3] = bh + r;
               this.vizBars[o + 4] = r;
            }

            bx += bw + gap;
         }
         Draw2D.roundGradientBars(this.vizBars, count, topColor, baseColor);
      } finally {
         Draw2D.popClip();
      }
   }

  /** 两个颜色按色相最短路径插值（饱和度、明度线性）；有一端接近灰白时退回 RGB 插值。 */
   private static int lerpHue(int from, int to, float t) {
      float[] a = Color.RGBtoHSB(from >> 16 & 0xFF, from >> 8 & 0xFF, from & 0xFF, null);
      float[] b = Color.RGBtoHSB(to >> 16 & 0xFF, to >> 8 & 0xFF, to & 0xFF, null);
      if (a[1] < 0.08F || b[1] < 0.08F) {
         int r = Math.round((from >> 16 & 0xFF) + ((to >> 16 & 0xFF) - (from >> 16 & 0xFF)) * t);
         int g = Math.round((from >> 8 & 0xFF) + ((to >> 8 & 0xFF) - (from >> 8 & 0xFF)) * t);
         int bl = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
         return r << 16 | g << 8 | bl;
      }

      float dh = b[0] - a[0];
      if (dh > 0.5F) {
         dh -= 1.0F;
      } else if (dh < -0.5F) {
         dh += 1.0F;
      }

      float hue = a[0] + dh * t;
      return Color.HSBtoRGB(hue - (float)Math.floor(hue), a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t) & 0xFFFFFF;
   }

  /** 两行文字区：正在显示的那组从下方滑入，上一组向上滑出；裁剪在文字区内。 */
   private void drawRows(Content c, LyricsHud hud, float x, float top, float w, float rowsH, float a) {
      float t = this.leaving == NONE ? 1.0F : easeOutCubic(clamp01((System.currentTimeMillis() - this.swappedAt) / SWAP_MS));
  // 下沿裁到进度条上方：滑进来的那组不会压到进度条
      Draw2D.pushClip(x - 1.0F, top - 2.0F, w + 2.0F, rowsH + 2.0F, 0.0F);
      try {
         if (t < 1.0F && this.leaving != NONE) {
            this.drawGroup(c, hud, this.leaving, false, x, top - SWAP_SHIFT * t, w, a * (1.0F - t));
         }

         this.drawGroup(c, hud, this.shown, true, x, top + SWAP_SHIFT * (1.0F - t), w, a * t);
      } finally {
         Draw2D.popClip();
      }
   }

  /**
  * 画一组两行。
  * @param current 是否是正在显示的那组（滑出的旧组不做逐字进度，整句保持唱完的样子）
  */
   private void drawGroup(Content c, LyricsHud hud, int key, boolean current, float x, float top, float w, float a) {
      if (a <= 0.004F || key == NONE) {
         return;
      }

      FontRenderer main = Fonts.interSemiBold.get(MAIN_SIZE);
      FontRenderer sub = Fonts.interMedium.get(SUB_SIZE);
      float row1 = top + this.row1Y;
      float row2 = top + this.row2Y;
      int subColor = withAlpha(0xFFFFFF, SUB_ALPHA * a);
      if (key == TITLE || key < 0 || key >= this.items.size()) {
         String status = switch (c.status()) {
            case LOADING -> "歌词加载中…";
            case FAILED -> "歌词加载失败";
            default -> this.items.isEmpty() ? "暂无歌词" : "";
         };
         String second = status.isEmpty() ? c.artist() : c.artist().isEmpty() ? status : c.artist() + " · " + status;
         this.line(main, MAIN_SIZE, fit(main, c.title(), w), x, row1, 1.0F, withAlpha(0xFFFFFF, a));
         this.line(sub, SUB_SIZE, fit(sub, second, w), x, row2, 1.0F, subColor);
         return;
      }

      Item item = this.items.get(key);
      int fill = hud.accentFill.get() ? this.setting.color() : 0xFFFFFF;
      if (item.line() == null) {
         this.drawDots(item, c.position(), x, row1, a, current, fill);
      } else {
         Lyrics.Line line = item.line();
         float tw = main.getStringWidth(line.text());
  // 太长的句子先缩一点，再不行就截断（截断后不再逐字）
         float fitScale = tw <= 0.0F ? 1.0F : Math.min(1.0F, w / tw);
         String shownText = line.text();
         boolean perWord = hud.karaoke.get() && line.timedWords();
         if (fitScale < 0.75F) {
            fitScale = 0.75F;
            shownText = fit(main, line.text(), w / fitScale);
            perWord = false;
         }

         if (perWord) {
            long pos = current ? c.position() : Long.MAX_VALUE;
            this.drawWords(main, line, pos, x, row1, fitScale, withAlpha(0xFFFFFF, UNSUNG * a), withAlpha(fill, a));
         } else {
            this.line(main, MAIN_SIZE, shownText, x, row1, fitScale, withAlpha(0xFFFFFF, a));
         }
      }

  // 第二行：这句的翻译；没有翻译就是下一句的原文
      String second = "";
      if (item.line() != null && hud.translation.get() && !item.line().translation().isEmpty()) {
         second = item.line().translation();
      } else {
         for (int i = key + 1; i < this.items.size(); i++) {
            Lyrics.Line next = this.items.get(i).line();
            if (next != null) {
               second = next.text();
               break;
            }
         }
      }

      if (!second.isEmpty()) {
         this.line(sub, SUB_SIZE, fit(sub, second, w), x, row2, 1.0F, subColor);
      }
   }

  /** 进度：文字列下方一条独立的圆角细条（两端圆头），和卡片边缘不接触。 */
   private void drawProgress(Content c, float x, float y, float w, float a) {
      float p = c.duration() <= 0L ? 0.0F : clamp01((float)c.position() / c.duration());
      float r = BAR_H / 2.0F;
      Draw2D.round(x, y, w, BAR_H, r, withAlpha(0xFFFFFF, 0.14F * a));
  // 填充至少一个圆头宽，开头那一小段也是圆的
      float fill = Math.max(BAR_H, w * p);
      if (p > 0.0F) {
         int accent = this.setting.color();
         Draw2D.roundGradient(x, y, fill, BAR_H, r, withAlpha(accent, 0.6F * a), withAlpha(accent, a), withAlpha(accent, 0.6F * a), withAlpha(accent, a));
      }
   }

  /**
  * 逐字填亮：每个字先画一层暗色，再按这个字自己的进度从左往右盖一层亮色（柔边裁剪）；唱过的字上浮一点。
  */
   private void drawWords(FontRenderer font, Lyrics.Line line, long pos, float x, float cy, float s, int dimColor, int brightColor) {
      boolean linear = FontRenderer.linearFilter;
      GlStateManager.pushMatrix();
      try {
         GlStateManager.translate(x, cy, 0.0F);
         GlStateManager.scale(s, s, 1.0F);
         FontRenderer.linearFilter = linear || Math.abs(s - 1.0F) > 1.0E-3F;
         float baseY = MoonDraw.textOffset(MAIN_SIZE);
         float wx = 0.0F;
         for (Lyrics.Word word : line.words()) {
            float ww = font.getStringWidth(word.text());
            float p = word.duration() <= 0L ? (pos >= word.start() ? 1.0F : 0.0F) : clamp01((float)(pos - word.start()) / word.duration());
            float wy = baseY - 1.0F * easeOutCubic(p);
            if (p < 1.0F) {
               this.text(font, word.text(), wx, wy, dimColor);
            }

            if (p >= 1.0F) {
               this.text(font, word.text(), wx, wy, brightColor);
            } else if (p > 0.0F) {
               this.softWipe(font, word.text(), wx, wy, ww, p, brightColor);
            }

            wx += ww;
         }
      } finally {
         FontRenderer.linearFilter = linear;
         GlStateManager.popMatrix();
      }
   }

  /** 亮色只画到进度位置：硬裁剪 + 裁剪边前 4px 的透明度渐变，看起来是一道柔和的扫光。 */
   private void softWipe(FontRenderer font, String s, float x, float y, float w, float p, int color) {
      float edge = x + w * p;
      float feather = 4.0F;
      var g = RenderContext.graphics();
      Vector2f a = new Vector2f();
      Vector2f b = new Vector2f();
      if (g != null) {
         g.pose().transformPosition(edge - feather, 0.0F, a);
         g.pose().transformPosition(edge + 1.0F, 0.0F, b);
      }

      float x0 = a.x;
      float x1 = Math.max(b.x, x0 + 0.01F);
      Draw2D.pushClip(x - 2.0F, -MAIN_SIZE, w * p + 1.0F + 2.0F, MAIN_SIZE * 2.0F, 0.0F);
      Draw2D.pushColorMapper((argb, vx, vy) -> {
         float t = g == null ? 1.0F : clamp01((x1 - vx) / (x1 - x0));
         int alpha = Math.round((argb >>> 24) * t);
         return alpha << 24 | argb & 0xFFFFFF;
      });
      try {
         this.text(font, s, x, y, color);
      } finally {
         Draw2D.popColorMapper();
         Draw2D.popClip();
      }
   }

  /** 间奏：三个圆点随间奏进度依次点亮、轻轻呼吸，快结束时一起收起来。 */
   private void drawDots(Item item, long pos, float x, float cy, float a, boolean current, int fill) {
      long span = Math.max(1L, item.end() - item.start());
      float q = current ? clamp01((float)(pos - item.start()) / span) : 1.0F;
      float closing = current ? clamp01((item.end() - pos) / 450.0F) : 1.0F;
      float breathe = 1.0F + 0.14F * (float)Math.sin(System.currentTimeMillis() / 1000.0 * Math.PI * 1.25);
      float r = 2.0F * breathe * (0.35F + 0.65F * closing);
      float gap = 7.0F;
      for (int k = 0; k < 3; k++) {
         float lit = clamp01(q * 3.0F - k);
         float alpha = (0.3F + 0.7F * lit) * a;
         if (r > 0.2F) {
            Draw2D.circle(x + 2.2F + gap * k, cy, r, withAlpha(lit > 0.5F ? fill : 0xFFFFFF, alpha));
         }
      }
   }

  /** 左对齐、竖直居中于 cy 的一行，可整体缩放。 */
   private void line(FontRenderer font, float size, String s, float x, float cy, float scale, int color) {
      if ((color >>> 24) == 0 || s.isEmpty()) {
         return;
      }

      if (Math.abs(scale - 1.0F) < 1.0E-3F) {
         this.text(font, s, x, cy + MoonDraw.textOffset(size), color);
         return;
      }

      boolean linear = FontRenderer.linearFilter;
      GlStateManager.pushMatrix();
      try {
         GlStateManager.translate(x, cy, 0.0F);
         GlStateManager.scale(scale, scale, 1.0F);
         FontRenderer.linearFilter = true;
         this.text(font, s, 0.0F, MoonDraw.textOffset(size), color);
      } finally {
         FontRenderer.linearFilter = linear;
         GlStateManager.popMatrix();
      }
   }

  /** 字体渲染器把 alpha = 0 当成不透明，所以完全透明的直接不画；无背景时垫一层阴影。 */
   private void text(FontRenderer font, String s, float x, float y, int color) {
      int alpha = color >>> 24;
      if (alpha == 0 || s.isEmpty()) {
         return;
      }

      if (this.bare) {
         int shadow = Math.round(alpha * 0.5F);
         if (shadow > 0) {
            font.drawString(s, x + 0.6F, y + 0.6F, shadow << 24);
         }
      }

      font.drawString(s, x, y, color);
   }

   private void drawCover(Content c, float x, float y, float size, float radius, float alpha) {
      MusicCore core = MusicCore.get();
      String url = c.cover();
      int texture = url == null || url.isEmpty() || core == null
         ? -1
         : TextureBridge.INSTANCE.get("cover:" + url + "#" + COVER_PX, () -> core.images().get(url, COVER_PX), true);
      if (texture < 0) {
         this.drawVinyl(x + size / 2.0F, y + size / 2.0F, size / 2.0F, alpha);
      } else {
         GlStateManager.enableTexture2D();
         GlStateManager.bindTexture(texture);
         RoundedUtil.drawRoundTextured(x, y, size, size, radius, alpha);
      }

  // 暂停：封面压暗 + 两道竖条
      float p = this.pauseFade * alpha;
      if (p > 0.01F) {
         float cx = x + size / 2.0F;
         float cy = y + size / 2.0F;
         if (texture < 0) {
            Draw2D.circle(cx, cy, size / 2.0F, withAlpha(0x000000, 0.45F * p));
         } else {
            Draw2D.round(x, y, size, size, radius, withAlpha(0x000000, 0.45F * p));
         }

         Draw2D.round(cx - 3.0F, cy - 4.0F, 2.0F, 8.0F, 1.0F, withAlpha(0xFFFFFF, 0.9F * p));
         Draw2D.round(cx + 1.0F, cy - 4.0F, 2.0F, 8.0F, 1.0F, withAlpha(0xFFFFFF, 0.9F * p));
      }
   }

  /**
  * 没有封面时的占位：一张小黑胶。深色盘面 + 几道很淡的纹路，两道反光随转角转动，
  * 中间是主题色的圆标和一个小白点（看得出它在转），正中是轴孔。
  */
   private void drawVinyl(float cx, float cy, float r, float alpha) {
      Draw2D.circle(cx, cy, r, withAlpha(0x141417, 0.96F * alpha));
      int sheen = withAlpha(0xFFFFFF, 0.075F * alpha);
      float sheenR = r - 1.2F;
      float sheenW = r * 0.5F;
      arcWrapped(cx, cy, sheenR, sheenW, this.spin, 48.0F, sheen);
      arcWrapped(cx, cy, sheenR, sheenW, this.spin + 180.0F, 48.0F, sheen);
      int groove = withAlpha(0xFFFFFF, 0.06F * alpha);
      Draw2D.circleOutline(cx, cy, r * 0.86F, 0.35F, groove);
      Draw2D.circleOutline(cx, cy, r * 0.72F, 0.35F, groove);
      Draw2D.circleOutline(cx, cy, r * 0.58F, 0.35F, groove);
      Draw2D.circleOutline(cx, cy, r, 0.5F, withAlpha(0xFFFFFF, 0.12F * alpha));
      float label = r * 0.4F;
      Draw2D.circle(cx, cy, label, withAlpha(this.setting.color(), alpha));
      Draw2D.circleOutline(cx, cy, label, 0.4F, withAlpha(0x000000, 0.25F * alpha));
      double rad = Math.toRadians(this.spin);
      float dot = label * 0.62F;
      Draw2D.circle(cx + (float)Math.sin(rad) * dot, cy - (float)Math.cos(rad) * dot, 0.7F, withAlpha(0xFFFFFF, 0.8F * alpha));
      Draw2D.circle(cx, cy, 0.9F, withAlpha(0x0E0E10, alpha));
   }

  /** Draw2D.arc 只认 0–360 内的区间：跨过 12 点钟的弧拆成两段。 */
   private static void arcWrapped(float cx, float cy, float r, float thickness, float start, float sweep, int color) {
      float a0 = (start % 360.0F + 360.0F) % 360.0F;
      float a1 = a0 + sweep;
      if (a1 <= 360.0F) {
         Draw2D.arc(cx, cy, r, thickness, a0, a1, color);
      } else {
         Draw2D.arc(cx, cy, r, thickness, a0, 360.0F, color);
         Draw2D.arc(cx, cy, r, thickness, 0.0F, a1 - 360.0F, color);
      }
   }

  // ---------------------------------------------------------------- 工具

   private static float approach(float current, float target, float step) {
      return current < target ? Math.min(target, current + step) : Math.max(target, current - step);
   }

   private static String fit(FontRenderer font, String text, float maxW) {
      if (font.getStringWidth(text) <= maxW) {
         return text;
      }

      String ellipsis = "…";
      float budget = maxW - font.getStringWidth(ellipsis);
      StringBuilder out = new StringBuilder();
      for (int i = 0; i < text.length(); i++) {
         char ch = text.charAt(i);
         if (font.getStringWidth(out.toString() + ch) > budget) {
            break;
         }

         out.append(ch);
      }

      return out + ellipsis;
   }

  /** HUD 编辑器里的示例：四行带逐字时间和翻译的歌词，循环播放。 */
   private static final class Demo {
      private static final long LINE_MS = 3200L;
      private static final long CYCLE_MS = LINE_MS * 4L + 2800L;
      private static final Lyrics LYRICS = build();

      private static Lyrics build() {
         String[][] rows = {
            {"月光落在你的窗前", "Moonlight falls upon your window"},
            {"把夜晚写成一首歌", "Turning the night into a song"},
            {"风吹过安静的街", "Wind drifts down the quiet street"},
            {"我还在等你回头", "Still waiting for you to look back"}
         };
         List<Lyrics.Line> lines = new ArrayList<>();
         for (int i = 0; i < rows.length; i++) {
            long start = 2800L + i * LINE_MS;
            String text = rows[i][0];
            long per = 2600L / text.length();
            List<Lyrics.Word> words = new ArrayList<>();
            for (int k = 0; k < text.length(); k++) {
               words.add(new Lyrics.Word(start + k * per, per, String.valueOf(text.charAt(k))));
            }

            lines.add(new Lyrics.Line(start, start + per * text.length(), text, rows[i][1], List.copyOf(words)));
         }

         return new Lyrics(List.copyOf(lines));
      }

      static Content content() {
         long pos = System.currentTimeMillis() % CYCLE_MS;
         return new Content(-1L, "Moonlight", "EdMoonlight · 歌词预览", null, pos, CYCLE_MS, false, LyricStore.Status.READY, LYRICS);
      }
   }
}
