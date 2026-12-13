package wtf.moonlight.module.impl.combat.projectile;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 其他玩家的逐 tick 网络位置样本，不把渲染插值当作真实移动。
 * AutoProjectile / AimAssist 共用；tick() 同一游戏 tick 内重复调用无副作用。
 */
public final class MotionTracker {
   public static final MotionTracker INSTANCE = new MotionTracker();
   private static final int TRACK_RADIUS_SQ = 64 * 64;
   private static final int EXPIRE_TICKS = 40;
   private final Map<Integer, Track> tracks = new HashMap<>();
   private Object lastWorld;
   private Object lastPlayer;
   private int lastPlayerTick = Integer.MIN_VALUE;
   private long clock;
   private Vec3 localPosition;
   private Vec3 localMovement = Vec3.ZERO;

   private MotionTracker() {
   }

   public void tick() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         this.tracks.clear();
         this.lastWorld = null;
         this.lastPlayer = null;
         this.lastPlayerTick = Integer.MIN_VALUE;
         this.localPosition = null;
         this.localMovement = Vec3.ZERO;
         return;
      }

      if (mc.level != this.lastWorld || mc.player != this.lastPlayer) {
         this.tracks.clear();
         this.lastWorld = mc.level;
         this.lastPlayer = null;
         this.lastPlayerTick = Integer.MIN_VALUE;
         this.localPosition = null;
         this.localMovement = Vec3.ZERO;
      }

      if (mc.player == this.lastPlayer && mc.player.tickCount == this.lastPlayerTick) {
         return;
      }

      if (this.lastPlayerTick != Integer.MIN_VALUE && mc.player.tickCount < this.lastPlayerTick) this.tracks.clear();
      long elapsed = this.lastPlayerTick == Integer.MIN_VALUE ? 1L : Math.max(1L, (long)mc.player.tickCount - this.lastPlayerTick);
      Vec3 position = mc.player.position();
      if (this.localPosition != null && elapsed <= 5 && position.distanceToSqr(this.localPosition) < 100.0) {
         this.localMovement = position.subtract(this.localPosition).scale(1.0 / elapsed);
      } else {
         this.localMovement = Vec3.ZERO;
      }
      this.localPosition = position;
      this.lastPlayer = mc.player;
      this.lastPlayerTick = mc.player.tickCount;
      this.clock += elapsed;
      for (AbstractClientPlayer p : mc.level.players()) {
         if (p == mc.player || p.isRemoved() || p.distanceToSqr(mc.player) > TRACK_RADIUS_SQ) {
            continue;
         }

  // 1.8 serverPosX/32：26.2 的 positionCodec base 就是最后一次收到的服务端位置
         Vec3 server = p.getPositionCodec().getBase();
         double sx = server.x;
         double sy = server.y;
         double sz = server.z;
  // serverPos 没初始化 / 被别的东西改过时退回实体位置
         if (!Double.isFinite(sx) || !Double.isFinite(sy) || !Double.isFinite(sz)
            || (sx - p.getX()) * (sx - p.getX()) + (sy - p.getY()) * (sy - p.getY()) + (sz - p.getZ()) * (sz - p.getZ()) > 64.0) {
            sx = p.getX();
            sy = p.getY();
            sz = p.getZ();
         }

         Track t = this.tracks.computeIfAbsent(p.getId(), k -> new Track());
         if (t.entity != p) {
            t.clear();
            t.entity = p;
         }
         t.push(this.clock, sx, sy, sz, p.onGround(), p.hurtTime, p.getBbWidth(), p.getBbHeight());
      }

      Iterator<Track> it = this.tracks.values().iterator();
      while (it.hasNext()) {
         if (this.clock - it.next().lastClock() > EXPIRE_TICKS) {
            it.remove();
         }
      }
   }

   public Track get(Player p) {
      Track track = p == null ? null : this.tracks.get(p.getId());
      return track != null && track.entity == p ? track : null;
   }

   public long clock() {
      return this.clock;
   }

  /** Actual previous displacement, sampled before travel; native ServerPlayer inherits this in projectiles. */
   public Vec3 localMovement() {
      return this.localMovement;
   }

   public static final class Track {
      static final int CAP = 32;
      private Player entity;
      private int generation;
      final double[] x = new double[CAP];
      final double[] y = new double[CAP];
      final double[] z = new double[CAP];
      final boolean[] ground = new boolean[CAP];
      final long[] when = new long[CAP];
      int head = -1;
      int size;
  /** 上次站地时的脚底高度，用于跳跃时的落点高度。 */
      public double lastGroundY = Double.NaN;
      public int hurtTime;
      public float width = 0.6F;
      public float height = 1.8F;
  /** 连续零位移的 tick 数（动量明显时视为更新停滞）。 */
      public int stallTicks;
  /** Age of the latest changed network position, independent of movement speed. */
      public int positionAgeTicks;
      private int positionAgeSamples;
  /** 停滞前的水平速度（格/tick）。 */
      public double stallVx;
      public double stallVz;
      public double stallVy;

  /** 公开构造给离线自测用。 */
      public Track() {
      }

      public void push(long clock, double px, double py, double pz, boolean onGround, int hurt, float w, float h) {
         if (!Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz)) {
            this.clear();
            return;
         }
         if (this.size > 0 && this.when[this.head] == clock) {
            return;
         }

         if (this.size > 0) {
            double dx = px - this.x[this.head];
            double dz = pz - this.z[this.head];
            double dy = py - this.y[this.head];
  // 传送 / 重生：清掉旧样本
            if (dx * dx + dy * dy + dz * dz > 100.0 || clock - this.when[this.head] > 5 || clock < this.when[this.head]) {
               this.clear();
            } else if (dx == 0.0 && dy == 0.0 && dz == 0.0) {
               double[] v = this.velocity(4);
               if (this.stallTicks == 0) {
                  this.stallVx = v[0];
                  this.stallVz = v[2];
                  this.stallVy = this.verticalVelocity();
               }

  // 原版摩擦是逐 tick 衰减到 0，不会从明显速度一下变成精确 0
               if (this.stallTicks > 0 || Math.hypot(this.stallVx, this.stallVz) > 0.025 || Math.abs(this.stallVy) > 0.025) {
                  this.stallTicks++;
               }
               this.positionAgeTicks = (int)Math.min(Integer.MAX_VALUE,
                  (long)this.positionAgeTicks + Math.max(1L, clock - this.when[this.head]));
               this.positionAgeSamples = Math.min(CAP - 1, this.positionAgeSamples + 1);
            } else {
               this.stallTicks = 0;
               this.positionAgeTicks = 0;
               this.positionAgeSamples = 0;
            }
         }

         this.head = (this.head + 1) % CAP;
         this.x[this.head] = px;
         this.y[this.head] = py;
         this.z[this.head] = pz;
         this.ground[this.head] = onGround;
         this.when[this.head] = clock;
         this.size = Math.min(this.size + 1, CAP);
         if (onGround) {
            this.lastGroundY = py;
         }

         this.hurtTime = hurt;
         this.width = w;
         this.height = h;
      }

      private int idx(int back) {
         return ((this.head - back) % CAP + CAP) % CAP;
      }

      private void clear() {
         this.size = 0;
         this.head = -1;
         this.stallTicks = 0;
         this.positionAgeTicks = 0;
         this.positionAgeSamples = 0;
         this.stallVx = this.stallVy = this.stallVz = 0.0;
         this.lastGroundY = Double.NaN;
         this.generation++;
      }

      public int generation() {
         return this.generation;
      }

      public int size() {
         return this.size;
      }

      public long lastClock() {
         return this.size == 0 ? Long.MIN_VALUE : this.when[this.head];
      }

      public double[] pos() {
         return this.size == 0 ? new double[3] : new double[]{this.x[this.head], this.y[this.head], this.z[this.head]};
      }

      public boolean onGround() {
         return this.size > 0 && this.ground[this.head];
      }

      int latestPositionBack() {
         return Math.min(this.positionAgeSamples, Math.max(0, this.size - 1));
      }

  /** 最近 span tick 的平均速度（格/tick）；停滞中扣掉零位移的那几 tick。 */
      public double[] velocity(int span) {
         int skip = this.latestPositionBack();
         int n = Math.min(span, this.size - 1 - skip);
         if (n <= 0) {
            return new double[3];
         }

         int a = this.idx(skip);
         int previousBack = skip + n;
         int b = this.idx(previousBack);
         int maxBack = Math.min(this.size - 1, previousBack + this.updateInterval() - 1);
  // The span can end in the middle of an older packet's repeated snapshots.
  // Anchor that endpoint at the actual position change, keeping distance and
  // elapsed time on the same cadence phase instead of shortening only time.
         while (previousBack < maxBack) {
            int older = this.idx(previousBack + 1);
            if (this.x[older] != this.x[b] || this.y[older] != this.y[b] || this.z[older] != this.z[b]) break;
            b = older;
            previousBack++;
         }
         double dt = Math.max(1L, this.when[a] - this.when[b]);
         return new double[]{(this.x[a] - this.x[b]) / dt, (this.y[a] - this.y[b]) / dt, (this.z[a] - this.z[b]) / dt};
      }

  /** 最近一 tick 的竖直速度（跳跃起跳要立刻看到）。 */
      public double verticalVelocity() {
         int skip = this.latestPositionBack();
         if (this.size - 1 - skip < 1) {
            return 0.0;
         }

         int back = skip + 1;
         int previous = this.idx(back);
  // Sparse position updates may contain several ticks of vertical movement.
         while (back + 1 < this.size && back - skip < 3) {
            int older = this.idx(back + 1);
            if (this.x[older] != this.x[previous] || this.y[older] != this.y[previous] || this.z[older] != this.z[previous]) break;
            previous = older;
            back++;
         }
         int current = this.idx(skip);
         return (this.y[current] - this.y[previous]) / Math.max(1L, this.when[current] - this.when[previous]);
      }

  /** 水平加速度：近 3 tick 平均速度 - 再往前 3 tick 平均速度，除以 3。 */
      public double[] acceleration() {
         int skip = this.latestPositionBack();
         if (this.size - 1 - skip < 6) {
            return new double[3];
         }

         int a = this.idx(skip);
         int m = this.idx(skip + 3);
         int b = this.idx(skip + 6);
         double dt1 = Math.max(1L, this.when[a] - this.when[m]);
         double dt0 = Math.max(1L, this.when[m] - this.when[b]);
         double dt = (dt1 + dt0) * 0.5;
         double ax = ((this.x[a] - this.x[m]) / dt1 - (this.x[m] - this.x[b]) / dt0) / dt;
         double az = ((this.z[a] - this.z[m]) / dt1 - (this.z[m] - this.z[b]) / dt0) / dt;
         return new double[]{ax, 0.0, az};
      }

  /** 最近 6 个网络移动区间的水平速度标准差，合并正常包间隔内重复的位置。 */
      public double jitter() {
         int back = this.latestPositionBack();
         int n = 0;
         double mx = 0.0;
         double mz = 0.0;
         double[] vx = new double[6];
         double[] vz = new double[6];
         while (n < vx.length && back + 1 < this.size) {
            int a = this.idx(back);
            int previousBack = back + 1;
            int b = this.idx(previousBack);
  // The position before a movement packet can be repeated for several client ticks.
  // Match the factory's segment endpoints so a three-tick update is not three-times speed.
            while (previousBack + 1 < this.size && previousBack - back < 5) {
               int older = this.idx(previousBack + 1);
               if (this.x[older] != this.x[b] || this.y[older] != this.y[b] || this.z[older] != this.z[b]) break;
               b = older;
               previousBack++;
            }
            double dt = Math.max(1L, this.when[a] - this.when[b]);
            vx[n] = (this.x[a] - this.x[b]) / dt;
            vz[n] = (this.z[a] - this.z[b]) / dt;
            mx += vx[n];
            mz += vz[n];
            n++;
            back = previousBack;
         }
         if (n < 2) return 0.0;
         mx /= n;
         mz /= n;
         double s = 0.0;
         for (int i = 0; i < n; i++) {
            s += (vx[i] - mx) * (vx[i] - mx) + (vz[i] - mz) * (vz[i] - mz);
         }

         return Math.sqrt(s / n);
      }

  /** Expected ticks between movement packets, excluding the current trailing stall. */
      public int updateInterval() {
         int back = this.latestPositionBack();
         if (back + 1 >= this.size) return 1;
         int current = this.idx(back);
         int previousBack = back + 1;
         int previous = this.idx(previousBack);
         while (previousBack + 1 < this.size && previousBack - back < 5) {
            int older = this.idx(previousBack + 1);
            if (this.x[older] != this.x[previous] || this.y[older] != this.y[previous] || this.z[older] != this.z[previous]) break;
            previous = older;
            previousBack++;
         }
         return (int)Math.max(1L, Math.min(5L, this.when[current] - this.when[previous]));
      }

  /** 样本质量 0..1：样本数、抖动、停滞。 */
      public double quality(int maxStall) {
         if (this.size < 2) {
            return 0.0;
         }

         double samples = Math.min(1.0, (this.size - 1) / 5.0);
         double jitter = 1.0 / (1.0 + Math.pow(this.jitter() / 0.08, 2.0));
         int overdue = Math.max(0, this.positionAgeTicks - (this.updateInterval() - 1));
         double stall = this.positionAgeTicks > maxStall + 3 ? 1.0 : Math.pow(0.8, overdue);
         return samples * (0.35 + 0.65 * jitter) * stall;
      }
   }
}
