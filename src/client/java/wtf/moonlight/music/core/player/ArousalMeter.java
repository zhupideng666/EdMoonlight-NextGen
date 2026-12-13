package wtf.moonlight.music.core.player;

/**
 * 实时「激昂度」（唤醒度 arousal，0..1）。思路和 audio_mood/mood_scan.py 一样：几个和唤醒度强相关的信号特征，
 * 各自用 logistic 压到 0..1，再加权求和。
 * <pre>
 *  离线公式：arousal = 0.28*loud + 0.24*tempo + 0.20*onsets + 0.15*bright + 0.13*hiss
 * </pre>
 * 实时版没有整首歌可看，测不出可靠的 BPM，所以去掉 tempo 一项，其余四项按原权重归一化（0.28 : 0.20 : 0.15 : 0.13）。
 * 每项的 center / width 和文档第 7 节一致。特征的算法尽量照搬脚本，只是把「整首平均」换成几秒的指数滑动平均：
 * <ul>
 *  <li>响度：帧 RMS（dBFS）。脚本只平均「有声」帧，这里在能量域做滑动平均，静音帧几乎不拉低结果；</li>
 *  <li>起音：对数频段能量的正向差分求和，减去 0.25 秒均值去掉稳态，再做峰值检测（相邻峰至少 60 ms）；
 *  峰值 / 平均通量不到 4 倍的段落（氛围、铺底）不计起音，和脚本的 pulse 门限一样；</li>
 *  <li>明亮度：频谱质心；高频占比：3 kHz 以上的幅度和 / 总幅度和（分子分母分别平滑，等价于按能量加权）。</li>
 * </ul>
 * 只在音频线程调用 {@link #update}。
 */
final class ArousalMeter {
   private static final float W_LOUD = 0.28F;
   private static final float W_ONSET = 0.20F;
   private static final float W_BRIGHT = 0.15F;
   private static final float W_HISS = 0.13F;
   private static final float W_SUM = W_LOUD + W_ONSET + W_BRIGHT + W_HISS;
  /** 特征的平滑时间常数（秒）。 */
   private static final float TAU_FEATURE = 2.5F;
  /** 起音率按这么长的窗口算平均（秒）。 */
   private static final float TAU_ONSET = 4.0F;
  /** 去稳态用的短均值（脚本里 moving_avg(raw, 0.25 s)）。 */
   private static final float TAU_STEADY = 0.25F;
  /** 起音阈值、pulse 门限的参考统计量的时间常数。 */
   private static final float TAU_STATS = 4.0F;
   private static final float ONSET_MIN_GAP = 0.06F;
   private static final float PULSE_MIN = 4.0F;
  /** 低于这个响度算静音：不更新音色类特征（静音段落的质心没有意义）。 */
   private static final float SILENCE_DB = -60.0F;

   private double energy;
   private float centroidKhz;
   private double hfMag;
   private double allMag;
   private float onsetRate;
   private float steady;
   private float onsetMean;
   private float rawMean;
   private float rawPeak;
  /** 峰值检测要看前后两帧：保存上一帧和上上帧去稳态后的起音值。 */
   private float prev1;
   private float prev2;
   private float sinceOnset;
   private boolean primed;

   void reset() {
      this.energy = 0.0;
      this.centroidKhz = 0.0F;
      this.hfMag = 0.0;
      this.allMag = 0.0;
      this.onsetRate = 0.0F;
      this.steady = 0.0F;
      this.onsetMean = 0.0F;
      this.rawMean = 0.0F;
      this.rawPeak = 0.0F;
      this.prev1 = 0.0F;
      this.prev2 = 0.0F;
      this.sinceOnset = 1.0F;
      this.primed = false;
   }

  /**
  * 喂一段（hopSec 秒）的特征，返回当前激昂度 0..1。
  * @param meanSquare 这一段单声道样本的均方值（满幅 = 1）
  * @param centroid  频谱质心（Hz）
  * @param hfMag  3 kHz 以上的幅度和
  * @param allMag  全部幅度和
  * @param surge  对数频段能量的正向差分之和
  */
   float update(double meanSquare, float centroid, double hfMag, double allMag, float surge, float hopSec) {
      float kFeature = alpha(hopSec, TAU_FEATURE);
      float db = meanSquare <= 1.0E-12 ? -120.0F : (float)(10.0 * Math.log10(meanSquare));
      boolean voiced = db > SILENCE_DB;
      if (!this.primed && voiced) {
  // 第一段有声音的直接作为起点，免得开头几秒从零慢慢爬
         this.energy = meanSquare;
         this.centroidKhz = centroid / 1000.0F;
         this.hfMag = hfMag;
         this.allMag = allMag;
         this.primed = true;
      }

      this.energy += (meanSquare - this.energy) * kFeature;
      if (voiced) {
         this.centroidKhz += (centroid / 1000.0F - this.centroidKhz) * kFeature;
         this.hfMag += (hfMag - this.hfMag) * kFeature;
         this.allMag += (allMag - this.allMag) * kFeature;
      }

      this.detectOnset(surge, voiced, hopSec);
      return this.value();
   }

   private void detectOnset(float raw, boolean voiced, float hopSec) {
      float kStats = alpha(hopSec, TAU_STATS);
      this.rawMean += (raw - this.rawMean) * kStats;
  // 衰减峰值：大约一个统计窗口里最大的那次通量
      this.rawPeak = Math.max(raw, this.rawPeak * (1.0F - kStats));
      this.steady += (raw - this.steady) * alpha(hopSec, TAU_STEADY);
      float onset = Math.max(0.0F, raw - this.steady);
      this.onsetMean += (onset - this.onsetMean) * kStats;
      this.sinceOnset += hopSec;
  // prev1 是不是局部峰：比前一帧大、不小于这一帧
      boolean peak = this.prev1 > this.prev2 && this.prev1 >= onset;
      boolean pulsing = this.rawMean > 1.0E-6F && this.rawPeak / this.rawMean > PULSE_MIN;
      boolean hit = voiced && pulsing && peak && this.prev1 > this.onsetMean * 1.5F && this.sinceOnset >= ONSET_MIN_GAP;
      if (hit) {
         this.sinceOnset = 0.0F;
      }

      this.prev2 = this.prev1;
      this.prev1 = onset;
      this.onsetRate += ((hit ? 1.0F / hopSec : 0.0F) - this.onsetRate) * alpha(hopSec, TAU_ONSET);
   }

   float value() {
      float loudDb = this.energy <= 1.0E-12 ? -120.0F : (float)(10.0 * Math.log10(this.energy));
      float hf = this.allMag <= 1.0E-12 ? 0.0F : (float)(this.hfMag / this.allMag);
      float loud = squash(loudDb, -22.0F, 4.0F);
      float onsets = squash(this.onsetRate, 3.0F, 1.2F);
      float bright = squash(this.centroidKhz, 2.4F, 0.9F);
      float hiss = squash(hf, 0.25F, 0.10F);
      return (W_LOUD * loud + W_ONSET * onsets + W_BRIGHT * bright + W_HISS * hiss) / W_SUM;
   }

   private static float alpha(float dt, float tau) {
      return 1.0F - (float)Math.exp(-dt / tau);
   }

   private static float squash(float x, float center, float width) {
      return (float)(1.0 / (1.0 + Math.exp(-(x - center) / width)));
   }
}
