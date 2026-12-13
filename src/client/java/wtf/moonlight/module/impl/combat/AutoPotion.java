package wtf.moonlight.module.impl.combat;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;

import com.cubk.EventTarget;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "AutoPotion",
   category = Categor.Combat
)
public class AutoPotion extends Module {
   private final SliderValue health = new SliderValue("Health", 15.0F, 1.0F, 20.0F, 1.0F, this);
   private final SliderValue delay = new SliderValue("Delay", 500.0F, 50.0F, 5000.0F, 50.0F, this);
  /** 与 Scaffold 的 Switch Block 一致：Switch 直接切换手持槽位（热键栏会动）；
  * Spoof 只冻结第一人称手部渲染，喷完下一 tick 自动切回原槽位，视觉上热键栏不动。 */
   private final ListValue switchMode = new ListValue("Switch Mode", new String[]{"Switch", "Spoof"}, "Spoof", this);
   private final TimerUtil timer = new TimerUtil();
   private long nextThrow;
   private int pendingSlot = -1;
   private ItemStack pendingStack;
   private boolean spoofing;

   @Override
   public void onDisable() {
      this.resetThrow();
      if (this.spoofing) {
         SpoofSlotComponent.stopSpoofing(this);
         this.spoofing = false;
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
  // Spoof 模式：上一 tick 已喷完，这里把槽位切回原位
      if (this.spoofing) {
         SpoofSlotComponent.stopSpoofing(this);
         this.spoofing = false;
      }

      if (mc.player.onGround()
         && this.timer.hasTimeElapsed(this.nextThrow)
         && !this.isEnabled(Scaffold.class)
         && (!this.isEnabled(KillAura.class) || this.getModule(KillAura.class).target == null)) {
         for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents != null) {
               java.util.List<MobEffectInstance> effects = new java.util.ArrayList<>();
               contents.getAllEffects().forEach(effects::add);
  // 水瓶 / 粗制药水没有效果（返回 null）
               if (effects.isEmpty()) {
                  continue;
               }

               MobEffectInstance effect = effects.get(0);
               Holder<MobEffect> effectType = effect.getEffect();
               int legacyId = legacyPotionId(effectType);
               if (stack.is(Items.SPLASH_POTION)
                  && PlayerUtil.goodPotion(legacyId)
                  && (
                     effectType != MobEffects.REGENERATION && effectType != MobEffects.INSTANT_HEALTH
                        || !(mc.player.getHealth() > this.health.getValue())
                  )
                  && (!mc.player.hasEffect(effectType) || mc.player.getActiveEffectsMap().get(effectType).getDuration() == 0)) {
  // 没走动时垂直向下喷（溅射落在自己脚下）；移动中保持 87° 略微前倾。
  // 转头要等本 tick 稍后的姿态包（C03/C05）才发给服务端，而 UpdateEvent 先于它触发，
  // 所以真正扔药必须放到 MotionEvent POST——否则服务端先收到 C08 后收到低头，
  // 会按旧朝向把药往前扔。
                  float pitch = MovementUtil.isMoving() ? 87.0F : 90.0F;
                  RotationUtil.setRotation(new float[]{mc.player.getYRot(), pitch});
                  this.pendingSlot = i;
                  this.pendingStack = stack;
                  this.nextThrow = this.delay.getValue().longValue();
                  this.timer.reset();
                  break;
               }
            }
         }
      }
   }

   private static int legacyPotionId(Holder<MobEffect> effect) {
      if (effect == MobEffects.SPEED) return 1;
      if (effect == MobEffects.JUMP_BOOST) return 8;
      if (effect == MobEffects.REGENERATION) return 10;
      if (effect == MobEffects.FIRE_RESISTANCE) return 12;
      if (effect == MobEffects.WATER_BREATHING) return 13;
      if (effect == MobEffects.INVISIBILITY) return 14;
      if (effect == MobEffects.STRENGTH) return 5;
      if (effect == MobEffects.INSTANT_HEALTH) return 6;
      if (effect == MobEffects.ABSORPTION) return 22;
      if (effect == MobEffects.SATURATION) return 23;
      if (effect == MobEffects.HEALTH_BOOST) return 21;
      if (effect == MobEffects.RESISTANCE) return 11;
      if (effect == MobEffects.NIGHT_VISION) return 16;
      return -1;
   }

  /** 姿态包（低头）发出之后再扔药，见 onUpdate 注释。 */
   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPost() || this.pendingSlot < 0) {
         return;
      }

      if (this.switchMode.is("Spoof")) {
         SpoofSlotComponent.startSpoofing(this, this.pendingSlot);
         this.spoofing = true;
      } else {
         mc.player.getInventory().setSelectedSlot(this.pendingSlot);
      }

  // sendUseItem 内部先 syncCurrentPlayItem()（槽位变了就立刻发 C09）再发 C08，
  // 保证服务端先收到换槽包再收到扔药包（服务端按它当前记录的手持槽位处理 use-item）。
  // 之前直接发裸 C08 时，C09 要等本 tick 稍后的 updateController() 才发，
  // 顺序颠倒导致服务端按旧槽位处理扔药，表现为要喷好几次才喷上。
      mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
      this.resetThrow();
   }

   private void resetThrow() {
      this.pendingSlot = -1;
      this.pendingStack = null;
   }
}
