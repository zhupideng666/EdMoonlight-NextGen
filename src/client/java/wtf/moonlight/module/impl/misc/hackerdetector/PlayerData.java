package wtf.moonlight.module.impl.misc.hackerdetector;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;

/**
 * 单个玩家的观测数据。远端玩家的 motionX/fallDistance/moveForward 在客户端不更新，
 * 所以全部检测只用服务端广播的 serverPos / S14 地面标记 / S14 视角 / 元数据，按 tick 采样。
 * 服务端对玩家位置和视角每 2 tick 广播一次，所以速度一律按多 tick 窗口算。
 */
public class PlayerData {
   public static final int HISTORY = 60;

   public final int entityId;
   public EntityPlayer player;
   public final String name;
   private final Sample[] samples = new Sample[HISTORY];
   private int count;

   // 由数据包（主线程 scheduled task）写入的最新服务端状态
   public float serverYaw;
   public float serverPitch;
   public boolean serverGround;
   public boolean hasServerRotation;

   public int lastTeleportTick = -1000;
   public int lastHurtTick = -1000;
   public int lastVelocityTick = -1000;
   public int lastSwingTick = -1000;
   public int lastBreakTick = -1000;
   public int lastPlaceTick = -1000;
   public int lastIceTick = -1000;
   public int lastLiquidTick = -1000;
   public int lastClimbTick = -1000;
   public int lastRidingTick = -1000;
   public int lastGlideTick = -1000;
   public int lastLandTick = -1000;
   public double airPeakY = Double.NaN;
   public double landDrop;
   public boolean landSoft;
   public final ArrayDeque<Long> swingTimes = new ArrayDeque<>();
   public final ArrayDeque<Integer> sneakEdges = new ArrayDeque<>();

   // 各检测自己的缓冲/状态，key = 检测名
   private final Map<String, Double> buffers = new HashMap<>();
   private final Map<String, Object> state = new HashMap<>();
   private final Map<String, Long> lastFlag = new HashMap<>();
   private final Map<String, Integer> vl = new HashMap<>();

   public PlayerData(EntityPlayer player) {
      this.player = player;
      this.entityId = player.getEntityId();
      this.name = player.getName();
      this.serverYaw = player.rotationYaw;
      this.serverPitch = player.rotationPitch;
      this.serverGround = player.onGround;
   }

   public void push(Sample s) {
      this.samples[this.count % HISTORY] = s;
      this.count++;
   }

   /** ago = 0 为最新一帧；超出历史返回 null。 */
   public Sample get(int ago) {
      if (ago < 0 || ago >= Math.min(this.count, HISTORY)) {
         return null;
      }

      return this.samples[(this.count - 1 - ago) % HISTORY];
   }

   public int size() {
      return Math.min(this.count, HISTORY);
   }

   public Sample latest() {
      return this.get(0);
   }

   /** 按 tick 号查找（取不晚于该 tick 的最近一帧）。 */
   public Sample at(int tick) {
      for (int i = 0; i < this.size(); i++) {
         Sample s = this.get(i);
         if (s.tick <= tick) {
            return s;
         }
      }

      return null;
   }

   /** 最近 n 帧都满足 ground 条件。 */
   public boolean allGround(int n, boolean ground) {
      if (this.size() < n) {
         return false;
      }

      for (int i = 0; i < n; i++) {
         if (this.get(i).ground != ground) {
            return false;
         }
      }

      return true;
   }

   /** 最近 n 帧的平均水平速度（格/tick）。 */
   public double speedXZ(int n) {
      Sample a = this.get(0);
      Sample b = this.get(n);
      if (a == null || b == null || a.tick == b.tick) {
         return 0.0;
      }

      return Math.hypot(a.x - b.x, a.z - b.z) / (a.tick - b.tick);
   }

   /** 最近 ticks 内受到过外力/传送/骑乘/滑翔，速度类检测应跳过。 */
   public boolean disturbed(int now, int ticks) {
      return now - this.lastHurtTick <= ticks
         || now - this.lastVelocityTick <= ticks
         || now - this.lastTeleportTick <= ticks
         || now - this.lastRidingTick <= ticks
         || now - this.lastGlideTick <= ticks * 2;
   }

   public int ping() {
      return PlayerUtil.ping(this.player);
   }

   /** 延迟换算成 tick，限制在 1..12，未知时按 150ms 算。 */
   public int pingTicks() {
      return MathHelper.clamp_int((this.ping() + 49) / 50, 1, 12);
   }

   public double buffer(String key) {
      return this.buffers.getOrDefault(key, 0.0);
   }

   public double addBuffer(String key, double amount) {
      double v = this.buffer(key) + amount;
      this.buffers.put(key, v);
      return v;
   }

   public void decay(String key, double amount) {
      this.buffers.put(key, Math.max(0.0, this.buffer(key) - amount));
   }

   public void setBuffer(String key, double v) {
      this.buffers.put(key, v);
   }

   @SuppressWarnings("unchecked")
   public <T> T state(String key) {
      return (T)this.state.get(key);
   }

   public void state(String key, Object value) {
      this.state.put(key, value);
   }

   public boolean canFlag(String check, long cooldownMs) {
      long now = System.currentTimeMillis();
      Long last = this.lastFlag.get(check);
      if (last != null && now - last < cooldownMs) {
         return false;
      }

      this.lastFlag.put(check, now);
      return true;
   }

   public int addVL(String check) {
      return this.vl.merge(check, 1, Integer::sum);
   }

   public static final class Sample {
      public int tick;
      public double x;
      public double y;
      public double z;
      public float yaw;
      public float pitch;
      public boolean ground;
      public boolean moved;
      public boolean sneaking;
      public boolean sprinting;
      public boolean using;
      public boolean riding;
      public boolean swimming;
      public boolean gliding;
      public boolean potion;
      public boolean liquid;
      public boolean climb;
      public boolean web;
      public boolean ice;
      public boolean soft;
      public boolean soulSand;
      public boolean ceiling;

      public AxisAlignedBB box(double width, double height) {
         double w = width / 2.0;
         return new AxisAlignedBB(this.x - w, this.y, this.z - w, this.x + w, this.y + height, this.z + w);
      }
   }
}
