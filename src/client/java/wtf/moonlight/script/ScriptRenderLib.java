package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.engine.Projection;

/**
 * render.*：世界坐标绘制（在 render3D 事件里用）和世界坐标 → 屏幕坐标投影（任何时候都能用）。
 * 26.2：画在 Draw3D（世界坐标，透墙，和 1.8 关深度测试一样），投影用上一帧的相机矩阵（Projection）。
 */
final class ScriptRenderLib {
   private static final Minecraft mc = Minecraft.getInstance();
   static float partialTicks;

   private ScriptRenderLib() {
   }

   /** 实体插值后的位置 {x, y, z}。 */
   static double[] lerp(Entity e, float pt) {
      return new double[]{e.xo + (e.getX() - e.xo) * pt, e.yo + (e.getY() - e.yo) * pt, e.zo + (e.getZ() - e.zo) * pt};
   }

   private static void box(double x1, double y1, double z1, double x2, double y2, double z2, int color, boolean outline, boolean fill) {
      RenderUtil.drawSelectionBoundingBox(new AABB(x1, y1, z1, x2, y2, z2), outline, fill, color);
   }

   private static void line3(double x1, double y1, double z1, double x2, double y2, double z2, float width, int color) {
      // 1.8：关深度测试画线（透墙）
      boolean depth = Draw3D.isDepthTest();
      Draw3D.depthTest(false);
      Draw3D.line(x1, y1, z1, x2, y2, z2, width, color);
      Draw3D.depthTest(depth);
   }

   /** 世界坐标 → 屏幕坐标（缩放后的 GUI 像素）；在屏幕后面返回 null。用上一帧相机矩阵，2D/3D 都能调。 */
   static float[] project(double x, double y, double z) {
      float[] out = Projection.project2D(x, y, z);
      if (out == null || out[2] < 0.0F || out[2] > 1.0F) {
         return null;
      }

      return out;
   }

   private static Vec3 camera() {
      return Projection.cameraPos();
   }

   static LuaTable create(Script script) {
      LuaTable t = new LuaTable();
      // box(x1, y1, z1, x2, y2, z2, color, outline=true, fill=false)
      t.set("box", Lua.proc("box", a -> box(
         Lua.d(a, 1, 0), Lua.d(a, 2, 0), Lua.d(a, 3, 0), Lua.d(a, 4, 0), Lua.d(a, 5, 0), Lua.d(a, 6, 0), Lua.color(a, 7, -1), Lua.b(a, 8, true), Lua.b(a, 9, false)
      )));
      // block(x, y, z, color, outline=true, fill=true)
      t.set("block", Lua.proc("block", a -> {
         double x = Math.floor(Lua.d(a, 1, 0)), y = Math.floor(Lua.d(a, 2, 0)), z = Math.floor(Lua.d(a, 3, 0));
         box(x, y, z, x + 1, y + 1, z + 1, Lua.color(a, 4, -1), Lua.b(a, 5, true), Lua.b(a, 6, true));
      }));
      // entity(entity, color, outline=true, fill=false, expand=0.1)
      t.set("entity", Lua.proc("entity", a -> {
         Entity e = Lua.userdata(a.arg1(), Entity.class, "entity");
         double[] p = lerp(e, partialTicks);
         double ex = Lua.d(a, 5, 0.1), w = e.getBbWidth() / 2.0 + ex;
         box(p[0] - w, p[1] - ex, p[2] - w, p[0] + w, p[1] + e.getBbHeight() + ex, p[2] + w, Lua.color(a, 2, -1), Lua.b(a, 3, true), Lua.b(a, 4, false));
      }));
      // line(x1, y1, z1, x2, y2, z2, width, color)
      t.set("line", Lua.proc("line", a -> line3(
         Lua.d(a, 1, 0), Lua.d(a, 2, 0), Lua.d(a, 3, 0), Lua.d(a, 4, 0), Lua.d(a, 5, 0), Lua.d(a, 6, 0), Lua.f(a, 7, 1.5F), Lua.color(a, 8, -1)
      )));
      // tracer(entity | x, y, z, color, width)：从准星画到目标
      t.set("tracer", Lua.proc("tracer", a -> {
         double x, y, z;
         int ci;
         if (a.arg1().isuserdata()) {
            Entity e = Lua.userdata(a.arg1(), Entity.class, "entity");
            double[] p = lerp(e, partialTicks);
            x = p[0];
            y = p[1] + e.getBbHeight() / 2.0;
            z = p[2];
            ci = 2;
         } else {
            x = Lua.d(a, 1, 0);
            y = Lua.d(a, 2, 0);
            z = Lua.d(a, 3, 0);
            ci = 4;
         }

         // 1.8：从视点（viewerPos + 眼高）往前 0.2 格画起；26.2 的相机位置已经是眼睛位置
         Entity view = mc.getCameraEntity();
         Vec3 cam = camera();
         Vec3 look = view == null ? new Vec3(0, 0, 1) : view.getViewVector(partialTicks);
         line3(cam.x + look.x * 0.2, cam.y + look.y * 0.2, cam.z + look.z * 0.2, x, y, z, Lua.f(a, ci + 1, 1.5F), Lua.color(a, ci, -1));
      }));
      // project(x, y, z) / project(entity, [yOffset]) -> sx, sy 或 nil
      t.set("project", Lua.fn("project", a -> {
         float[] s;
         if (a.arg1().isuserdata()) {
            Entity e = Lua.userdata(a.arg1(), Entity.class, "entity");
            double[] p = lerp(e, partialTicks);
            s = project(p[0], p[1] + Lua.d(a, 2, e.getBbHeight() + 0.3), p[2]);
         } else {
            s = project(Lua.d(a, 1, 0), Lua.d(a, 2, 0), Lua.d(a, 3, 0));
         }

         return s == null ? LuaValue.NIL : LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(s[0]), LuaValue.valueOf(s[1]), LuaValue.valueOf(s[2])});
      }));
      // lerpPos(entity) -> x, y, z（按当前帧插值）
      t.set("lerpPos", Lua.fn("lerpPos", a -> {
         double[] p = lerp(Lua.userdata(a.arg1(), Entity.class, "entity"), partialTicks);
         return LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(p[0]), LuaValue.valueOf(p[1]), LuaValue.valueOf(p[2])});
      }));
      t.set("partialTicks", Lua.fn("partialTicks", a -> LuaValue.valueOf(partialTicks)));
      t.set("camera", Lua.fn("camera", a -> {
         // 1.8 RenderManager.viewerPos* 是视点实体的脚底位置（插值后），不是眼睛
         Entity view = mc.getCameraEntity();
         if (view == null) {
            Vec3 cam = camera();
            return LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(cam.x), LuaValue.valueOf(cam.y), LuaValue.valueOf(cam.z)});
         }

         double[] p = lerp(view, partialTicks);
         return LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(p[0]), LuaValue.valueOf(p[1]), LuaValue.valueOf(p[2])});
      }));
      return t;
   }
}
