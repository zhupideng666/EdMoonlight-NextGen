/*
 * Based on Speed Telly Mod by DanielAtias (https://github.com/DanielAtiasYT/speed-telly), GPL-3.0-only.
 * Adapted 2026-12-11 from SprintBridge.java (1.7.7): the speed segment's turn timing, stroke shapes and per-jump
 * heading/lean variation, reduced to per-tick silent rotations for Scaffold Mode = Telly. Not ported: flats,
 * clutch/HH, the camera/key driving, landing-offset tuning, diagonal bridging and stuck recovery.
 */
package wtf.moonlight.module.impl.movement.scaffold.speedtelly;

import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.util.Mth;

/**
 * Scaffold Rotation Mode = Speed Telly（只在 Mode = Telly 下生效）。
 * 一跳一个循环：起跳后 3 tick 按原版 placement stroke 转到背身那一面（每跳一个固定 yaw，偏向一侧 4~22°，
 * 偏角随 lean 在几跳之间来回漂），空中 yaw 不动、只按射线调 pitch 放块；预计 3 tick 内落地时 2 tick 转回前方
 * （原版 return stroke，同一侧转回去），落地起跳时已经面朝前方。只做直线（yaw 按走路方向取最近的 90°）。
 * 全部是静默转头，视角不动。
 */
public final class SpeedTellyRotation {
   private static final int STEP = TurnPath.SAMPLES_PER_TICK;
   private static final int ENTRY_TICKS = 3;
   private static final int RETURN_TICKS = 2;
   /** 地面上跟随走路方向时每 tick 最多转多少。 */
   private static final float GROUND_STEP = 60.0F;

   /** 给定 yaw 和面上的位置（0~1），返回射中目标面的 pitch；射不中返回 NaN。 */
   public interface PitchSolver {
      float solve(float yaw, double fraction);
   }

   private enum Phase {
      FORWARD,
      ENTRY,
      BACK,
      RETURN
   }

   private final TurnPath path = new TurnPath();
   private Phase phase = Phase.FORWARD;
   private long sample;
   private int returnSign = 1;
   private float axisYaw;
   private float forwardYaw;
   private float forwardPitch;
   private float backYaw;
   private float lastPitch;
   private double strokeLean;
   private double leanFrom;
   private double leanTo;
   private int leanStep;
   private int leanLength;
   private double strokeMix;
   private double placementPeak;
   private double returnPeak;
   private double sightFraction;
   private boolean counterNext;
   /** 转回前方之后几 tick 内不再转出（同一跳里来回甩）。 */
   private int returnCooldown;
   /** 玩家偏离这条桥中线的距离，沿 axis+90° 方向（正 = 那一侧）。 */
   private double drift;
   /** 横向速度（沿 axis+90°，同 drift 的正方向）。 */
   private double driftSpeed;

   public void reset(float yaw, float pitch) {
      ThreadLocalRandom random = ThreadLocalRandom.current();
      this.phase = Phase.FORWARD;
      this.sample = 0L;
      this.path.clear();
      this.returnSign = random.nextBoolean() ? 1 : -1;
      this.forwardYaw = this.axisYaw = yaw;
      this.forwardPitch = this.lastPitch = pitch;
      this.strokeLean = random.nextDouble(0.38, 0.52);
      this.leanTo = 0.0;
      this.leanStep = this.leanLength = 0;
      this.counterNext = false;
      this.returnCooldown = 0;
   }

   /** 实际发出去的转头（Scaffold 射不中时会换成别的角度）：之后保持的 pitch 从这里接着。 */
   public void sent(float[] rotation) {
      if (rotation != null) {
         this.lastPitch = rotation[1];
      }
   }

   /**
    * 起跳后到转回前方之前都可以放块。原版第一次点击就在转出的 1~3 tick 里（先贴住起跳格前面那块），
    * 等转完再放会晚 2~3 tick，4 格平搭正好来不及（gametest 实测第 4 块没放上、人掉下去）。
    */
   public boolean placing() {
      return this.phase == Phase.ENTRY || this.phase == Phase.BACK;
   }

   /**
    * 每 tick 调一次（UpdateEvent，移动之前）。
    * @param server 服务端当前转头（上一 tick 发出去的）
    * @param moveYaw 实际按键的走路方向
    * @param needsBlock 有要放的方块（目标面外侧还是空的）
    * @param mayReturn 这一跳该放的块都放上了（或下一 tick 就落地、再放也没用）→ 可以转回
    */
   public float[] tick(float[] server, float moveYaw, boolean onGround, boolean needsBlock, boolean mayReturn, double drift, double driftSpeed, PitchSolver solver) {
      this.drift = drift;
      this.driftSpeed = driftSpeed;
      this.sample += STEP;
      if (this.returnCooldown > 0) {
         this.returnCooldown--;
      }

      float axis = Math.round(moveYaw / 90.0F) * 90.0F;
      float[] out;
      if (onGround) {
         if (this.phase == Phase.ENTRY || this.phase == Phase.BACK) {
            // 还没转回来就落地了：照样 2 tick 转回前方
            this.beginReturn(server);
         }

         if (this.phase != Phase.RETURN && Math.abs(Mth.wrapDegrees(axis - this.axisYaw)) > 1.0F) {
            // 在地上换了搭路方向：前方跟着新方向走
            this.axisYaw = axis;
            this.forwardYaw = axis;
         }
      } else if ((this.phase == Phase.FORWARD || this.phase == Phase.RETURN) && needsBlock && !mayReturn && this.returnCooldown == 0) {
         this.beginEntry(server, axis, solver);
      } else if ((this.phase == Phase.ENTRY || this.phase == Phase.BACK) && mayReturn) {
         this.beginReturn(server);
      }

      switch (this.phase) {
         case ENTRY -> {
            if (this.path.finished(this.sample)) {
               this.phase = Phase.BACK;
               out = this.back(solver);
            } else {
               out = new float[]{this.path.yawAt(this.sample), this.path.pitchAt(this.sample)};
            }
         }
         case BACK -> out = this.back(solver);
         case RETURN -> {
            out = new float[]{this.path.yawAt(this.sample), this.path.pitchAt(this.sample)};
            if (this.path.finished(this.sample)) {
               this.phase = Phase.FORWARD;
               this.path.clear();
               this.returnCooldown = 2;
            }
         }
         default -> {
            float target = server[0] + Mth.wrapDegrees(this.forwardYaw - server[0]);
            float yaw = server[0] + Mth.clamp(target - server[0], -GROUND_STEP, GROUND_STEP);
            out = new float[]{yaw, this.forwardPitch};
         }
      }

      this.lastPitch = out[1];
      return out;
   }

   private void beginEntry(float[] server, float axis, PitchSolver solver) {
      ThreadLocalRandom random = ThreadLocalRandom.current();
      this.axisYaw = axis;
      // 原版：lean 在 3~4 跳里从一端平滑漂到另一端，决定这一跳的背身偏角和 stroke 节奏
      if (this.leanStep >= this.leanLength) {
         this.leanFrom = this.strokeLean;
         this.leanTo = this.leanTo < 0.5 ? random.nextDouble(0.76, 0.96) : random.nextDouble(0.08, 0.29);
         this.leanLength = random.nextInt(3, 5);
         this.leanStep = 0;
      }

  // 原版：偏离中线时让背身偏角往回推（背身时的移动方向 = axis + returnSign·angle）
      if (Math.abs(this.drift) > 0.06) {
         this.returnSign = this.drift > 0.0 ? -1 : 1;
      }

      double phase = ++this.leanStep / (double)this.leanLength;
      this.strokeLean = this.leanFrom + (this.leanTo - this.leanFrom) * phase * phase * (3.0 - 2.0 * phase);
      this.strokeMix = random.nextDouble(2.0);
      this.placementPeak = 0.39 + 0.12 * this.strokeLean + random.nextDouble(-0.03, 0.03);
      this.returnPeak = 0.34 + 0.13 * this.strokeLean + random.nextDouble(-0.025, 0.025);
      this.sightFraction = random.nextDouble(0.3, 0.7);
      // 原版：背身偏角从这一跳的可视横向余量里取（low..high，4°~34°），偏到哪一侧由漂移决定。
      // 固定随机偏角会在边缘/漂移时把射线推出那一面，落点跟着偏，几跳后踩空。
      float placementYaw = axis - this.returnSign * 180.0F;
      double lateral = this.drift + 4.0 * this.driftSpeed;
      double room = Math.max(0.0, 0.5 + lateral * this.returnSign - 0.075);
      double faceLimit = Math.toDegrees(Math.atan2(room, 1.80));
      double high = Math.min(faceLimit, 34.0);
      double inside = Math.toDegrees(Math.atan2(lateral * this.returnSign + 0.18, 2.15));
      double low = Math.min(high - 1.0, Math.max(high - 3.8, Math.max(4.0, inside)));
      double faceFraction = 0.7 * this.strokeLean + 0.3 * random.nextDouble();
      double angle = low + (high - low) * faceFraction;
      this.backYaw = placementYaw + this.returnSign * (float)angle;
      float sight = solver == null ? Float.NaN : solver.solve(this.backYaw, this.sightFraction);
      if (!Float.isFinite(sight)) {
         sight = (float)random.nextDouble(76.0, 82.0);
      }

      float end = directedYaw(server[0], this.backYaw, -this.returnSign);
      // 从上一 tick 已经发出去的转头接着走：这一 tick 就是第 1/3
      this.path.begin(this.sample - STEP, ENTRY_TICKS * STEP, server[0], server[1], end, sight, 0.0, this.placementPeak, 0.0);
      this.path.usePlacementStroke(this.strokeMix, false);
      this.path.setRhythm(0.06 * (2.0 * this.strokeLean - 1.0));
      this.backYaw = end;
      this.phase = Phase.ENTRY;
   }

   /** 背身：这一跳 yaw 固定，pitch 按射线；偏角射不中就往正后方收。 */
   private float[] back(PitchSolver solver) {
      if (solver == null) {
         return new float[]{this.backYaw, this.lastPitch};
      }

      float pitch = solver.solve(this.backYaw, this.sightFraction);
      if (!Float.isFinite(pitch)) {
         float placementYaw = this.axisYaw - this.returnSign * 180.0F;
         float offset = Mth.wrapDegrees(this.backYaw - placementYaw);
         for (float step = 2.0F; step <= 26.0F; step += 2.0F) {
            float trial = offset - Math.signum(offset) * step;
            if (Math.signum(trial) != Math.signum(offset) && Math.abs(trial) > 6.0F) {
               break;
            }

            float yaw = this.backYaw - offset + trial;
            pitch = solver.solve(yaw, this.sightFraction);
            if (Float.isFinite(pitch)) {
               this.backYaw = yaw;
               break;
            }
         }
      }

      return new float[]{this.backYaw, Float.isFinite(pitch) ? pitch : this.lastPitch};
   }

   private void beginReturn(float[] server) {
  // 原版：correction = -atan(drift/2.8)，叠加 ±3.5~9.5° 的交替变化，限制 ±10°，再按这一侧的余量收口；
  // 转回方向多带 3.5~5.5° 提前量（下一跳起跳时已经面朝前方），并用 boundedHeading 限制单次可见扫角。
      ThreadLocalRandom random = ThreadLocalRandom.current();
      float correction = (float)-Math.toDegrees(Math.atan2(this.drift, 2.8));
      if (this.counterNext) {
         correction -= (float)random.nextDouble(3.5, 9.5);
      } else {
         float sign = Math.abs(this.drift) > 0.09 ? -(float)Math.signum(this.drift) : (random.nextBoolean() ? 1.0F : -1.0F);
         correction += sign * (float)random.nextDouble(3.5, 9.5);
      }

      this.counterNext = !this.counterNext;
      double low = Math.toDegrees(Math.atan2(-0.21 - this.drift, 1.9));
      double high = Math.toDegrees(Math.atan2(0.21 - this.drift, 1.9));
      correction = (float)Math.max(low, Math.min(high, correction));
      this.forwardYaw = this.axisYaw + Mth.clamp(correction, -10.0F, 10.0F);
      float current = server[0];
      float travel = Math.min(this.returnSign * (directedYaw(current, this.forwardYaw, this.returnSign) - current), 189.9F);
      float end = current + this.returnSign * (travel + (float)random.nextDouble(3.5, 5.5));
      float back = current + Mth.wrapDegrees(this.backYaw - current);
      float furthestBack = this.returnSign > 0 ? Math.min(current, back) : Math.max(current, back);
      end = TurnPath.boundedHeading(furthestBack, end);
      // 下一跳背身第一刀太陡时，这一侧的前方留出足够的转头余量（原版 laneLimit）。
      double laneRoom = Math.max(0.0, 0.5 + this.returnSign * this.drift - 0.11);
      float laneLimit = (float)Math.toDegrees(Math.atan2(laneRoom, 2.35)) - (180.0F - TurnPath.MAX_SAMPLED_SWEEP) - 1.0F;
      float forward = current + Mth.wrapDegrees(this.forwardYaw - current);
      end -= this.returnSign * Math.max(0.0F, this.returnSign * (end - forward) - laneLimit);
      float endPitch = Mth.clamp(server[1] - (float)ThreadLocalRandom.current().nextDouble(0.6, 2.6), -90.0F, 90.0F);
      this.path.begin(this.sample - STEP, RETURN_TICKS * STEP, server[0], server[1], end, endPitch, 0.0, this.returnPeak, 0.0);
      this.path.useReferenceStroke(false, this.strokeMix);
      this.forwardPitch = endPitch;
      this.phase = Phase.RETURN;
   }

   /** 原版 directedYaw：沿指定方向转到 target（反方向超过 90° 时多转一圈）。 */
   private static float directedYaw(float current, float target, int direction) {
      float end = current + Mth.wrapDegrees(target - current);
      return direction * (end - current) < -90.0F ? end + direction * 360.0F : end;
   }
}
