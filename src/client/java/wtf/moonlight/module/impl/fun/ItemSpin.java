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
 * “用东西”的时候（吃、喝、拉弓、蓄力弩、举盾、望远镜、刷子、三叉戟、踢皮球……）停下并转回原样，
 * 松手后接着转。摆方块不算使用——原版放方块根本不进 {@code isUsingItem()}，所以这里不用特判，它照转。
 * <p>
 * 只改本地第一人称画面：物品栏、第三人称手里的东西、判定和服务端都不动。物品仍然走原版渲染，
 * 只是在 {@code ItemInHandRenderer.renderItem} 的第一人称物品矩阵上多乘一次旋转（见 ItemSpinMixin）；
 * Animations 模块开启时手部走自己的 1.8 提交路径、不经过 renderItem，那边补一次同样的旋转。
 */
@ModuleInfo(name = "Item Spin", category = Categor.Fun)
public final class ItemSpin extends Module {
   private final SliderValue speed = new SliderValue("Speed", 150.0F, 20.0F, 720.0F, 10.0F, this);
   private final SliderValue tilt = new SliderValue("Tilt", 12.0F, -45.0F, 45.0F, 1.0F, this);
   private final BoolValue offHand = new BoolValue("Off Hand", true, this);
   private final BoolValue stopOnUse = new BoolValue("Stop While Using", true, this);

   /** 这一帧真正乘到矩阵上的偏航角（度）。 */
   private float phase;
   /** 累加的目标角；停下时先拉到最近的一整圈。 */
   private float target;
   /** 倾斜权 0..1：停下时一起收回，静止时手部矩阵和原版完全一致。 */
   private float engage;
   /** 上一次这一下在不在转，用来识别“刚停下”。 */
   private boolean spinning;
   private long lastNs;

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.reset();
   }

   private void reset() {
      this.phase = 0.0F;
      this.target = 0.0F;
      this.engage = 0.0F;
      this.spinning = false;
      this.lastNs = 0L;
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
      module.spinPose(pose, angle);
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

      module.spinPose(pose, module.frame(entity, hand));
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

   private void spinPose(PoseStack pose, float angle) {
      pose.mulPose(Axis.YP.rotationDegrees(angle));
      float lean = this.tilt.getValue() * this.engage;
      if (lean != 0.0F) {
         pose.mulPose(Axis.XP.rotationDegrees(lean));
      }
   }

   /**
    * 推进一次旋转状态，返回这一帧要用的角度。每帧调用一次（两只手各调一次也没关系：dt 按真实时间算）。
    */
   private float frame(LivingEntity entity, InteractionHand hand) {
      long now = System.nanoTime();
      float dt = this.lastNs == 0L ? 0.016F : (now - this.lastNs) / 1.0E9F;
      this.lastNs = now;
      dt = Mth.clamp(dt, 0.0F, 0.1F);

      boolean wantSpin = this.wantSpin(entity, hand);
      if (wantSpin) {
         this.target += dt * this.speed.getValue();
      } else if (this.spinning) {
         // 刚停下：转到最近的一整圈再收住，不是硬跳回 0
         this.target = Math.round(this.phase / 360.0F) * 360.0F;
      }
      this.spinning = wantSpin;

      this.phase += (this.target - this.phase) * (1.0F - (float) Math.exp(-dt * 22.0F));
      this.engage += ((wantSpin ? 1.0F : 0.0F) - this.engage) * (1.0F - (float) Math.exp(-dt * 10.0F));
      if (!wantSpin && Math.abs(this.target - this.phase) < 0.5F) {
         // 已经和原样重合（差的是 360 的整数倍），直接归零，省得 float 一直带着残值
         this.phase = 0.0F;
         this.target = 0.0F;
      }

      if (Math.abs(this.target) > 3600.0F) {
         // 转久了把角度拉回 0 附近，float 精度不会越来越差
         float shift = Math.round(this.target / 360.0F) * 360.0F;
         this.target -= shift;
         this.phase -= shift;
      }
      return this.phase;
   }

   private boolean wantSpin(LivingEntity entity, InteractionHand hand) {
      if (!this.stopOnUse.get() || !(entity instanceof Player player)) {
         return true;
      }
      // 这只手正在用东西就停；另一只手在用不影响这只手。放方块不进 isUsingItem()，所以照转。
      return !player.isUsingItem() || player.getUsedItemHand() != hand;
   }
}
