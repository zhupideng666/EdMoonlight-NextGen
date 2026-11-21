package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import wtf.moonlight.util.render.ScaledResolution;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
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

   static LuaTable blockAnim() {
      LuaTable t = new LuaTable();
      t.set("translate", Lua.method(t, "translate", a -> {
         if (pose != null) {
            pose.translate(Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0));
         }
         return LuaValue.NONE;
      }));
      // rotate(angle, x, y, z)：绕轴旋转（度）
      t.set("rotate", Lua.method(t, "rotate", a -> {
         rotate(Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0));
         return LuaValue.NONE;
      }));
      // scale(k) 或 scale(x, y, z)
      t.set("scale", Lua.method(t, "scale", a -> {
         float x = Lua.f(a, 1, 1);
         if (pose != null) {
            pose.scale(x, Lua.f(a, 2, x), Lua.f(a, 3, x));
         }
         return LuaValue.NONE;
      }));
      // transform([equip], [swing])：原版的手持物品摆放（会套用 Animations 的 Scale）
      t.set("transform", Lua.method(t, "transform", a -> {
         renderer.transformFirstPersonItem(Lua.f(a, 1, equip), Lua.f(a, 2, swing));
         return LuaValue.NONE;
      }));
      // block()：原版的举剑防砍姿势
      t.set("block", Lua.method(t, "block", a -> {
         renderer.doBlockTransformations();
         return LuaValue.NONE;
      }));
      // vanilla()：transform() + block()，即 1.7 风格防砍
      t.set("vanilla", Lua.method(t, "vanilla", a -> {
         renderer.transformFirstPersonItem(equip, swing);
         renderer.doBlockTransformations();
         return LuaValue.NONE;
      }));
      return t;
   }

   static void updateBlock(LuaTable t, ScriptModes.BlockAnimHost r, PoseStack p, float equipProgress, float swingProgress, float partialTicks) {
      renderer = r;
      pose = p;
      equip = equipProgress;
      swing = swingProgress;
      t.rawset("swing", LuaValue.valueOf(swingProgress));
      t.rawset("equip", LuaValue.valueOf(equipProgress));
      t.rawset("swingSin", LuaValue.valueOf(Mth.sin(Mth.sqrt(swingProgress) * (float)Math.PI)));
      t.rawset("swingSq", LuaValue.valueOf(Mth.sin(swingProgress * swingProgress * (float)Math.PI)));
      t.rawset("partialTicks", LuaValue.valueOf(partialTicks));
      t.rawset("time", LuaValue.valueOf((double)System.currentTimeMillis()));
      ItemStack held = mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
      t.rawset("item", held.isEmpty() ? LuaValue.NIL : ScriptInventoryLib.stack(held));
   }

   static void updateCounter(LuaTable t, ScaledResolution sr, float anim, boolean on, float partialTicks) {
      int slot = mc.player == null ? -1 : ScaffoldUtil.getBlockSlot();
      int total = slot == -1 ? 0 : ScaffoldUtil.getAllBlockCount();
      ItemStack stack = slot == -1 ? null : mc.player.getInventory().getItem(slot);
      if (stack != null && stack.isEmpty()) {
         stack = null;
      }
      t.rawset("blocks", LuaValue.valueOf(total));
      t.rawset("stack", LuaValue.valueOf(stack == null ? 0 : stack.getCount()));
      t.rawset("slot", LuaValue.valueOf(slot));
      t.rawset("item", stack == null ? LuaValue.NIL : ScriptInventoryLib.stack(stack));
      t.rawset("anim", LuaValue.valueOf(anim));
      t.rawset("enabled", LuaValue.valueOf(on));
      t.rawset("width", LuaValue.valueOf(sr.getScaledWidth()));
      t.rawset("height", LuaValue.valueOf(sr.getScaledHeight()));
      t.rawset("cx", LuaValue.valueOf(sr.getScaledWidth() / 2.0));
      t.rawset("cy", LuaValue.valueOf(sr.getScaledHeight() / 2.0));
      t.rawset("partialTicks", LuaValue.valueOf(partialTicks));
   }
}
