package wtf.moonlight.module.impl.combat.projectile;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 其他玩家的逐 tick 运动样本（服务端位置 serverPos/32，比渲染插值位置新 ~3 tick）。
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

   private MotionTracker() {
   }

   public void tick() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         this.tracks.clear();
         this.lastWorld = null;
         return;
      }

      if (mc.level != this.lastWorld) {
         this.tracks.clear();
         this.lastWorld = mc.level;
      }

      if (mc.player == this.lastPlayer && mc.player.tickCount == this.lastPlayerTick) {
         return;
      }

      this.lastPlayer = mc.player;
      this.lastPlayerTick = mc.player.tickCount;
      this.clock++;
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
         if ((sx - p.getX()) * (sx - p.getX()) + (sy - p.getY()) * (sy - p.getY()) + (sz - p.getZ()) * (sz - p.getZ()) > 64.0) {
            sx = p.getX();
            sy = p.getY();
            sz = p.getZ();
         }

         Track t = this.tracks.computeIfAbsent(p.getId(), k -> new Track());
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
      return p == null ? null : this.tracks.get(p.getId());
   }

   public long clock() {
      return this.clock;
   }

   public static final class Track {
      static final int CAP = 20;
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
      /** 停滞前的水平速度（格/tick）。 */
      public double stallVx;
      public double stallVz;

      /** 公开构造给离线自测用。 */
      public Track() {
      }

      public void push(long clock, double px, double py, double pz, boolean onGround, int hurt, float w, float h) {
         if (this.size > 0 && this.when[this.head] == clock) {
            return;
         }

         if (this.size > 0) {
            double dx = px - this.x[this.head];
            double dz = pz - this.z[this.head];
            double dy = py - this.y[this.head];
            // 传送 / 重生：清掉旧样本
            if (dx * dx + dy * dy + dz * dz > 100.0 || clock - this.when[this.head] > 5) {
               this.size = 0;
               this.stallTicks = 0;
            } else if (dx == 0.0 && dy == 0.0 && dz == 0.0) {
               double[] v = this.velocity(4);
               if (this.stallTicks == 0) {
                  this.stallVx = v[0];
                  this.stallVz = v[2];
               }

               // 原版摩擦是逐 tick 衰减到 0，不会从明显速度一下变成精确 0
               if (this.stallTicks > 0 || Math.hypot(this.stallVx, this.stallVz) > 0.08) {
                  this.stallTicks++;
               }
            } else {
               this.stallTicks = 0;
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

      public int size() {
         return this.size;
      }

      public long lastClock() {
         return this.size == 0 ? Long.MIN_VALUE : this.when[this.head];
      }

      public double[] pos() {
         return new double[]{this.x[this.head], this.y[this.head], this.z[this.head]};
      }

      public boolean onGround() {
         return this.size > 0 && this.ground[this.head];
      }

      /** 最近 span tick 的平均速度（格/tick）；停滞中扣掉零位移的那几 tick。 */
      public double[] velocity(int span) {
         int skip = Math.min(this.stallTicks, this.size - 1);
         int n = Math.min(span, this.size - 1 - skip);
         if (n <= 0) {
            return new double[3];
         }

         int a = this.idx(skip);
         int b = this.idx(skip + n);
         return new double[]{(this.x[a] - this.x[b]) / n, (this.y[a] - this.y[b]) / n, (this.z[a] - this.z[b]) / n};
      }

      /** 最近一 tick 的竖直速度（跳跃起跳要立刻看到）。 */
      public double verticalVelocity() {
         int skip = Math.min(this.stallTicks, this.size - 1);
         if (this.size - 1 - skip < 1) {
            return 0.0;
         }

         return this.y[this.idx(skip)] - this.y[this.idx(skip + 1)];
      }

      /** 水平加速度：近 3 tick 平均速度 - 再往前 3 tick 平均速度，除以 3。 */
      public double[] acceleration() {
         int skip = Math.min(this.stallTicks, this.size - 1);
         if (this.size - 1 - skip < 6) {
            return new double[3];
         }

         int a = this.idx(skip);
         int m = this.idx(skip + 3);
         int b = this.idx(skip + 6);
         double ax = ((this.x[a] - this.x[m]) - (this.x[m] - this.x[b])) / 9.0;
         double az = ((this.z[a] - this.z[m]) - (this.z[m] - this.z[b])) / 9.0;
         return new double[]{ax, 0.0, az};
      }

      /** 最近 6 个逐 tick 水平速度相对均值的标准差（格/tick），急停 / 左右横跳时变大。 */
      public double jitter() {
         int skip = Math.min(this.stallTicks, this.size - 1);
         int n = Math.min(6, this.size - 1 - skip);
         if (n < 2) {
            return 0.0;
         }

         double mx = 0.0;
         double mz = 0.0;
         double[] vx = new double[n];
         double[] vz = new double[n];
         for (int i = 0; i < n; i++) {
            int a = this.idx(skip + i);
            int b = this.idx(skip + i + 1);
            vx[i] = this.x[a] - this.x[b];
            vz[i] = this.z[a] - this.z[b];
            mx += vx[i];
            mz += vz[i];
         }

         mx /= n;
         mz /= n;
         double s = 0.0;
         for (int i = 0; i < n; i++) {
            s += (vx[i] - mx) * (vx[i] - mx) + (vz[i] - mz) * (vz[i] - mz);
         }

         return Math.sqrt(s / n);
      }

      /** 样本质量 0..1：样本数、抖动、停滞。 */
      public double quality(int maxStall) {
         if (this.size < 2) {
            return 0.0;
         }

         double samples = Math.min(1.0, (this.size - 1) / 5.0);
         double jitter = 1.0 / (1.0 + Math.pow(this.jitter() / 0.08, 2.0));
         double stall = this.stallTicks == 0 ? 1.0 : this.stallTicks > maxStall ? 0.3 : Math.pow(0.75, this.stallTicks);
         return samples * (0.35 + 0.65 * jitter) * stall;
      }
   }
}
