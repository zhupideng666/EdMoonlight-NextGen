// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.display.island.impl.music;



import java.awt.Color;
import java.util.Arrays;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.music.core.MusicCore;
import wtf.moonlight.music.core.config.MusicConfig;
import wtf.moonlight.music.core.player.PlaybackState;
import wtf.moonlight.music.core.player.Spectrum;
import wtf.moonlight.music.render.TextureBridge;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * Island 的音乐内容，两种形态（iOS 灵动岛「正在播放」的样子）：
 * - 迷你：紧凑高度，左边圆角封面方块，右边跟着频谱跳动的音频条（没声音时收成圆点），中间留空；
 * - 卡片：切歌时弹出几秒，左边大封面、两行歌名 / 歌手、右上跳动条，下面一行「已播 ━━━── -剩余」。
 * 跳动条的颜色取主题色。只读 PlaybackState 快照；IslandRenderer 负责挑内容、算形状、淡入淡出。
 */
public final class IslandMusicContent {
   public static final float MINI_H = 18.0F;
   public static final float CARD_H = 62.0F;
  /** 切歌后卡片停留的时长。 */
   public static final long CARD_MS = 4000L;
   private static final float MINI_W = 118.0F;
   private static final float CARD_W = 214.0F;
   private static final float PAD = 7.0F;
   private static final float CARD_PAD = 11.0F;
   private static final float MINI_COVER = 11.0F;
   private static final float CARD_COVER = 30.0F;
   private static final int COVER_PX = 128;
   private static final int BARS = Spectrum.BANDS;
   private static final float[] TARGET = new float[BARS];
   private static final float[] LEVELS = new float[BARS];
   private static long levelsTime;
   private static final Color SUBTLE = new Color(255, 255, 255, 150);
   private static final Color TRACK = new Color(255, 255, 255, 50);
   private static final Color PLACEHOLDER = new Color(255, 255, 255, 34);

   private IslandMusicContent() {
   }

  /** 当前是否应显示音乐态（未播放、关闭显示或核心没初始化时返回 null，Island 回到原默认内容）。 */
   public static PlaybackState visibleState() {
      MusicCore core = MusicCore.get();
      if (core == null || core.config().islandMode == MusicConfig.IslandMode.OFF) {
         return null;
      }

      PlaybackState s = core.player().snapshot();
      return s.hasTrack() ? s : null;
   }

  /** 切歌后是否该显示大卡片（AUTO_CARD 模式下，换歌后的前 CARD_MS 毫秒）。 */
   public static boolean wantsCard(long trackChangedAt) {
      MusicCore core = MusicCore.get();
      return core != null && core.config().islandMode == MusicConfig.IslandMode.AUTO_CARD && System.currentTimeMillis() - trackChangedAt < CARD_MS;
   }

   public static float width(boolean card) {
      return card ? CARD_W : MINI_W;
   }

   public static float height(boolean card) {
      return card ? CARD_H : MINI_H;
   }

   private static FontRenderer titleFont() {
      return Fonts.interSemiBold.get(15.0F);
   }

   private static FontRenderer artistFont() {
      return Fonts.interMedium.get(14.0F);
   }

   private static FontRenderer timeFont() {
      return Fonts.interSemiBold.get(12.0F);
   }

  /**
  * @param serial  这份内容对应的 trackSerial；与实时快照不一致时（正在淡出的旧歌）用冻结的进度、不跳动
  * @param progress 冻结进度（0–1）
  */
   public static void draw(boolean card, String title, String artist, String coverUrl, long serial, float progress,
                           float left, float top, float w, float alpha, int accent) {
      PlaybackState live = visibleState();
      boolean current = live != null && live.trackSerial() == serial;
      Color bars = new Color(accent);
      if (!card) {
         float coverY = top + (MINI_H - MINI_COVER) / 2.0F;
         drawCover(coverUrl, left + PAD, coverY, MINI_COVER, 3.0F, alpha);
         drawBars(left + w - PAD, top + MINI_H / 2.0F, 8.0F, current, live, bars, alpha);
         return;
      }

      float coverX = left + CARD_PAD;
      float coverY = top + CARD_PAD;
      drawCover(coverUrl, coverX, coverY, CARD_COVER, 6.0F, alpha);
      float right = left + w - CARD_PAD;
      drawBars(right, coverY + CARD_COVER / 2.0F, 11.0F, current, live, bars, alpha);
  // 字体渲染器把 alpha≈0 当成不透明：低透明度时跳过文字
      float textX = coverX + CARD_COVER + 9.0F;
      float textW = right - 26.0F - textX;
      if (alpha > 0.1F) {
         titleFont().drawString(fit(titleFont(), title, textW), textX, coverY + 4.0F, ColorUtil.applyOpacity(Color.WHITE, alpha).getRGB());
         artistFont().drawString(fit(artistFont(), artist, textW), textX, coverY + 17.0F, ColorUtil.applyOpacity(SUBTLE, alpha).getRGB());
      }

  // 进度行：已播  ━━━━━──  -剩余
      float p = current ? live.progress() : progress;
      long pos = current ? live.positionMs() : 0L;
      long remain = current ? Math.max(0L, live.durationMs() - live.positionMs()) : 0L;
      float rowY = top + CARD_H - 10.0F;
      FontRenderer tf = timeFont();
      String a = clock(pos);
      String b = "-" + clock(remain);
      float slot = tf.getStringWidth("00:00") + 1.0F;
      float barX = coverX + slot + 6.0F;
      float barW = right - (tf.getStringWidth("-00:00") + 1.0F) - 6.0F - barX;
      if (alpha > 0.1F) {
         tf.drawString(a, coverX, rowY - 3.5F, ColorUtil.applyOpacity(SUBTLE, alpha).getRGB());
         tf.drawString(b, right - tf.getStringWidth(b), rowY - 3.5F, ColorUtil.applyOpacity(SUBTLE, alpha).getRGB());
      }

      float bh = 3.0F;
      RoundedUtil.drawRound(barX, rowY - bh / 2.0F, barW, bh, bh / 2.0F, ColorUtil.applyOpacity(TRACK, alpha));
      float fill = barW * Math.max(0.0F, Math.min(1.0F, p));
      if (fill >= bh) {
         RoundedUtil.drawRound(barX, rowY - bh / 2.0F, fill, bh, bh / 2.0F, ColorUtil.applyOpacity(new Color(255, 255, 255, 170), alpha));
      }
   }

  /**
  * 跳动的音频条，右对齐到 rightX、竖直居中于 cy。每根对应一个频段（左低右高），高度取正在出声那一刻的频谱电平；
  * 暂停、静音段落、音量为 0 时电平就是 0，条收成圆点。maxH：最高条的高度。
  * current=false（正在淡出的旧歌）直接画成圆点，不推进共享的电平。
  */
   private static void drawBars(float rightX, float cy, float maxH, boolean current, PlaybackState live, Color color, float alpha) {
      float bw = Math.max(1.0F, maxH * 0.12F);
      float gap = bw * 1.25F;
      float x = rightX - BARS * bw - (BARS - 1) * gap;
      if (current) {
         updateLevels(live);
      }

      Color c = ColorUtil.applyOpacity(color, alpha);
      for (int i = 0; i < BARS; i++) {
         float level = current ? LEVELS[i] : 0.0F;
         float h = Math.max(bw, maxH * level);
         RoundedUtil.drawRound(x, cy - h / 2.0F, bw, h, bw / 2.0F, c);
         x += bw + gap;
      }
   }

  /** 按真实时间平滑到当前频谱：上升快、回落慢；同一帧迷你态、卡片各画一次也不会推进两次。 */
   private static void updateLevels(PlaybackState live) {
      long now = System.nanoTime();
      float dt = levelsTime == 0L ? 0.1F : Math.min(0.1F, (now - levelsTime) / 1.0E9F);
      levelsTime = now;
      MusicCore core = MusicCore.get();
      Spectrum spectrum = core == null ? null : core.player().spectrum();
      boolean sounding = live.status() == PlaybackState.Status.PLAYING && live.volume() > 0.0F;
      if (!sounding || spectrum == null || !spectrum.levelsAt(live.positionMs() * 1000L, TARGET)) {
         Arrays.fill(TARGET, 0.0F);
      }

      float up = 1.0F - (float)Math.exp(-dt * 30.0F);
      float down = 1.0F - (float)Math.exp(-dt * 10.0F);
      for (int i = 0; i < BARS; i++) {
         float target = TARGET[i];
         LEVELS[i] += (target - LEVELS[i]) * (target > LEVELS[i] ? up : down);
      }
   }

   private static void drawCover(String url, float x, float y, float size, float radius, float alpha) {
      MusicCore core = MusicCore.get();
      int texture = url == null || url.isEmpty() || core == null
         ? -1
         : TextureBridge.INSTANCE.get("cover:" + url + "#" + COVER_PX, () -> core.images().get(url, COVER_PX), true);
      if (texture < 0) {
         RoundedUtil.drawRound(x, y, size, size, radius, ColorUtil.applyOpacity(PLACEHOLDER, alpha));
         return;
      }

      GlStateManager.enableTexture2D();
      GlStateManager.bindTexture(texture);
      RoundedUtil.drawRoundTextured(x, y, size, size, radius, alpha);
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
}
