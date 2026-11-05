package wtf.moonlight.module.impl.visual;
import wtf.moonlight.Client;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.Tessellator;
import wtf.moonlight.util.render.legacy.Tessellator.WorldRenderer;
import wtf.moonlight.util.render.legacy.DefaultVertexFormats;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "JumpCircles",
   category = Categor.Visual
)
public class JumpCircles extends Module {
   /** 1.8 RenderUtil.customRotatedObject2D on the GL matrix (the 1.21 RenderUtil version only rotates the GUI pose). */
   private static void customRotatedObject2D(float oXpos, float oYpos, float oWidth, float oHeight, double rotate) {
      GlStateManager.translate(oXpos + oWidth / 2.0F, oYpos + oHeight / 2.0F, 0.0F);
      GlStateManager.rotate((float)rotate, 0.0F, 0.0F, 1.0F);
      GlStateManager.translate(-oXpos - oWidth / 2.0F, -oYpos - oHeight / 2.0F, 0.0F);
   }

   /** 1.8 RenderUtil.setupOrientationMatrix: translate to (x, y, z) - camera (the legacy world matrix is camera-relative). */
   private static void setupOrientationMatrix(double x, double y, double z) {
      GlStateManager.translate(x - Draw3D.cameraPos().x, y - Draw3D.cameraPos().y, z - Draw3D.cameraPos().z);
   }

   /** 1.8 client {@code WorldRenderer.color(int argb)} overload (the legacy buffer only has the 4-component versions). */
   private static Tessellator.WorldRenderer argb(Tessellator.WorldRenderer buffer, int color) {
      return buffer.color(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, color >>> 24 & 0xFF);
   }

   public ArrayList[] animatedGroups = new ArrayList[]{new ArrayList(), new ArrayList()};
   private final SliderValue maxTime = new SliderValue("Max TIme", 3000.0F, 2000.0F, 8000.0F, 25.0F, this);
   private final SliderValue radius = new SliderValue("Radius", 2.0F, 1.0F, 3.0F, 0.1F, this);
   private final ListValue texture = new ListValue("Texture", new String[]{"KonchalEbal", "CubicalPieces", "Leeches", "Circle"}, "Leeches", this);
   private final BoolValue deepestLight = new BoolValue("Deepest Light", true, this);
   private final String staticLoc = "moonlight/texture/newjumpcircles/default/";
   private final String animatedLoc = "moonlight/texture/newjumpcircles/animated/";
   private final Identifier JUMP_CIRCLE = Client.id("texture/newjumpcircles/default/circle.png");
   private final Identifier JUMP_KONCHAL = Client.id("texture/newjumpcircles/default/konchal.png");
   private boolean jump = false;
   private static final List<JumpCircles.JumpRenderer> circles = new ArrayList<>();
   private final Tessellator tessellator = Tessellator.getInstance();
   private final WorldRenderer worldRenderer = this.tessellator.getWorldRenderer();

   private Identifier jumpTexture(int var1, float var2) {
      if (!this.texture.is("CubicalPieces") && !this.texture.is("Leeches")) {
         return this.texture.is("Circle") ? this.JUMP_CIRCLE : this.JUMP_KONCHAL;
      } else {
         ArrayList var3 = this.texture.is("CubicalPieces") ? this.animatedGroups[0] : this.animatedGroups[1];
         boolean var4 = this.texture.is("Leeches");
         if (this.texture.is("Leeches")) {
            var2 += 0.6F;
         }

         float var5 = var2 % 1.0F;
         if (!var4) {
            short var6 = 1500;
            var5 = (float)((System.currentTimeMillis() + var1) % 1500L) / 1500.0F;
         }

         return var3.isEmpty() ? this.JUMP_CIRCLE : (Identifier)var3.get(Math.min((int)(var5 * (var3.size() - 0.5F)), var3.size() - 1));
      }
   }

   public void initResources() {
      int[] var1 = new int[]{100, 200};
      String[] var2 = new String[]{"jpeg", "png"};
      if (this.animatedGroups[0].isEmpty() && this.animatedGroups[1].isEmpty()) {
         for (int var3 = var1.length - 1; var3 >= 0; var3--) {
            int var4 = 0;

            while (var4 < var1[var3]) {
               // EdMoonlight-TODO: animation1 frames are .jpeg; the 1.21 texture loader only reads PNG
               Identifier var5 = Client.id(
                  "texture/newjumpcircles/animated/animation" + (var3 + 1) + "/circleframe_" + ++var4 + "." + var2[var3]
               );
               this.animatedGroups[var3].add(var5);
            }
         }
      }
   }

   public JumpCircles() {
      this.initResources();
   }

   private void addCircleForEntity(Entity var1) {
      Vec3 var2 = getVec3dFromEntity(var1).add(0.0, 0.005, 0.0);
      BlockPos var3 = BlockPos.containing(var2);
      BlockState var4 = mc.level.getBlockState(var3);
      if (var4.getBlock() == Blocks.SNOW) {
         var2 = var2.add(0.0, 0.125, 0.0);
      }

      circles.add(new JumpCircles.JumpRenderer(var2, circles.size()));
   }

   @EventTarget
   public void onUpdate(UpdateEvent var1) {
      if (!mc.player.onGround()) {
         this.jump = true;
      }

      if (mc.player.onGround() && this.jump) {
         this.addCircleForEntity(mc.player);
         this.jump = false;
      }
   }

   @EventTarget
   private void onRender3D(Render3DEvent var1) {
      circles.removeIf(var0 -> var0.getDeltaTime() >= 1.0);
      if (!circles.isEmpty()) {
         float var2 = this.deepestLight.get() ? 1.0F : 0.0F;
         float var3 = 0.0F;
         if (var2 >= 0.003921569F) {
            String var4 = this.texture.getValue();
            switch (var4) {
               case "Circle":
               case "Emission":
                  var3 = 0.1F;
                  break;
               case "KonchalEbal":
               case "CubicalPieces":
               case "Inusual":
                  var3 = 0.075F;
                  break;
               case "Leeches":
                  var3 = 0.2F;
            }
         }

         float var6 = var3;
         this.setupDraw(() -> circles.forEach(var3x -> {
            try {
               this.doCircle(var3x.pos, this.radius.getValue().floatValue(), 1.0F - var3x.getDeltaTime(), var3x.getIndex() * 30, var2, var6);
            } catch (Throwable var5) {
               // 1.8 worldRenderer.reset(): the legacy buffer is cleared by the next begin()
            }
         }));
      }
   }

   private void doCircle(Vec3 var1, double var2, float var4, int var5, float var6, float var7) {
      boolean var8 = var6 >= 0.003921569F;
      float var9 = valWave01(1.0F - var4);
      float var10 = (float)easeOutCirc(valWave01(1.0F - var4));
      if (var4 < 0.5F) {
         var10 *= (float)easeInOutExpo(var10);
      }

      float var11 = (float)((var4 > 0.5F ? easeOutElastic(var9 * var9) : easeOutBack(var9)) * var2);
      double var12 = easeInOutElastic(var9) * 90.0 / (1.0 + var9);
      Identifier var14 = this.jumpTexture(var5, var4);
      RenderUtil.bindTexture(var14);
      // 1.8 setBlurMipmap(true, true): linear filtering is a sampler setting in 1.21 and not exposed per texture
      // EdMoonlight-TODO: the legacy GL world path draws quads untextured with the first vertex colour (Draw3D has no textured pipeline), so the circle textures are lost

      GlStateManager.pushMatrix();
      GlStateManager.translate(var1.x - var11 / 2.0, var1.y, var1.z - var11 / 2.0);
      GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
      customRotatedObject2D(0.0F, 0.0F, var11, var11, var12);
      this.worldRenderer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
      argb(this.worldRenderer.pos(0.0, 0.0, 0.0).tex(0.0, 0.0), this.getColor(var10)).endVertex();
      argb(this.worldRenderer.pos(0.0, var11, 0.0).tex(0.0, 1.0), this.getColor(var10)).endVertex();
      argb(this.worldRenderer.pos(var11, var11, 0.0).tex(1.0, 1.0), this.getColor(var10)).endVertex();
      argb(this.worldRenderer.pos(var11, 0.0, 0.0).tex(1.0, 0.0), this.getColor(var10)).endVertex();
      this.tessellator.draw();
      GlStateManager.popMatrix();
      if (var8) {
         int[] var15 = new int[]{this.getColor(var10), this.getColor(var10), this.getColor(var10), this.getColor(var10)};
         GlStateManager.pushMatrix();
         GlStateManager.translate(var1.x, var1.y, var1.z);
         GlStateManager.rotate((float)var12, 0.0F, 1.0F, 0.0F);
         this.worldRenderer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
         float var16 = 40.0F;
         float var17 = var11 / 3.5F;
         float var18 = var11 / 7.0F;
         float var19 = var7 * var6;

         for (int var20 = 1; var20 < (int)var16; var20++) {
            float var21 = var20 / var16;
            float var22 = var17 * var20 / var16 - var17 / var16;
            float var23 = MathUtil.lerp(var10 * var19, 0.0F, var21);
            if (!(var23 * 255.0F < 1.0F)) {
               float var24 = var11 + (float)easeOutCirc(valWave01(var21 - 1.5F / var16)) * var18;
               argb(this.worldRenderer.pos(-var24 / 2.0F, var22, -var24 / 2.0F).tex(0.0, 0.0), ColorUtil.darker(var15[0], var23)).endVertex();
               argb(this.worldRenderer.pos(-var24 / 2.0F, var22, var24 / 2.0F).tex(0.0, 1.0), ColorUtil.darker(var15[1], var23)).endVertex();
               argb(this.worldRenderer.pos(var24 / 2.0F, var22, var24 / 2.0F).tex(1.0, 1.0), ColorUtil.darker(var15[2], var23)).endVertex();
               argb(this.worldRenderer.pos(var24 / 2.0F, var22, -var24 / 2.0F).tex(1.0, 0.0), ColorUtil.darker(var15[3], var23)).endVertex();
            }
         }

         this.tessellator.draw();
         GlStateManager.popMatrix();
      }
   }

   @EventTarget
   private void onWorld(WorldEvent var1) {
      this.reset();
   }

   @Override
   public void onEnable() {
      this.reset();
      super.onEnable();
   }

   @Override
   public void onDisable() {
      this.reset();
      super.onDisable();
   }

   private void reset() {
      circles.clear();
   }

   private static Vec3 getVec3dFromEntity(Entity var0) {
      float var1 = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
      double var2 = var0.getX() - var0.xOld;
      double var4 = var0.getY() - var0.yOld;
      double var6 = var0.getZ() - var0.zOld;
      return new Vec3(var0.xOld + var2 * var1 + var2 * 2.0, var0.yOld + var4 * var1, var0.zOld + var6 * var1 + var6 * 2.0);
   }

   private void setupDraw(Runnable var1) {
      boolean var2 = GL11.glIsEnabled(2896);
      GlStateManager.pushMatrix();

      try {
         GlStateManager.enableBlend();
         GlStateManager.enableAlpha();
         GlStateManager.alphaFunc(516, 0.0F);
         GlStateManager.depthMask(false);
         GlStateManager.disableCull();
         if (var2) {
            GlStateManager.disableLighting();
         }

         GlStateManager.shadeModel(7425);
         GlStateManager.blendFunc(770, 1);
         setupOrientationMatrix(0.0, 0.0, 0.0);
         var1.run();
      } finally {
         GlStateManager.blendFunc(770, 771);
         GlStateManager.color(1.0F, 1.0F, 1.0F);
         GlStateManager.shadeModel(7424);
         if (var2) {
            GlStateManager.enableLighting();
         }

         GlStateManager.enableCull();
         GlStateManager.depthMask(true);
         GlStateManager.alphaFunc(516, 0.1F);
         GlStateManager.enableAlpha();
         GlStateManager.popMatrix();
      }
   }

   private int getColor(float var1) {
      int var2 = this.getModule(Interface.class).color();
      return ColorUtil.getOverallColorFrom(var2, new Color(255, 255, 255, (int)(255.0F * var1)).getRGB(), 0.1F);
   }

   public static double easeOutBounce(double var0) {
      double var2 = 7.5625;
      double var4 = 2.75;
      if (var0 < 1.0 / var4) {
         return var2 * var0 * var0;
      } else if (var0 < 2.0 / var4) {
         double var8;
         return var2 * (var8 = var0 - 1.5 / var4) * var8 + 0.75;
      } else {
         double var6;
         double var7;
         return var0 < 2.5 / var4 ? var2 * (var6 = var0 - 2.25 / var4) * var6 + 0.9375 : var2 * (var7 = var0 - 2.625 / var4) * var7 + 0.984375;
      }
   }

   public static double easeInOutElastic(double var0) {
      double var2 = Math.PI * 4.0 / 9.0;
      return var0 < 0.0
         ? 0.0
         : (
            var0 > 1.0
               ? 1.0
               : (
                  var0 < 0.5
                     ? -(Math.pow(2.0, 20.0 * var0 - 10.0) * Math.sin((20.0 * var0 - 11.125) * var2)) / 2.0
                     : Math.pow(2.0, -20.0 * var0 + 10.0) * Math.sin((20.0 * var0 - 11.125) * var2) / 2.0 + 1.0
               )
         );
   }

   public static double easeOutElastic(double var0) {
      double var2 = Math.PI * 2.0 / 3.0;
      return var0 < 0.0 ? 0.0 : (var0 > 1.0 ? 1.0 : Math.pow(2.0, -10.0 * var0) * Math.sin((var0 * 10.0 - 0.75) * var2) + 1.0);
   }

   public static double easeOutBack(double var0) {
      double var2 = 1.70158;
      double var4 = var2 + 1.0;
      return 1.0 + var4 * Math.pow(var0 - 1.0, 3.0) + var2 * Math.pow(var0 - 1.0, 2.0);
   }

   public static double easeOutCubic(double var0) {
      return 1.0 - Math.pow(1.0 - var0, 3.0);
   }

   public static float valWave01(float var0) {
      return (var0 > 0.5 ? 1.0F - var0 : var0) * 2.0F;
   }

   public static double easeInOutQuad(double var0) {
      return var0 < 0.5 ? 2.0 * var0 * var0 : 1.0 - Math.pow(-2.0 * var0 + 2.0, 2.0) / 2.0;
   }

   public static double easeInOutQuadWave(double var0) {
      var0 = (var0 > 0.5 ? 1.0 - var0 : var0) * 2.0;
      var0 = var0 < 0.5 ? 2.0 * var0 * var0 : 1.0 - Math.pow(-2.0 * var0 + 2.0, 2.0) / 2.0;
      return var0 > 1.0 ? 1.0 : (var0 < 0.0 ? 0.0 : var0);
   }

   public static double easeInCircle(double var0) {
      return 1.0 - Math.sqrt(1.0 - Math.pow(var0, 2.0));
   }

   public static double easeOutCirc(double var0) {
      return Math.sqrt(1.0 - Math.pow(var0 - 1.0, 2.0));
   }

   public static double easeInOutExpo(double var0) {
      return var0 < 0.0 ? 0.0 : (var0 > 1.0 ? 1.0 : (var0 < 0.5 ? Math.pow(2.0, 20.0 * var0 - 10.0) / 2.0 : (2.0 - Math.pow(2.0, -20.0 * var0 + 10.0)) / 2.0));
   }

   public static float lerp(float var0, float var1, float var2) {
      return var0 + var2 * (var1 - var0);
   }

   private final class JumpRenderer {
      private final long time = System.currentTimeMillis();
      private final Vec3 pos;
      int index;

      private JumpRenderer(Vec3 nullx, int nullxx) {
         this.pos = nullx;
         this.index = nullxx;
      }

      private float getDeltaTime() {
         return (float)(System.currentTimeMillis() - this.time) / JumpCircles.this.maxTime.getValue();
      }

      private int getIndex() {
         return this.index;
      }
   }
}
