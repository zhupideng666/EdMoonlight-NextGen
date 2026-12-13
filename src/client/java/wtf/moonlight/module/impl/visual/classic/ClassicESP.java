package wtf.moonlight.module.impl.visual.classic;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.engine.Projection;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.Tessellator;
import wtf.moonlight.util.render.legacy.Tessellator.WorldRenderer;
import wtf.moonlight.util.render.legacy.DefaultVertexFormats;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Classic的 2D ESP，按同样的绘制顺序实现绘制：
 * 白框 + 黑描边、左侧血条（带 "x.x❤" 数字）、右侧护甲条、头顶名字（Classic NameTags 关着时）。
 * Render3D 里抓投影矩阵，Render2D 里 gluProject 投到屏幕（物理像素，再按 1/scaleFactor 缩回）。1.21：Projection.project2D。
 * FontManager.arial18 → Fonts.classic.get(18)；Colors.blendColors / drawRectBordered / drawESPRect 私有对齐。
 */
public final class ClassicESP implements InstanceAccess {
   private final DecimalFormat decimalFormat = new DecimalFormat("0.0#", new DecimalFormatSymbols(Locale.ENGLISH));
   private final List<Vec3> positions = new ArrayList<>();

  // EventRender3D：有玩家就抓一次当前矩阵（原版对每个实体都抓一次，结果一样）
   public void onRender3D() {
      for (Entity entity : mc.level.entitiesForRendering()) {
         if (entity instanceof Player) {
            updateView();
            return;
         }
      }
   }

   public void onRender2D(boolean armorValue, boolean healthValue, boolean boxValue, boolean nameValue, double width2d, boolean nameTagsOn) {
      ScaledResolution sr = new ScaledResolution(mc);
      GlStateManager.pushMatrix();
      double twoScale = sr.getScaleFactor() / Math.pow(sr.getScaleFactor(), 2.0);
      GlStateManager.scale(twoScale, twoScale, twoScale);

      for (Player entity : mc.level.players()) {
         if (this.isValid(entity) && RenderUtil.isInViewFrustum(entity)) {
            this.updatePositions(entity, width2d);
            int maxLeft = Integer.MAX_VALUE;
            int maxRight = Integer.MIN_VALUE;
            int maxBottom = Integer.MIN_VALUE;
            int maxTop = Integer.MAX_VALUE;
            boolean canEntityBeSeen = false;

            for (Vec3 pos : this.positions) {
               Vec3 screenPosition = worldToScreen(pos);
               if (screenPosition != null && screenPosition.z >= 0.0 && screenPosition.z < 1.0) {
                  maxLeft = (int)Math.min(screenPosition.x, maxLeft);
                  maxRight = (int)Math.max(screenPosition.x, maxRight);
                  maxBottom = (int)Math.max(screenPosition.y, maxBottom);
                  maxTop = (int)Math.min(screenPosition.y, maxTop);
                  canEntityBeSeen = true;
               }
            }

            if (!canEntityBeSeen) {
               continue;
            }

            if (healthValue) {
               this.drawHealth(entity, maxLeft, maxTop, maxBottom);
            }

            if (armorValue) {
               this.drawArmor(entity, maxTop, maxRight, maxBottom);
            }

            if (boxValue) {
               this.drawBox(maxLeft, maxTop, maxRight, maxBottom);
            }

            if (nameTagsOn || !nameValue) {
               continue;
            }

            this.drawName(entity, maxLeft, maxTop, maxRight);
         }
      }

      GlStateManager.popMatrix();
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private void drawName(Player ent, int left, int top, int right) {
      String renderName = ent.getName().getString();
      wtf.moonlight.gui.font.FontRenderer font = Fonts.classic.get(18.0F);
      float meme2 = (float)((right - left) / 2.0 - font.getStringWidth(renderName));
      GlStateManager.pushMatrix();
      GlStateManager.scale(2.0F, 2.0F, 2.0F);
      font.drawStringWithShadow(renderName, (left + meme2) / 2.0F, (top - font.getStringWidth(renderName) / 1.5F * 2.0F) / 2.0F - 4.0F, this.getColor(ent));
      GlStateManager.popMatrix();
   }

   private void drawBox(int left, int top, int right, int bottom) {
      drawRectBordered(left + 0.5, top + 0.5, right - 0.5, bottom - 0.5, 1.0, colorOf(0, 0, 0, 0), -1);
      drawRectBordered(left - 0.5, top - 0.5, right + 0.5, bottom + 0.5, 1.0, colorOf(0, 0, 0, 0), colorOf(0, 0, 0, 255));
      drawRectBordered(left + 1.5, top + 1.5, right - 1.5, bottom - 1.5, 1.0, colorOf(0, 0, 0, 0), colorOf(0, 0, 0, 255));
   }

   private void drawArmor(LivingEntity entityLivingBase, float top, float right, float bottom) {
      float height = bottom + 1.0F - top;
      float currentArmor = entityLivingBase.getArmorValue();
      float armorPercent = currentArmor / 20.0F;
      drawESPRect(right + 2.0F + 1.0F + 2.0F, top - 2.0F, right + 1.0F - 1.0F + 2.0F, bottom + 1.0F, new Color(25, 25, 25, 150).getRGB());
      drawESPRect(right + 3.0F + 2.0F, top + height * (1.0F - armorPercent) - 1.0F, right + 1.0F + 2.0F, bottom, new Color(78, 206, 229).getRGB());
      drawESPRect(right + 3.0F + 2.0F + 1.0F, bottom + 1.0F, right + 3.0F + 2.0F, top - 2.0F, new Color(0, 0, 0, 255).getRGB());
      drawESPRect(right + 1.0F + 2.0F, bottom + 1.0F, right + 1.0F + 2.0F - 1.0F, top - 2.0F, new Color(0, 0, 0, 255).getRGB());
      drawESPRect(right + 1.0F + 2.0F, top - 1.0F, right + 3.0F + 2.0F, top - 2.0F, new Color(0, 0, 0, 255).getRGB());
      drawESPRect(right + 1.0F + 2.0F, bottom + 1.0F, right + 3.0F + 2.0F, bottom, new Color(0, 0, 0, 255).getRGB());
   }

   private void drawHealth(LivingEntity entityLivingBase, float left, float top, float bottom) {
      float height = bottom + 1.0F - top;
      float currentHealth = entityLivingBase.getHealth();
      float maxHealth = entityLivingBase.getMaxHealth();
      float healthPercent = currentHealth / maxHealth;
      String healthStr = "§f" + this.decimalFormat.format(currentHealth) + "§c❤";
      float bottom2 = top + height * (1.0F - healthPercent) - 1.0F;
      float health = entityLivingBase.getHealth();
      float[] fractions = new float[]{0.0F, 0.5F, 1.0F};
      Color[] colors = new Color[]{Color.RED, Color.YELLOW, Color.GREEN};
      float progress = health / entityLivingBase.getMaxHealth();
      Color customColor = health >= 0.0F ? blendColors(fractions, colors, progress).brighter() : Color.RED;
      RenderUtil.drawVanillaShadow(mc.font, healthStr, left - 3.0F - 2.0F - mc.font.width(healthStr), bottom2, -1);
      drawESPRect(left - 3.0F - 2.0F, bottom, left - 1.0F - 2.0F, top - 1.0F, new Color(25, 25, 25, 150).getRGB());
      drawESPRect(left - 3.0F - 2.0F, bottom, left - 1.0F - 2.0F, bottom2, customColor.getRGB());
      drawESPRect(left - 3.0F - 2.0F, bottom + 1.0F, left - 3.0F - 2.0F - 1.0F, top - 2.0F, new Color(0, 0, 0, 255).getRGB());
      drawESPRect(left - 1.0F - 2.0F + 1.0F, bottom + 1.0F, left - 1.0F - 2.0F, top - 2.0F, new Color(0, 0, 0, 255).getRGB());
      drawESPRect(left - 3.0F - 2.0F, top - 1.0F, left - 1.0F - 2.0F, top - 2.0F, new Color(0, 0, 0, 255).getRGB());
      drawESPRect(left - 3.0F - 2.0F, bottom + 1.0F, left - 1.0F - 2.0F, bottom, new Color(0, 0, 0, 255).getRGB());
   }

  // AntiBot.isServerBot → Moonlight AntiBot.isBot；Teams.isSameTeam → PlayerUtil.isInTeam
   private int getColor(Player ent) {
      AntiBot antiBot = Client.INSTANCE.getModuleManager().getModule(AntiBot.class);
      if (antiBot != null && antiBot.isBot(ent)) {
         return new Color(255, 0, 0).getRGB();
      } else {
         return !PlayerUtil.isInTeam(ent) && !(ent instanceof LocalPlayer) ? new Color(255, 0, 0).getRGB() : new Color(0, 255, 0).getRGB();
      }
   }

  // gluProject → Projection.project2D：位置是相对相机的（1.8 的 modelView 坐标），先加回相机坐标；
  // Projection 返回 GUI 坐标，乘 guiScale 回到 gluProject 的窗口像素（上面 GlStateManager.scale 再缩回）
   private static Vec3 worldToScreen(Vec3 position) {
      Vec3 cam = Projection.cameraPos();
      float[] screen = Projection.project2D(position.x + cam.x, position.y + cam.y, position.z + cam.z);
      if (screen == null) {
         return null;
      }
      double scale = mc.getWindow().getGuiScale();
      return new Vec3(screen[0] * scale, screen[1] * scale, screen[2]);
   }

   private void updatePositions(Entity entity, double width2d) {
      this.positions.clear();
      float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
      double rx = entity.xOld + (entity.getX() - entity.xOld) * pt - Draw3D.cameraPos().x;
      double ry = entity.yOld + (entity.getY() - entity.yOld) * pt - Draw3D.cameraPos().y;
      double rz = entity.zOld + (entity.getZ() - entity.zOld) * pt - Draw3D.cameraPos().z;
      double x = rx - entity.getX();
      double y = ry - entity.getY();
      double z = rz - entity.getZ();
      double height = entity instanceof ItemEntity ? 0.5 : entity.getBbHeight() + 0.1 + wtf.moonlight.accessory.AccessoryHooks.extraTop(entity);
      double width = entity instanceof ItemEntity ? 0.25 : width2d;
      AABB aabb = new AABB(
         entity.getX() - width + x, entity.getY() + y, entity.getZ() - width + z, entity.getX() + width + x, entity.getY() + height + y, entity.getZ() + width + z
      );
      this.positions.add(new Vec3(aabb.minX, aabb.minY, aabb.minZ));
      this.positions.add(new Vec3(aabb.minX, aabb.minY, aabb.maxZ));
      this.positions.add(new Vec3(aabb.minX, aabb.maxY, aabb.minZ));
      this.positions.add(new Vec3(aabb.minX, aabb.maxY, aabb.maxZ));
      this.positions.add(new Vec3(aabb.maxX, aabb.minY, aabb.minZ));
      this.positions.add(new Vec3(aabb.maxX, aabb.minY, aabb.maxZ));
      this.positions.add(new Vec3(aabb.maxX, aabb.maxY, aabb.minZ));
      this.positions.add(new Vec3(aabb.maxX, aabb.maxY, aabb.maxZ));
   }

  // 原版 Blink 开着时也画非玩家实体，但遍历的本来就只有 playerEntities，这里只保留玩家判断
   private boolean isValid(Entity entity) {
      return (entity != mc.player || !mc.options.getCameraType().isFirstPerson()) && !entity.isInvisible() && !(entity instanceof ArmorStand);
   }

  // 1.8 在这里用 glGetFloatv 抓 modelView / projection / viewport；1.21 的矩阵由 Render3D 钩子写进 Projection，这里无事可做
   private static void updateView() {
   }

  // ---- Classic 工具方法私有对齐 ----

   private static int colorOf(int red, int green, int blue, int alpha) {
      int color = Mth.clamp(alpha, 0, 255) << 24;
      color |= Mth.clamp(red, 0, 255) << 16;
      color |= Mth.clamp(green, 0, 255) << 8;
      return color | Mth.clamp(blue, 0, 255);
   }

   static Color blendColors(float[] fractions, Color[] colors, float progress) {
      int[] indicies = getFractionIndicies(fractions, progress);
      float[] range = new float[]{fractions[indicies[0]], fractions[indicies[1]]};
      Color[] colorRange = new Color[]{colors[indicies[0]], colors[indicies[1]]};
      float max = range[1] - range[0];
      float value = progress - range[0];
      float weight = value / max;
      return blend(colorRange[0], colorRange[1], 1.0F - weight);
   }

   private static int[] getFractionIndicies(float[] fractions, float progress) {
      int[] range = new int[2];
      int startPoint = 0;

      while (startPoint < fractions.length && fractions[startPoint] <= progress) {
         startPoint++;
      }

      if (startPoint >= fractions.length) {
         startPoint = fractions.length - 1;
      }

  // 进度 < 0 时原版会越界，这里夹到 0
      range[0] = Math.max(0, startPoint - 1);
      range[1] = startPoint;
      return range;
   }

   private static Color blend(Color color1, Color color2, double ratio) {
      float r = (float)ratio;
      float ir = 1.0F - r;
      float[] rgb1 = new float[3];
      float[] rgb2 = new float[3];
      color1.getColorComponents(rgb1);
      color2.getColorComponents(rgb2);
      float red = Math.max(0.0F, Math.min(1.0F, rgb1[0] * r + rgb2[0] * ir));
      float green = Math.max(0.0F, Math.min(1.0F, rgb1[1] * r + rgb2[1] * ir));
      float blue = Math.max(0.0F, Math.min(1.0F, rgb1[2] * r + rgb2[2] * ir));
      return new Color(red, green, blue);
   }

   private static void drawRectBordered(double x, double y, double x1, double y1, double width, int internalColor, int borderColor) {
      rectangle(x + width, y + width, x1 - width, y1 - width, internalColor);
      rectangle(x + width, y, x1 - width, y + width, borderColor);
      rectangle(x, y, x + width, y1, borderColor);
      rectangle(x1 - width, y, x1, y1, borderColor);
      rectangle(x + width, y1 - width, x1 - width, y1, borderColor);
   }

   private static void rectangle(double left, double top, double right, double bottom, int color) {
      if (left < right) {
         double t = left;
         left = right;
         right = t;
      }

      if (top < bottom) {
         double t = top;
         top = bottom;
         bottom = t;
      }

      quad(left, top, right, bottom, color);
   }

   private static void drawESPRect(float left, float top, float right, float bottom, int color) {
      if (left < right) {
         float i = left;
         left = right;
         right = i;
      }

      if (top < bottom) {
         float j = top;
         top = bottom;
         bottom = j;
      }

      quad(left, top, right, bottom, color);
   }

   private static void quad(double left, double top, double right, double bottom, int color) {
      float a = (color >> 24 & 0xFF) / 255.0F;
      float r = (color >> 16 & 0xFF) / 255.0F;
      float g = (color >> 8 & 0xFF) / 255.0F;
      float b = (color & 0xFF) / 255.0F;
      Tessellator tessellator = Tessellator.getInstance();
      WorldRenderer worldRenderer = tessellator.getWorldRenderer();
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.color(r, g, b, a);
      worldRenderer.begin(7, DefaultVertexFormats.POSITION);
      worldRenderer.pos(left, bottom, 0.0).endVertex();
      worldRenderer.pos(right, bottom, 0.0).endVertex();
      worldRenderer.pos(right, top, 0.0).endVertex();
      worldRenderer.pos(left, top, 0.0).endVertex();
      tessellator.draw();
      GlStateManager.enableTexture2D();
      GlStateManager.disableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }
}
