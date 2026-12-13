package wtf.moonlight.module.impl.movement.speed;

import com.cubk.EventTarget;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.VelocityEvent;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Grim 2.3.65（GRIM2365）上的 old grim 绕过，源：Moonlight 1.8.9 Speed 的 {@code GrimHop}。
 *
 * <p>三条源码事实决定了这里能做什么：
 * <ol>
 *  <li>原版 GrimHop 每 tick 多发一个空 {@code C03PacketPlayer}。2.3.65 把每个飞行包当一 tick 计入
 *  {@code Timer}/{@code BadPackets} 与飞行包序列 → 直接判定异常（这就是「直接被踢」的原因）。这里不发任何额外包。</li>
 *  <li>{@code PointThreeEstimator.determineCanSkipTick}（grim-src 307-360）只有在
 *  「把速度缩到 0 之后这一 tick 的位移仍 &lt; movementThreshold」时才跳过预测。
 *  1.8 客户端还要额外满足 {@code didLastMovementIncludePosition == false}（idle 包）。
 *  所以「每 tick 固定 +0.03」在跑动时不成立——Grim 算出的 minimum 远大于 0.03。
 *  这个模式里保留成可选步进（默认 0），只在接近静止的 tick 有意义。</li>
 *  <li>2.3.65 真正留了余量的是<b>实体推挤</b>：Grim 对每个与本机碰撞的实体给 0.08 的水平推挤宽容
 *  （见 {@code UncertaintyHandler}/{@code PointThreeEstimator.isPushing}）。
 *  客户端对每个碰撞实体做 {@code moveFlying(0.07)}（留 0.01 余量）不会被 Simulation 判定。</li>
 * </ol>
 *
 * <p>所以 Grim Hop = 实体推挤 hop：身边有实体时每 tick 每实体 +0.07 水平速率，配合 hop 起跳。
 * 没有实体时它不会给你速度——2.3.65 的预测引擎没有别的免费水平速度。
 */
public class OldGrimSpeed extends Mode<Speed> {
  /** 每个碰撞实体追加的水平速率。Grim 的推挤宽容是 0.08/实体，留 0.01 余量。 */
   private final SliderValue pushSpeed = this.number("Push Speed", 0.07, 0.0, 0.08, 0.005);
  /** 判定碰撞实体的膨胀量（GrimSpeed 的 Bounding Box Size）。 */
   private final SliderValue pushBox = this.number("Push Box", 0.4, 0.0, 1.0, 0.05);
  /** 最多算几个实体，避免人堆里爆速度。 */
   private final SliderValue pushLimit = this.number("Push Limit", 3.0, 1.0, 8.0, 1.0);
  /** 每 tick 额外步进；2.3.65 只在接近静止的 tick 有 0.03 宽容，跑动时无效。 */
   private final SliderValue step = this.number("Step", 0.0, 0.0, 0.03, 0.001);
   private final BoolValue hop = this.bool("Hop", true);
  /** 击退加成（1.8 原版的 0.085 / 0.03+0.03Y）。2.3.65 Knockback 阈值 0.001，默认关闭。 */
   private final BoolValue knockbackBoost = this.bool("Knockback Boost", false);
   private final SliderValue groundBoost = this.number("Ground Boost", 0.085, 0.0, 0.25, 0.005, () -> !this.knockbackBoost.get());
   private final SliderValue airBoost = this.number("Air Boost", 0.03, 0.0, 0.25, 0.005, () -> !this.knockbackBoost.get());
   private final SliderValue airY = this.number("Air Y Addition", 0.03, -0.05, 0.05, 0.01, () -> !this.knockbackBoost.get());

   public OldGrimSpeed(String name, Speed parent) {
      super(name, parent);
   }

  /** GrimPlayer.isPointThree()：客户端版本 < 1.18.2 → movementThreshold 0.03，否则 0.0002。 */
   public static boolean pointThree() {
      return ProtocolUtil.targetVersion().olderThan(ProtocolUtil.Version.v1_18_2);
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (!MovementUtil.isMoving()) {
         return;
      }

  // 实体推挤：Grim 2.3.65 每个碰撞实体 0.08 宽容，客户端取 pushSpeed
      int pushed = 0;
      int limit = this.pushLimit.getValue().intValue();
      double box = this.pushBox.getValue();
      double push = this.pushSpeed.getValue();
      if (push > 0.0) {
         for (LivingEntity entity : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(box))) {
            if (pushed >= limit) {
               break;
            }

            if (entity != mc.player && !(entity instanceof ArmorStand)) {
               MovementUtil.moveFlying(push);
               pushed++;
            }
         }
      }

  // 2.3.65 的 0.03 只在接近静止时成立，默认关闭
      double add = this.step.getValue();
      if (add > 0.0) {
         MovementUtil.moveFlying(Math.min(add, pointThree() ? 0.03 : 0.0002));
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent event) {
      if (!this.hop.get() || !mc.player.onGround() || mc.options.keyJump.isDown()) {
         return;
      }

      if (MovementUtil.isMoving()) {
         event.setJumping(true);
      }
   }

   @EventTarget
   public void onVelocity(VelocityEvent event) {
      if (!this.knockbackBoost.get()) {
         return;
      }

      if (mc.player.ed().onGroundTicks > 1) {
         event.setBoostAmount(this.groundBoost.getValue());
      } else {
         event.setBoostAmount(this.airBoost.getValue());
         event.setYAddition(this.airY.getValue());
      }
   }

   @Override
   public void onEnable() {
      if (!pointThree()) {
         DebugUtil.sendMessage(
            "Grim Hop: 目标版本 " + ProtocolUtil.targetVersion() + "（≥1.18.2）Grim 阈值是 0.0002，0.03 步进无效；"
               + "实体推挤加速不受版本影响，但身边要有实体。"
         );
      }
   }

   @Override
   public void onDisable() {
  // 无持久状态
   }
}
