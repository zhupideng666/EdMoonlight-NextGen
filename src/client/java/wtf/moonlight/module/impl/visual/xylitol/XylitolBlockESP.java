package wtf.moonlight.module.impl.visual.xylitol;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.AABB;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.OpenGlHelper;
import wtf.moonlight.util.render.legacy.Tessellator;
import wtf.moonlight.util.render.legacy.Tessellator.WorldRenderer;
import wtf.moonlight.util.render.legacy.DefaultVertexFormats;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.StencilUtil;

/**
 * Xylitol（shop.xiaoda.module.modules.render.BlockESP）的 Box / TwoD / Outline 三种方块渲染，逐行照搬
 * RenderUtil.drawBlockBox / draw2D / renderOne~renderFive。
 * 缓存类开关（blend/texture2D/depth/alpha/lighting）改走 GlStateManager；renderOne~Five 的 push/popAttrib
 * 之后按进入前的状态强制同步一次 GlStateManager 缓存，避免缓存失步黑屏。
 */
public final class XylitolBlockESP implements InstanceAccess {
   private static int[] displayLists2D;
   // renderOne 进入前的状态，renderFive 弹栈后用来同步缓存
   private static boolean sBlend;
   private static boolean sTexture;
   private static boolean sDepth;
   private static boolean sAlpha;
   private static boolean sLighting;
   // EdMoonlight-TODO: 1.21 没有模板缓冲/glPolygonMode 仿真；renderOne~renderFive 只记录阶段，
   // drawBlockBox 在阶段 1~3（写模板）跳过绘制，阶段 4 用 4px 线画方块边框来近似原版的轮廓描边
   private static int outlineStage;

   private XylitolBlockESP() {
   }

   public static void render(String mode, BlockPos blockPos, Color color) {
      switch (mode) {
         case "Box (Xylitol)" -> drawBlockBox(blockPos, color, false);
         case "TwoD (Xylitol)" -> draw2D(blockPos, color.getRGB(), Color.BLACK.getRGB());
         case "Outline (Xylitol)" -> {
            drawBlockBox(blockPos, color, false);
            renderOne();
            drawBlockBox(blockPos, color, false);
            renderTwo();
            drawBlockBox(blockPos, color, false);
            renderThree();
            renderFour(color.getRGB());
            drawBlockBox(blockPos, color, true);
            renderFive();
         }
      }
   }

   // ColorUtil.rainbow()
   public static Color rainbow() {
      Color currentColor = new Color(Color.HSBtoRGB((System.nanoTime() + 400000L) / 1.0E10F % 1.0F, 1.0F, 1.0F));
      return new Color(currentColor.getRed() / 255.0F, currentColor.getGreen() / 255.0F, currentColor.getBlue() / 255.0F, currentColor.getAlpha() / 255.0F);
   }

   private static void drawBlockBox(BlockPos blockPos, Color color, boolean outline) {
      if (outlineStage >= 1 && outlineStage <= 3) {
         return;
      }

      double x = blockPos.getX() - Draw3D.cameraPos().x;
      double y = blockPos.getY() - Draw3D.cameraPos().y;
      double z = blockPos.getZ() - Draw3D.cameraPos().z;
      AABB axisAlignedBB = new AABB(x, y, z, x + 1.0, y + 1.0, z + 1.0);
      BlockState state = mc.level.getBlockState(blockPos);
      if (state != null) {
         // 1.8 block.getSelectedBoundingBox(world, pos)：方块的选择框（绝对坐标）；空形状时按整格
         VoxelShape shape = state.getShape(mc.level, blockPos);
         AABB selected = shape.isEmpty() ? new AABB(blockPos) : shape.bounds().move(blockPos);
         // 1.8 减的是 renderPos；仿真层的世界坐标相对 Draw3D.cameraPos()
         axisAlignedBB = selected.inflate(0.002F, 0.002F, 0.002F).move(-Draw3D.cameraPos().x, -Draw3D.cameraPos().y, -Draw3D.cameraPos().z);
      }

      if (outlineStage == 4) {
         // renderFour 之后：原版 GL_LINE 多边形模式 + 4px 线宽把盒子画成轮廓
         glColor(color.getRGB());
         GL11.glLineWidth(4.0F);
         drawSelectionBoundingBox(axisAlignedBB);
         GlStateManager.resetColor();
         return;
      }

      // 原版 enableGlCap/disableGlCap + resetCaps：记下进入时的状态，画完恢复
      boolean blend = GL11.glIsEnabled(3042);
      boolean texture = GL11.glIsEnabled(3553);
      boolean depth = GL11.glIsEnabled(2929);
      boolean lineSmooth = GL11.glIsEnabled(2848);
      GlStateManager.blendFunc(770, 771);
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.disableDepth();
      GlStateManager.depthMask(false);
      GlStateManager.color(color.getRed() / 255.0F, color.getGreen() / 255.0F, color.getBlue() / 255.0F, (color.getAlpha() != 255 ? color.getAlpha() : (outline ? 26 : 35)) / 255.0F);
      drawFilledBox(axisAlignedBB);
      if (outline) {
         GL11.glLineWidth(1.0F);
         GL11.glEnable(2848);
         glColor(color.getRGB());
         drawSelectionBoundingBox(axisAlignedBB);
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.depthMask(true);
      if (blend) {
         GlStateManager.enableBlend();
      } else {
         GlStateManager.disableBlend();
      }

      if (texture) {
         GlStateManager.enableTexture2D();
      } else {
         GlStateManager.disableTexture2D();
      }

      if (depth) {
         GlStateManager.enableDepth();
      } else {
         GlStateManager.disableDepth();
      }

      if (!lineSmooth) {
         GL11.glDisable(2848);
      }
   }

   private static void draw2D(BlockPos blockPos, int color, int backgroundColor) {
      ensureLists();
      double posX = blockPos.getX() + 0.5 - Draw3D.cameraPos().x;
      double posY = blockPos.getY() - Draw3D.cameraPos().y;
      double posZ = blockPos.getZ() + 0.5 - Draw3D.cameraPos().z;
      GlStateManager.pushMatrix();
      GlStateManager.translate(posX, posY, posZ);
      GlStateManager.rotate(-mc.gameRenderer.mainCamera().yRot(), 0.0F, 1.0F, 0.0F);
      GlStateManager.scale(-0.1, -0.1, 0.1);
      GlStateManager.disableDepth();
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.depthMask(true);
      glColor(color);
      GL11.glCallList(displayLists2D[0]);
      glColor(backgroundColor);
      GL11.glCallList(displayLists2D[1]);
      GlStateManager.translate(0.0F, 9.0F, 0.0F);
      glColor(color);
      GL11.glCallList(displayLists2D[2]);
      glColor(backgroundColor);
      GL11.glCallList(displayLists2D[3]);
      GlStateManager.enableDepth();
      GlStateManager.enableTexture2D();
      GlStateManager.disableBlend();
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.popMatrix();
   }

   // 原版在 RenderUtil 静态块里建显示列表；这里第一次用到时再建（需要 GL 上下文）
   private static void ensureLists() {
      if (displayLists2D != null) {
         return;
      }

      displayLists2D = new int[4];

      for (int i = 0; i < displayLists2D.length; i++) {
         displayLists2D[i] = GL11.glGenLists(1);
      }

      GL11.glNewList(displayLists2D[0], 4864);
      quickDrawRect(-7.0F, 2.0F, -4.0F, 3.0F);
      quickDrawRect(4.0F, 2.0F, 7.0F, 3.0F);
      quickDrawRect(-7.0F, 0.5F, -6.0F, 3.0F);
      quickDrawRect(6.0F, 0.5F, 7.0F, 3.0F);
      GL11.glEndList();
      GL11.glNewList(displayLists2D[1], 4864);
      quickDrawRect(-7.0F, 3.0F, -4.0F, 3.3F);
      quickDrawRect(4.0F, 3.0F, 7.0F, 3.3F);
      quickDrawRect(-7.3F, 0.5F, -7.0F, 3.3F);
      quickDrawRect(7.0F, 0.5F, 7.3F, 3.3F);
      GL11.glEndList();
      GL11.glNewList(displayLists2D[2], 4864);
      quickDrawRect(4.0F, -20.0F, 7.0F, -19.0F);
      quickDrawRect(-7.0F, -20.0F, -4.0F, -19.0F);
      quickDrawRect(6.0F, -20.0F, 7.0F, -17.5F);
      quickDrawRect(-7.0F, -20.0F, -6.0F, -17.5F);
      GL11.glEndList();
      GL11.glNewList(displayLists2D[3], 4864);
      quickDrawRect(7.0F, -20.0F, 7.3F, -17.5F);
      quickDrawRect(-7.3F, -20.0F, -7.0F, -17.5F);
      quickDrawRect(4.0F, -20.3F, 7.3F, -20.0F);
      quickDrawRect(-7.3F, -20.3F, -4.0F, -20.0F);
      GL11.glEndList();
   }

   private static void quickDrawRect(float x, float y, float x2, float y2) {
      GL11.glBegin(7);
      GL11.glVertex2d(x2, y);
      GL11.glVertex2d(x, y);
      GL11.glVertex2d(x, y2);
      GL11.glVertex2d(x2, y2);
      GL11.glEnd();
   }

   // ---- 模板描边（RenderUtil.renderOne ~ renderFive）----

   private static void renderOne() {
      StencilUtil.checkSetupFBO(mc.gameRenderer.mainRenderTarget());
      outlineStage = 1;
      sBlend = GL11.glIsEnabled(3042);
      sTexture = GL11.glIsEnabled(3553);
      sDepth = GL11.glIsEnabled(2929);
      sAlpha = GL11.glIsEnabled(3008);
      sLighting = GL11.glIsEnabled(2896);
      GL11.glPushAttrib(1048575);
      GlStateManager.disableAlpha();
      GlStateManager.disableTexture2D();
      GlStateManager.disableLighting();
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GL11.glLineWidth(4.0F);
      GL11.glEnable(2848);
      GL11.glEnable(2960);
      GL11.glClear(1024);
      GL11.glClearStencil(15);
      GL11.glStencilFunc(512, 1, 15);
      GL11.glStencilOp(7681, 7681, 7681);
      GL11.glPolygonMode(1032, 6913);
   }

   private static void renderTwo() {
      outlineStage = 2;
      GL11.glStencilFunc(512, 0, 15);
      GL11.glStencilOp(7681, 7681, 7681);
      GL11.glPolygonMode(1032, 6914);
   }

   private static void renderThree() {
      outlineStage = 3;
      GL11.glStencilFunc(514, 1, 15);
      GL11.glStencilOp(7680, 7680, 7680);
      GL11.glPolygonMode(1032, 6913);
   }

   private static void renderFour(int color) {
      outlineStage = 4;
      glColor(color);
      GlStateManager.depthMask(false);
      GlStateManager.disableDepth();
      GL11.glEnable(10754);
      GL11.glPolygonOffset(1.0F, -2000000.0F);
      OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240.0F, 240.0F);
   }

   private static void renderFive() {
      outlineStage = 0;
      GL11.glPolygonOffset(1.0F, 2000000.0F);
      GL11.glDisable(10754);
      GlStateManager.enableDepth();
      GlStateManager.depthMask(true);
      GL11.glDisable(2960);
      GL11.glDisable(2848);
      GL11.glHint(3154, 4352);
      GL11.glPopAttrib();
      // popAttrib 把真实状态恢复成 renderOne 之前；按那时的值同步 GlStateManager 缓存
      syncCap(3042, sBlend);
      syncCap(3553, sTexture);
      syncCap(2929, sDepth);
      syncCap(3008, sAlpha);
      syncCap(2896, sLighting);
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static void syncCap(int cap, boolean state) {
      // 先翻到相反值再翻回来，保证缓存与真实状态一致（GlStateManager 只在缓存不同时才调 GL）
      switch (cap) {
         case 3042 -> {
            if (state) {
               GlStateManager.disableBlend();
               GlStateManager.enableBlend();
            } else {
               GlStateManager.enableBlend();
               GlStateManager.disableBlend();
            }
         }
         case 3553 -> {
            if (state) {
               GlStateManager.disableTexture2D();
               GlStateManager.enableTexture2D();
            } else {
               GlStateManager.enableTexture2D();
               GlStateManager.disableTexture2D();
            }
         }
         case 2929 -> {
            if (state) {
               GlStateManager.disableDepth();
               GlStateManager.enableDepth();
            } else {
               GlStateManager.enableDepth();
               GlStateManager.disableDepth();
            }
         }
         case 3008 -> {
            if (state) {
               GlStateManager.disableAlpha();
               GlStateManager.enableAlpha();
            } else {
               GlStateManager.enableAlpha();
               GlStateManager.disableAlpha();
            }
         }
         case 2896 -> {
            if (state) {
               GlStateManager.disableLighting();
               GlStateManager.enableLighting();
            } else {
               GlStateManager.enableLighting();
               GlStateManager.disableLighting();
            }
         }
      }
   }

   private static void glColor(int color) {
      float a = (color >> 24 & 0xFF) / 255.0F;
      float r = (color >> 16 & 0xFF) / 255.0F;
      float g = (color >> 8 & 0xFF) / 255.0F;
      float b = (color & 0xFF) / 255.0F;
      GlStateManager.color(r, g, b, a);
   }

   // RenderGlobal.drawSelectionBoundingBox：两个 LINE_STRIP 矩形 + 四条竖边
   private static void drawSelectionBoundingBox(AABB bb) {
      GL11.glBegin(3);
      GL11.glVertex3d(bb.minX, bb.minY, bb.minZ);
      GL11.glVertex3d(bb.maxX, bb.minY, bb.minZ);
      GL11.glVertex3d(bb.maxX, bb.minY, bb.maxZ);
      GL11.glVertex3d(bb.minX, bb.minY, bb.maxZ);
      GL11.glVertex3d(bb.minX, bb.minY, bb.minZ);
      GL11.glEnd();
      GL11.glBegin(3);
      GL11.glVertex3d(bb.minX, bb.maxY, bb.minZ);
      GL11.glVertex3d(bb.maxX, bb.maxY, bb.minZ);
      GL11.glVertex3d(bb.maxX, bb.maxY, bb.maxZ);
      GL11.glVertex3d(bb.minX, bb.maxY, bb.maxZ);
      GL11.glVertex3d(bb.minX, bb.maxY, bb.minZ);
      GL11.glEnd();
      GL11.glBegin(1);
      GL11.glVertex3d(bb.minX, bb.minY, bb.minZ);
      GL11.glVertex3d(bb.minX, bb.maxY, bb.minZ);
      GL11.glVertex3d(bb.maxX, bb.minY, bb.minZ);
      GL11.glVertex3d(bb.maxX, bb.maxY, bb.minZ);
      GL11.glVertex3d(bb.maxX, bb.minY, bb.maxZ);
      GL11.glVertex3d(bb.maxX, bb.maxY, bb.maxZ);
      GL11.glVertex3d(bb.minX, bb.minY, bb.maxZ);
      GL11.glVertex3d(bb.minX, bb.maxY, bb.maxZ);
      GL11.glEnd();
   }

   private static void drawFilledBox(AABB bb) {
      Tessellator tessellator = Tessellator.getInstance();
      WorldRenderer w = tessellator.getWorldRenderer();
      w.begin(7, DefaultVertexFormats.POSITION);
      w.pos(bb.minX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
      tessellator.draw();
      w.begin(7, DefaultVertexFormats.POSITION);
      w.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.minX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
      tessellator.draw();
      w.begin(7, DefaultVertexFormats.POSITION);
      w.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
      tessellator.draw();
      w.begin(7, DefaultVertexFormats.POSITION);
      w.pos(bb.minX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
      tessellator.draw();
      w.begin(7, DefaultVertexFormats.POSITION);
      w.pos(bb.minX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
      tessellator.draw();
      w.begin(7, DefaultVertexFormats.POSITION);
      w.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
      w.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.minX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
      w.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
      w.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
      tessellator.draw();
   }
}
