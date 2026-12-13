package wtf.moonlight.module.impl.player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import wtf.moonlight.module.impl.combat.AutoProjectile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventPriority;
import com.cubk.EventTarget;

import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.player.nofall.GrimServer19NoFall;
import wtf.moonlight.module.impl.player.nofall.VulcanNoFall;
import wtf.moonlight.module.impl.player.nofall.VulcanTPNoFall;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.SimulatedPlayer;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.RetroMove;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.ScaledResolution;

/**
 * 摔落保护。原来的 Player &gt; NoFall 和 Movement &gt; AntiFall 合并成一个模块，只剩这一个事件源。
 *
 * <p>合并前两边各挂一套 MotionEvent / PacketEvent：同一套"摔了多少格"的判断写了两遍，AntiFall 的 Hypixel 模式
 * 还会取消已经构造好的 C03 再改 y 字段重放，和 {@code LocalPlayerMixin.sendPosition} 自己的位置记账互相打架
 * （落地解冻时补发的大位移会把服务端拉回）。现在所有模式都在 PRE 阶段决定这一 tick 发出去的位置 / 地面状态，
 * 不再有"取消—缓存—重放"的包队列。</p>
 *
 * <p>模式分两类：</p>
 * <ul>
 *  <li><b>摔伤类</b>：{@code No Ground}（永远报空中）、{@code Blink}、{@code Extra}（离地即报地面）、
 *  {@code Water}、{@code Clip (Retro)}、{@code Hypixel}（原 AntiFall；开始下落才报地面）；</li>
 *  <li><b>虚空类</b>：{@code Bounce}（原 AntiFall；弹回）、{@code Normal (Retro)}（回到安全点）、
 *  {@code BlocksMC (Retro)}（压下落速度）；</li>
 *  <li><b>Prime 子模式</b>：{@code Grim 1.9}、{@code Vulcan 2.7.7}、{@code Vulcan Teleport 2.8.8}，
 *  各自在自己的 Mode 里发包。</li>
 * </ul>
 */
@ModuleInfo(
   name = "NoFall",
   category = Categor.Player
)
public class NoFall extends Module {
   public final ListValue mode = new ListValue(
      "Mode",
      new String[]{
         "No Ground", "Blink", "Extra", "Water", "Grim 1.9", "Vulcan 2.7.7", "Vulcan Teleport 2.8.8", "Clip (Retro)",
         "Hypixel", "Bounce", "Normal (Retro)", "BlocksMC (Retro)", "Grim Resync (Edge)"
      },
      "Water",
      this
   );
  /**
  * 摔落阈值。原来是 NoFall 的 {@code Min Distance}（0~8）和 AntiFall 的 {@code Fall Distance}（1~20）两个滑块，
  * 合并成一个；旧配置里的 {@code Min Distance} 由 {@code ModeNames} 的旧键回退读到这一项。
  */
   public final SliderValue fallDistance = new SliderValue(
      "Fall Distance", 3.0F, 0.0F, 20.0F, 0.5F, this,
      () -> !this.mode.is("No Ground") && !this.mode.is("Extra") && !this.mode.is("Hypixel")
         && !this.mode.is("Grim 1.9") && !this.mode.getValue().startsWith("Vulcan")
   );

  // Prime 子模式（须声明在所有自有设置之后）
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimServer19NoFall("Grim 1.9", this));
  //  (CCBlueX) Vulcan 模式
      this.riseModes.add(new VulcanNoFall("Vulcan 2.7.7", this));
      this.riseModes.add(new VulcanTPNoFall("Vulcan Teleport 2.8.8", this));
  // Edge 3.0.0 ShiftRecode: START_FALL_FLYING -> Grim setback resets the fall
      this.riseModes.add(new wtf.moonlight.module.impl.player.nofall.GrimResyncNoFall("Grim Resync (Edge)", this));
   }

  /** Retro BlocksMC 的固定下落速度。 */
   private static final double SLOW_FALL_MOTION_Y = -0.09800000190734863;

  /** Blink 模式正在憋包。 */
   private boolean blinked;
  /** 上一 tick 是否在地面（Blink 靠它识别"刚离地"）。 */
   private boolean prevOnGround = true;
  /** Hypixel 模式：这一摔已经开始报"在地面"，落地前不能停。 */
   private boolean groundSpoof;
  /** 这一 tick 要写进移动包的地面状态；null = 不覆盖。由模式逻辑填，{@link #applyGroundOverride} 最后落笔。 */
   private Boolean groundOverride;
  /** Clip (Retro)：已经摔够距离，等落地那 tick 往下贴 0.1。 */
   private boolean retroClip;
  /** Retro Normal 的安全点。 */
   private BlockPos retroSafePos;
  /** Retro BlocksMC：收到服务端拉回后还要再压一次速度。 */
   private boolean retroSetback;
   private int voidCooldown;
  // ---- Water = Edge 3.0.0 AutoBucket (AutoMLG) ----
  /** 已经请求了朝向，等 handleKeybinds 那一刻射线命中就用桶。 */
   private boolean waterRotationPending;
  /** 放过水，落地后用空桶把水收回来。 */
   private boolean waterCollectPending;
  /** 用桶前的手持槽，用完同一刻切回（下一 tick 原版补 C09）。 */
   private int waterPreviousSlot = -1;
  /** 请求了朝向的目标点（顶面随机点）。 */
   private float[] waterRotation;
   private int waterPendingTicks;
   /** 这一 tick 发过 use 包的朝向；移动包发出前一直强制成它（Edge 靠 AutoBucket 的转头优先级 497 做到）。 */
   private float[] waterLock;
  /** 最后一次真实落地的高度；刚进世界 / 被传送 / 掉出世界时为 null。S08 在 Netty 线程上清它，所以是 volatile。 */
   private volatile Double lastGroundY;
  /** 从 {@link #lastGroundY} 起算的摔落距离。落地那 tick 的 PRE 阶段仍是旧值。 */
   private volatile double trackedFall;

   @Override
   public void onEnable() {
      this.resetState();
      if (PlayerUtil.nullCheck()) {
         this.prevOnGround = mc.player.onGround();
         this.lastGroundY = mc.player.onGround() ? mc.player.getY() : null;
         this.trackedFall = mc.player.fallDistance;
      }
   }

   @Override
   public void onDisable() {
      this.resetState();
   }

  /** 开关 / 换世界 / 换模式共用：跨 tick 的状态一个都不许留给下一次。 */
   private void resetState() {
      this.flushBlink(false);
      this.prevOnGround = true;
      this.groundSpoof = false;
      this.groundOverride = null;
      this.retroClip = false;
      this.retroSafePos = null;
      this.retroSetback = false;
      this.voidCooldown = 0;
      this.resetWater();
      this.lastGroundY = null;
      this.trackedFall = 0.0;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
  // 安全点、地面高度都是上一个世界的；不清理会在新维度里往旧坐标传送
      this.resetState();
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING || !PlayerUtil.nullCheck()) {
         return;
      }

      if (event.getPacket() instanceof ClientboundPlayerPositionPacket) {
  // 服务端拉回 / 传送：旧的地面高度作废，按当前高度重新起算
         this.lastGroundY = null;
         this.trackedFall = mc.player.fallDistance;
         this.retroClip = false;
         if (this.mode.is("BlocksMC (Retro)")) {
            this.retroSetback = true;
         }
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPost() || !PlayerUtil.nullCheck()) {
         return;
      }

      this.setTag(this.mode.getValue());
      this.groundOverride = null;
      this.tickState();

  // 掉进虚空就别再憋包了，否则落地那一刻才补发，服务端只会看到一次超长下落
      if (this.blinked && RetroMove.overVoid()) {
         this.flushBlink(false);
      }

      switch (this.mode.getValue()) {
         case "No Ground" -> this.tickNoGround();
         case "Blink" -> this.tickBlink();
         case "Extra" -> this.tickExtra();
         case "Clip (Retro)" -> this.tickClip();
         case "Hypixel" -> this.tickSpoofGround();
         case "Bounce" -> this.tickBounce();
         case "Normal (Retro)" -> this.tickVoidReturn();
         case "BlocksMC (Retro)" -> this.tickVoidSlowFall();
         default -> {
  // Grim 1.9 / Vulcan 2.7.7 / Vulcan Teleport 2.8.8：Mode 子模式自己处理，父模块不重复插手
         }
      }

  // 开着 Blink 却把模式切走了：立刻放包，否则所有包继续被缓存（原来的无限 blink 就是这个）
      if (this.blinked && !this.mode.is("Blink")) {
         this.flushBlink(false);
      }
   }

  /**
  * 地面状态最后落笔：AntiHunger（永远报空中）、Critical（起跳造假地面状态）这些模块也在改同一个字段，
  * 谁后跑谁说了算。优先级低于默认的 10，放在最后，NoFall 的模式才不会被它们顶掉。
  * 只覆盖地面状态，转头等其它逻辑仍按默认顺序走，不会抢 Aura / Scaffold 的朝向。
  */
   @EventTarget
   @EventPriority(500)
   public void applyGroundOverride(MotionEvent event) {
      if (event.isPost() || this.groundOverride == null) {
         return;
      }

      event.setOnGround(this.groundOverride);
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (!this.mode.is("Blink") || !this.blinked) {
         return;
      }

      ScaledResolution sr = new ScaledResolution(mc);
      String text = "Blinking: " + BlinkComponent.packets.size();
      RenderUtil.drawVanillaShadow(
         mc.font,
         text,
         sr.getScaledWidth() / 2.0F - mc.font.width(text) / 2.0F,
         sr.getScaledHeight() / 2.0F + 13.0F,
         -1
      );
   }

  // ---- 每 tick 的公共状态 ----

  /**
  * 维护摔落距离。用"最后一次真实落地高度 - 当前高度"而不是每 tick 累加：客户端 {@code fallDistance} 落地就清零，
  * 落地那 tick 判断不到自己刚摔过；原来的 {@code yOld - y} 再减预测速度还会把同一段位移算两遍。
  */
   private void tickState() {
      if (mc.player.onGround()) {
         this.lastGroundY = mc.player.getY();
         this.trackedFall = 0.0;
      } else if (this.lastGroundY != null) {
         this.trackedFall = Math.max(this.trackedFall, this.lastGroundY - mc.player.getY());
      } else {
  // 没有落地参考（刚进世界、被传送、从虚空里出来）：退回客户端的摔落距离
         this.trackedFall = mc.player.fallDistance;
      }

      if (this.voidCooldown > 0) {
         this.voidCooldown--;
      }
   }

   private double threshold() {
      return this.fallDistance.getValue();
   }

  /** 脚下 distance 格以内有没有落脚点。 */
   private boolean hasSupport(double distance) {
      return PlayerUtil.isBlockUnder((int)Math.floor(Math.max(distance, 0.0)));
   }

   private boolean flyingOrRiding() {
      return mc.player.getAbilities().flying
         || mc.player.isFallFlying()
         || mc.player.isPassenger()
         || mc.player.isSpectator()
         || mc.player.isInWater()
         || mc.player.isInLava()
         || mc.player.onClimbable();
   }

  // ---- 摔伤类 ----

  /** 老 NoFall 的 No Ground：永远报"不在地面"，服务端就永远不会结算落地伤害。 */
   private void tickNoGround() {
      if (mc.player.isSpectator() || mc.player.isCreative()) {
         return;
      }

      this.groundOverride = false;
   }

  /**
  * Blink：摔到一半把包憋住（服务端看不到你下落），快落地时把缓存里的移动包全部改成"在地面"再放出去，
  * 服务端整段摔落都按落地处理，累计摔落距离始终是 0。
  */
   private void tickBlink() {
      if (mc.player.onGround()) {
         if (this.blinked) {
            this.flushBlink(true);
         }
         this.prevOnGround = true;
         return;
      }

      if (this.prevOnGround) {
         this.prevOnGround = false;
         if (this.shouldBlink()) {
            BlinkComponent.blinking = true;
            this.blinked = true;
         }
         return;
      }

  // 剩余高度已经进阈值：现在放包，服务端按"一路在地面"处理，剩下的几格摔不出伤害
      if (this.blinked && this.hasSupport(this.threshold())) {
         this.flushBlink(true);
      }
   }

   private boolean shouldBlink() {
      return !this.getModule(Scaffold.class).isEnabled()
         && !PlayerUtil.isBlockUnder((int)Math.floor(this.threshold()))
         && PlayerUtil.isBlockUnder();
   }

  /**
  * 放出 blink 缓存的包。{@code ground=true} 时把移动包的地面标志改成 true——不这么改，服务端在落地包上
  * 结算整段摔落距离，憋包等于白憋（原来的实现只发了一个会被 {@link BlinkComponent} 自己再缓存回去的状态包）。
  */
   private void flushBlink(boolean ground) {
      if (!this.blinked) {
         return;
      }

      if (ground) {
         for (Packet<?> packet : BlinkComponent.packets) {
            if (packet instanceof ServerboundMovePlayerPacket move) {
               move.onGround = true;
            }
         }
      }

      BlinkComponent.dispatch();
      BlinkComponent.blinking = false;
      this.blinked = false;
      this.trackedFall = 0.0;
   }

  /**
  * Extra：离地后每个 tick 都把移动包报成"在地面"（{@code No Ground} 的反向：永远报落地）。
  *
  * <p>为什么必须写进位置包本身：服务端只在处理"带 onGround 的移动包"时重置摔落距离。原来这一模式是额外补一个
  * {@code StatusOnly(true)}，但同一 tick 后面还有 {@code sendPosition} 发出的真实位置包（onGround=false），
  * 立刻把它覆盖掉；再加上隔 tick 才发一次，终端速度两 tick 能累计 7 格多，落地照样结算伤害。</p>
  *
  * <p>也从"离地那一 tick"就开始，而不是等摔过阈值：阈值那一刻服务端已经累计了 ~3 格，第一次报地面就会立刻按
  * {@code fallDistance > 3} 结算一次。从 0 开始报则整个摔落期间服务端一直是 0。</p>
  */
   private void tickExtra() {
      if (mc.player.onGround() || this.flyingOrRiding() || mc.player.isCreative()) {
         return;
      }
      if (this.isEnabled(Scaffold.class)) {
         return;
      }

      this.groundOverride = true;
   }

  // ---- Water（落地水 / MLG）= Edge 3.0.0 ShiftRecode AutoBucket 的 AutoMLG 1:1 ----

  /**
  * {@code Minecraft.handleKeybinds} HEAD 调用（MinecraftMixin）。Edge 在同一 tick 里先请求朝向
  * （DisableRotationEvent，pick 之前），再在 handleKeybinds 前射线核对并 {@code gameMode.useItem}；
  * 两步紧挨着，中间没有玩家移动，这里合成一次调用。
  *
  * <p>眼睛位置 = 本 tick 移动之前的坐标 = 服务端最后收到的坐标。触发条件是脚下 2 格内有方块
  * （{@link #waterCollect}），所以水桶在人落地之前那一 tick 放下。</p>
  */
   public void beforeKeybinds() {
      if (!this.isEnabled() || !this.mode.is("Water") || !PlayerUtil.nullCheck() || mc.gameMode == null) {
         return;
      }

      this.waterRequest();
      this.waterUse();
   }

  /** Edge onDisableRotation：决定这一 tick 朝哪儿看、拿哪个桶。 */
   private void waterRequest() {
  // 上一 tick 没用掉的请求作废，否则会拿着切回来的手持物去 useItem
      this.waterRotationPending = false;
      this.waterRotation = null;
      if (mc.player.tickCount < 3) {
         return;
      }
      if (mc.player.isCreative() || mc.player.isSpectator() || this.isEnabled(LongJump.class)
         || mc.player.isUsingItem() || mc.gui.screen() != null) {
         return;
      }

      List<WaterEntry> list = this.waterShouldMLG() ? waterCollect() : List.of();
      if (!list.isEmpty()) {
         int slot = waterHotbar(Items.WATER_BUCKET);
         if (slot != -1) {
            WaterEntry entry = waterPick(list);
            this.waterPreviousSlot = mc.player.getInventory().getSelectedSlot();
            this.waterAim(slot, entry.pos());
            this.waterCollectPending = true;
            return;
         }
      }

      this.waterPickup();
   }

  /** Edge onMinecraftClient：朝向已生效且射线打到方块面才用桶，用完立刻切回原手持槽。 */
   private void waterUse() {
      float[] rotation = this.waterRotation;
      if (!this.waterRotationPending || rotation == null) {
         this.waterPendingTicks = 0;
         return;
      }
      if (++this.waterPendingTicks > 20) {
         this.waterRotationPending = false;
         this.waterCollectPending = false;
         this.waterPendingTicks = 0;
         this.waterRestoreSlot();
         return;
      }

      float[] current = RotationUtil.currentRotation != null ? RotationUtil.currentRotation : rotation;
      BlockHitResult hit = waterRaycast(mc.player.getEyePosition(), current[0], current[1], NoFall::waterPassable);
      if (hit != null) {
         this.waterRotationPending = false;
         this.waterPendingTicks = 0;
         if (!AutoProjectile.usePacketCarriesRotation()) {
  // 1.21 以前 use 包不带朝向，服务端用最近一次移动包里的朝向：先补一个转头包
            PacketUtils.sendPacketNoEvent(
               new ServerboundMovePlayerPacket.Rot(current[0], current[1], mc.player.onGround(), mc.player.horizontalCollision)
            );
         }
         mc.hitResult = hit;
         // Grim BadPacketsJ：use 包的朝向必须等于这一 tick 移动包的朝向。先锁住，
         // 后面 Scaffold / Aura 在 UpdateEvent / MotionEvent 里再改转头也会被压回来（onWaterLock*）
         this.waterLock = new float[]{current[0], current[1]};
         RotationUtil.setRotation(this.waterLock, MovementCorrection.SILENT, 2, false);
  // MultiPlayerGameModeMixin 把 RotationUtil.currentRotation 写进 use 包
         InteractionResult result = mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
         if (result.consumesAction()) {
            mc.player.swing(InteractionHand.MAIN_HAND);
         }
         if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.NO_FALL_WATER)) {
            DebugUtil.sendMessage(String.format(
               "[NoFall] bucket %s fall=%.2f yaw=%.1f pitch=%.1f result=%s",
               hit.getBlockPos().toShortString(), mc.player.fallDistance, current[0], current[1], result
            ));
         }
      }

      if (mc.player.getInventory().getItem(mc.player.getInventory().getSelectedSlot()).is(Items.BUCKET)) {
         this.waterCollectPending = true;
      }

      this.waterRestoreSlot();
   }

   /** 在所有瞄准模块（默认优先级 10）之后、RotationUtil.onNaturalReturn 之前，移动用的就是锁住的 yaw。 */
   @EventTarget
   @EventPriority(Integer.MAX_VALUE - 1)
   public void onWaterLockUpdate(UpdateEvent event) {
      if (this.waterLock != null) {
         RotationUtil.setRotation(this.waterLock, MovementCorrection.SILENT, 2, false);
      }
   }

   /** MotionEvent PRE 里还有模块改转头（Scaffold 补放置等）：最后再压一次；POST 解锁。 */
   @EventTarget
   @EventPriority(Integer.MAX_VALUE)
   public void onWaterLockMotion(MotionEvent event) {
      if (this.waterLock == null) {
         return;
      }
      if (event.isPost()) {
         this.waterLock = null;
         return;
      }
      RotationUtil.setRotation(this.waterLock, MovementCorrection.SILENT, 2, false);
   }

   /** 兜底：真正发出去的移动包朝向 = use 包朝向。 */
   @EventTarget
   @EventPriority(Integer.MAX_VALUE)
   public void onWaterLockPacket(PacketEvent event) {
      float[] lock = this.waterLock;
      if (lock == null || event.getState() != PacketEvent.State.OUTGOING || event.isCancelled()
         || !(event.getPacket() instanceof ServerboundMovePlayerPacket move)) {
         return;
      }
      if (move.hasRot) {
         if (move.yRot != lock[0] || move.xRot != lock[1]) {
            if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.NO_FALL_WATER)) {
               DebugUtil.sendMessage(String.format("[NoFall] lock fix %.2f/%.2f -> %.2f/%.2f", move.yRot, move.xRot, lock[0], lock[1]));
            }
            move.yRot = lock[0];
            move.xRot = lock[1];
         }
      } else if (move.hasPos) {
         event.setPacket(new ServerboundMovePlayerPacket.PosRot(move.x, move.y, move.z, lock[0], lock[1], move.onGround, move.horizontalCollision()));
      } else {
         event.setPacket(new ServerboundMovePlayerPacket.Rot(lock[0], lock[1], move.onGround, move.horizontalCollision()));
      }
   }

  /** Edge isValidImpl：摔落距离超过阈值（跳跃提升每级 +1）且不在水里。 */
   private boolean waterShouldMLG() {
      float distance = this.fallDistance.getValue();
      MobEffectInstance boost = mc.player.getEffect(MobEffects.JUMP_BOOST);
      if (boost != null) {
         distance += boost.getAmplifier() + 1;
      }

      return mc.player.fallDistance > distance && !mc.player.isInWater();
   }

   private record WaterEntry(BlockPos pos, AABB bounds) {
   }

  /** 脚下（按速度平方向外扩）顶面以上 2 格内碰到玩家碰撞箱的非空气方块。 */
   private static List<WaterEntry> waterCollect() {
      List<WaterEntry> list = new ArrayList<>();
      Vec3 velocity = mc.player.getDeltaMovement();
      int nx = (int)Math.ceil(velocity.x * velocity.x);
      int ny = (int)Math.ceil(velocity.y * velocity.y);
      int nz = (int)Math.ceil(velocity.z * velocity.z);
      BlockPos origin = mc.player.blockPosition();
      AABB box = mc.player.getBoundingBox();

      for (int i = -nx; i <= nx; i++) {
         for (int j = -nz; j <= nz; j++) {
            for (int k = 0; k <= ny; k++) {
               BlockPos pos = origin.offset(i, 0, j).below(k);
               BlockState state = mc.level.getBlockState(pos);
               AABB bounds = new AABB(pos).setMaxY(pos.getY() + 3);
               if (bounds.intersects(box) && !state.isAir()) {
                  list.add(new WaterEntry(pos, bounds));
               }
            }
         }
      }

      return list;
   }

  /** 最高的一层里离脚最近的，优先正下方那格。 */
   private static WaterEntry waterPick(List<WaterEntry> list) {
      list.sort(Comparator.comparingInt(entry -> entry.pos().getY()));
      Collections.reverse(list);
      int y = list.getFirst().pos().getY();
      list.removeIf(entry -> entry.pos().getY() != y);
      AABB box = mc.player.getBoundingBox();
      Vec3 feet = box.getCenter().with(Direction.Axis.Y, box.minY);
      list.sort(Comparator.comparingDouble(entry -> Vec3.atLowerCornerOf(entry.pos()).distanceToSqr(feet)));
      list.sort(Comparator.comparing(entry -> !entry.bounds().contains(mc.player.position())));
      return list.getFirst();
   }

  /** Edge performActionAlt：放过水就用空桶把附近看得见的水源收回来。 */
   private void waterPickup() {
      int slot = waterHotbar(Items.BUCKET);
      if (slot == -1 || !this.waterCollectPending) {
         return;
      }

      this.waterPreviousSlot = mc.player.getInventory().getSelectedSlot();
      int range = (int)Math.ceil(mc.player.blockInteractionRange());
      BlockPos origin = mc.player.blockPosition();
      List<BlockPos> list = new ArrayList<>();
      for (int i = -range; i <= range; i++) {
         for (int j = -range; j <= range; j++) {
            for (int k = -range; k <= range; k++) {
               BlockPos pos = origin.offset(i, j, k);
               FluidState fluid = mc.level.getFluidState(pos);
               if (fluid.isSource() && fluid.getType() == Fluids.WATER) {
                  list.add(pos);
               }
            }
         }
      }

      list.removeIf(NoFall::waterHidden);
      if (!list.isEmpty()) {
         this.waterAim(slot, list.getFirst());
         this.waterCollectPending = false;
      }
   }

   private void waterAim(int slot, BlockPos pos) {
      float[] rotation = waterRotationTo(pos);
      mc.player.getInventory().setSelectedSlot(slot);
      RotationUtil.setRotation(rotation, MovementCorrection.SILENT, 2);
      this.waterRotation = rotation;
      this.waterRotationPending = true;
   }

   private void waterRestoreSlot() {
      if (this.waterPreviousSlot != -1 && mc.player != null) {
         mc.player.getInventory().setSelectedSlot(this.waterPreviousSlot);
         this.waterPreviousSlot = -1;
      }
   }

  /** 眼睛 → 方块顶面（按面积加权随机挑一个碰撞盒，再在它的顶面上随机取点）。 */
   private static float[] waterRotationTo(BlockPos pos) {
      Vec3 delta = waterTopPoint(pos).subtract(mc.player.getEyePosition());
      float yaw = (float)Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0F;
      float pitch = (float)Math.toDegrees(-Math.atan2(delta.y, Math.sqrt(delta.x * delta.x + delta.z * delta.z)));
      return new float[]{yaw, pitch};
   }

  /** Edge RotationManager.computePosition(pos, UP)。 */
   private static Vec3 waterTopPoint(BlockPos pos) {
      BlockState state = mc.level.getBlockState(pos);
      CollisionContext context = CollisionContext.of(mc.player);
      VoxelShape shape = state.getShape(mc.level, pos, context);
      if (shape.isEmpty()) {
         shape = state.getCollisionShape(mc.level, pos, context);
      }
      if (shape.isEmpty()) {
         shape = Shapes.block();
      }

      List<AABB> boxes = shape.toAabbs();
      double maxY = Double.NEGATIVE_INFINITY;
      for (AABB box : boxes) {
         maxY = Math.max(maxY, box.maxY);
      }

      List<AABB> faces = new ArrayList<>();
      List<Double> weights = new ArrayList<>();
      for (AABB box : boxes) {
         double area = (box.maxX - box.minX) * (box.maxZ - box.minZ);
         if (Math.abs(box.maxY - maxY) <= 1.0E-7 && area > 0.0) {
            faces.add(box);
            weights.add(area);
         }
      }
      if (faces.isEmpty()) {
         for (AABB box : boxes) {
            double area = (box.maxX - box.minX) * (box.maxZ - box.minZ);
            if (area > 0.0) {
               faces.add(box);
               weights.add(area);
            }
         }
      }
      if (faces.isEmpty()) {
         return new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
      }

      java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
      double total = 0.0;
      for (double weight : weights) {
         total += weight;
      }
      double pick = random.nextDouble() * total;
      AABB face = faces.getLast();
      for (int i = 0; i < faces.size(); i++) {
         pick -= weights.get(i);
         if (pick <= 0.0) {
            face = faces.get(i);
            break;
         }
      }

      return new Vec3(
         pos.getX() + face.minX + random.nextDouble() * (face.maxX - face.minX),
         pos.getY() + face.maxY,
         pos.getZ() + face.minZ + random.nextDouble() * (face.maxZ - face.minZ)
      );
   }

  /** 朝这个水源看过去射线打不到它（被挡住 / 太远）。 */
   private static boolean waterHidden(BlockPos pos) {
      float[] rotation = waterRotationTo(pos);
      BlockHitResult hit = waterRaycast(mc.player.getEyePosition(), rotation[0], rotation[1], NoFall::waterPassable);
      return hit == null || !pos.equals(hit.getBlockPos());
   }

  /** 射线穿过的方块：空气、草、花、雪片（不含液体，水源要能被点到）。 */
   private static boolean waterPassable(BlockState state) {
      Block block = state.getBlock();
      if (block instanceof LiquidBlock) {
         return false;
      }

      return block instanceof BushBlock || block instanceof SnowLayerBlock || block instanceof AirBlock
         || block instanceof TallGrassBlock;
   }

  /** Edge BlockLookUtils.raycast：逐格 DDA，跳过可穿过的方块，水源按整格算。 */
   private static BlockHitResult waterRaycast(Vec3 eye, float yaw, float pitch, Predicate<BlockState> passable) {
      double range = mc.player.blockInteractionRange();
      if (yaw == 0.0F && pitch == 0.0F) {
         return null;
      }

      Vec3 dir = Vec3.directionFromRotation(pitch, yaw);
      Vec3 end = eye.add(dir.scale(range));
      if (dir.x == 0.0) {
         dir = new Vec3(1.0E-7, dir.y, dir.z);
      }
      if (dir.y == 0.0) {
         dir = new Vec3(dir.x, 1.0E-7, dir.z);
      }
      if (dir.z == 0.0) {
         dir = new Vec3(dir.x, dir.y, 1.0E-7);
      }

      BlockPos pos = BlockPos.containing(eye);
      int sx = (int)Math.signum(dir.x);
      int sy = (int)Math.signum(dir.y);
      int sz = (int)Math.signum(dir.z);
      double tx = ((sx > 0 ? pos.getX() + 1 : pos.getX()) - eye.x) / dir.x;
      double ty = ((sy > 0 ? pos.getY() + 1 : pos.getY()) - eye.y) / dir.y;
      double tz = ((sz > 0 ? pos.getZ() + 1 : pos.getZ()) - eye.z) / dir.z;
      double dx = sx / dir.x;
      double dy = sy / dir.y;
      double dz = sz / dir.z;

      while (eye.distanceTo(Vec3.atCenterOf(pos)) <= range) {
         if (!mc.level.isEmptyBlock(pos)) {
            BlockState state = mc.level.getBlockState(pos);
            if (!passable.test(state)) {
               FluidState fluid = mc.level.getFluidState(pos);
               VoxelShape shape = fluid.isSource() && fluid.getType() == Fluids.WATER
                  ? Shapes.block()
                  : state.getCollisionShape(mc.level, pos, CollisionContext.of(mc.player));
               if (!shape.isEmpty()) {
                  for (AABB local : shape.toAabbs()) {
                     AABB box = local.move(pos);
                     Optional<Vec3> clip = box.clip(eye, end);
                     if (clip.isPresent()) {
                        Vec3 point = clip.get();
                        return new BlockHitResult(point, waterFace(point, box), pos, box.contains(eye));
                     }
                  }
               }
            }
         }

         if (tx < ty) {
            if (tx < tz) {
               pos = pos.offset(sx, 0, 0);
               tx += dx;
            } else {
               pos = pos.offset(0, 0, sz);
               tz += dz;
            }
         } else if (ty < tz) {
            pos = pos.offset(0, sy, 0);
            ty += dy;
         } else {
            pos = pos.offset(0, 0, sz);
            tz += dz;
         }
      }

      return null;
   }

   private static Direction waterFace(Vec3 point, AABB box) {
      double e = 1.0E-7;
      if (Math.abs(point.x - box.minX) <= e) return Direction.WEST;
      if (Math.abs(point.x - box.maxX) <= e) return Direction.EAST;
      if (Math.abs(point.y - box.minY) <= e) return Direction.DOWN;
      if (Math.abs(point.y - box.maxY) <= e) return Direction.UP;
      if (Math.abs(point.z - box.minZ) <= e) return Direction.NORTH;
      return Direction.SOUTH;
   }

   private static int waterHotbar(net.minecraft.world.item.Item item) {
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (!stack.isEmpty() && stack.getItem() == item) {
            return i;
         }
      }

      return -1;
   }

  /** Water 的跨 tick 状态：开关 / 换世界 / 换模式时清掉，手持槽还回去。 */
   private void resetWater() {
      this.waterRotationPending = false;
      this.waterCollectPending = false;
      this.waterRotation = null;
      this.waterPendingTicks = 0;
      this.waterLock = null;
      this.waterRestoreSlot();
   }

  /** Clip (Retro)：摔过 3.5 格后，落地那 tick 往下贴 0.1。 */
   private void tickClip() {
      if (!mc.player.onGround() && mc.player.fallDistance > 3.5 && !RetroMove.overVoid()) {
         this.retroClip = true;
         return;
      }

      if (!this.retroClip || !mc.player.onGround()) {
         return;
      }

      this.retroClip = false;
  // 脚下是空气就别再往下贴，否则越贴越深
      if (mc.level.getBlockState(mc.player.blockPosition().below()).isAir()) {
         return;
      }
      mc.player.setPos(mc.player.getX(), mc.player.getY() - 0.1, mc.player.getZ());
   }

  /**
  * Hypixel（原 AntiFall）：开始下落（Y 速度转负）后每一 tick 都报"在地面"，落地前保持，服务端每次都把
  * 摔落距离清零。上升段照实上报，跳跃/暴击那一套服务端判定不受影响——这是它和 {@code Extra} 的区别
  * （Extra 离地就报，包括上升段）。
  *
  * <p>不从阈值才开始：阈值那一刻服务端已经累计了 ~3 格，第一次报地面就会按 {@code fallDistance > 3} 立刻结算一次。
  * 也不再用原来 AntiFall 的"取消 C03 + 改 y 重放"：{@code lastGroundY} 默认 0，从没落地过会直接把玩家往 y=0 送，
  * 而且整段摔落只靠放包瞬间的一次大位移收尾，服务端照样按那个落差结算。</p>
  */
   private void tickSpoofGround() {
      if (mc.player.onGround()) {
         this.groundSpoof = false;
         return;
      }

      if (!this.groundSpoof) {
         if (mc.player.getDeltaMovement().y >= 0.0) {
            return; // 还在上升（或刚起步），等服务端也看到下落了再开始
         }
         if (this.flyingOrRiding() || mc.player.isCreative()
            || this.isEnabled(Scaffold.class) || this.isEnabled(LongJump.class)) {
            return;
         }

         this.groundSpoof = true;
      }

      this.groundOverride = true;
   }

  // ---- 虚空类 ----

  /** Bounce（原 AntiFall）：脚下是虚空且正在下落时把 Y 速度翻成正的，弹回去。 */
   private void tickBounce() {
      if (this.voidCooldown > 0 || mc.player.onGround() || this.flyingOrRiding()) {
         return;
      }
      if (this.trackedFall < this.threshold() || !RetroMove.overVoid()) {
         return;
      }

      Vec3 motion = mc.player.getDeltaMovement();
      if (motion.y >= 0.0) {
         return;
      }

      mc.player.setDeltaMovement(motion.x, -motion.y, motion.z);
      mc.player.fallDistance = 0.0;
      this.trackedFall = 0.0;
      this.lastGroundY = null;
  // 原来接在每个出站包上跑，一 tick 可能弹好几次，还带一次 100 tick 的 SimulatedPlayer 预测
      this.voidCooldown = 10;
   }

  /** Normal (Retro)：脚下是虚空且摔过阈值时回到上次站稳的位置。 */
   private void tickVoidReturn() {
      boolean overVoid = RetroMove.overVoid();
      if (!overVoid) {
         if (mc.player.onGround() && !mc.level.getBlockState(mc.player.blockPosition().below()).isAir()) {
            this.retroSafePos = RetroMove.feet();
         }
         return;
      }

      if (this.retroSafePos == null || this.voidCooldown > 0 || this.flyingOrRiding()
         || this.isEnabled(LongJump.class) || this.trackedFall < this.threshold()) {
         return;
      }

      Vec3 target = new Vec3(this.retroSafePos.getX() + 0.5, this.retroSafePos.getY(), this.retroSafePos.getZ() + 0.5);
      AABB targetBox = mc.player.getBoundingBox().move(
         target.x - mc.player.getX(), target.y - mc.player.getY(), target.z - mc.player.getZ()
      );
      if (!mc.level.noCollision(mc.player, targetBox)) {
  // 安全点被方块占了 / 区块没加载完：丢掉，等下次站稳重新记
         this.retroSafePos = null;
         return;
      }

      mc.player.setPos(target.x, target.y, target.z);
  // 只改坐标不改速度，下一 tick 还是全速往下掉，于是每 tick 都传送一次（原实现的手抖就是这么来的）
      mc.player.setDeltaMovement(0.0, 0.0, 0.0);
      mc.player.fallDistance = 0.0;
      this.lastGroundY = target.y;
      this.trackedFall = 0.0;
      this.voidCooldown = 10;
   }

  /** BlocksMC (Retro)：脚下是虚空且摔过阈值时把 Y 速度压成 -0.098；服务端拉回后再压一次。 */
   private void tickVoidSlowFall() {
      if (mc.player.onGround()) {
         this.retroSafePos = RetroMove.feet();
         this.retroSetback = false;
         return;
      }

      boolean overVoid = RetroMove.overVoid();
      if (this.retroSetback) {
         this.retroSetback = false;
         if (overVoid && !this.isEnabled(LongJump.class)) {
            RetroMove.setMotionY(SLOW_FALL_MOTION_Y);
         }
         this.retroSafePos = null;
         return;
      }

      if (!overVoid || this.retroSafePos == null || this.isEnabled(LongJump.class) || this.trackedFall < this.threshold()) {
         return;
      }

      RetroMove.setMotionY(SLOW_FALL_MOTION_Y);
      this.retroSetback = true;
   }
}
