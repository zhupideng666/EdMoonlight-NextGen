package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.util.player.ScaffoldUtil;

/** animations.block / scaffold.counter 回调的 ctx 参数（每个模式一张表，每帧只更新字段）。 */
public final class ScriptModeCtx {
   private static final Minecraft mc = Minecraft.getMinecraft();
   private static ItemRenderer renderer;
   private static float equip;
   private static float swing;
   /** blockAnim 成功后留着的那层矩阵，物品画完由 ItemRenderer 调 afterItem 弹掉。 */
   static int pendingPops;

   private ScriptModeCtx() {
   }

   /** ItemRenderer 画完第一人称物品之后。 */
   public static void afterItem() {
      while (pendingPops > 0) {
         pendingPops--;
         GlStateManager.popMatrix();
      }
   }

   static LuaTable blockAnim() {
      LuaTable t = new LuaTable();
      t.set("translate", Lua.method(t, "translate", a -> {
         GlStateManager.translate(Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0));
         return LuaValue.NONE;
      }));
      // rotate(angle, x, y, z)：绕轴旋转（度）
      t.set("rotate", Lua.method(t, "rotate", a -> {
         GlStateManager.rotate(Lua.f(a, 1, 0), Lua.f(a, 2, 0), Lua.f(a, 3, 0), Lua.f(a, 4, 0));
         return LuaValue.NONE;
      }));
      // scale(k) 或 scale(x, y, z)
      t.set("scale", Lua.method(t, "scale", a -> {
         float x = Lua.f(a, 1, 1);
         GlStateManager.scale(x, Lua.f(a, 2, x), Lua.f(a, 3, x));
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

   static void updateBlock(LuaTable t, ItemRenderer r, float equipProgress, float swingProgress, float partialTicks) {
      renderer = r;
      equip = equipProgress;
      swing = swingProgress;
      t.rawset("swing", LuaValue.valueOf(swingProgress));
      t.rawset("equip", LuaValue.valueOf(equipProgress));
      t.rawset("swingSin", LuaValue.valueOf(MathHelper.sin(MathHelper.sqrt_float(swingProgress) * (float)Math.PI)));
      t.rawset("swingSq", LuaValue.valueOf(MathHelper.sin(swingProgress * swingProgress * (float)Math.PI)));
      t.rawset("partialTicks", LuaValue.valueOf(partialTicks));
      t.rawset("time", LuaValue.valueOf((double)System.currentTimeMillis()));
      ItemStack held = mc.thePlayer == null ? null : mc.thePlayer.getHeldItem();
      t.rawset("item", held == null ? LuaValue.NIL : ScriptInventoryLib.stack(held));
   }

   static void updateCounter(LuaTable t, ScaledResolution sr, float anim, boolean on, float partialTicks) {
      int slot = mc.thePlayer == null ? -1 : ScaffoldUtil.getBlockSlot();
      int total = slot == -1 ? 0 : ScaffoldUtil.getAllBlockCount();
      ItemStack stack = slot == -1 ? null : mc.thePlayer.inventory.mainInventory[slot];
      t.rawset("blocks", LuaValue.valueOf(total));
      t.rawset("stack", LuaValue.valueOf(stack == null ? 0 : stack.stackSize));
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
