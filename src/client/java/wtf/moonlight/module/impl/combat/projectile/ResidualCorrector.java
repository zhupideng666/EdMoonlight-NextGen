package wtf.moonlight.module.impl.combat.projectile;

/**
 * 在线残差修正：递归最小二乘（RLS，带遗忘因子），3 个输出（沿目标速度方向 / 左侧横向 / 竖直）共用一个协方差矩阵。
 * 标签 = 目标在弹丸到达时刻的真实位置 - 纯迭代预测点（不是"是否命中"）。
 * 样本不足、修正没有比不修正更准、或输入异常时 predict 返回 null（零修正）。
 * 每次更新 ~100 次浮点运算，放在 tick 里没有可感知开销。
 */
public final class ResidualCorrector {
   public static final int DIM = 5;
   private static final double INIT_P = 10.0;
   private static final double WEIGHT_CLIP = 0.6;
   private static final double LABEL_CLIP = 1.5;
   private final double[][] w = new double[3][DIM];
   private final double[][] P = new double[DIM][DIM];
   public double lambda = 0.995;
   public int minSamples = 30;
   public double maxCorrection = 0.5;
   /** 修正后误差至少要比不修正低这么多（比例）才启用。 */
   public double requiredGain = 0.15;
   private int samples;
   private double errBase = Double.NaN;
   private double errCorr = Double.NaN;

   public ResidualCorrector() {
      this.reset();
   }

   public void reset() {
      for (double[] row : this.w) {
         java.util.Arrays.fill(row, 0.0);
      }

      for (int i = 0; i < DIM; i++) {
         java.util.Arrays.fill(this.P[i], 0.0);
         this.P[i][i] = INIT_P;
      }

      this.samples = 0;
      this.errBase = Double.NaN;
      this.errCorr = Double.NaN;
   }

   /** 特征都缩放到 ~[-1,1]：偏置、飞行+提前量（秒）、水平速度×时间、竖直速度×时间、往返延迟（秒）。 */
   public static double[] features(double leadTicks, double horizontalSpeed, double verticalSpeed, double latencyTicks) {
      double ts = leadTicks / 20.0;
      return new double[]{
         1.0,
         ProjectilePredictor.clamp(ts, 0.0, 3.0),
         ProjectilePredictor.clamp(horizontalSpeed * leadTicks / 10.0, -2.0, 2.0),
         ProjectilePredictor.clamp(verticalSpeed * leadTicks / 5.0, -2.0, 2.0),
         ProjectilePredictor.clamp(latencyTicks / 20.0, 0.0, 2.0)
      };
   }

   public boolean ready() {
      return this.samples >= this.minSamples
         && !Double.isNaN(this.errBase)
         && !Double.isNaN(this.errCorr)
         && this.errCorr < this.errBase * (1.0 - this.requiredGain);
   }

   /** 可信度 0..1：修正相对不修正的误差改善幅度。 */
   public double reliability() {
      if (!this.ready()) {
         return 0.0;
      }

      return ProjectilePredictor.clamp((1.0 - this.errCorr / this.errBase - this.requiredGain) / 0.3 + 0.5, 0.5, 1.0);
   }

   public double[] predict(double[] f) {
      if (!this.ready() || !valid(f)) {
         return null;
      }

      return this.raw(f);
   }

   private double[] raw(double[] f) {
      double[] out = new double[3];
      for (int k = 0; k < 3; k++) {
         double s = 0.0;
         for (int i = 0; i < DIM; i++) {
            s += this.w[k][i] * f[i];
         }

         out[k] = s;
      }

      double mag = Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]);
      if (mag > this.maxCorrection) {
         double k = this.maxCorrection / mag;
         out[0] *= k;
         out[1] *= k;
         out[2] *= k;
      }

      return out;
   }

   /** label = {along, lateral, vertical}，单位格。 */
   public void update(double[] f, double[] label) {
      if (!valid(f) || label == null || label.length != 3 || !valid(label)) {
         return;
      }

      double[] y = new double[3];
      for (int k = 0; k < 3; k++) {
         y[k] = ProjectilePredictor.clamp(label[k], -LABEL_CLIP, LABEL_CLIP);
      }

      // 先用更新前的权重做验证（prequential），再学习
      double[] c = this.raw(f);
      double eb = y[0] * y[0] + y[1] * y[1] + y[2] * y[2];
      double ec = sq(y[0] - c[0]) + sq(y[1] - c[1]) + sq(y[2] - c[2]);
      this.errBase = Double.isNaN(this.errBase) ? eb : this.errBase * 0.97 + eb * 0.03;
      this.errCorr = Double.isNaN(this.errCorr) ? ec : this.errCorr * 0.97 + ec * 0.03;
      double[] pf = new double[DIM];
      double denom = this.lambda;
      for (int i = 0; i < DIM; i++) {
         double s = 0.0;
         for (int j = 0; j < DIM; j++) {
            s += this.P[i][j] * f[j];
         }

         pf[i] = s;
         denom += f[i] * s;
      }

      double[] gain = new double[DIM];
      for (int i = 0; i < DIM; i++) {
         gain[i] = pf[i] / denom;
      }

      for (int k = 0; k < 3; k++) {
         double pred = 0.0;
         for (int i = 0; i < DIM; i++) {
            pred += this.w[k][i] * f[i];
         }

         double e = y[k] - pred;
         for (int i = 0; i < DIM; i++) {
            this.w[k][i] = ProjectilePredictor.clamp(this.w[k][i] + gain[i] * e, -WEIGHT_CLIP, WEIGHT_CLIP);
         }
      }

      double trace = 0.0;
      for (int i = 0; i < DIM; i++) {
         for (int j = 0; j < DIM; j++) {
            this.P[i][j] = (this.P[i][j] - gain[i] * pf[j]) / this.lambda;
         }

         trace += this.P[i][i];
      }

      // 遗忘因子在激励不足时会让 P 发散：超界就重置协方差（保留权重）
      if (!(trace < 1.0E4) || Double.isNaN(trace)) {
         for (int i = 0; i < DIM; i++) {
            java.util.Arrays.fill(this.P[i], 0.0);
            this.P[i][i] = INIT_P;
         }
      }

      this.samples++;
   }

   public int samples() {
      return this.samples;
   }

   public double errBase() {
      return this.errBase;
   }

   public double errCorr() {
      return this.errCorr;
   }

   public double[][] weights() {
      return this.w;
   }

   private static boolean valid(double[] v) {
      for (double d : v) {
         if (Double.isNaN(d) || Double.isInfinite(d)) {
            return false;
         }
      }

      return true;
   }

   private static double sq(double v) {
      return v * v;
   }
}
