package wtf.moonlight.script;

import org.mozilla.javascript.Scriptable;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.player.ScaffoldUtil;

/** animations.block / scaffold.counter 回调的 ctx 参数（每个模式一张表，每帧只更新字段）。 */
public final class ScriptModeCtx {
   private static final Minecraft mc = Minecraft.getInstance();
   private static ScriptModes.BlockAnimHost renderer;
   private static PoseStack pose;
   private static float equip;
   private static float swing;

   private ScriptModeCtx() {
   }

   /**
    * 1.8：ItemRenderer 画完第一人称物品后弹掉 blockAnim 留下的那层矩阵。26.2：脚本的变换直接作用在
    * 第一人称渲染的 PoseStack 上（外层 Animations.renderFirstPerson 自己 push/pop），这里只清掉引用。
    */
   public static void afterItem() {
      pose = null;
      renderer = null;
   }

   private static void rotate(float angle, float x, float y, float z) {
      // glRotatef：轴不归一化也可以；零轴什么都不做
      Vector3f axis = new Vector3f(x, y, z);
      if (pose == null || axis.lengthSquared() < 1.0E-12F) {
         return;
      }

      pose.mulPose(new Quaternionf().rotateAxis((float)Math.toRadians(angle), axis.normalize()));
   }

   static Scriptable blockAnim() {
      Scriptable t = Js.obj();
      Js.def(t, "translate", a -> {
         if (pose != null) {
            pose.translate(a.f(1, 0), a.f(2, 0), a.f(3, 0));
         }
         return null;
      });
      // rotate(angle, x, y, z)：绕轴旋转（度）
      Js.def(t, "rotate", a -> {
         rotate(a.f(1, 0), a.f(2, 0), a.f(3, 0), a.f(4, 0));
         return null;
      });
      // scale(k) 或 scale(x, y, z)
      Js.def(t, "scale", a -> {
         float x = a.f(1, 1);
         if (pose != null) {
            pose.scale(x, a.f(2, x), a.f(3, x));
         }
         return null;
      });
      // transform([equip], [swing])：原版的手持物品摆放（会套用 Animations 的 Scale）
      Js.def(t, "transform", a -> {
         renderer.transformFirstPersonItem(a.f(1, equip), a.f(2, swing));
         return null;
      });
      // block()：原版的举剑防砍姿势
      Js.def(t, "block", a -> {
         renderer.doBlockTransformations();
         return null;
      });
      // vanilla()：transform() + block()，即 1.7 风格防砍
      Js.def(t, "vanilla", a -> {
         renderer.transformFirstPersonItem(equip, swing);
         renderer.doBlockTransformations();
         return null;
      });
      return t;
   }

   static void updateBlock(Scriptable t, ScriptModes.BlockAnimHost r, PoseStack p, float equipProgress, float swingProgress, float partialTicks) {
      renderer = r;
      pose = p;
      equip = equipProgress;
      swing = swingProgress;
      Js.set(t, "swing", swingProgress);
      Js.set(t, "equip", equipProgress);
      Js.set(t, "swingSin", Mth.sin(Mth.sqrt(swingProgress) * (float)Math.PI));
      Js.set(t, "swingSq", Mth.sin(swingProgress * swingProgress * (float)Math.PI));
      Js.set(t, "partialTicks", partialTicks);
      Js.set(t, "time", (double)System.currentTimeMillis());
      ItemStack held = mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
      Js.set(t, "item", held.isEmpty() ? null : ScriptInventoryLib.stack(held));
   }

   static void updateCounter(Scriptable t, ScaledResolution sr, float anim, boolean on, float partialTicks) {
      int slot = mc.player == null ? -1 : ScaffoldUtil.getBlockSlot();
      int total = slot == -1 ? 0 : ScaffoldUtil.getAllBlockCount();
      ItemStack stack = slot == -1 ? null : mc.player.getInventory().getItem(slot);
      if (stack != null && stack.isEmpty()) {
         stack = null;
      }
      Js.set(t, "blocks", total);
      Js.set(t, "stack", stack == null ? 0 : stack.getCount());
      Js.set(t, "slot", slot);
      Js.set(t, "item", stack == null ? null : ScriptInventoryLib.stack(stack));
      Js.set(t, "anim", anim);
      Js.set(t, "enabled", on);
      Js.set(t, "width", sr.getScaledWidth());
      Js.set(t, "height", sr.getScaledHeight());
      Js.set(t, "cx", sr.getScaledWidth() / 2.0);
      Js.set(t, "cy", sr.getScaledHeight() / 2.0);
      Js.set(t, "partialTicks", partialTicks);
   }
}
