package wtf.moonlight.util.render;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.awt.Color;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.engine.Projection;
import wtf.moonlight.util.render.engine.RenderContext;

public class RenderUtil implements InstanceAccess {
   private static final Minecraft MC = Minecraft.getInstance();
   public static float delta;
   public static final Pattern COLOR_PATTERN = Pattern.compile("(?i)§[0-9A-FK-OR]");

   public static int colorSwitch(Color firstColor, Color secondColor, float time, int index, long timePerIndex, double speed) {
      return colorSwitch(firstColor, secondColor, time, index, timePerIndex, speed, 255.0);
   }

   public static int colorSwitch(Color firstColor, Color secondColor, float time, int index, long timePerIndex, double speed, double alpha) {
      long now = (long)(speed * System.currentTimeMillis() + index * timePerIndex);
      float redDiff = (firstColor.getRed() - secondColor.getRed()) / time;
      float greenDiff = (firstColor.getGreen() - secondColor.getGreen()) / time;
      float blueDiff = (firstColor.getBlue() - secondColor.getBlue()) / time;
      int red = Math.round(secondColor.getRed() + redDiff * (float)(now % (long)time));
      int green = Math.round(secondColor.getGreen() + greenDiff * (float)(now % (long)time));
      int blue = Math.round(secondColor.getBlue() + blueDiff * (float)(now % (long)time));
      float redInverseDiff = (secondColor.getRed() - firstColor.getRed()) / time;
      float greenInverseDiff = (secondColor.getGreen() - firstColor.getGreen()) / time;
      float blueInverseDiff = (secondColor.getBlue() - firstColor.getBlue()) / time;
      int inverseRed = Math.round(firstColor.getRed() + redInverseDiff * (float)(now % (long)time));
      int inverseGreen = Math.round(firstColor.getGreen() + greenInverseDiff * (float)(now % (long)time));
      int inverseBlue = Math.round(firstColor.getBlue() + blueInverseDiff * (float)(now % (long)time));
      return now % ((long)time * 2L) < (long)time
         ? ColorUtil.getColor(inverseRed, inverseGreen, inverseBlue, (int)alpha)
         : ColorUtil.getColor(red, green, blue, (int)alpha);
   }

   public static float getAnimationState(float animation, float finalState, float speed) {
      float add = delta * speed;
      if (animation < finalState) {
         if (animation + add < finalState) {
            animation += add;
         } else {
            animation = finalState;
         }
      } else if (animation - add > finalState) {
         animation -= add;
      } else {
         animation = finalState;
      }
      return animation;
   }

   public static void drawArrowRect(float left, float top, float right, float bottom, int color) {
      if (left < right) {
         float e = left;
         left = right;
         right = e;
      }
      if (top < bottom) {
         float e = top;
         top = bottom;
         bottom = e;
      }
      Draw2D.quad(left - 5.0F, bottom, right + 5.0F, bottom, right, top, left, top, color, color, color, color);
   }

   public static int getRainbow(long currentMillis, int speed, int offset) {
      return getRainbow(currentMillis, speed, offset, 1.0F);
   }

   public static int getRainbow(long currentMillis, int speed, int offset, float alpha) {
      int rainbow = Color.HSBtoRGB(1.0F - (float)((currentMillis + offset * 100) % speed) / speed, 0.9F, 0.9F);
      int r = rainbow >> 16 & 0xFF;
      int g = rainbow >> 8 & 0xFF;
      int b = rainbow & 0xFF;
      int a = (int)(alpha * 255.0F);
      return (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF;
   }

   public static void startGlScissor(int x, int y, int width, int height) {
  // 1.8 glScissor: screen coordinates, the model-view matrix does not apply
      Draw2D.pushClipScreen(x, y, width, height);
   }

  // 直接以物理像素（GL 坐标，原点在左下）开启裁剪；与 startGlScissor 共用同一个嵌套栈，用 stopGlScissor 结束
   public static void startGlScissorPhysical(int px, int py, int pw, int ph) {
      int scale = MC.getWindow().getGuiScale();
      Draw2D.pushClipScreen((float)px / scale, (float)(MC.getWindow().getHeight() - py - ph) / scale,
         (float)pw / scale, (float)ph / scale);
   }

   public static void drawCircleCGUI(double x, double y, float radius, int color) {
      if (radius != 0.0F) {
         Draw2D.circle((float)x, (float)y, radius, color);
      }
   }

   public static void glColor(int hex) {
      color(hex);
   }

   public static void setup2DRendering(Runnable f) {
      f.run();
   }

   public static void stopGlScissor() {
      Draw2D.popClip();
   }

   public static void drawRect(float left, float top, float width, float height, Color color) {
      drawRect(left, top, width, height, color.getRGB());
   }

   public static void drawEntityServerESP(Entity entity, float red, float green, float blue, float alpha, float lineAlpha, float lineWidth) {
  // 1.8 serverPosX/Y/Z: the last position the server sent, kept by the entity's position codec
      Vec3 server = entity.getPositionCodec().getBase();
      double d0 = server.x;
      double d2 = server.y;
      double d3 = server.z;
      Vec3 camera = Draw3D.cameraPos();
      float x = (float)(d0 - camera.x);
      float y = (float)(d2 - camera.y);
      float z = (float)(d3 - camera.z);
      color(rgba(red, green, blue, alpha));
      otherDrawBoundingBox(entity, x, y, z, entity.getBbWidth() - 0.2F, entity.getBbHeight() + 0.1F);
      if (lineWidth > 0.0F) {
         color(rgba(red, green, blue, lineAlpha));
         otherDrawOutlinedBoundingBox(entity, x, y, z, entity.getBbWidth() - 0.2F, entity.getBbHeight() + 0.1F);
      }
      resetColor();
   }

  /** 面向相机的公告板用的俯仰角：第三人称正面视角时相机朝反方向，取反。 */
   public static float playerViewX() {
      float pitch = mc.gameRenderer.mainCamera().xRot();
      return mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_FRONT ? -pitch : pitch;
   }

   public static boolean isHovering(float x, float y, float width, float height, int mouseX, int mouseY) {
      return mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
   }

   public static void drawRect(float left, float top, float width, float height, int color) {
      float right = left + width;
      float bottom = top + height;
      Draw2D.rect(Math.min(left, right), Math.min(top, bottom), Math.abs(width), Math.abs(height), color);
   }

   public static TextureSetup texture(Identifier id) {
      return texture(id, FilterMode.LINEAR);
   }

   public static TextureSetup texture(Identifier id, FilterMode filter) {
      AbstractTexture texture = MC.getTextureManager().getTexture(id);
      return TextureSetup.singleTexture(texture.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(filter));
   }

   public static void bindTexture(Identifier texture) {
      bindTexture(texture, FilterMode.LINEAR);
   }

   public static void bindTexture(Identifier texture, FilterMode filter) {
      wtf.moonlight.util.render.legacy.LegacyGL.texture(texture(texture, filter));
   }

   public static void bindHeadTexture(Identifier skin) {
      bindTexture(skin, FilterMode.NEAREST);
   }

   public static void bindTexture(int texture) {
  // EdMoonlight-TODO: 1.21 的 TextureSetup 需要 GpuTextureView，不能由旧裸 GL 纹理 id 还原。
      wtf.moonlight.util.render.legacy.LegacyTextures.bind(texture);
   }

   public static void color(double red, double green, double blue, double alpha) {
      wtf.moonlight.util.render.legacy.LegacyGL.color(clamp(red) << 16 | clamp(green) << 8 | clamp(blue) | clamp(alpha) << 24);
   }

   public static void color(int color) {
      wtf.moonlight.util.render.legacy.LegacyGL.color(color);
   }

   public static void color(int color, float alpha) {
      wtf.moonlight.util.render.legacy.LegacyGL.color(color & 0xFFFFFF | (Math.round(Math.max(0.0F, Math.min(255.0F, alpha))) & 0xFF) << 24);
   }

   public static void resetColor() {
      color(1.0, 1.0, 1.0, 1.0);
   }

   public static void setAlphaLimit(float limit) {
  // 1.21 的 alpha 剪裁由 RenderPipeline/着色器管理，Draw2D 始终按 ARGB 输出。
   }

   public static RenderTarget createFrameBuffer(RenderTarget framebuffer) {
      return createFrameBuffer(framebuffer, false);
   }

   public static boolean needsNewFramebuffer(RenderTarget framebuffer) {
      return framebuffer == null || framebuffer.width != MC.getWindow().getWidth() || framebuffer.height != MC.getWindow().getHeight();
   }

   public static RenderTarget createResizedFramebuffer(RenderTarget fb, boolean stencil) {
      if (fb != null) {
         fb.destroyBuffers();
      }
      return new TextureTarget("EdMoonlight framebuffer", MC.getWindow().getWidth(), MC.getWindow().getHeight(), stencil, com.mojang.blaze3d.GpuFormat.RGBA8_UNORM);
   }

   public static RenderTarget createFrameBuffer(RenderTarget framebuffer, boolean depth) {
      if (needsNewFramebuffer(framebuffer)) {
         if (framebuffer != null) {
            framebuffer.destroyBuffers();
         }
         return new TextureTarget("EdMoonlight framebuffer", MC.getWindow().getWidth(), MC.getWindow().getHeight(), depth, com.mojang.blaze3d.GpuFormat.RGBA8_UNORM);
      }
      return framebuffer;
   }

   public static void enableScissor(double x, double y, double width, double height) {
      Draw2D.pushClip((float)x, (float)y, (float)width, (float)height, 0.0F);
   }

   public static void disableScissor() {
      Draw2D.popClip();
   }

   public static void scissor(double x, double y, double width, double height) {
      enableScissor(x, y, width, height);
   }

   public static void drawImage(Identifier image, float x, float y, int width, int height) {
      Draw2D.texture(texture(image), x, y, width, height, -1);
   }

   public static void drawImage(Identifier image, double x, double y, double z, double width, double height, int color1, int color2, int color3, int color4) {
      bindTexture(image);
      drawImage(x, y, z, width, height, color1, color2, color3, color4);
   }

   public static void drawImage(double x, double y, double z, double width, double height, int color1, int color2, int color3, int color4) {
      drawImageBlended(x, y, z, width, height, color1, color2, color3, color4);
   }

  /**
  * 同 drawImage，但不查询/恢复混合开关（结束时混合保持开启）。
  * 连续画很多张时由调用方在循环外查一次 glIsEnabled 并自行恢复，免得每张一次同步 glGet。
  */
   public static void drawImageBlended(double x, double y, double z, double width, double height, int color1, int color2, int color3, int color4) {
      if (wtf.moonlight.util.render.legacy.LegacyGL.texture() != null) {
         Draw2D.texture(wtf.moonlight.util.render.legacy.LegacyGL.texture(), (float)x, (float)y, (float)width, (float)height, 0.0F, 0.0F, 1.0F, 0.99F, color1);
      }
   }

   public static void drawImage(Identifier resource, float x, float y, float x2, float y2, int c) {
      Draw2D.texture(texture(resource), x, y, x2 - x, y2 - y, c);
   }

   public static void drawImage(Identifier resource, float x, float y, float x2, float y2, int c, int c2, int c3, int c4) {
      Draw2D.texture(texture(resource), x, y, x2 - x, y2 - y, c);
   }

   public static void setColor(int color) {
      color(color);
   }

   public static void drawCircle(float x, float y, float start, float end, float radius, float width, boolean filled, int color) {
      if (start > end) {
         float endOffset = end;
         end = start;
         start = endOffset;
      }
      if (filled) {
         float[] xs = new float[Math.max(2, (int)(end - start) + 2)];
         float[] ys = new float[xs.length];
         xs[0] = x;
         ys[0] = y;
         int n = 1;
         for (float i = end; i >= start; i--) {
            xs[n] = x + Mth.cos((float)(i * Math.PI / 180.0)) * radius;
            ys[n] = y + Mth.sin((float)(i * Math.PI / 180.0)) * radius;
            n++;
         }
         Draw2D.polygon(xs, ys, color);
      } else {
         Draw2D.arc(x, y, radius, width, start + 90.0F, end + 90.0F, color);
      }
   }

   public static void drawArrow(float x, float y, float size, boolean rotate) {
      if (rotate) {
         Draw2D.triangle(x + size, y + size / 2.0F, x + size / 2.0F, y, x, y + size / 2.0F, wtf.moonlight.util.render.legacy.LegacyGL.color());
      } else {
         Draw2D.triangle(x, y, x + size / 2.0F, y + size / 2.0F, x + size, y, wtf.moonlight.util.render.legacy.LegacyGL.color());
      }
   }

   public static double deltaTime() {
      return MC.getFps() > 0 ? 1.0 / MC.getFps() : 1.0;
   }

   public static float animate(float end, float start, float multiple) {
      return (1.0F - Mth.clamp((float)(deltaTime() * multiple), 0.0F, 1.0F)) * end
         + Mth.clamp((float)(deltaTime() * multiple), 0.0F, 1.0F) * start;
   }

   public static boolean isBBInFrustum(LivingEntity entity) {
      return isBBInFrustum(entity.getBoundingBox());
   }

   public static boolean isBBInFrustum(AABB aabb) {
  // 26.2: the culling frustum of the last extracted frame lives in the camera render state
      Frustum frustum = MC.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.cullFrustum;
      if (frustum != null) {
         return frustum.isVisible(aabb);
      }
      return projectedBoxVisible(aabb);
   }

   private static boolean isInViewFrustum(AABB bb) {
      return isBBInFrustum(bb);
   }

   public static boolean isInViewFrustum(Entity entity) {
      return isInViewFrustum(entity.getBoundingBox());
   }

   public static void scaleStart(float x, float y, float scale) {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g != null) {
         g.pose().pushMatrix();
         g.pose().translate(x, y);
         g.pose().scale(scale, scale);
         g.pose().translate(-x, -y);
      }
   }

   public static void scaleEnd() {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g != null) {
         g.pose().popMatrix();
      }
   }

   public static void customRotatedObject2D(float oXpos, float oYpos, float oWidth, float oHeight, double rotate) {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g != null) {
         g.pose().translate(oXpos + oWidth / 2.0F, oYpos + oHeight / 2.0F);
         g.pose().rotate((float)Math.toRadians(rotate));
         g.pose().translate(-oXpos - oWidth / 2.0F, -oYpos - oHeight / 2.0F);
      }
   }

   public static void setupOrientationMatrix(double x, double y, double z) {
  // Draw3D 接收绝对世界坐标并自行减去相机位置。
   }

   public static void renderBlock(BlockPos blockPos, int color, boolean outline, boolean shade) {
      renderBox(blockPos.getX(), blockPos.getY(), blockPos.getZ(), 1.0, 1.0, 1.0, color, outline, shade);
   }

   public static void renderBox(int x, int y, int z, double x2, double y2, double z2, int color, boolean outline, boolean shade) {
      drawAxisAlignedBB(new AABB(x, y, z, x + x2, y + y2, z + z2), shade, outline, color);
   }

   public static void drawAxisAlignedBB(AABB axisAlignedBB, boolean outline, int color) {
      drawAxisAlignedBB(axisAlignedBB, outline, true, color);
   }

   public static void drawAxisAlignedBB(AABB axisAlignedBB, boolean filled, boolean outline, int color) {
      drawSelectionBoundingBox(axisAlignedBB, outline, filled, color);
   }

   public static void drawOutlineBoundingBox(AABB bb, Color color) {
      Draw3D.outlineBox(bb, 2.0F, color.getRGB());
   }

   public static void draw2D(Entity entity, float partialTicks, int color, float width) {
      Vec3 pos = entity.getPosition(partialTicks);
      AABB bb = new AABB(pos.x - 0.3, pos.y, pos.z - 0.3, pos.x + 0.3, pos.y + entity.getBbHeight(), pos.z + 0.3);
      Draw3D.outlineBox(bb, width, color);
   }

   public static void otherDrawBoundingBox(Entity entity, float x, float y, float z, double width, double height) {
      width *= 1.5;
      Vec3[] p = rotatedBox(entity, x, y, z, width, height);
      for (int i = 0; i < 4; i++) {
         Vec3 a = p[i];
         Vec3 b = p[(i + 1) & 3];
         Vec3 c = p[i + 4];
         Vec3 d = p[(i + 1 & 3) + 4];
         Draw3D.quad(a, c, d, b, wtf.moonlight.util.render.legacy.LegacyGL.color());
      }
      Draw3D.quad(p[4], p[5], p[6], p[7], wtf.moonlight.util.render.legacy.LegacyGL.color());
      Draw3D.quad(p[3], p[2], p[1], p[0], wtf.moonlight.util.render.legacy.LegacyGL.color());
   }

   public static void otherDrawOutlinedBoundingBox(Entity entity, float x, float y, float z, double width, double height) {
      width *= 1.5;
      Vec3[] p = rotatedBox(entity, x, y, z, width, height);
      for (int i = 0; i < 4; i++) {
         int j = (i + 1) & 3;
         Draw3D.line(p[i], p[j], 2.0F, wtf.moonlight.util.render.legacy.LegacyGL.color());
         Draw3D.line(p[i + 4], p[j + 4], 2.0F, wtf.moonlight.util.render.legacy.LegacyGL.color());
         Draw3D.line(p[i], p[i + 4], 2.0F, wtf.moonlight.util.render.legacy.LegacyGL.color());
      }
   }

   public static void drawFilledBoundingBox(AABB bb, Color color) {
      Draw3D.filledBox(bb, color.getRGB());
   }

   public static void drawSelectionBoundingBox(AABB bb, boolean outline, boolean filled, int color) {
      if (outline) {
         Draw3D.outlineBox(bb, 2.0F, color);
      }
      if (filled) {
         Draw3D.filledBox(bb, color);
      }
   }

   public static void drawRoundedRect(float x, float y, float width, float height, float edgeRadius, int color, float borderWidth, int borderColor) {
      if (color == 16777215) {
         color = Color.WHITE.getRGB();
      }
      if (borderColor == 16777215) {
         borderColor = Color.WHITE.getRGB();
      }
      edgeRadius = Math.max(0.0F, Math.min(edgeRadius, Math.min(width / 2.0F, height / 2.0F)));
      Draw2D.round(x, y, width, height, edgeRadius, color);
      if (borderWidth > 0.0F) {
         Draw2D.roundOutline(x, y, width, height, edgeRadius, borderWidth, borderColor);
      }
   }

   public static void enableRender2D() {
  // Draw2D 自动管理 2D 管线状态。
   }

   public static void disableRender2D() {
      resetColor();
   }

   public static void drawRoundedRect(float x, float y, float width, float height, float radius, int color) {
  // 1.8 drew this one at scale(0.5) with x/y doubled but the radius not: the radius is in half units
      Draw2D.round(x, y, width, height, Math.min(radius / 2.0F, Math.min(width, height) / 2.0F), color);
   }

   public static void renderPlayer2D(LivingEntity abstractClientPlayer, float x, float y, float size, float radius, int color) {
      if (abstractClientPlayer instanceof AbstractClientPlayer player) {
         drawHead(player.getSkin().body().texturePath(), x, y, size, size, radius, color, false);
         if (player.isModelPartShown(PlayerModelPart.HAT)) {
            drawHead(player.getSkin().body().texturePath(), x, y, size, size, radius, color, true);
         }
      }
   }

   public static void drawHead(Identifier skin, float x, float y, float size, float radius, float alpha) {
      drawHead(skin, x, y, size, radius, ColorUtil.applyOpacity(-1, alpha));
   }

   public static void drawHead(PlayerSkin skin, float x, float y, float size, float radius, float alpha) {
      drawHead(skin.body().texturePath(), x, y, size, radius, alpha);
   }

   public static void drawHead(Identifier skin, float x, float y, float width, float height, float radius, int color, boolean hatLayer) {
      TextureSetup texture = texture(skin, FilterMode.NEAREST);
      float u0 = (hatLayer ? 40.0F : 8.0F) / 64.0F;
      Draw2D.textureRound(texture, x, y, width, height, u0, 8.0F / 64.0F, u0 + 8.0F / 64.0F, 16.0F / 64.0F, radius, color);
   }

   public static void drawHead(Identifier skin, float x, float y, float size, float radius, int color) {
      drawHead(skin, x, y, size, size, radius, color, false);
      drawHead(skin, x, y, size, size, radius, color, true);
   }

   public static void drawBoundTexture(float x, float y, float w, float h, float u0, float v0, float u1, float v1, float radius, int color) {
      if (wtf.moonlight.util.render.legacy.LegacyGL.texture() != null) {
         Draw2D.textureRound(wtf.moonlight.util.render.legacy.LegacyGL.texture(), x, y, w, h, u0, v0, u1, v1, radius, multiply(wtf.moonlight.util.render.legacy.LegacyGL.color(), color));
      }
   }

   public static void renderItemStack(ItemStack stack, double x, double y, float scale) {
      renderItemStack(stack, x, y, scale, false);
   }

   public static void renderItemStack(ItemStack stack, double x, double y, float scale, boolean enchantedText) {
      renderItemStack(stack, x, y, scale, enchantedText, scale);
   }

   public static void renderItemStack(ItemStack stack, double x, double y, float scale, boolean enchantedText, float textScale) {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g == null) {
         return;
      }
      g.pose().pushMatrix();
      g.pose().translate((float)x, (float)y);
      g.pose().scale(scale, scale);
      g.item(stack, 0, 0);
      if (enchantedText) {
         renderEnchantText(stack, 0.0, 0.0, textScale);
      }
      g.pose().popMatrix();
   }

   public static void renderItemStack(Player target, float x, float y, float scale, boolean enchantedText, float textScale, boolean bg, boolean info) {
      List<ItemStack> items = new ArrayList<>();
      if (!target.getMainHandItem().isEmpty()) {
         items.add(target.getMainHandItem());
      }
      EquipmentSlot[] armor = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
      for (EquipmentSlot slot : armor) {
         ItemStack stack = target.getItemBySlot(slot);
         if (!stack.isEmpty()) {
            items.add(stack);
         }
      }
      float i = x;
      for (ItemStack stack : items) {
         if (bg) {
            drawRect(i, y, 16.0F * scale, 16.0F * scale, new Color(0, 0, 0, 150).getRGB());
         }
         if (info) {
            int damage = stack.getMaxDamage() - stack.getDamageValue();
            Fonts.interRegular.get(8.0F * scale).drawCenteredStringWithShadow(damage + "", i + 16.0F * scale / 2.0F, (y + 16.0F + 2.0F) * scale, -1);
         }
         renderItemStack(stack, i, y, scale, enchantedText, textScale);
         i += 16.0F;
      }
   }

   public static void renderItemStack(Player target, float x, float y, float scale, boolean bg, boolean info) {
      renderItemStack(target, x, y, scale, false, 0.0F, bg, info);
   }

   public static void renderItemStack(Player target, float x, float y, float scale, float textScale) {
      renderItemStack(target, x, y, scale, true, textScale, false, false);
   }

   public static void renderItemStack(Player target, float x, float y, float scale) {
      renderItemStack(target, x, y, scale, scale);
   }

   public static void renderEnchantText(ItemStack stack, double x, double y, float scale) {
      double height = y;
      if (stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE) != null) {
         int protectionLevel = enchantLevel(stack, Enchantments.PROTECTION);
         int unBreakingLevel2 = enchantLevel(stack, Enchantments.UNBREAKING);
         int thornLevel = enchantLevel(stack, Enchantments.THORNS);
         if (protectionLevel > 0) {
            drawEnchantTag("P" + getColor(protectionLevel) + protectionLevel, x, y, scale);
            height = y + 8.0F * scale;
         }
         if (unBreakingLevel2 > 0) {
            drawEnchantTag("U" + getColor(unBreakingLevel2) + unBreakingLevel2, x, height, scale);
            height += 8.0F * scale;
         }
         if (thornLevel > 0) {
            drawEnchantTag("T" + getColor(thornLevel) + thornLevel, x, height, scale);
            height += 8.0F * scale;
         }
      }
      if (stack.getItem() instanceof BowItem) {
         int powerLevel = enchantLevel(stack, Enchantments.POWER);
         int punchLevel = enchantLevel(stack, Enchantments.PUNCH);
         int flameLevel = enchantLevel(stack, Enchantments.FLAME);
         int unBreakingLevel = enchantLevel(stack, Enchantments.UNBREAKING);
         if (powerLevel > 0) {
            drawEnchantTag("Pow" + getColor(powerLevel) + powerLevel, x, height, scale);
            height += 8.0F * scale;
         }
         if (punchLevel > 0) {
            drawEnchantTag("Pun" + getColor(punchLevel) + punchLevel, x, height, scale);
            height += 8.0F * scale;
         }
         if (flameLevel > 0) {
            drawEnchantTag("F" + getColor(flameLevel) + flameLevel, x, height, scale);
            height += 8.0F * scale;
         }
         if (unBreakingLevel > 0) {
            drawEnchantTag("U" + getColor(unBreakingLevel) + unBreakingLevel, x, height, scale);
            height += 8.0F * scale;
         }
      }
      if (stack.has(net.minecraft.core.component.DataComponents.WEAPON)) {
         int sharpnessLevel = enchantLevel(stack, Enchantments.SHARPNESS);
         int knockBackLevel = enchantLevel(stack, Enchantments.KNOCKBACK);
         int fireAspectLevel = enchantLevel(stack, Enchantments.FIRE_ASPECT);
         int unBreakingLevelx = enchantLevel(stack, Enchantments.UNBREAKING);
         if (sharpnessLevel > 0) {
            drawEnchantTag("S" + getColor(sharpnessLevel) + sharpnessLevel, x, height, scale);
            height += 8.0F * scale;
         }
         if (knockBackLevel > 0) {
            drawEnchantTag("K" + getColor(knockBackLevel) + knockBackLevel, x, height, scale);
            height += 8.0F * scale;
         }
         if (fireAspectLevel > 0) {
            drawEnchantTag("F" + getColor(fireAspectLevel) + fireAspectLevel, x, height, scale);
            height += 8.0F * scale;
         }
         if (unBreakingLevelx > 0) {
            drawEnchantTag("U" + getColor(unBreakingLevelx) + unBreakingLevelx, x, height, scale);
         }
      }
      if (stack.getRarity() == Rarity.EPIC) {
         GuiGraphicsExtractor g = RenderContext.graphics();
         if (g != null) {
            g.pose().pushMatrix();
            g.pose().translate((float)x, (float)y);
            g.pose().scale(scale, scale);
            drawOutlinedText(g, "God", (float)x, (float)height, new Color(255, 255, 0).getRGB(), new Color(100, 100, 0, 140).getRGB());
            g.pose().popMatrix();
         }
      }
   }

   private static void drawEnchantTag(String text, double x, double y, float scale) {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g != null) {
         g.pose().pushMatrix();
         g.pose().translate((float)x, (float)y);
         g.pose().scale(scale, scale);
         drawOutlinedText(g, text, 0.0F, 0.0F, -1, new Color(0, 0, 0, 140).getRGB());
         g.pose().popMatrix();
      }
   }

   private static String getColor(int n) {
      if (n != 1) {
         if (n == 2) return "§a";
         if (n == 3) return "§3";
         if (n == 4) return "§4";
         if (n >= 5) return "§e";
      }
      return "§f";
   }

   public static String stripColor(String input) {
      return COLOR_PATTERN.matcher(input).replaceAll("");
   }

   public static void drawExhiRect(float x, float y, float x2, float y2, float alpha) {
      x2 = x + x2;
      y2 = y + y2;
      drawRect(x - 3.5F, y - 3.5F, x2 - x + 7.0F, y2 - y + 7.0F, new Color(0.0F, 0.0F, 0.0F, alpha).getRGB());
      drawRect(x - 3.0F, y - 3.0F, x2 - x + 6.0F, y2 - y + 6.0F, new Color(0.19607843F, 0.19607843F, 0.19607843F, alpha).getRGB());
      drawRect(x - 2.5F, y - 2.5F, x2 - x + 5.0F, y2 - y + 5.0F, new Color(0.101960786F, 0.101960786F, 0.101960786F, alpha).getRGB());
      drawRect(x - 0.5F, y - 0.5F, x2 - x + 1.0F, y2 - y + 1.0F, new Color(0.19607843F, 0.19607843F, 0.19607843F, alpha).getRGB());
      drawRect(x, y, x2 - x, y2 - y, new Color(0.07058824F, 0.07058824F, 0.07058824F, alpha).getRGB());
   }

   public static void drawGradientRect2(double left, double top, double right, double bottom, boolean sideways, int startColor, int endColor) {
      if (sideways) {
         Draw2D.gradientHorizontal((float)left, (float)top, (float)(right - left), (float)(bottom - top), startColor, endColor);
      } else {
         Draw2D.gradientVertical((float)left, (float)top, (float)(right - left), (float)(bottom - top), startColor, endColor);
      }
   }

   public static void drawGradientRect(double left, double top, double right, double bottom, boolean sideways, int startColor, int endColor) {
      drawGradientRect2(left, top, left + right, top + bottom, sideways, startColor, endColor);
   }

   public static void drawBorder(float x, float y, float width, float height, float outlineThickness, int outlineColor) {
      float cornerValue = (float)(outlineThickness * 0.19);
      Draw2D.line(x, y - cornerValue, x, y + height + cornerValue, outlineThickness, outlineColor);
      Draw2D.line(x + width, y + height + cornerValue, x + width, y - cornerValue, outlineThickness, outlineColor);
      Draw2D.line(x, y, x + width, y, outlineThickness, outlineColor);
      Draw2D.line(x, y + height, x + width, y + height, outlineThickness, outlineColor);
   }

   public static void drawBorderedRect(float x, float y, float width, float height, float outlineThickness, int rectColor, int outlineColor) {
      drawRect(x, y, width, height, rectColor);
      drawBorder(x, y, width, height, outlineThickness, outlineColor);
   }

   public static void drawEntityOnScreen(float yaw, float pitch, LivingEntity entityLivingBase) {
      extractHudEntity(-50, -100, 50, 0, 50, yaw * 2.0F, pitch * 2.0F, entityLivingBase);
   }

   public static void drawEntityOnScreen(float posX, float posY, float scale, LivingEntity ent) {
      extractHudEntity(posX - scale, posY - scale * 2.0F, posX + scale, posY, scale, posX, posY - scale, ent);
   }

   private static void extractHudEntity(float x0, float y0, float x1, float y1, float size,
                                        float mouseX, float mouseY, LivingEntity entity) {
      GuiGraphicsExtractor graphics = RenderContext.graphics();
      if (graphics == null || entity == null) return;
  // Entity picture-in-picture states use absolute GUI coordinates and do not capture graphics.pose().
  // Apply the caller's HUD position and scale before submitting the preview, including opening animations.
      var pose = graphics.pose();
      float ax = pose.m00() * x0 + pose.m10() * y0 + pose.m20();
      float ay = pose.m01() * x0 + pose.m11() * y0 + pose.m21();
      float bx = pose.m00() * x1 + pose.m10() * y0 + pose.m20();
      float by = pose.m01() * x1 + pose.m11() * y0 + pose.m21();
      float cx = pose.m00() * x0 + pose.m10() * y1 + pose.m20();
      float cy = pose.m01() * x0 + pose.m11() * y1 + pose.m21();
      float dx = pose.m00() * x1 + pose.m10() * y1 + pose.m20();
      float dy = pose.m01() * x1 + pose.m11() * y1 + pose.m21();
      int left = Math.round(Math.min(Math.min(ax, bx), Math.min(cx, dx)));
      int top = Math.round(Math.min(Math.min(ay, by), Math.min(cy, dy)));
      int right = Math.round(Math.max(Math.max(ax, bx), Math.max(cx, dx)));
      int bottom = Math.round(Math.max(Math.max(ay, by), Math.max(cy, dy)));
      float previewScale = size * (float)Math.sqrt(Math.abs(pose.determinant()));
      if (!Float.isFinite(previewScale) || previewScale < 0.5F || right <= left || bottom <= top) return;
  // Keep the same look direction when the widget is resized or moved.
      float lookX = (left + right) / 2.0F - ((x0 + x1) / 2.0F - mouseX);
      float lookY = (top + bottom) / 2.0F - ((y0 + y1) / 2.0F - mouseY);
      InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, left, top, right, bottom,
         Math.max(1, Math.round(previewScale)), 0.0625F, lookX, lookY, entity);
   }

   public static void drawElipse(float x, float y, float rx, float ry, float start, float end, float radius, int color, int stage1) {
      if (start > end) {
         float endOffset = end;
         end = start;
         start = endOffset;
      }
      float previousX = 0.0F;
      float previousY = 0.0F;
      boolean first = true;
      for (float i = start; i <= end; i += 2.0F) {
         float cos = (float)Math.cos(i * Math.PI / 180.0) * (radius / ry);
         float sin = (float)Math.sin(i * Math.PI / 180.0) * (radius / rx);
         if (!first) {
            Draw2D.line(previousX, previousY, x + cos, y + sin, 2.0F, color);
         }
         previousX = x + cos;
         previousY = y + sin;
         first = false;
      }
      if (stage1 != -1) {
         float cos = (float)Math.cos((start - 15.0F) * Math.PI / 180.0) * (radius / ry);
         float sin = (float)Math.sin((start - 15.0F) * Math.PI / 180.0) * (radius / rx);
         switch (stage1) {
            case 0 -> Fonts.interBold.get(15.0F).drawCenteredString("W", x + cos, y + sin, -1);
            case 1 -> Fonts.interBold.get(15.0F).drawCenteredString("N", x + cos, y + sin, -1);
            case 2 -> Fonts.interBold.get(15.0F).drawCenteredString("E", x + cos, y + sin, -1);
            case 3 -> Fonts.interBold.get(15.0F).drawCenteredString("S", x + cos, y + sin, -1);
         }
      }
   }

   public static void drawEllipsCompass(int yaw, float x, float y, float x2, float y2, float radius, int color, boolean dir) {
      if (dir) {
         drawElipse(x, y, x2, y2, 15 + yaw, 75 + yaw, radius, color, 0);
         drawElipse(x, y, x2, y2, 105 + yaw, 165 + yaw, radius, color, 1);
         drawElipse(x, y, x2, y2, 195 + yaw, 255 + yaw, radius, color, 2);
         drawElipse(x, y, x2, y2, 285 + yaw, 345 + yaw, radius, color, 3);
      } else {
         drawElipse(x, y, x2, y2, 15 + yaw, 75 + yaw, radius, color, -1);
         drawElipse(x, y, x2, y2, 105 + yaw, 165 + yaw, radius, color, -1);
         drawElipse(x, y, x2, y2, 195 + yaw, 255 + yaw, radius, color, -1);
         drawElipse(x, y, x2, y2, 285 + yaw, 345 + yaw, radius, color, -1);
      }
   }

   public static void drawTracerPointer(float x, float y, float size, float tracerWidth, int color) {
      Draw2D.triangle(x, y, x - size * tracerWidth, y + size, x, y + size - 3.63F, color);
      Draw2D.triangle(x, y, x, y + size - 3.63F, x + size * tracerWidth, y + size, ColorUtil.darker(color, 0.8F));
      Draw2D.triangle(x - size * tracerWidth, y + size, x + size * tracerWidth, y + size, x, y + size - 3.63F, ColorUtil.darker(color, 0.6F));
   }

   public static void drawGradientCircle(float x, float y, float start, float end, float radius, int color1, int color2) {
      float previousX = 0.0F;
      float previousY = 0.0F;
      int previousColor = color1;
      boolean first = true;
      for (float i = end; i >= start; i -= 4.0F) {
         int c = ColorUtil.getGradientOffset(new Color(color1), new Color(color2),
            Math.abs(System.currentTimeMillis() / 360.0 + i * 34.0F / 360.0F * 56.0F / 100.0F) / 10.0).getRGB();
         float px = (float)(x + Math.cos(i * Math.PI / 180.0) * (radius * 1.001F));
         float py = (float)(y + Math.sin(i * Math.PI / 180.0) * (radius * 1.001F));
         if (!first) {
            Draw2D.line(previousX, previousY, px, py, 3.0F, previousColor, c);
         }
         previousX = px;
         previousY = py;
         previousColor = c;
         first = false;
      }
   }

   public static void drawFilledCircleNoGL(float x, float y, double r, int c, int quality) {
      int steps = Math.max(1, 360 / quality);
      float[] xs = new float[steps + 1];
      float[] ys = new float[steps + 1];
      xs[0] = x;
      ys[0] = y;
      for (int i = 0; i < steps; i++) {
         xs[i + 1] = x + (float)(Math.sin(i * quality * Math.PI / 180.0) * r);
         ys[i + 1] = y + (float)(Math.cos(i * quality * Math.PI / 180.0) * r);
      }
      Draw2D.polygon(xs, ys, c);
   }

   public static void glDrawTriangle(double x, double y, double x1, double y1, double x2, double y2, int colour) {
      Draw2D.triangle((float)x, (float)y, (float)x1, (float)y1, (float)x2, (float)y2, colour);
   }

   public static void drawGoodCircle(double x, double y, float radius, int color) {
      Draw2D.circle((float)x, (float)y, radius * MC.getWindow().getGuiScale(), color);
   }

   public static void renderBreadCrumbs(Iterable<Vec3> vec3s) {
      int i = 0;
      try {
         for (Vec3 v : vec3s) {
            i++;
            boolean draw = true;
            double distanceFromPlayer = MC.player == null ? 0.0 : MC.player.position().distanceTo(new Vec3(v.x, v.y - 1.0, v.z));
            int quality = Math.min(350, (int)(distanceFromPlayer * 4.0 + 10.0));
            if (i % 10 != 0 && distanceFromPlayer > 25.0) draw = false;
            if (i % 3 == 0 && distanceFromPlayer > 15.0) draw = false;
            if (draw) {
               Color c = new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(0));
               billboardCircle(v, 0.028, c.getRGB(), quality);
               if (distanceFromPlayer < 4.0) {
                  billboardCircle(v, 0.056, new Color(c.getRed(), c.getGreen(), c.getBlue(), 50).getRGB(), quality);
               }
               if (distanceFromPlayer < 20.0) {
                  billboardCircle(v, 0.092, new Color(c.getRed(), c.getGreen(), c.getBlue(), 30).getRGB(), quality);
               }
            }
         }
      } catch (ConcurrentModificationException ignored) {
      }
   }

   public static void drawHorizontalGradientSideways(double x, double y, double width, double height, int leftColor, int rightColor) {
      drawGradientRect(x, y, width, height, true, leftColor, rightColor);
   }

   public static void drawVerticalGradientSideways(double x, double y, double width, double height, int topColor, int bottomColor) {
      drawGradientRect(x, y, width, height, false, topColor, bottomColor);
   }

   private static int clamp(double value) {
      return Math.round((float)Math.max(0.0, Math.min(1.0, value)) * 255.0F);
   }

   private static int rgba(float r, float g, float b, float a) {
      return clamp(a) << 24 | clamp(r) << 16 | clamp(g) << 8 | clamp(b);
   }

   private static int multiply(int a, int b) {
      return ((a >>> 24) * (b >>> 24) / 255) << 24 | ((a >> 16 & 0xFF) * (b >> 16 & 0xFF) / 255) << 16
         | ((a >> 8 & 0xFF) * (b >> 8 & 0xFF) / 255) << 8 | (a & 0xFF) * (b & 0xFF) / 255;
   }

   private static Vec3[] rotatedBox(Entity entity, float x, float y, float z, double width, double height) {
      Vec3 camera = Draw3D.cameraPos();
      Vec3[] result = new Vec3[8];
      float[] angles = {45.0F, 135.0F, 225.0F, 315.0F};
      for (int i = 0; i < 4; i++) {
         float yaw = Mth.wrapDegrees(entity.getYHeadRot()) + angles[i];
         if (yaw < 0.0F) yaw = 360.0F - Math.abs(yaw);
         double angle = Math.toRadians(-yaw);
         double px = Math.sin(angle) * width + x + camera.x;
         double pz = Math.cos(angle) * width + z + camera.z;
         result[i] = new Vec3(px, y + camera.y, pz);
         result[i + 4] = new Vec3(px, y + height + camera.y, pz);
      }
      return result;
   }

   private static boolean projectedBoxVisible(AABB box) {
      int width = MC.getWindow().getWidth() / MC.getWindow().getGuiScale();
      int height = MC.getWindow().getHeight() / MC.getWindow().getGuiScale();
      for (int i = 0; i < 8; i++) {
         float[] p = Projection.project2D((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ);
         if (p != null && p[0] >= 0.0F && p[0] <= width && p[1] >= 0.0F && p[1] <= height) {
            return true;
         }
      }
      Vec3 camera = Projection.cameraPos();
      return box.contains(camera);
   }

   private static int enchantLevel(ItemStack stack, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> enchantment) {
      if (MC.level == null) return 0;
      return EnchantmentHelper.getItemEnchantmentLevel(MC.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), stack);
   }

   private static void drawOutlinedText(GuiGraphicsExtractor g, String text, float x, float y, int color, int outline) {
      g.text(MC.font, text, Math.round(x - 0.5F), Math.round(y), outline, false);
      g.text(MC.font, text, Math.round(x + 0.5F), Math.round(y), outline, false);
      g.text(MC.font, text, Math.round(x), Math.round(y - 0.5F), outline, false);
      g.text(MC.font, text, Math.round(x), Math.round(y + 0.5F), outline, false);
      g.text(MC.font, text, Math.round(x), Math.round(y), color, false);
   }

   private static void billboardCircle(Vec3 center, double radius, int color, int quality) {
      int segments = Math.max(3, 360 / Math.max(1, quality));
      Quaternionf rotation = MC.gameRenderer.mainCamera().rotation();
      Vector3f right = rotation.transform(new Vector3f(1.0F, 0.0F, 0.0F));
      Vector3f up = rotation.transform(new Vector3f(0.0F, 1.0F, 0.0F));
      Vec3 previous = null;
      Vec3 first = null;
      for (int i = 0; i <= segments; i++) {
         double angle = Math.PI * 2.0 * i / segments;
         double c = Math.cos(angle) * radius;
         double s = Math.sin(angle) * radius;
         Vec3 point = center.add(right.x * c + up.x * s, right.y * c + up.y * s, right.z * c + up.z * s);
         if (i == 0) first = point;
         if (previous != null) Draw3D.quad(center, previous, point, center, color);
         previous = point;
      }
   }

  /** 1.8 FontRenderer.drawString(text, x, y, color, shadow) with the vanilla font, at float coordinates. Returns the end x like 1.8. */
   public static int drawVanillaString(net.minecraft.client.gui.Font font, String text, float x, float y, int color, boolean shadow) {
      net.minecraft.client.gui.GuiGraphicsExtractor g = wtf.moonlight.util.render.engine.RenderContext.graphics();
      if (g == null || text == null) {
         return (int) x;
      }
  // 1.8: alpha 0 counted as opaque
      if ((color & 0xFC000000) == 0) {
         color |= 0xFF000000;
      }
      g.pose().pushMatrix();
      g.pose().translate(x, y);
      g.text(font, text, 0, 0, color, shadow);
      g.pose().popMatrix();
      return (int) x + font.width(text) + (shadow ? 1 : 0);
   }

   public static int drawVanillaString(net.minecraft.client.gui.Font font, net.minecraft.network.chat.Component text, float x, float y, int color, boolean shadow) {
      return drawVanillaString(font, text.getString(), x, y, color, shadow);
   }

   public static int drawVanillaShadow(net.minecraft.client.gui.Font font, net.minecraft.network.chat.Component text, float x, float y, int color) {
      return drawVanillaString(font, text, x, y, color, true);
   }

   public static int drawVanillaShadow(net.minecraft.client.gui.Font font, String text, float x, float y, int color) {
      return drawVanillaString(font, text, x, y, color, true);
   }

   public static int drawVanillaString(net.minecraft.client.gui.Font font, String text, float x, float y, int color) {
      return drawVanillaString(font, text, x, y, color, false);
   }

  /** 1.8 {@code IChatComponent.getFormattedText()}: the component as a §-coded string for the client font. */
   public static String legacyText(net.minecraft.network.chat.Component component) {
      if (component == null) {
         return "";
      }
      StringBuilder out = new StringBuilder();
      component.visit((style, text) -> {
         out.append("§r");
         net.minecraft.network.chat.TextColor color = style.getColor();
         if (color != null) {
            net.minecraft.ChatFormatting nearest = nearestFormatting(color.getValue());
            out.append(nearest);
         }
         if (style.isBold()) out.append("§l");
         if (style.isItalic()) out.append("§o");
         if (style.isUnderlined()) out.append("§n");
         if (style.isStrikethrough()) out.append("§m");
         if (style.isObfuscated()) out.append("§k");
         out.append(text);
         return java.util.Optional.empty();
      }, net.minecraft.network.chat.Style.EMPTY);
      return out.toString();
   }

   private static net.minecraft.ChatFormatting nearestFormatting(int rgb) {
      net.minecraft.ChatFormatting best = net.minecraft.ChatFormatting.WHITE;
      long bestDist = Long.MAX_VALUE;
      for (net.minecraft.ChatFormatting f : net.minecraft.ChatFormatting.values()) {
         net.minecraft.network.chat.TextColor tc = net.minecraft.network.chat.TextColor.fromLegacyFormat(f);
         if (tc == null) continue;
         int c = tc.getValue();
         long dr = ((c >> 16) & 255) - ((rgb >> 16) & 255), dg = ((c >> 8) & 255) - ((rgb >> 8) & 255), db = (c & 255) - (rgb & 255);
         long d = dr * dr + dg * dg + db * db;
         if (d < bestDist) {
            bestDist = d;
            best = f;
         }
      }
      return best;
   }

  /**
  * 1.8 {@code GuiInventory.drawEntityOnScreen(posX, posY, scale, mouseX, mouseY, entity)}: entity standing on (posX, posY),
  * looking towards the offset (mouseX, mouseY) relative to it. 1.21 renders into a box and derives the look from a mouse position.
  */
   public static void drawEntityOnScreen(float posX, float posY, float scale, float mouseX, float mouseY, net.minecraft.world.entity.LivingEntity entity) {
      int s = Math.max(1, Math.round(scale));
      int x1 = Math.round(posX - s), x2 = Math.round(posX + s);
      int y1 = Math.round(posY - s * 2.2F), y2 = Math.round(posY + s * 0.1F);
      float cx = (x1 + x2) / 2.0F, cy = (y1 + y2) / 2.0F;
      extractHudEntity(x1, y1, x2, y2, s, cx - mouseX, cy - mouseY, entity);
   }
}
