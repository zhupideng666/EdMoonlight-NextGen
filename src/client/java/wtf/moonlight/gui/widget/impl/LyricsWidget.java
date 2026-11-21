package wtf.moonlight.gui.widget.impl;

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
import wtf.moonlight.music.render.TextureBridge;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.RenderContext;
import wtf.moonlight.util.render.legacy.GlStateManager;

/**
 * 歌词卡片：上面一行封面 / 歌名 / 剩余时间，中间几行歌词随播放平滑滚动，底部细进度条。
 * <ul>
 *   <li>当前行放大提亮，远离的行缩小变淡，到边缘淡出；</li>
 *   <li>有逐字时间（YRC）时按字从左往右填亮，唱过的字微微上浮；</li>
 *   <li>翻译显示在原文下面；长间奏（以及前奏）显示三个呼吸的圆点，随间奏进度依次点亮。</li>
 * </ul>
 * 只读 PlaybackState 快照和 LyricStore；HUD 编辑器里没在放歌时用一段示例歌词预览。
 */
public class LyricsWidget extends Widget {
   private static final float PAD = 10.0F;
   private static final float RADIUS = 9.0F;
   private static final float COVER = 24.0F;
   private static final float HEADER_GAP = 9.0F;
   private static final float MAIN_SIZE = 18.0F;
   private static final float TRANS_SIZE = 13.0F;
   private static final float SLOT_MAIN = 23.0F;
   private static final float SLOT_TRANS = 13.0F;
   private static final float BAR_GAP = 9.0F;
   private static final float BAR_H = 2.0F;
   /** 非当前行的透明度 / 缩放。 */
   private static final float DIM = 0.36F;
   private static final float SMALL = 0.8F;
   /** 行切换提前一点，滚动动画走完时刚好开唱。 */
   private static final long LEAD_MS = 160L;
   /** 前奏 / 逐字歌词的行间空白超过这么长就插入间奏圆点。 */
   private static final long PRELUDE_MS = 2500L;
   private static final long INTERLUDE_MS = 4500L;
   private static final int COVER_PX = 128;

   /** 一个可滚动的槽位：歌词行，或 line == null 的间奏圆点。 */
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
   private boolean anyTranslation;
   private float scroll = -1.0F;
   private float scrollVel;
   private float slotH = SLOT_MAIN;
   private float visibility;
   private long lastNanos;
   /** 本帧是否不画背景（文字加阴影）。 */
   private boolean bare;
   /** 无封面时那张小唱片的转角（度），播放时转、暂停时停。 */
   private float spin;

   public LyricsWidget() {
      super("Lyrics", 16);
      this.x = 0.5F;
      this.y = 0.72F;
      this.width = 260.0F;
      this.height = 90.0F;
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
      if (c.songId() != this.builtSong || c.lyrics() != this.builtLyrics) {
         boolean newSong = c.songId() != this.builtSong;
         this.builtSong = c.songId();
         this.builtLyrics = c.lyrics();
         this.items = buildItems(c.lyrics());
         this.anyTranslation = c.lyrics().lines().stream().anyMatch(l -> !l.translation().isEmpty());
         if (newSong) {
            this.scroll = -1.0F;
            this.scrollVel = 0.0F;
         }
      }

      if (wanted && !c.paused()) {
         this.spin = (this.spin + dt * 90.0F) % 360.0F;
      }

      boolean trans = this.hud().translation.get() && this.anyTranslation;
      this.slotH = approach(this.slotH, trans ? SLOT_MAIN + SLOT_TRANS : SLOT_MAIN, dt * 60.0F);
      if (wanted) {
         this.stepScroll(indexAt(this.items, c.position() + LEAD_MS), dt);
      }
   }

   /** 临界阻尼弹簧：快速跟上、不过冲。跳得太远（拖进度）直接贴近再滑过去。 */
   private void stepScroll(int target, float dt) {
      float t = target;
      if (Math.abs(t - this.scroll) > 4.0F) {
         this.scroll = t - Math.signum(t - this.scroll);
         this.scrollVel = 0.0F;
      }

      float k = 140.0F;
      float damping = 2.0F * (float)Math.sqrt(k);
      float remaining = dt;
      while (remaining > 0.0F) {
         float h = Math.min(remaining, 1.0F / 120.0F);
         float acc = k * (t - this.scroll) - damping * this.scrollVel;
         this.scrollVel += acc * h;
         this.scroll += this.scrollVel * h;
         remaining -= h;
      }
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

   private int lineCount() {
      return Math.max(1, Math.round(this.hud().lines.getValue()));
   }

   private float areaH() {
      return this.lineCount() * this.slotH;
   }

   @Override
   protected void updateSize() {
      this.tick();
      LyricsHud hud = this.hud();
      float h = PAD + this.areaH() + PAD;
      if (hud.songInfo.get()) {
         h += COVER + HEADER_GAP;
      }

      if (hud.progress.get()) {
         h += BAR_GAP + BAR_H;
      }

      this.width = hud.width.getValue();
      this.height = h;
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
      String bg = hud.background.getValue();
      this.bare = bg.equals("None");
      if (bg.equals("Blur")) {
         Draw2D.round(x, y, w, this.height, RADIUS, argb(0x0C0C10, 0.38F * a));
      } else if (bg.equals("Dark")) {
         Draw2D.round(x, y, w, this.height, RADIUS, argb(0x0E0E12, 0.82F * a));
      }

      if (!this.bare) {
         Draw2D.roundOutline(x, y, w, this.height, RADIUS, 0.6F, argb(0xFFFFFF, 0.07F * a));
      }

      float top = y + PAD;
      if (hud.songInfo.get()) {
         this.drawHeader(c, x + PAD, top, w - PAD * 2.0F, a);
         top += COVER + HEADER_GAP;
      }

      this.drawLyrics(c, hud, x, top, w, this.areaH(), a);
      if (hud.progress.get()) {
         float barY = top + this.areaH() + BAR_GAP;
         this.drawProgress(c, x + PAD, barY, w - PAD * 2.0F, a);
      }
   }

   private void drawHeader(Content c, float x, float y, float w, float a) {
      this.drawCover(c.cover(), x, y, COVER, 6.0F, a);
      FontRenderer tf = Fonts.interSemiBold.get(14.0F);
      FontRenderer af = Fonts.interMedium.get(12.0F);
      FontRenderer timeFont = Fonts.interMedium.get(11.0F);
      String time = "-" + clock(Math.max(0L, c.duration() - c.position()));
      float right = x + w;
      float timeW = timeFont.getStringWidth(time);
      float textX = x + COVER + 8.0F;
      float textW = right - timeW - 10.0F - textX;
      if (c.paused()) {
         // 暂停：时间左边两道小竖条
         float px = right - timeW - 8.0F;
         float cy = y + COVER / 2.0F;
         Draw2D.round(px, cy - 3.5F, 1.6F, 7.0F, 0.8F, argb(0xFFFFFF, 0.55F * a));
         Draw2D.round(px + 3.2F, cy - 3.5F, 1.6F, 7.0F, 0.8F, argb(0xFFFFFF, 0.55F * a));
         textW -= 8.0F;
      }

      this.text(tf, fit(tf, c.title(), textW), textX, y + 7.0F + HudCard.textOffset(14.0F), argb(0xFFFFFF, a));
      this.text(af, fit(af, c.artist(), textW), textX, y + 18.0F + HudCard.textOffset(12.0F), argb(0xFFFFFF, 0.55F * a));
      this.text(timeFont, time, right - timeW, y + COVER / 2.0F + HudCard.textOffset(11.0F), argb(0xFFFFFF, 0.5F * a));
   }

   private void drawProgress(Content c, float x, float y, float w, float a) {
      Draw2D.round(x, y, w, BAR_H, BAR_H / 2.0F, argb(0xFFFFFF, 0.14F * a));
      float p = c.duration() <= 0L ? 0.0F : clamp01((float)c.position() / c.duration());
      float fill = w * p;
      if (fill >= BAR_H) {
         int accent = this.setting.color();
         Draw2D.roundGradient(x, y, fill, BAR_H, BAR_H / 2.0F,
            argb(accent, 0.65F * a), argb(accent, a), argb(accent, 0.65F * a), argb(accent, a));
      }
   }

   private void drawLyrics(Content c, LyricsHud hud, float x, float top, float w, float areaH, float a) {
      float centerY = top + areaH / 2.0F;
      boolean center = hud.align.is("Center");
      float anchorX = center ? x + w / 2.0F : x + PAD;
      float maxW = w - PAD * 2.0F;
      if (this.items.isEmpty()) {
         String msg = switch (c.status()) {
            case LOADING -> "歌词加载中…";
            case FAILED -> "歌词加载失败";
            default -> "暂无歌词，请欣赏";
         };
         FontRenderer f = Fonts.interMedium.get(14.0F);
         float tw = f.getStringWidth(msg);
         this.text(f, msg, center ? anchorX - tw / 2.0F : anchorX, centerY + HudCard.textOffset(14.0F), argb(0xFFFFFF, 0.5F * a));
         return;
      }

      float transVis = clamp01((this.slotH - SLOT_MAIN) / SLOT_TRANS);
      float reach = this.lineCount() / 2.0F;
      int cur = indexAt(this.items, c.position() + LEAD_MS);
      boolean karaoke = hud.karaoke.get();
      int fill = hud.accentFill.get() ? this.setting.color() : 0xFFFFFF;
      FontRenderer main = Fonts.interSemiBold.get(MAIN_SIZE);
      FontRenderer trans = Fonts.interMedium.get(TRANS_SIZE);
      Draw2D.pushClip(x, top - 3.0F, w, areaH + 6.0F, 0.0F);
      try {
         int from = Math.max(0, (int)Math.floor(this.scroll - reach - 1.0F));
         int to = Math.min(this.items.size() - 1, (int)Math.ceil(this.scroll + reach + 1.0F));
         for (int i = from; i <= to; i++) {
            float d = i - this.scroll;
            float edge = clamp01((reach + 0.5F - Math.abs(d)) / 0.8F);
            if (edge <= 0.0F) {
               continue;
            }

            float f = clamp01(1.0F - Math.abs(d));
            float focus = smooth(f);
            float scale = SMALL + (1.0F - SMALL) * focus;
            float slotTop = centerY + d * this.slotH - this.slotH / 2.0F;
            float mainY = slotTop + SLOT_MAIN / 2.0F + 0.5F;
            Item item = this.items.get(i);
            if (item.line() == null) {
               this.drawDots(item, c.position(), anchorX, slotTop + this.slotH / 2.0F, center, scale, edge * a, i == cur, fill);
               continue;
            }

            Lyrics.Line line = item.line();
            float dimA = DIM * edge * a;
            float brightA = (DIM + (1.0F - DIM) * focus) * edge * a;
            float tw = main.getStringWidth(line.text());
            // 太长的行先缩一点，再不行就截断（截断后不再逐字）
            float fitScale = tw <= 0.0F ? 1.0F : Math.min(1.0F, maxW / tw);
            String shown = line.text();
            boolean perWord = karaoke && line.timedWords();
            if (fitScale < 0.68F) {
               fitScale = 0.68F;
               shown = fit(main, line.text(), maxW / fitScale);
               perWord = false;
            }

            float s = scale * fitScale;
            if (perWord) {
               this.drawWords(main, line, c.position(), anchorX, mainY, s, center, tw, dimA, brightA, focus, fill);
            } else {
               // 逐行歌词：当前行整体提亮；关了逐字时有逐字数据的行也这样
               this.scaledText(main, shown, MAIN_SIZE, anchorX, mainY, s, center, argb(0xFFFFFF, brightA));
            }

            if (transVis > 0.0F && !line.translation().isEmpty()) {
               float transY = slotTop + SLOT_MAIN + SLOT_TRANS / 2.0F - 3.0F;
               float tws = trans.getStringWidth(line.translation());
               float ts = scale * Math.max(0.7F, Math.min(1.0F, maxW / Math.max(1.0F, tws)));
               String tshown = tws * ts > maxW ? fit(trans, line.translation(), maxW / ts) : line.translation();
               this.scaledText(trans, tshown, TRANS_SIZE, anchorX, transY, ts, center, argb(0xFFFFFF, brightA * 0.62F * transVis));
            }
         }
      } finally {
         Draw2D.popClip();
      }
   }

   /**
    * 逐字填亮：每个字先画一层暗色，再按这个字自己的进度从左往右盖一层亮色（柔边裁剪）；唱过的字上浮一点。
    * 唱完的行滚走时亮色跟着 focus 一起淡回暗色，上浮也收回去，整个过程是连续的。
    */
   private void drawWords(FontRenderer font, Lyrics.Line line, long pos, float anchorX, float cy, float s, boolean center,
                          float lineW, float dimA, float brightA, float focus, int fill) {
      boolean linear = FontRenderer.linearFilter;
      GlStateManager.pushMatrix();
      try {
         GlStateManager.translate(anchorX, cy, 0.0F);
         GlStateManager.scale(s, s, 1.0F);
         FontRenderer.linearFilter = linear || Math.abs(s - 1.0F) > 1.0E-3F || Math.abs(this.getScale() - 1.0F) > 1.0E-3F;
         float baseY = HudCard.textOffset(MAIN_SIZE);
         float wx = center ? -lineW / 2.0F : 0.0F;
         for (Lyrics.Word word : line.words()) {
            float ww = font.getStringWidth(word.text());
            float p = word.duration() <= 0L ? (pos >= word.start() ? 1.0F : 0.0F) : clamp01((float)(pos - word.start()) / word.duration());
            float lift = -1.3F * easeOut(p) * focus;
            float wy = baseY + lift;
            if (p < 1.0F) {
               this.text(font, word.text(), wx, wy, argb(0xFFFFFF, dimA));
            }

            if (p > 0.0F) {
               int color = argb(fill, brightA);
               if (p >= 1.0F) {
                  this.text(font, word.text(), wx, wy, color);
               } else {
                  this.softWipe(font, word.text(), wx, wy, ww, p, color);
               }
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

   private void drawDots(Item item, long pos, float anchorX, float cy, boolean center, float scale, float a, boolean active, int fill) {
      long span = Math.max(1L, item.end() - item.start());
      float q = active ? clamp01((float)(pos - item.start()) / span) : pos >= item.end() ? 1.0F : 0.0F;
      // 快结束时三个点一起收起来，下一行接上
      float closing = active ? clamp01((item.end() - pos) / 450.0F) : 0.0F;
      float breathe = 1.0F + 0.14F * (float)Math.sin(System.currentTimeMillis() / 1000.0 * Math.PI * 1.25);
      float r = 2.4F * scale * (active ? breathe * (0.35F + 0.65F * closing) : 1.0F);
      float gap = 9.0F * scale;
      float startX = center ? anchorX - gap : anchorX + r;
      for (int k = 0; k < 3; k++) {
         float lit = clamp01(q * 3.0F - k);
         float alpha = (0.3F + 0.7F * lit) * a * (active ? 1.0F : 0.6F);
         if (r > 0.2F) {
            Draw2D.circle(startX + gap * k, cy, r, argb(lit > 0.5F ? fill : 0xFFFFFF, alpha));
         }
      }
   }

   private void scaledText(FontRenderer font, String s, float size, float anchorX, float cy, float scale, boolean center, int color) {
      if ((color >>> 24) == 0) {
         return;
      }

      boolean linear = FontRenderer.linearFilter;
      GlStateManager.pushMatrix();
      try {
         GlStateManager.translate(anchorX, cy, 0.0F);
         GlStateManager.scale(scale, scale, 1.0F);
         FontRenderer.linearFilter = linear || Math.abs(scale - 1.0F) > 1.0E-3F;
         float tw = font.getStringWidth(s);
         this.text(font, s, center ? -tw / 2.0F : 0.0F, HudCard.textOffset(size), color);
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

   private void drawCover(String url, float x, float y, float size, float radius, float alpha) {
      MusicCore core = MusicCore.get();
      int texture = url == null || url.isEmpty() || core == null
         ? -1
         : TextureBridge.INSTANCE.get("cover:" + url + "#" + COVER_PX, () -> core.images().get(url, COVER_PX), true);
      if (texture < 0) {
         this.drawVinyl(x + size / 2.0F, y + size / 2.0F, size / 2.0F, alpha);
         return;
      }

      GlStateManager.enableTexture2D();
      GlStateManager.bindTexture(texture);
      RoundedUtil.drawRoundTextured(x, y, size, size, radius, alpha);
   }

   /**
    * 没有封面时的占位：一张小黑胶。深色盘面 + 几道很淡的纹路，两道反光随转角转动，
    * 中间是主题色的圆标和一个小白点（看得出它在转），正中是轴孔。
    */
   private void drawVinyl(float cx, float cy, float r, float alpha) {
      Draw2D.circle(cx, cy, r, argb(0x141417, 0.96F * alpha));
      // 反光：盘面上对称的两道宽弧
      int sheen = argb(0xFFFFFF, 0.075F * alpha);
      float sheenR = r - 1.2F;
      float sheenW = r * 0.5F;
      arcWrapped(cx, cy, sheenR, sheenW, this.spin, 48.0F, sheen);
      arcWrapped(cx, cy, sheenR, sheenW, this.spin + 180.0F, 48.0F, sheen);
      // 纹路
      int groove = argb(0xFFFFFF, 0.06F * alpha);
      Draw2D.circleOutline(cx, cy, r * 0.86F, 0.35F, groove);
      Draw2D.circleOutline(cx, cy, r * 0.72F, 0.35F, groove);
      Draw2D.circleOutline(cx, cy, r * 0.58F, 0.35F, groove);
      Draw2D.circleOutline(cx, cy, r, 0.5F, argb(0xFFFFFF, 0.12F * alpha));
      // 圆标
      float label = r * 0.4F;
      Draw2D.circle(cx, cy, label, argb(this.setting.color(), alpha));
      Draw2D.circleOutline(cx, cy, label, 0.4F, argb(0x000000, 0.25F * alpha));
      double rad = Math.toRadians(this.spin);
      float dot = label * 0.62F;
      Draw2D.circle(cx + (float)Math.sin(rad) * dot, cy - (float)Math.cos(rad) * dot, 0.7F, argb(0xFFFFFF, 0.8F * alpha));
      Draw2D.circle(cx, cy, 0.9F, argb(0x0E0E10, alpha));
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

   private static int argb(int rgb, float alpha) {
      int a = Math.round(clamp01(alpha) * 255.0F);
      return a << 24 | rgb & 0xFFFFFF;
   }

   private static float clamp01(float v) {
      return v < 0.0F ? 0.0F : v > 1.0F ? 1.0F : v;
   }

   private static float smooth(float t) {
      return t * t * (3.0F - 2.0F * t);
   }

   private static float easeOut(float t) {
      float u = 1.0F - t;
      return 1.0F - u * u * u;
   }

   private static float approach(float current, float target, float step) {
      return current < target ? Math.min(target, current + step) : Math.max(target, current - step);
   }

   private static String clock(long ms) {
      long s = Math.max(0L, ms) / 1000L;
      return s / 60L + ":" + String.format("%02d", s % 60L);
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
