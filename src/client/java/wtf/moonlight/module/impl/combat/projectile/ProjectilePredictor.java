package wtf.moonlight.module.impl.combat.projectile;

/**
 * 弹道反解 + 目标运动外推的迭代求解：飞行时间 → 目标外推点 → 重新反解飞行时间 …，
 * 直到外推点变化 &lt; epsilon 或到 maxIterations。未收敛时返回当前最优猜测并降低置信度。
 * 纯数学（输入是 Track 与坐标），不访问 mc。
 */
public final class ProjectilePredictor {
   public enum Source {
      ITERATIVE,
      ITERATIVE_RESIDUAL
   }

   public enum Horizontal {
      LINEAR,
      ACCEL
   }

   public enum Vertical {
      GRAVITY,
      LINEAR,
      NONE
   }

   /** 原版玩家：重力 0.08、空气阻力 0.98；水平速度上限取疾跑跳 + 少量余量。 */
   private static final double PLAYER_GRAVITY = 0.08;
   private static final double PLAYER_AIR_DRAG = 0.98;
   private static final double MAX_HORIZONTAL_SPEED = 0.75;
   private static final double MAX_ACCEL = 0.1;
   private static final double ACCEL_DECAY = 0.7;

   public static final class Params {
      public int maxIterations = 8;
      public double epsilon = 0.02;
      /** 瞄准点在碰撞箱高度上的比例。 */
      public double aimHeight = 0.5;
      public double speed = ProjectilePhysics.SPEED_THROWABLE;
      public double gravity = ProjectilePhysics.GRAVITY_THROWABLE;
      public double drag = ProjectilePhysics.DRAG_AIR;
      /** 出手前的固定延迟 + 延迟补偿（tick），加在飞行时间上做目标外推。 */
      public double extraLeadTicks = 1.0;
      public double maxFlightTicks = 60.0;
      public int maxStallTicks = 3;
      public Horizontal horizontal = Horizontal.LINEAR;
      public Vertical vertical = Vertical.GRAVITY;
      public long budgetNanos = 1_500_000L;
   }

   public static final class Prediction {
      /** 最终瞄准点（含残差修正）与纯迭代点。 */
      public double x;
      public double y;
      public double z;
      public double baseX;
      public double baseY;
      public double baseZ;
      public float yaw;
      public float pitch;
      public double flightTicks;
      public double leadTicks;
      public int iterations;
      public boolean converged;
      public double confidence;
      public Source source = Source.ITERATIVE;
      /** 残差修正量（世界坐标）。 */
      public double corrX;
      public double corrY;
      public double corrZ;
      public long nanos;
      /** 目标水平速度方向（单位向量；静止时为射手→目标方向），残差坐标系用。 */
      public double frameX;
      public double frameZ;
      public double[] features;

      @Override
      public String toString() {
         return String.format(
            "pt=(%.2f,%.2f,%.2f) t=%.1f lead=%.1f it=%d conv=%s conf=%.2f src=%s corr=(%.2f,%.2f,%.2f) %dus",
            this.x, this.y, this.z, this.flightTicks, this.leadTicks, this.iterations, this.converged, this.confidence, this.source,
            this.corrX, this.corrY, this.corrZ, this.nanos / 1000L
         );
      }
   }

   private ProjectilePredictor() {
   }

   /**
    * @param eye     射手出手时的眼睛位置
    * @param track   目标运动样本
    * @param latency 往返延迟（tick），只作为残差特征
    * @param corr    可为 null
    */
   public static Prediction predict(double[] eye, MotionTracker.Track track, Params p, double latency, ResidualCorrector corr) {
      long start = System.nanoTime();
      if (track == null || track.size() < 2) {
         return null;
      }

      double[] pos = track.pos();
      double aimOffset = track.height * p.aimHeight;
      double t = Math.sqrt(sq(pos[0] - eye[0], pos[1] - eye[1], pos[2] - eye[2])) / p.speed;
      double[] point = null;
      double yawRad = Math.atan2(pos[2] - eye[2], pos[0] - eye[0]) - Math.PI / 2.0;
      double[] solution = null;
      int it = 0;
      boolean converged = false;
      boolean overBudget = false;
      for (; it < p.maxIterations; it++) {
         double lead = t + p.extraLeadTicks;
         double[] next = extrapolate(track, lead, p);
         next[1] += aimOffset;
         // 原版生成点偏移依赖 yaw，随每轮的朝向更新
         double ox = eye[0] - Math.cos(yawRad) * ProjectilePhysics.SPAWN_SIDE;
         double oy = eye[1] - ProjectilePhysics.SPAWN_DOWN;
         double oz = eye[2] - Math.sin(yawRad) * ProjectilePhysics.SPAWN_SIDE;
         double dx = next[0] - ox;
         double dz = next[2] - oz;
         double[] s = ProjectilePhysics.solveElevation(Math.hypot(dx, dz), next[1] - oy, p.speed, p.gravity, p.drag, 24, p.maxFlightTicks);
         if (s == null) {
            point = next;
            solution = null;
            break;
         }

         yawRad = Math.atan2(dz, dx) - Math.PI / 2.0;
         double move = point == null ? Double.MAX_VALUE : Math.sqrt(sq(next[0] - point[0], next[1] - point[1], next[2] - point[2]));
         point = next;
         solution = s;
         if (move < p.epsilon) {
            converged = true;
            it++;
            break;
         }

         // 前两轮直接替换，之后取平均防止在两个解之间来回跳
         t = it < 2 ? s[1] : (t + s[1]) * 0.5;
         if (System.nanoTime() - start > p.budgetNanos) {
            overBudget = true;
            it++;
            break;
         }
      }

      if (solution == null) {
         return null;
      }

      Prediction r = new Prediction();
      r.x = r.baseX = point[0];
      r.y = r.baseY = point[1];
      r.z = r.baseZ = point[2];
      r.flightTicks = solution[1];
      r.leadTicks = solution[1] + p.extraLeadTicks;
      r.iterations = it;
      r.converged = converged;
      r.yaw = (float)Math.toDegrees(yawRad);
      r.pitch = (float)-Math.toDegrees(solution[0]);
      double[] v = track.stallTicks > 0 ? new double[]{track.stallVx, 0.0, track.stallVz} : track.velocity(4);
      double hs = Math.hypot(v[0], v[2]);
      if (hs > 0.02) {
         r.frameX = v[0] / hs;
         r.frameZ = v[2] / hs;
      } else {
         double ax = pos[0] - eye[0];
         double az = pos[2] - eye[2];
         double al = Math.max(1.0E-6, Math.hypot(ax, az));
         r.frameX = ax / al;
         r.frameZ = az / al;
      }

      // 置信度：收敛、样本质量、飞行时间越长越不确定、跳跃中竖直外推更不确定
      double conf = converged ? 1.0 : 0.45;
      conf *= track.quality(p.maxStallTicks);
      conf *= 1.0 / (1.0 + Math.pow(r.leadTicks / 30.0, 2.0));
      if (!track.onGround() && p.vertical != Vertical.NONE) {
         conf *= 0.8;
      }

      if (overBudget) {
         conf *= 0.5;
      }

      r.confidence = clamp(conf, 0.0, 1.0);
      r.features = ResidualCorrector.features(r.leadTicks, hs, track.verticalVelocity(), latency);
      if (corr != null) {
         double[] c = corr.predict(r.features);
         if (c != null) {
            // along/lateral/vertical → 世界坐标；lateral 为 along 左转 90°
            double cx = c[0] * r.frameX - c[1] * r.frameZ;
            double cz = c[0] * r.frameZ + c[1] * r.frameX;
            double cy = c[2];
            double ox = eye[0] - Math.cos(yawRad) * ProjectilePhysics.SPAWN_SIDE;
            double oy = eye[1] - ProjectilePhysics.SPAWN_DOWN;
            double oz = eye[2] - Math.sin(yawRad) * ProjectilePhysics.SPAWN_SIDE;
            double nx = r.baseX + cx;
            double ny = r.baseY + cy;
            double nz = r.baseZ + cz;
            double dx = nx - ox;
            double dz = nz - oz;
            double[] s = ProjectilePhysics.solveElevation(Math.hypot(dx, dz), ny - oy, p.speed, p.gravity, p.drag, 24, p.maxFlightTicks);
            if (s != null) {
               r.x = nx;
               r.y = ny;
               r.z = nz;
               r.corrX = cx;
               r.corrY = cy;
               r.corrZ = cz;
               r.yaw = (float)Math.toDegrees(Math.atan2(dz, dx) - Math.PI / 2.0);
               r.pitch = (float)-Math.toDegrees(s[0]);
               r.flightTicks = s[1];
               r.source = Source.ITERATIVE_RESIDUAL;
            }
         }
      }

      r.nanos = System.nanoTime() - start;
      return r;
   }

   /** 目标脚底位置在 lead tick 后的外推。 */
   public static double[] extrapolate(MotionTracker.Track track, double lead, Params p) {
      double[] pos = track.pos();
      double[] v;
      double horizonLead = lead;
      if (track.stallTicks > 0) {
         if (track.stallTicks > p.maxStallTicks) {
            // 停滞太久：按停下处理
            v = new double[3];
         } else {
            // 停滞期间服务端大概率还在按原动量走：补上停滞的 tick，强度随停滞衰减
            v = new double[]{track.stallVx, 0.0, track.stallVz};
            double fade = Math.pow(0.75, track.stallTicks);
            v[0] *= fade;
            v[2] *= fade;
            horizonLead += track.stallTicks;
         }
      } else {
         v = track.velocity(4);
      }

      double x = pos[0];
      double z = pos[2];
      if (p.horizontal == Horizontal.ACCEL) {
         double[] a = track.acceleration();
         double ax = clamp(a[0], -MAX_ACCEL, MAX_ACCEL);
         double az = clamp(a[2], -MAX_ACCEL, MAX_ACCEL);
         double vx = v[0];
         double vz = v[2];
         int whole = (int)Math.floor(horizonLead);
         double frac = horizonLead - whole;
         for (int i = 0; i < whole + 1; i++) {
            double step = i < whole ? 1.0 : frac;
            vx += ax * step;
            vz += az * step;
            ax *= ACCEL_DECAY;
            az *= ACCEL_DECAY;
            double s = Math.hypot(vx, vz);
            if (s > MAX_HORIZONTAL_SPEED) {
               vx *= MAX_HORIZONTAL_SPEED / s;
               vz *= MAX_HORIZONTAL_SPEED / s;
            }

            x += vx * step;
            z += vz * step;
         }
      } else {
         double s = Math.hypot(v[0], v[2]);
         double k = s > MAX_HORIZONTAL_SPEED ? MAX_HORIZONTAL_SPEED / s : 1.0;
         x += v[0] * k * horizonLead;
         z += v[2] * k * horizonLead;
      }

      double y = pos[1] + verticalOffset(track, lead, p);
      return new double[]{x, y, z};
   }

   private static double verticalOffset(MotionTracker.Track track, double lead, Params p) {
      double vy = track.verticalVelocity();
      if (p.vertical == Vertical.NONE || track.onGround() && Math.abs(vy) < 0.01) {
         return 0.0;
      }

      if (p.vertical == Vertical.LINEAR) {
         return clamp(vy * lead, -3.0, 1.25);
      }

      // 原版玩家竖直：先位移，再 (vy - 0.08) * 0.98
      double[] pos = track.pos();
      double floor = Double.isNaN(track.lastGroundY) ? Double.NEGATIVE_INFINITY : track.lastGroundY;
      // 走下台阶 / 掉下去：不知道地面在哪，只外推有限距离
      if (pos[1] < floor - 0.6 || floor == Double.NEGATIVE_INFINITY) {
         floor = pos[1] - 3.0;
      }

      double y = pos[1];
      int whole = (int)Math.floor(lead);
      double frac = lead - whole;
      for (int i = 0; i <= whole; i++) {
         double step = i < whole ? 1.0 : frac;
         y += vy * step;
         vy = (vy - PLAYER_GRAVITY) * PLAYER_AIR_DRAG;
         if (y <= floor) {
            y = floor;
            break;
         }
      }

      return y - pos[1];
   }

   private static double sq(double x, double y, double z) {
      return x * x + y * y + z * z;
   }

   static double clamp(double v, double lo, double hi) {
      return v < lo ? lo : v > hi ? hi : v;
   }
}
