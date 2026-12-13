// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



/**
 * 频谱电平，给界面的跳动条用。
 * 音频线程每提交一个 buffer 就按 HOP 帧一段做 FFT（Hann 窗、单声道混合），分成 BANDS 个对数间隔的频段，
 * 记下这一段的解码时间戳；界面按当前播放位置取对应时刻的电平，所以条跟着真正出声的那一段走，而不是解码进度。
 * 电平按 dB 映射到 0..1，参考线是随曲目自适应、缓慢回落的峰值，响的歌和轻的歌都能跳满；数字静音就是 0。
 * <p>
 * 同一次 FFT 还顺带算两样东西：VIZ_BANDS 个更细的频段（歌词卡片的背景频谱），
 * 以及响度 / 质心 / 高频占比 / 通量，交给 {@link ArousalMeter} 得到这一时刻的激昂度。
 */
public final class Spectrum {
   public static final int BANDS = 7;
  /** 可视化用的细频段数。 */
   public static final int VIZ_BANDS = 24;
   private static final float VIZ_MIN_HZ = 60.0F;
   private static final float VIZ_MAX_HZ = 16000.0F;
  /** 高频占比的分界（audio_mood 文档里的 hf_energy_ratio 用 3 kHz）。 */
   private static final float HF_HZ = 3000.0F;
   private static final int N = 1024;
   private static final int HOP = 1024;
   private static final int SLOTS = 64;
   private static final float MIN_HZ = 50.0F;
   private static final float MAX_HZ = 14000.0F;
  /** 高频能量天然更弱：每个频段补一点，条的高低更均匀。 */
   private static final float TILT_DB = 3.0F;
  /** 显示范围：峰值以下多少 dB 算 0。 */
   private static final float RANGE_DB = 42.0F;
  /** 低于这个绝对电平当作没声音。 */
   private static final float GATE_DB = -72.0F;
  /** 峰值每秒回落多少 dB，最低不低于 PEAK_FLOOR_DB（太轻的段落不会被放大成满格）。 */
   private static final float PEAK_DECAY_DB = 3.0F;
   private static final float PEAK_FLOOR_DB = -36.0F;

   private static final float[] WINDOW = new float[N];
   private static final int[] BAND_LO = new int[BANDS];
   private static final int[] BAND_HI = new int[BANDS];
   private static final int[] VIZ_LO = new int[VIZ_BANDS];
   private static final int[] VIZ_HI = new int[VIZ_BANDS];

   static {
      for (int i = 0; i < N; i++) {
         WINDOW[i] = (float)(0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (N - 1)));
      }

      float binHz = (float)AudioOutput.SAMPLE_RATE / N;
      for (int b = 0; b < BANDS; b++) {
         double lo = MIN_HZ * Math.pow(MAX_HZ / MIN_HZ, (double)b / BANDS);
         double hi = MIN_HZ * Math.pow(MAX_HZ / MIN_HZ, (double)(b + 1) / BANDS);
         BAND_LO[b] = Math.max(1, (int)Math.round(lo / binHz));
         BAND_HI[b] = Math.max(BAND_LO[b] + 1, (int)Math.round(hi / binHz));
      }

      for (int b = 0; b < VIZ_BANDS; b++) {
         double lo = VIZ_MIN_HZ * Math.pow(VIZ_MAX_HZ / VIZ_MIN_HZ, (double)b / VIZ_BANDS);
         double hi = VIZ_MIN_HZ * Math.pow(VIZ_MAX_HZ / VIZ_MIN_HZ, (double)(b + 1) / VIZ_BANDS);
         VIZ_LO[b] = Math.max(1, (int)Math.round(lo / binHz));
         VIZ_HI[b] = Math.min(N / 2, Math.max(VIZ_LO[b] + 1, (int)Math.round(hi / binHz)));
      }
   }

  // ---- 只在音频线程访问
   private final float[] re = new float[N];
   private final float[] im = new float[N];
   private final float[] mag = new float[N / 2];
  /** 上一段各细频段的 log10 幅度（起音通量用）。 */
   private final float[] prevLog = new float[VIZ_BANDS];
   private final ArousalMeter meter = new ArousalMeter();
   private float peakDb = PEAK_FLOOR_DB;

  // ---- 环形时间线，读写都加锁
   private final long[] times = new long[SLOTS];
   private final float[][] levels = new float[SLOTS][BANDS];
   private final float[][] viz = new float[SLOTS][VIZ_BANDS];
   private final float[] arousal = new float[SLOTS];
   private int head;
   private int count;

  /** 丢弃已排队段落的电平（seek / 停止 / 清空输出时）。 */
   public synchronized void clear() {
      this.count = 0;
   }

  /** 换歌：同时重置自适应峰值。只在音频线程调用。 */
   void reset() {
      this.clear();
      this.peakDb = PEAK_FLOOR_DB;
      this.meter.reset();
      java.util.Arrays.fill(this.prevLog, -8.0F);
   }

  /** 分析刚提交给设备的一段 PCM（S16 立体声交错）。只在音频线程调用。 */
   void analyze(short[] pcm, int frames, long startUs) {
      for (int off = 0; off + N <= frames; off += HOP) {
         float[] out = new float[BANDS];
         float[] fine = new float[VIZ_BANDS];
         float a = this.bands(pcm, off, out, fine);
         this.push(startUs + (long)off * 1_000_000L / AudioOutput.SAMPLE_RATE, out, fine, a);
      }
   }

  /**
  * 取播放位置 positionUs 处的电平写进 out（长度 BANDS）。
  * 找不到对应段落（刚 seek、还没分析到）时返回 false，out 不变。
  */
   public synchronized boolean levelsAt(long positionUs, float[] out) {
      int i = this.slotAt(positionUs);
      if (i < 0) {
         return false;
      }

      System.arraycopy(this.levels[i], 0, out, 0, BANDS);
      return true;
   }

  /**
  * 可视化用：播放位置处的 VIZ_BANDS 个细频段电平写进 out，返回那一刻的激昂度（0..1）。
  * 找不到对应段落时返回 -1，out 不变。
  */
   public synchronized float vizAt(long positionUs, float[] out) {
      int i = this.slotAt(positionUs);
      if (i < 0) {
         return -1.0F;
      }

      System.arraycopy(this.viz[i], 0, out, 0, VIZ_BANDS);
      return this.arousal[i];
   }

   private int slotAt(long positionUs) {
      long hopUs = (long)HOP * 1_000_000L / AudioOutput.SAMPLE_RATE;
      for (int k = 0; k < this.count; k++) {
         int i = Math.floorMod(this.head - 1 - k, SLOTS);
         if (this.times[i] <= positionUs) {
            return positionUs - this.times[i] > hopUs * 2L ? -1 : i;
         }
      }

      return -1;
   }

   private synchronized void push(long timeUs, float[] value, float[] fine, float a) {
      this.times[this.head] = timeUs;
      this.levels[this.head] = value;
      this.viz[this.head] = fine;
      this.arousal[this.head] = a;
      this.head = (this.head + 1) % SLOTS;
      this.count = Math.min(SLOTS, this.count + 1);
   }

  /** 返回这一段之后的激昂度。 */
   private float bands(short[] pcm, int offset, float[] out, float[] fine) {
      double sumSq = 0.0;
      for (int i = 0; i < N; i++) {
         int s = (offset + i) * AudioOutput.CHANNELS;
         float mono = (pcm[s] + pcm[s + 1]) / 65536.0F;
         sumSq += mono * mono;
         this.re[i] = mono * WINDOW[i];
         this.im[i] = 0.0F;
      }

      fft(this.re, this.im);
  // 满幅正弦在 Hann 窗下的峰值 bin 幅度约为 N/4
      float norm = 4.0F / N;
      float hopSec = (float)HOP / AudioOutput.SAMPLE_RATE;
      float binHz = (float)AudioOutput.SAMPLE_RATE / N;
  // 激昂度特征（算法同 mood_scan.py）：质心、3 kHz 以上幅度占比、对数频段能量的正向差分（起音通量）
      double magSum = 0.0;
      double weighted = 0.0;
      double hfMag = 0.0;
      for (int k = 1; k < N / 2; k++) {
         float m = (float)Math.hypot(this.re[k], this.im[k]) * norm;
         this.mag[k] = m;
         magSum += m;
         weighted += m * (k * binHz);
         if (k * binHz >= HF_HZ) {
            hfMag += m;
         }
      }

      float surge = 0.0F;
      for (int b = 0; b < VIZ_BANDS; b++) {
         double bandMag = 0.0;
         for (int k = VIZ_LO[b]; k < VIZ_HI[b]; k++) {
            bandMag += this.mag[k];
         }

  // 脚本对未归一化的 |rfft| 取 log10(x + 1e-8)：换回原始幅度，静音时的下限一致
         float log = (float)Math.log10(bandMag / norm + 1.0E-8);
         surge += Math.max(0.0F, log - this.prevLog[b]);
         this.prevLog[b] = log;
      }

      float centroid = magSum <= 1.0E-9 ? 0.0F : (float)(weighted / magSum);
      float a = this.meter.update(sumSq / N, centroid, hfMag, magSum, surge, hopSec);
      float loudest = Float.NEGATIVE_INFINITY;
      float[] db = new float[BANDS];
      for (int b = 0; b < BANDS; b++) {
         float power = 0.0F;
         for (int k = BAND_LO[b]; k < BAND_HI[b]; k++) {
            float m = (float)Math.hypot(this.re[k], this.im[k]) * norm;
            power = Math.max(power, m * m);
         }

         db[b] = power <= 1.0E-12F ? Float.NEGATIVE_INFINITY : (float)(10.0 * Math.log10(power)) + b * TILT_DB;
         loudest = Math.max(loudest, db[b]);
      }

      this.peakDb = Math.max(PEAK_FLOOR_DB, Math.max(this.peakDb - PEAK_DECAY_DB * hopSec, loudest));
      float floor = this.peakDb - RANGE_DB;
      for (int b = 0; b < BANDS; b++) {
         float raw = db[b] - b * TILT_DB;
         out[b] = raw < GATE_DB ? 0.0F : Math.max(0.0F, Math.min(1.0F, (db[b] - floor) / RANGE_DB));
      }

  // 细频段：同一条参考线，倾斜补偿按同样的每倍频程斜率折算
      float tilt = TILT_DB * BANDS / VIZ_BANDS;
      for (int b = 0; b < VIZ_BANDS; b++) {
         float power = 0.0F;
         for (int k = VIZ_LO[b]; k < VIZ_HI[b]; k++) {
            power = Math.max(power, this.mag[k] * this.mag[k]);
         }

         float raw = power <= 1.0E-12F ? Float.NEGATIVE_INFINITY : (float)(10.0 * Math.log10(power));
         float tilted = raw + b * tilt;
         fine[b] = raw < GATE_DB ? 0.0F : Math.max(0.0F, Math.min(1.0F, (tilted - floor) / RANGE_DB));
      }

      return a;
   }

  /** 原地 radix-2 FFT，长度为 2 的幂。 */
   private static void fft(float[] re, float[] im) {
      int n = re.length;
      for (int i = 1, j = 0; i < n; i++) {
         int bit = n >> 1;
         for (; (j & bit) != 0; bit >>= 1) {
            j ^= bit;
         }

         j ^= bit;
         if (i < j) {
            float t = re[i];
            re[i] = re[j];
            re[j] = t;
            t = im[i];
            im[i] = im[j];
            im[j] = t;
         }
      }

      for (int len = 2; len <= n; len <<= 1) {
         double ang = -2.0 * Math.PI / len;
         float wr = (float)Math.cos(ang);
         float wi = (float)Math.sin(ang);
         for (int i = 0; i < n; i += len) {
            float cr = 1.0F;
            float ci = 0.0F;
            for (int k = 0; k < len / 2; k++) {
               int a = i + k;
               int b = a + len / 2;
               float xr = re[b] * cr - im[b] * ci;
               float xi = re[b] * ci + im[b] * cr;
               re[b] = re[a] - xr;
               im[b] = im[a] - xi;
               re[a] += xr;
               im[a] += xi;
               float ncr = cr * wr - ci * wi;
               ci = cr * wi + ci * wr;
               cr = ncr;
            }
         }
      }
   }
}
