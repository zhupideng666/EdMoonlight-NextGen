package wtf.moonlight.module.impl.player;

import com.cubk.EventTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.misc.BlockAABBEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.RetroMove;
import wtf.moonlight.util.player.PlayerUtil;

/**
 * 虚空保护（对齐）。
 *
 * <p>来源对照：</p>
 * <ul>
 *  <li> {@code ModuleAntiVoid} + {@code mode/AntiVoid*Mode}：预测式「会不会掉进虚空」，
 *  以及 GhostBlock / Flag / Blink 三种救法；</li>
 *  <li>Prime {@code module.impl.player.AntiVoid} 的 {@code Position} / {@code Packet} 两档：
 *  PreMotion 里把坐标抬高，或直接补一个位置包；</li>
 *  <li>额外补了 {@code Slow Fall}（NoFall 的 BlocksMC 思路：压 Y 速度），虚空里能多撑几秒。</li>
 * </ul>
 *
 * <p>和原版的差别：LB 用 {@code PlayerSimulationCache}（整条模拟轨迹缓存），这里用 NextGen 现成的
 * {@link PlayerUtil#getPredictFallVec3(int)}（内部就是 {@code SimulatedPlayer}），每 5 tick 算一次并缓存，
 * 避免每帧都跑一遍实体物理。LB 的 UseItem 档需要物品栏静默切槽，NextGen 里 Clutch 已经覆盖珍珠自救，
 * 不在这里重复。</p>
 *
 * <p>触发门槛三层，全部满足才动手：</p>
 * <ol>
 *  <li>离地、{@code fallDistance >= Distance}（过滤普通跳跃）；</li>
 *  <li>{@code Check Over Void} 时脚下整列到世界底部都是空气；</li>
 *  <li>模拟 {@code Predict Ticks} tick 内落不到任何地面 —— 即「必然掉进虚空」。</li>
 * </ol>
 */
@ModuleInfo(
   name = "AntiVoid",
   category = Categor.Player
)
public class AntiVoid extends Module {
   public final ListValue mode = new ListValue(
      "Mode",
      new String[]{"Ghost Block", "Packet", "Position", "Flag", "Blink", "Slow Fall"},
      "Ghost Block",
      this
   );

  /** 掉落多少格才开始管。普通起跳的 fallDistance 不到 1.5，默认 3 不会误触。 */
   private final SliderValue distance = new SliderValue("Distance", 3.0F, 0.0F, 10.0F, 0.5F, this);
  /** 向下模拟多少 tick；窗口内落不到地面就判定为掉虚空。 */
   private final SliderValue predictTicks = new SliderValue("Predict Ticks", 20.0F, 5.0F, 60.0F, 1.0F, this);
  /** 必须有「脚下到基岩层全是空气」这个证据，防止在正常深坑里误触。 */
   private final BoolValue overVoid = new BoolValue("Check Over Void", true, this);

  // ---- 抬升类（Packet / Position / Flag）----
  /** 每 tick 抬高多少格。 */
   private final SliderValue height = new SliderValue("Height", 0.42F, 0.01F, 2.0F, 0.01F, this, this::isLiftMode);
  /** 一次坠落最多抬多少格，抬够就停手等落地，避免变成无限上升。 */
   private final SliderValue maxRise = new SliderValue("Max Rise", 8.0F, 1.0F, 40.0F, 1.0F, this, this::isLiftMode);
  /** Flag 档：只改发出去的坐标包，本地位置不动（LB 的 silent 思路）。 */
   private final BoolValue silent = new BoolValue("Silent", true, this, () -> this.mode.is("Flag"));

  // ---- Blink 档 ----
  /** 最多憋多少 tick 的包；到点就丢队列（丢队列 = 服务端把我们拉回原位）。 */
   private final SliderValue maxBlink = new SliderValue("Max Blink Ticks", 40.0F, 5.0F, 100.0F, 1.0F, this, () -> this.mode.is("Blink"));

  // ---- Slow Fall 档 ----
  /** 压到多少 Y 速度（原版终端速度约 -3.9，BlocksMC 档用 -0.098）。 */
   private final SliderValue slowSpeed = new SliderValue("Slow Speed", 0.098F, 0.01F, 0.5F, 0.001F, this, () -> this.mode.is("Slow Fall"));

   private final BoolValue notify = new BoolValue("Notify", true, this);

  /** 本 tick 是否判定为「正在掉进虚空」。 */
   private boolean falling;
  /** 本次坠落已经救过（抬够格数 / 丢完 Blink 队列），落地前不重复触发。 */
   private boolean rescued;
  /** 模拟结果缓存：null = 窗口内落不到地。 */
   private Vec3 predictLanding;
   private int predictCooldown;
  /** 抬升类累计抬高量（相对触发时刻的坐标）。 */
   private double lift;
  /** Blink 档已憋的 tick 数。 */
   private int blinkTicks;
  /** 本次坠落是否由本模块开启了 BlinkComponent（避免把 Blink 模块的队列当成自己的）。 */
   private boolean ownBlink;
  /** Ghost Block 档：假方块所在层；Integer.MIN_VALUE = 未布防。 */
   private int ghostLayer = Integer.MIN_VALUE;
  /** 本次坠落是否已经发过通知。 */
   private boolean notified;
   private int cooldown;

   private boolean isLiftMode() {
      return this.mode.is("Packet") || this.mode.is("Position") || this.mode.is("Flag");
   }

   @Override
   public void onEnable() {
      this.resetState();
   }

   @Override
   public void onDisable() {
      this.releaseBlink(true);
      this.resetState();
   }

   private void resetState() {
      this.falling = false;
      this.rescued = false;
      this.predictLanding = null;
      this.predictCooldown = 0;
      this.lift = 0.0;
      this.blinkTicks = 0;
      this.ownBlink = false;
      this.ghostLayer = Integer.MIN_VALUE;
      this.notified = false;
      this.cooldown = 0;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.releaseBlink(true);
      this.resetState();
   }

  // ------------------------------------------------------------------ 主循环

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPost() || !PlayerUtil.nullCheck()) {
         return;
      }

      RetroMove.update();
      this.setTag(this.mode.getValue());

      if (this.cooldown > 0) {
         this.cooldown--;
      }

      this.tickState();

      if (this.isLiftMode()) {
         this.tickLift(event);
      } else if (this.mode.is("Blink")) {
         this.tickBlink();
      } else if (this.mode.is("Slow Fall")) {
         this.tickSlowFall();
      } else {
         this.tickGhostBlock();
      }
   }

  /**
  * 刷新 {@link #falling}。每 5 tick 才跑一次模拟：{@code SimulatedPlayer#tick} 单次是完整 aiStep，
  * 每帧跑 20~60 次会把客户端 tick 预算吃光。
  */
   private void tickState() {
      if (this.mc.player.onGround()) {
         this.falling = false;
         this.rescued = false;
         this.lift = 0.0;
         this.notified = false;
         this.predictLanding = null;
         this.predictCooldown = 0;
         this.releaseBlink(true);
  // 假方块只在「人已经回到地面之上」时才撤；踩在假方块上时 onGround 也是 true，不能在这一支清掉
         if (this.ghostLayer != Integer.MIN_VALUE && this.mc.player.getY() >= this.ghostLayer + 2.0) {
            this.ghostLayer = Integer.MIN_VALUE;
         }
         return;
      }

      if (this.mc.player.isDeadOrDying() || this.mc.player.isSpectator() || this.mc.player.isPassenger()) {
         this.falling = false;
         return;
      }

  // 创作模式飞行 / 鞘翅：不是「掉下去」而是「在飞」，不干预
      if (this.mc.player.getAbilities().flying) {
         this.falling = false;
         return;
      }

  // Fly 自己就在天上；它的 Ghost 档同样在 BlockAABBEvent 上补碰撞，别互相覆盖
      if (this.isEnabled(Fly.class)) {
         this.falling = false;
         return;
      }

      if (this.mc.player.tickCount < 5 || this.mc.player.fallDistance < this.distance.getValue()) {
         this.falling = false;
         return;
      }

      if (this.overVoid.get() && !RetroMove.overVoid()) {
         this.falling = false;
         return;
      }

      if (--this.predictCooldown <= 0) {
         this.predictCooldown = 5;
  // 返回 null = Predict Ticks 窗口内始终没落地 = 下面是虚空
         this.predictLanding = PlayerUtil.getPredictFallVec3(this.predictTicks.getValue().intValue());
      }

      this.falling = this.predictLanding == null;
   }

  /**
  * 抬升类：Packet / Position / Flag 共用累计量 {@link #lift}。
  *
  * <p>Position / Flag(非 silent) 改的是真实坐标，每 tick 只加 {@code Height}；
  * Packet / Flag(silent) 改的是「相对真实坐标的偏移」，所以用累计值 {@link #lift}。</p>
  *
  * <p>这里不清 {@code fallDistance}：清了下一 tick 的门槛就过不去，抬升只生效一 tick。
  * 落地时原版自己会清。</p>
  */
   private void tickLift(MotionEvent event) {
      if (!this.falling || this.rescued) {
         return;
      }

      double cap = this.maxRise.getValue();
      double step = Math.min(this.height.getValue(), cap - this.lift);
      if (step <= 0.0) {
         this.rescued = true;
         this.notifyOnce("Prime limit " + (int)cap);
         return;
      }

      this.lift += step;

      switch (this.mode.getValue()) {
         case "Packet" -> {
            Packet<?> packet = new ServerboundMovePlayerPacket.Pos(
               this.mc.player.getX(),
               this.mc.player.getY() + this.lift,
               this.mc.player.getZ(),
               this.mc.player.onGround(),
               this.mc.player.horizontalCollision
            );
            PacketUtils.sendPacketNoEvent(packet);
         }
         case "Position" -> this.mc.player.setPos(this.mc.player.getX(), this.mc.player.getY() + step, this.mc.player.getZ());
         default -> {
  // Flag：silent 只改本 tick 要发出去的坐标，本地画面不动
            if (this.silent.get()) {
               event.setY(event.getY() + this.lift);
            } else {
               this.mc.player.setPos(this.mc.player.getX(), this.mc.player.getY() + step, this.mc.player.getZ());
            }
         }
      }

      this.notifyOnce("Lift " + this.mode.getValue());
   }

  /**
  * Blink 档：憋住出站移动包，让服务端一直停在「还没掉下去」的位置；憋到上限或判定落地无望就
  * 丢弃整个队列 —— 服务端没收到下落，下次移动包把我们从虚空里拉回去。
  */
   private void tickBlink() {
      if (!this.falling) {
  // 没在掉：先前憋的包正常补发，别把正常走位憋成 desync
         this.releaseBlink(true);
         return;
      }

      if (this.rescued) {
         return;
      }

      this.blinkTicks++;
      if (this.blinkTicks >= this.maxBlink.getValue()) {
         this.releaseBlink(false);
         this.rescued = true;
         this.mc.player.fallDistance = 0.0;
         this.notifyOnce("Blink cancel");
         return;
      }

      this.ownBlink = true;
      BlinkComponent.blinking = true;
      this.notifyOnce("Blink hold");
   }

  /** Slow Fall：把下落速度压到 {@link #slowSpeed}，给别的手段争取时间。 */
   private void tickSlowFall() {
      if (!this.falling) {
         return;
      }

      Vec3 motion = this.mc.player.getDeltaMovement();
      double floor = -this.slowSpeed.getValue();
      if (motion.y < floor) {
         this.mc.player.setDeltaMovement(motion.x, floor, motion.z);
         this.notifyOnce("Slow fall");
      }
   }

  /**
  * Ghost Block：在脚下补一层只有本地可见的碰撞方块。服务端完全不知情（不发位置包、不改坐标），
  * 是这套里最不容易被 AC 抓的救法；代价是服务端那边人还在掉，走出假方块范围会重新坠落。
  */
   private void tickGhostBlock() {
      if (!this.falling) {
         if (this.ghostLayer != Integer.MIN_VALUE && this.mc.player.getY() >= this.ghostLayer + 2.0) {
            this.ghostLayer = Integer.MIN_VALUE;
         }

         return;
      }

      if (this.ghostLayer == Integer.MIN_VALUE) {
         this.ghostLayer = Mth.floor(this.mc.player.getY()) - 1;
         this.mc.player.fallDistance = 0.0;
         this.notifyOnce("Ghost block armed");
      }
   }

  /**
  * 假方块落地判定：只补脚下这一层，横向上只认玩家附近 2 格，避免整根柱子都变成实体。
  */
   @EventTarget
   public void onBlockAABB(BlockAABBEvent event) {
      if (this.ghostLayer == Integer.MIN_VALUE || !this.mode.is("Ghost Block") || !PlayerUtil.nullCheck()) {
         return;
      }

      if (this.isEnabled(Fly.class)) {
         return;
      }

      BlockPos pos = event.getBlockPos();
      if (pos.getY() != this.ghostLayer || !event.getShape().isEmpty()) {
         return;
      }

      if (Math.abs(pos.getX() - Mth.floor(this.mc.player.getX())) > 2
         || Math.abs(pos.getZ() - Mth.floor(this.mc.player.getZ())) > 2) {
         return;
      }

      event.setShape(Shapes.block());
   }

  // ------------------------------------------------------------------ 工具

  /** flush=true 正常补发；flush=false 丢弃队列（Blink 档的救法）。只碰自己开启的那次 blink。 */
   private void releaseBlink(boolean flush) {
      if (!this.ownBlink) {
         return;
      }

      if (flush && !BlinkComponent.packets.isEmpty()) {
         for (Packet<?> packet : BlinkComponent.packets) {
            PacketUtils.sendPacketNoEvent(packet);
         }
      }

      BlinkComponent.packets.clear();
      BlinkComponent.blinking = false;
      this.ownBlink = false;
      this.blinkTicks = 0;
   }

   private void notifyOnce(String action) {
      if (!this.notify.get() || this.notified) {
         return;
      }

      this.notified = true;
      NotificationManager.post(NotificationType.INFO, "AntiVoid", action);
   }
}
