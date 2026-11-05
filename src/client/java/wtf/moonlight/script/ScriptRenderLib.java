package wtf.moonlight.script;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GLAllocation;
import wtf.moonlight.util.render.legacy.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.lwjgl.opengl.GL11;
import org.lwjglx.util.glu.GLU;
import wtf.moonlight.util.render.RenderUtil;

/** render.*：世界坐标绘制（在 render3D 事件里用）和世界坐标 → 屏幕坐标投影（任何时候都能用）。 */
final class ScriptRenderLib {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final FloatBuffer MODEL = GLAllocation.createDirectFloatBuffer(16);
   private static final FloatBuffer PROJ = GLAllocation.createDirectFloatBuffer(16);
   private static final IntBuffer VIEW = GLAllocation.createDirectIntBuffer(16);
   private static final FloatBuffer OUT = GLAllocation.createDirectFloatBuffer(3);
   static float partialTicks;

   private ScriptRenderLib() {
   }

   private static RenderManager rm() {
      return mc.getRenderManager();
   }

   /** 实体插值后的位置 {x, y, z}。 */
   static double[] lerp(Entity e, float pt) {
      return new double[]{
         e.lastTickPosX + (e.posX - e.lastTickPosX) * pt, e.lastTickPosY + (e.posY - e.lastTickPosY) * pt, e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * pt
      };
   }

   private static void box(double x1, double y1, double z1, double x2, double y2, double z2, int color, boolean outline, boolean fill) {
      RenderManager r = rm();
      AxisAlignedBB bb = new AxisAlignedBB(x1 - r.viewerPosX, y1 - r.viewerPosY, z1 - r.viewerPosZ, x2 - r.viewerPosX, y2 - r.viewerPosY, z2 - r.viewerPosZ);
      RenderUtil.drawSelectionBoundingBox(bb, outline, fill, color);
   }

   private static void line3(double x1, double y1, double z1, double x2, double y2, double z2, float width, int color) {
      RenderManager r = rm();
      GlStateManager.pushMatrix();
      ScriptDraw.beginShape(color);
      GL11.glDisable(GL11.GL_DEPTH_TEST);
      GlStateManager.depthMask(false);
      GL11.glLineWidth(width);
      GL11.glBegin(GL11.GL_LINES);
      GL11.glVertex3d(x1 - r.viewerPosX, y1 - r.viewerPosY, z1 - r.viewerPosZ);
      GL11.glVertex3d(x2 - r.viewerPosX, y2 - r.viewerPosY, z2 - r.viewerPosZ);
      GL11.glEnd();
      GlStateManager.depthMask(true);
      GL11.glEnable(GL11.GL_DEPTH_TEST);
      ScriptDraw.endShape();
      GlStateManager.popMatrix();
   }

   /** 世界坐标 → 屏幕坐标（缩放后的 GUI 像素）；在屏幕后面返回 null。用上一帧相机矩阵，2D/3D 都能调。 */
   static float[] project(double x, double y, double z) {
      for (int i = 0; i < 16; i++) {
         MODEL.put(i, ActiveRenderInfo.MODELVIEW.get(i));
         PROJ.put(i, ActiveRenderInfo.PROJECTION.get(i));
         VIEW.put(i, ActiveRenderInfo.VIEWPORT.get(i));
      }

      RenderManager r = rm();
      if (!GLU.gluProject((float)(x - r.viewerPosX), (float)(y - r.viewerPosY), (float)(z - r.viewerPosZ), MODEL, PROJ, VIEW, OUT)) {
         return null;
      }

      float depth = OUT.get(2);
      if (depth < 0.0F || depth > 1.0F) {
         return null;
      }

      float f = ScriptDraw.res().getScaleFactor();
      return new float[]{OUT.get(0) / f, (mc.displayHeight - OUT.get(1)) / f, depth};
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
         double ex = Lua.d(a, 5, 0.1), w = e.width / 2.0 + ex;
         box(p[0] - w, p[1] - ex, p[2] - w, p[0] + w, p[1] + e.height + ex, p[2] + w, Lua.color(a, 2, -1), Lua.b(a, 3, true), Lua.b(a, 4, false));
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
            y = p[1] + e.height / 2.0;
            z = p[2];
            ci = 2;
         } else {
            x = Lua.d(a, 1, 0);
            y = Lua.d(a, 2, 0);
            z = Lua.d(a, 3, 0);
            ci = 4;
         }

         RenderManager r = rm();
         Entity view = mc.getRenderViewEntity();
         double eye = view == null ? 1.62 : view.getEyeHeight();
         net.minecraft.util.Vec3 look = view == null ? new net.minecraft.util.Vec3(0, 0, 1) : view.getLook(partialTicks);
         line3(r.viewerPosX + look.xCoord * 0.2, r.viewerPosY + eye + look.yCoord * 0.2, r.viewerPosZ + look.zCoord * 0.2, x, y, z, Lua.f(a, ci + 1, 1.5F), Lua.color(a, ci, -1));
      }));
      // project(x, y, z) / project(entity, [yOffset]) -> sx, sy 或 nil
      t.set("project", Lua.fn("project", a -> {
         float[] s;
         if (a.arg1().isuserdata()) {
            Entity e = Lua.userdata(a.arg1(), Entity.class, "entity");
            double[] p = lerp(e, partialTicks);
            s = project(p[0], p[1] + Lua.d(a, 2, e.height + 0.3), p[2]);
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
         RenderManager r = rm();
         return LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(r.viewerPosX), LuaValue.valueOf(r.viewerPosY), LuaValue.valueOf(r.viewerPosZ)});
      }));
      return t;
   }
}
