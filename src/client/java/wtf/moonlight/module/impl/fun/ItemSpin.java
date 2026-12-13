package wtf.moonlight.module.impl.fun;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * Item Spin（物品旋转）：打开后第一人称手里的任何东西都自己绕 Y 轴转；转起来时再轻微歪一点，
 * 免得平面物品转到侧面变成一条线。
 * <p>
 * “用东西”的时候立刻变回原样、不再旋转，松手后接着转：
 * <ul>
 *    <li>原版使用动作——吃、喝、拉弓、蓄力弩、举盾、望远镜、刷子、三叉戟、山羊角、烟花……；
 *    <li>1.8 剑防砍 / KillAura 的 AutoBlock（含 Fake 模式）——这些只是客户端本地的格挡显示，
 *        根本不进 {@code isUsingItem()}，所以单独问一遍“这一手是不是正被画成格挡”；
 *    <li>AutoGapple 静默吃苹果——直接发使用包、客户端自己没进使用状态，但玩家确实在吃。
 * </ul>
 * 摆方块不算使用：原版放方块不进 {@code isUsingItem()}，所以照转。
 * <p>
 * 只改本地第一人称画面：物品栏、第三人称手里的东西、判定和服务端都不动。物品仍然走原版渲染，
 * 只是在 {@code ItemInHandRenderer.renderItem} 的第一人称物品矩阵上多乘一次旋转（见 ItemSpinMixin）；
 * Animations 模块开启时手部走自己的 1.8 提交路径、不经过 renderItem，那边补一次同样的旋转。
 * 两只手各有一份独立状态，一只手在用东西不影响另一只手。
 */
@ModuleInfo(name = "Item Spin", category = Categor.Fun)
public final class ItemSpin extends Module {
   private final SliderValue speed = new SliderValue("Speed", 150.0F, 20.0F, 720.0F, 10.0F, this);
   private final SliderValue tilt = new SliderValue("Tilt", 12.0F, -45.0F, 45.0F, 1.0F, this);
   private final BoolValue offHand = new BoolValue("Off Hand", true, this);
   private final BoolValue stopOnUse = new BoolValue("Stop While Using", true, this);

   private final HandState main = new HandState();
   private final HandState off = new HandState();

   /** 一只手的旋转状态：角度、目标角、倾斜权，以及这只手上一次被渲染的时间。 */
   private static final class HandState {
      /** 这一帧真正乘到矩阵上的偏航角（度）。 */
      float phase;
      /** 累加的目标角（度）。 */
      float target;
      /** 倾斜权 0..1：不在转的时候是 0，手部矩阵和原版完全一致。 */
      float engage;
      long lastNs;

      void reset() {
         this.phase = 0.0F;
         this.target = 0.0F;
         this.engage = 0.0F;
         this.lastNs = 0L;
      }
   }

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.reset();
   }

   private void reset() {
      this.main.reset();
      this.off.reset();
   }

   /**
    * 第一人称物品渲染的入口（ItemInHandRenderer.renderItem HEAD）：要转就 pushPose 并乘好旋转。
    *
    * @return true 表示已经 push，调用方必须在 renderItem 返回时 {@link #pop} 一次
    */
   public static boolean push(PoseStack pose, LivingEntity entity, ItemDisplayContext context, ItemStack stack) {
      ItemSpin module = instance();
      if (module == null || !module.isEnabled() || entity != Minecraft.getInstance().player || stack.isEmpty()) {
         return false;
      }

      InteractionHand hand = handOf(context, entity);
      if (hand == null || !module.offHand.get() && hand == InteractionHand.OFF_HAND) {
         return false;
      }

      float angle = module.frame(entity, hand);
      pose.pushPose();
      module.spinPose(pose, hand, angle);
      return true;
   }

   public static void pop(PoseStack pose, boolean pushed) {
      if (pushed) {
         pose.popPose();
      }
   }

   /**
    * Animations 的 1.8 手部渲染不经过 renderItem：同样在物品矩阵上补一次旋转。
    * 这里不 pushPose——外层 pose 由调用方自己 pop。
    */
   public static void applyToPose(PoseStack pose, LivingEntity entity, InteractionHand hand, ItemStack stack) {
      ItemSpin module = instance();
      if (module == null || !module.isEnabled() || entity != Minecraft.getInstance().player || stack.isEmpty()) {
         return;
      }
      if (hand == InteractionHand.OFF_HAND && !module.offHand.get()) {
         return;
      }

      module.spinPose(pose, hand, module.frame(entity, hand));
   }

   private static @Nullable ItemSpin instance() {
      if (Client.INSTANCE == null || Client.INSTANCE.getModuleManager() == null) {
         return null;
      }
      return Client.INSTANCE.getModuleManager().getModule(ItemSpin.class);
   }

   /** context → 具体哪只手；不是第一人称（第三人称、GUI 里的物品）返回 null。 */
   private static @Nullable InteractionHand handOf(ItemDisplayContext context, LivingEntity entity) {
      if (context != ItemDisplayContext.FIRST_PERSON_RIGHT_HAND && context != ItemDisplayContext.FIRST_PERSON_LEFT_HAND) {
         return null;
      }

      boolean leftContext = context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
      boolean leftMain = entity.getMainArm() == HumanoidArm.LEFT;
      return leftContext == leftMain ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
   }

   private HandState state(InteractionHand hand) {
      return hand == InteractionHand.MAIN_HAND ? this.main : this.off;
   }

   private void spinPose(PoseStack pose, InteractionHand hand, float angle) {
      pose.mulPose(Axis.YP.rotationDegrees(angle));
      float lean = this.tilt.getValue() * this.state(hand).engage;
      if (lean != 0.0F) {
         pose.mulPose(Axis.XP.rotationDegrees(lean));
      }
   }

   /**
    * 推进一次旋转状态，返回这一帧要用的角度。每只手每帧调用一次（dt 按这只手上一次渲染的真实时间算）。
    */
   private float frame(LivingEntity entity, InteractionHand hand) {
      HandState state = this.state(hand);
      long now = System.nanoTime();
      float dt = state.lastNs == 0L ? 0.016F : (now - state.lastNs) / 1.0E9F;
      state.lastNs = now;
      dt = Mth.clamp(dt, 0.0F, 0.1F);

      if (!this.wantSpin(entity, hand)) {
         // 在用东西 / 在防砍的那一下直接回到原样：不做“转回最近一整圈”的过渡，
         // 否则刚起手的一两百毫秒里东西还在转，看着就像没停。
         state.phase = 0.0F;
         state.target = 0.0F;
         state.engage = 0.0F;
         return 0.0F;
      }

      state.target += dt * this.speed.getValue();
      state.phase += (state.target - state.phase) * (1.0F - (float) Math.exp(-dt * 22.0F));
      state.engage += (1.0F - state.engage) * (1.0F - (float) Math.exp(-dt * 10.0F));

      if (Math.abs(state.target) > 3600.0F) {
         // 转久了把角度拉回 0 附近，float 精度不会越来越差
         float shift = Math.round(state.target / 360.0F) * 360.0F;
         state.target -= shift;
         state.phase -= shift;
      }
      return state.phase;
   }

   private boolean wantSpin(LivingEntity entity, InteractionHand hand) {
      if (!this.stopOnUse.get() || !(entity instanceof Player player)) {
         return true;
      }
      return !this.inUse(player, hand);
   }

   /** 这只手是不是正在“用东西”。放方块不进 {@code isUsingItem()}，所以不算，照转。 */
   private boolean inUse(Player player, InteractionHand hand) {
      // 原版使用动作：吃、喝、拉弓、蓄力弩、举盾、望远镜、刷子、三叉戟、山羊角、烟花……
      if (player.isUsingItem() && player.getUsedItemHand() == hand) {
         return true;
      }
      // 三叉戟激流旋转攻击：手部整体换姿势，不停的话会拧在一起
      if (player.isAutoSpinAttack()) {
         return true;
      }
      if (hand != InteractionHand.MAIN_HAND) {
         return false;
      }
      // 盾牌格挡状态
      if (player.isBlocking()) {
         return true;
      }
      // 1.8 剑防砍、KillAura 的 AutoBlock（含 Fake 模式）：这些只是客户端本地的格挡显示，
      // 根本不进 isUsingItem()，所以要单独问一遍“这一手是不是正被画成格挡”。
      if (wtf.moonlight.hook.Hooks.handler().forceBlocking(player, player.getMainHandItem())) {
         return true;
      }
      // AutoGapple 直接发使用包 + 静默换槽，客户端自己没进 isUsingItem()，但玩家确实在吃东西
      wtf.moonlight.module.impl.combat.AutoGapple gapple = Client.INSTANCE.getModuleManager()
         .getModule(wtf.moonlight.module.impl.combat.AutoGapple.class);
      return gapple != null && gapple.isEnabled() && gapple.isEating();
   }
}
