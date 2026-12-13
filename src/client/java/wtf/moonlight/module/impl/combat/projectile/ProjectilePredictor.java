package wtf.moonlight.module.impl.combat.projectile;

/**
 * 弹道反解 + 缓存的玩家移动模拟：飞行时间 → 模拟位置 → 重新反解飞行时间 …，
 * 直到外推点变化 &lt; epsilon 或到 maxIterations。未收敛时返回当前最优猜测并降低置信度。
 * 纯数学（输入是 Track 与坐标），不访问 mc。
 */
public final class ProjectilePredictor {
   public enum Source {
      ITERATIVE,
      ITERATIVE_RESIDUAL
   }

   public enum Horizontal {
      SIMULATED,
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
      public Horizontal horizontal = Horizontal.SIMULATED;
      public Vertical vertical = Vertical.GRAVITY;
      public long budgetNanos = 3_000_000L;
      public PlayerMovementSimulation simulation;
      public PlayerMovementSimulation.Environment correctionEnvironment;
      public double simulationQuality = 1.0;
      public double latencyUncertainty;
      public double spawnSide = ProjectilePhysics.SPAWN_SIDE;
      public double spawnDown = ProjectilePhysics.SPAWN_DOWN;
      public double spawnForward;
      public boolean fishingHook;
      public boolean legacyFishingHook;
      public boolean modernThrowable;
      public double inheritedX;
      public double inheritedY;
      public double inheritedZ;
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
  /** Horizon used for the uncorrected point; residual training must use this time. */
      public double baseLeadTicks;
      public double sampleAgeTicks;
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
  /** Launch snapshot retained for a final collision check using the rotation actually sent. */
      public double[] launchEye;
      public Params pathParams;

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
  * @param eye  射手出手时的眼睛位置
  * @param track  目标运动样本
  * @param latency 往返延迟（tick），只作为残差特征
  * @param corr  可为 null
  */
   public static Prediction predict(double[] eye, MotionTracker.Track track, Params p, double latency, ResidualCorrector corr) {
      long start = System.nanoTime();
      if (track == null || track.size() < 2 || eye == null || eye.length < 3
         || !Double.isFinite(eye[0]) || !Double.isFinite(eye[1]) || !Double.isFinite(eye[2])
         || !Double.isFinite(p.extraLeadTicks) || !(p.speed > 0.0)) {
         return null;
      }

      if (p.horizontal == Horizontal.SIMULATED && p.simulation == null) {
         double[] at = track.pos();
         p.simulation = PlayerMovementPredictor.fromTrack(track, p.maxStallTicks,
            track.onGround() ? PlayerMovementSimulation.flatGround(at[1]) : PlayerMovementSimulation.FREE_SPACE);
      }

      double[] pos = track.pos();
      double availableFlight = PlayerMovementSimulation.MAX_TICKS - Math.max(0.0, p.extraLeadTicks) - sampleAge(track, p);
      double maxFlight = Math.min(p.maxFlightTicks, availableFlight);
      if (!(maxFlight > 0.0)) return null;
      double aimOffset = track.height * p.aimHeight;
      double t = Math.sqrt(sq(pos[0] - eye[0], pos[1] - eye[1], pos[2] - eye[2])) / p.speed;
      double[] point = null;
      double yawRad = Math.atan2(pos[2] - eye[2], pos[0] - eye[0]) - Math.PI / 2.0;
      double[] solution = null;
      int it = 0;
      boolean converged = false;
      boolean overBudget = false;
      double baseLead = 0.0;
      for (; it < p.maxIterations; it++) {
         double lead = Math.max(0.0, t + p.extraLeadTicks);
         double[] next = extrapolate(track, lead, p);
         next[1] += aimOffset;
  // 原版生成点偏移依赖 yaw，随每轮的朝向更新
         double ox = eye[0] - Math.cos(yawRad) * p.spawnSide - Math.sin(yawRad) * p.spawnForward;
         double oy = eye[1] - p.spawnDown;
         double oz = eye[2] - Math.sin(yawRad) * p.spawnSide + Math.cos(yawRad) * p.spawnForward;
         double dx = next[0] - ox;
         double dz = next[2] - oz;
         double[] s = shot(dx, next[1] - oy, dz, p, maxFlight);
         if (s == null) {
            point = next;
            solution = null;
            break;
         }

         double yawChange = Math.abs(Math.atan2(Math.sin(s[0] - yawRad), Math.cos(s[0] - yawRad)));
         yawRad = s[0];
         double move = point == null ? Double.MAX_VALUE : Math.sqrt(sq(next[0] - point[0], next[1] - point[1], next[2] - point[2]));
         point = next;
         solution = s;
         baseLead = lead + sampleAge(track, p);
         if (move < p.epsilon && yawChange * (p.spawnSide + p.spawnForward) < p.epsilon) {
            converged = true;
            it++;
            break;
         }

  // 前两轮直接替换，之后取平均防止在两个解之间来回跳
         t = it < 2 ? s[2] : (t + s[2]) * 0.5;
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
      r.flightTicks = solution[2];
      r.sampleAgeTicks = sampleAge(track, p);
      r.leadTicks = solution[2] + p.extraLeadTicks + r.sampleAgeTicks;
      r.baseLeadTicks = baseLead;
      r.iterations = it;
      r.converged = converged;
      r.yaw = (float)Math.toDegrees(yawRad);
      r.pitch = (float)-Math.toDegrees(solution[1]);
      double[] v = track.stallTicks > p.maxStallTicks ? new double[3]
         : track.stallTicks > 0 ? new double[]{track.stallVx, 0.0, track.stallVz} : track.velocity(4);
      PlayerMovementSimulation.State simulated = p.horizontal == Horizontal.SIMULATED ? p.simulation.stateAt(0) : null;
      if (simulated != null) {
         v = new double[]{simulated.velocity().x(), simulated.onGround() ? 0.0 : simulated.velocity().y(), simulated.velocity().z()};
      }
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
      if (track.hurtTime >= 8) conf *= 0.5;
      conf *= clamp(p.simulationQuality, 0.0, 1.0);
      conf *= 1.0 / (1.0 + Math.pow(p.latencyUncertainty / 3.0, 2));
      conf *= 1.0 / (1.0 + Math.pow(r.leadTicks / 30.0, 2.0));
      if (!track.onGround() && p.vertical != Vertical.NONE) {
         conf *= 0.8;
      }

      if (overBudget) {
         conf *= 0.5;
      }

      r.confidence = clamp(conf, 0.0, 1.0);
      r.features = ResidualCorrector.features(r.leadTicks, hs, track.verticalVelocity(), latency);
      boolean moving = hs > 0.02 || (simulated != null ? !simulated.onGround() && Math.abs(v[1]) > 0.02
         : !track.onGround() && Math.abs(track.verticalVelocity()) > 0.02);
  // A shared bias learned from moving players must never displace a stationary target.
  // Relative improvement alone is insufficient when the remaining error exceeds the body radius.
      if (corr != null && moving && corr.errCorr() <= Math.pow(track.width * 0.5, 2)) {
         double[] c = corr.predict(r.features);
         if (c != null) {
  // along/lateral/vertical → 世界坐标；lateral 为 along 左转 90°
            double cx = c[0] * r.frameX - c[1] * r.frameZ;
            double cz = c[0] * r.frameZ + c[1] * r.frameX;
            double cy = c[2];
            double horizontalCorrection = Math.hypot(cx, cz);
            double horizontalLimit = Math.max(0.0, track.width * 0.25);
            if (horizontalCorrection > horizontalLimit) {
               cx *= horizontalLimit / horizontalCorrection;
               cz *= horizontalLimit / horizontalCorrection;
            }
  // A learned offset must not undo the movement simulation's floor and wall collisions.
            cy = clamp(cy, -aimOffset + 0.05, track.height - aimOffset - 0.05);
            if (p.correctionEnvironment != null) {
               PlayerMovementSimulation.State base = new PlayerMovementSimulation.State(
                  new PlayerMovementSimulation.Vector(r.baseX, r.baseY - aimOffset, r.baseZ),
                  PlayerMovementSimulation.Vector.ZERO, false);
               PlayerMovementSimulation.Vector safe = p.correctionEnvironment.move(base,
                  new PlayerMovementSimulation.Vector(cx, cy, cz)).movement();
               cx = safe.x();
               cy = safe.y();
               cz = safe.z();
            }
            double ox = eye[0] - Math.cos(yawRad) * p.spawnSide - Math.sin(yawRad) * p.spawnForward;
            double oy = eye[1] - p.spawnDown;
            double oz = eye[2] - Math.sin(yawRad) * p.spawnSide + Math.cos(yawRad) * p.spawnForward;
            double nx = r.baseX + cx;
            double ny = r.baseY + cy;
            double nz = r.baseZ + cz;
            double dx = nx - ox;
            double dz = nz - oz;
            double[] s = shot(dx, ny - oy, dz, p, maxFlight);
            if (s != null) {
               r.x = nx;
               r.y = ny;
               r.z = nz;
               r.corrX = cx;
               r.corrY = cy;
               r.corrZ = cz;
               r.yaw = (float)Math.toDegrees(s[0]);
               r.pitch = (float)-Math.toDegrees(s[1]);
               r.flightTicks = s[2];
               r.leadTicks = s[2] + p.extraLeadTicks + r.sampleAgeTicks;
               r.source = Source.ITERATIVE_RESIDUAL;
            }
         }
      }

      r.nanos = System.nanoTime() - start;
      r.launchEye = eye.clone();
      r.pathParams = p;
      return r;
   }

   private static double[] shot(double dx, double dy, double dz, Params p, double maxFlight) {
      return p.fishingHook ? ProjectilePhysics.solveFishingHook(dx, dy, dz, p.legacyFishingHook, maxFlight)
         : ProjectilePhysics.solveShot(dx, dy, dz, p.speed, p.gravity, p.drag,
            p.modernThrowable, p.inheritedX, p.inheritedY, p.inheritedZ, maxFlight);
   }

  /** 目标脚底位置在 lead tick 后的外推。 */
   public static double[] extrapolate(MotionTracker.Track track, double lead, Params p) {
      lead = Double.isFinite(lead) ? clamp(lead, 0.0, PlayerMovementSimulation.MAX_TICKS) : 0.0;
      if (p.horizontal == Horizontal.SIMULATED) {
         if (p.simulation == null) {
            double[] at = track.pos();
            p.simulation = PlayerMovementPredictor.fromTrack(track, p.maxStallTicks,
               track.onGround() ? PlayerMovementSimulation.flatGround(at[1]) : PlayerMovementSimulation.FREE_SPACE);
         }
         PlayerMovementSimulation.Vector at = p.simulation.stateAt(lead + sampleAge(track, p)).position();
         double y = p.vertical == Vertical.NONE ? track.pos()[1]
            : p.vertical == Vertical.LINEAR ? track.pos()[1] + verticalOffset(track, lead, p) : at.y();
         return new double[]{at.x(), y, at.z()};
      }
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

   private static double sampleAge(MotionTracker.Track track, Params p) {
      return track.positionAgeTicks > 0 && track.positionAgeTicks <= p.maxStallTicks ? track.positionAgeTicks : 0.0;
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
