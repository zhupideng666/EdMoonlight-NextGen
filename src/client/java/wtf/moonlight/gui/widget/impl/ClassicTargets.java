// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget.impl;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;

import java.awt.Color;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
// EdMoonlight-PORT: 1.8 import net.minecraft.client.gui.Font
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.RenderHelper;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.StencilUtil;

/**
 * Classic的 9 种 TargetHUD 样式，按同样的绘制顺序实现绘制。
 * 字体 arialN = Classic 的 express/font/font.ttf（Fonts.classic）；HUD.color(1)/color(6) → Interface color(0)/color(90)。
 * 原版每个实体身上的 animatedHealthBar 字段改为这里的 Map。
 */
final class ClassicTargets implements InstanceAccess {
   static final String[] MODES = {
      "Neon (Classic)",
      "Novoline (Classic)",
      "Exhibition (Classic)",
      "ThunderHack (Classic)",
      "Brisk (Classic)",
      "Sils (Classic)",
      "WTFNovo (Classic)",
      "Exire (Classic)",
      "Moon (Classic)"
   };
   private static final Identifier THUD = wtf.moonlight.Client.id("texture/classic/thud.png");
   private static final DecimalFormat DF_1 = new DecimalFormat("0.0");
   private static final Map<Player, float[]> bars = new HashMap<>();
   private static final Map<Player, long[]> barTimes = new HashMap<>();
   private static final Map<Player, Float> wtfNovoBars = new HashMap<>();
   private static final List<Particle> neonParticles = new ArrayList<>();
   private static final List<Particle> thParticles = new ArrayList<>();
   private static boolean neonSent;
   private static boolean thSent;

   private ClassicTargets() {
   }

   static boolean is(String mode) {
      return ModeNames.hasTag(mode, ModeNames.TAG_CLASSIC);
   }

   static void cleanup(Set<Player> active) {
      bars.keySet().removeIf(p -> !active.contains(p));
      barTimes.keySet().removeIf(p -> !active.contains(p));
      wtfNovoBars.keySet().removeIf(p -> !active.contains(p));
   }

   private static wtf.moonlight.gui.font.FontRenderer arial(float size) {
      return Fonts.classic.get(size);
   }

   private static float moonMaxHel(Player t) {
      return t.getMaxHealth() < 20.0F ? t.getMaxHealth() : 20.0F;
   }

   static float width(String mode, Player t) {
      String name = t.getName().getString();
      return switch (mode) {
         case "Neon (Classic)" -> Math.max(128, arial(20.0F).getStringWidth("Name: " + name) + 60);
         case "Novoline (Classic)" -> Math.max(120, mc.font.width(name) + 50);
         case "Exhibition (Classic)" -> arial(18.0F).getStringWidth(name) > 70.0F ? 125.0F + arial(18.0F).getStringWidth(name) - 70.0F : 125.0F;
         case "ThunderHack (Classic)" -> 150.0F;
         case "Brisk (Classic)" -> 70.0F + mc.font.width(name);
         case "Sils (Classic)" -> Math.max(120.0F, arial(18.0F).getStringWidth(name) + 100.0F);
         case "WTFNovo (Classic)" -> Math.max(120, arial(18.0F).getStringWidth(name) + 15);
         case "Exire (Classic)" -> Math.max(70.0F, arial(18.0F).getStringWidth(name) + 64.0F);
         case "Moon (Classic)" -> Math.max(39.0F + moonMaxHel(t) * 3.0F, (float)(39 + arial(18.0F).getStringWidth(name)));
         default -> 0.0F;
      };
   }

   static float height(String mode) {
      return switch (mode) {
         case "Neon (Classic)" -> 50.0F;
         case "Novoline (Classic)" -> 36.0F;
         case "Exhibition (Classic)" -> 45.0F;
         case "ThunderHack (Classic)" -> 50.0F;
         case "Brisk (Classic)" -> 40.0F;
         case "Sils (Classic)" -> 45.0F;
         case "WTFNovo (Classic)" -> 38.0F;
         case "Exire (Classic)" -> 32.0F;
         case "Moon (Classic)" -> 36.0F;
         default -> 0.0F;
      };
   }

  /** AnimationUtil.animate：Classic 的 deltaTime 恒为 500，等价于每帧 value += (target - value) * speed * 0.35，这里按 60fps 换算成与帧率无关。 */
   private static float animate(Player t, float target, float speed) {
      float[] v = bars.computeIfAbsent(t, k -> new float[]{target});
      long[] last = barTimes.computeIfAbsent(t, k -> new long[]{System.currentTimeMillis()});
      long now = System.currentTimeMillis();
      float frames = Math.min(now - last[0], 250L) / 16.667F;
      last[0] = now;
      float k = 1.0F - (float)Math.pow(1.0F - Math.min(0.95F, speed * 0.35F), frames);
      float out = v[0] + (target - v[0]) * k;
      if (Math.abs(target - out) < 0.05F) {
         out = target;
      }

      v[0] = out;
      return out;
   }

   static void render(String mode, float x, float y, Player target, boolean blur, Interface setting) {
      Color firstColor = new Color(setting.color(0));
      Color secondColor = new Color(setting.color(90));
      Color mainColor = new Color(setting.color(0));
      GlStateManager.pushMatrix();
      switch (mode) {
         case "Neon (Classic)" -> neon(x, y, 1.0F, target, blur, firstColor, secondColor, mainColor);
         case "Novoline (Classic)" -> novoline(x, y, 1.0F, target, blur, firstColor, secondColor);
         case "Exhibition (Classic)" -> exhibition(x, y, target, blur);
         case "ThunderHack (Classic)" -> thunderHack(x, y, target, blur, mainColor);
         case "Brisk (Classic)" -> brisk(x, y, target, blur, firstColor, secondColor);
         case "Sils (Classic)" -> sils(x, y, target, blur, firstColor, secondColor);
         case "WTFNovo (Classic)" -> wtfNovo(x, y, 1.0F, target, blur);
         case "Exire (Classic)" -> exire(x, y, 1.0F, target, blur, firstColor, secondColor);
         case "Moon (Classic)" -> moon(x, y, target, blur, mainColor);
      }

      GlStateManager.popMatrix();
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static void neon(float x, float y, float alpha, Player target, boolean blur, Color firstColor, Color secondColor, Color mainColor) {
      float width = width("Neon (Classic)", target);
      if (blur) {
         Gui.drawRect2(x, y, width, 50.0, new Color(0, 0, 0).getRGB());
         Gui.drawRect2(x, y, width, 1.0, mainColor.getRGB());
         return;
      }

      Gui.drawRect2(x, y, width, 50.0, new Color(19, 19, 19, 180).getRGB());
      hGradient(x, y, width, 1.0, firstColor.getRGB(), secondColor.getRGB());
      int textColor = -1;
      Gui.drawRect2(x, y, width, 50.0, new Color(0, 0, 0, (int)(110.0F * alpha)).getRGB());
      int scaleOffset = (int)(target.hurtTime * 0.35F);
      float healthPercent = TargetHealth.ratio(TargetHealth.health(target) + TargetHealth.absorption(target), TargetHealth.max(target) + TargetHealth.absorption(target));
      float var = (width - 28.0F) * healthPercent;
      float bar = animate(target, var, 0.1F);
      hGradient(x + 5.0F, y + 40.0F, bar, 5.0, firstColor.getRGB(), secondColor.getRGB());
      renderParticles(neonParticles, x, y);
      GlStateManager.pushMatrix();
      drawBigHead(x + 5.0F + scaleOffset / 2.0F, y + 5.0F + scaleOffset / 2.0F, 30 - scaleOffset, 30 - scaleOffset, target);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.popMatrix();
      double healthNum = round(TargetHealth.health(target) + target.getAbsorptionAmount(), 1);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      arial(18.0F).drawString(String.valueOf(healthNum), x + bar + 8.0F, y + 38.0F, textColor);
      arial(20.0F).drawString("Name: " + target.getName(), x + 40.0F, y + 8.0F, textColor);
      arial(20.0F).drawString("Distance: " + round(mc.player.distanceTo(target), 1), x + 40.0F, y + 20.0F, textColor);
      if (target.hurtTime == 9 && !neonSent) {
         for (int i = 0; i <= 15; i++) {
            neonParticles.add(
               new Particle(
                  (float)((Math.random() - 0.5) * 2.0 * 1.4),
                  (float)((Math.random() - 0.5) * 2.0 * 1.4),
                  (float)(Math.random() * 4.0),
                  reAlpha(Color.RED, target.hurtTime * 10)
               )
            );
         }

         neonSent = true;
      }

      if (target.hurtTime == 8) {
         neonSent = false;
      }
   }

   private static void novoline(float x, float y, float alpha, Player target, boolean blur, Color firstColor, Color secondColor) {
      net.minecraft.client.gui.Font fr = mc.font;
      double healthPercentage = Mth.clamp(
         TargetHealth.ratio(TargetHealth.health(target) + TargetHealth.absorption(target), TargetHealth.max(target) + TargetHealth.absorption(target)), 0.0F, 1.0F
      );
      double width = width("Novoline (Classic)", target);
      int alphaInt = (int)(alpha * 255.0F);
      Gui.drawRect2(x, y, width, 36.0, new Color(29, 29, 29, alphaInt).getRGB());
      Gui.drawRect2(x + 1.0F, y + 1.0F, width - 2.0, 34.0, new Color(40, 40, 40, alphaInt).getRGB());
      Gui.drawRect2(x + 34.0F, y + 15.0F, 83.0, 10.0, -14213603);
      float f = (float)(83.0 * healthPercentage);
      float bar = animate(target, f, 0.1F);
      hGradient(x + 34.0F, y + 15.0F, bar, 10.0, firstColor.getRGB(), secondColor.getRGB());
      int mcTextColor = -1;
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      drawBigHead(x + 3.5F, y + 3.0F, 28.0F, 28.0F, target);
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      RenderUtil.drawVanillaShadow(fr, target.getName(), x + 34.0F, y + 5.0F, mcTextColor);
      String healthText = round(healthPercentage * 100.0, 0) + "%";
      RenderUtil.drawVanillaShadow(fr, healthText, (float)(x + 17.0F + width / 2.0 - fr.width(healthText) / 2.0F), y + 16.0F, mcTextColor);
   }

   private static void exhibition(float x, float y, Player target, boolean blur) {
      float nameWidth = arial(18.0F).getStringWidth(target.getName().getString());
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y + 6.0F, 0.0F);
      skeetRect(0.0, -2.0, nameWidth > 70.0F ? 124.0F + nameWidth - 70.0F : 124.0, 38.0, 1.0);
      skeetRectSmall(0.0, -2.0, 124.0, 38.0, 1.0);
      if (blur) {
         GlStateManager.popMatrix();
         return;
      }

      arial(18.0F).drawStringWithShadow(target.getName(), 41.0F, 0.3F, -1);
      float health = TargetHealth.health(target);
      float healthWithAbsorption = TargetHealth.health(target) + target.getAbsorptionAmount();
      float progress = TargetHealth.ratio(health, TargetHealth.max(target));
      Color healthColor = health >= 0.0F ? getBlendColor(TargetHealth.health(target), TargetHealth.max(target)).brighter() : Color.RED;
      double cockWidth = 50.0;
      double healthBarPos = animate(target, (float)(cockWidth * Mth.clamp(progress, 0.0F, 1.0F)), 0.1F);
      Gui.drawRect(42.5, 10.3, 53.0 + healthBarPos + 0.5, 13.5, healthColor.getRGB());
      if (target.getAbsorptionAmount() > 0.0F) {
         Gui.drawRect(97.5 - target.getAbsorptionAmount(), 10.3, 103.5, 13.5, new Color(137, 112, 9).getRGB());
      }

      borderedRect2(42.0, 9.8F, 54.0 + cockWidth, 14.0, 0.5, 0, Color.BLACK.getRGB());

      for (int dist = 1; dist < 10; dist++) {
         double cock = cockWidth / 8.5 * dist;
         Gui.drawRect(43.5 + cock, 9.8, 43.5 + cock + 0.5, 14.0, Color.BLACK.getRGB());
      }

      GlStateManager.scale(0.5, 0.5, 0.5);
      int distance = (int)mc.player.distanceTo(target);
      String nice = "HP: " + (int)healthWithAbsorption + " | Dist: " + distance;
      RenderUtil.drawVanillaString(mc.font, nice, 85.3F, 32.3F, -1, true);
      GlStateManager.scale(2.0, 2.0, 2.0);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.enableAlpha();
      GlStateManager.enableBlend();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      drawEquipped(28.0, 20.0, target, false);
      GlStateManager.disableAlpha();
      GlStateManager.disableBlend();
      GlStateManager.scale(0.31, 0.31, 0.31);
      GlStateManager.translate(73.0F, 102.0F, 40.0F);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      RenderUtil.drawEntityOnScreen(target.yRot, target.xRot, target);
      GlStateManager.enableAlpha();
      GlStateManager.popMatrix();
   }

   private static void thunderHack(float x, float y, Player target, boolean blur, Color mainColor) {
      double healthPercentage = Mth.clamp(
         TargetHealth.ratio(TargetHealth.health(target) + TargetHealth.absorption(target), TargetHealth.max(target) + TargetHealth.absorption(target)), 0.0F, 1.0F
      );
      if (blur) {
         RoundedUtil.drawRound(x, y, 70.0F, 50.0F, 6.0F, new Color(0, 0, 0, 255));
         RoundedUtil.drawRound(x + 50.0F, y, 100.0F, 50.0F, 6.0F, new Color(0, 0, 0, 255));
         return;
      }

      RoundedUtil.drawRound(x, y, 70.0F, 50.0F, 6.0F, new Color(0, 0, 0, 139));
      RoundedUtil.drawRound(x + 50.0F, y, 100.0F, 50.0F, 6.0F, new Color(0, 0, 0, 255));
  // drawImageRound：thud.png 只露出右侧圆角矩形里的部分
      StencilUtil.initStencilToWrite();
      RenderUtil.drawRoundedRect(x + 50.0F, y, 100.0F, 50.0F, 6.0F, -1);
      StencilUtil.readStencilBuffer(1);
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      GlStateManager.disableAlpha();
      RenderUtil.bindTexture(THUD);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 150.0F / 255.0F);
      Gui.drawModalRectWithCustomSizedTexture(x + 30.0F, y - 1.0F, 0.0F, 0.0F, 150.0F, 80.0F, 150.0F, 80.0F);
      GlStateManager.resetColor();
      GlStateManager.enableAlpha();
      StencilUtil.uninitStencilBuffer();
      GlStateManager.disableBlend();
      GlStateManager.resetColor();
      renderParticles(thParticles, x + 2.0F, y + 2.0F);
      if (target.hurtTime == 9 && !thSent) {
         for (int i = 0; i <= 15; i++) {
            thParticles.add(
               new Particle((float)((Math.random() - 0.5) * 2.0 * 1.4), (float)((Math.random() - 0.5) * 2.0 * 1.4), (float)(Math.random() * 4.0), mainColor)
            );
         }

         thSent = true;
      }

      if (target.hurtTime == 8) {
         thSent = false;
      }

      drawBigHeadRound(x + 2.0F, y + 3.0F, 44.0F, 44.0F, target);
      arial(18.0F).drawString(target.getName(), x + 54.0F, y + 6.0F, -1);
      float f = (float)(92.0 * healthPercentage);
      float bar = animate(target, f, 0.1F);
      GlStateManager.pushMatrix();
      GlStateManager.scale(0.8, 0.8, 0.8);
      drawEquipped((int)(x + 42.0F) / 0.8, (int)(y + 18.0F) / 0.8, target, true);
      GlStateManager.popMatrix();
  // GlowUtils.drawGlow：血条外发光
      for (int i = 4; i >= 1; i--) {
         RoundedUtil.drawRound(x + 54.0F - i, y + 36.0F - i, bar + i * 2.0F, 8.0F + i * 2.0F, 2.0F + i, ColorUtil.applyOpacity(mainColor, 0.06F));
      }

      RoundedUtil.drawRound(x + 54.0F, y + 36.0F, bar, 8.0F, 2.0F, mainColor);
      arial(14.0F).drawCenteredString(String.valueOf(round(TargetHealth.health(target), 1)), x + 100.0F, y + 38.0F, -1);
   }

   private static void brisk(float x, float y, Player target, boolean blur, Color firstColor, Color secondColor) {
      net.minecraft.client.gui.Font fr = mc.font;
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y, 0.0F);
      RoundedUtil.drawRound(0.0F, 0.0F, 70.0F + fr.width(target.getName()), 40.0F, 12.0F, new Color(0, 0, 0, blur ? 255 : 92));
      if (blur) {
         GlStateManager.popMatrix();
         return;
      }

      drawOutline(8.0F, 0.0F, 62.0F + fr.width(target.getName()), 24.0F, 8.0F, 2.0F, 6.0F, firstColor.brighter(), secondColor.brighter());
      RenderUtil.drawVanillaShadow(fr, target.getName(), 7.0F, 10.0F, new Color(244, 67, 54).getRGB());
      boolean losing = TargetHealth.health(target) > mc.player.getHealth();
      RenderUtil.drawVanillaShadow(fr, 
         losing ? "L" : "W", fr.width(target.getName()) + 55.0F, 10.0F, losing ? new Color(244, 67, 54).getRGB() : new Color(0, 255, 0).getRGB()
      );
      RenderUtil.drawVanillaShadow(fr, 
         DF_1.format(TargetHealth.health(target)),
         7.0F + fr.width(target.getName()) + 4.0F,
         10.0F,
         getHealthColor(TargetHealth.health(target), TargetHealth.max(target)).getRGB()
      );
      float targetWidth = (int)((70.0F + fr.width(target.getName()) - 5.0F) * Mth.clamp(TargetHealth.ratio(target), 0.0F, 1.0F)) - 6;
      float barWidth = animate(target, targetWidth, 0.1F);
      if (barWidth > 0.0F) {
         RoundedUtil.drawGradientHorizontal(6.0F, 25.0F, barWidth, 5.0F, 2.0F, firstColor.brighter(), secondColor.brighter());
      }

      GlStateManager.resetColor();
      GlStateManager.enableAlpha();
      GlStateManager.disableBlend();
      GlStateManager.popMatrix();
   }

   private static void sils(float x, float y, Player target, boolean blur, Color firstColor, Color secondColor) {
      float width = width("Sils (Classic)", target);
      float height = 45.0F;
      if (blur) {
         RoundedUtil.drawRound(x, y, width, height, 5.0F, Color.BLACK);
         return;
      }

      RoundedUtil.drawRound(x, y, width, height, 5.0F, new Color(0, 0, 0, 120));
      RoundedUtil.drawRoundOutline(x, y, width, height, 5.0F, 0.5F, new Color(0, 0, 0, 0), Color.WHITE);
      float hurtTime = Math.max(7, target.hurtTime);
      float[] prev = bars.get(target);
      String str = prev == null || mc.player.getHealth() >= prev[0] ? "Winning" : "Losing";
      float hp = animate(target, TargetHealth.health(target), 0.2F);
      RenderUtil.drawVanillaShadow(mc.font, "Name: " + target.getName(), x + 43.0F, y + 7.0F, Color.WHITE.getRGB());
      RenderUtil.drawVanillaShadow(mc.font, "HP: " + DF_1.format(hp) + " | " + str, x + 43.0F, y + 19.0F, Color.WHITE.getRGB());
      RoundedUtil.drawRound(x + 43.0F, y + 32.0F, width - 53.0F, 5.0F, 2.0F, new Color(255, 255, 255, 40));
      float barWidth = TargetHealth.ratio(hp, TargetHealth.max(target)) * (width - 53.0F);
      if (barWidth > 0.0F) {
         RoundedUtil.drawGradientRound(x + 43.0F, y + 33.0F, barWidth, 4.0F, 2.0F, firstColor, firstColor, secondColor, secondColor);
      }

      float renderHurtTime = target.hurtTime - (target.hurtTime != 0 ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(true) : 0.0F);
      float hurtPercent = renderHurtTime / 10.0F;
      GlStateManager.color(1.0F, 1.0F - hurtPercent, 1.0F - hurtPercent, 1.0F);
      GlStateManager.pushMatrix();
      drawBigHead(x + hurtTime, y + hurtTime, 44.0F - hurtTime * 2.0F, 44.0F - hurtTime * 2.0F, target);
      GlStateManager.popMatrix();
   }

   private static void wtfNovo(float x, float y, float alpha, Player target, boolean blur) {
      double width = width("WTFNovo (Classic)", target);
      double height = 38.0;
      float animated = wtfNovoBars.computeIfAbsent(target, k -> TargetHealth.health(target));
      double healthPercentage = Mth.clamp(
         TargetHealth.ratio(animated + TargetHealth.absorption(target), TargetHealth.max(target) + TargetHealth.absorption(target)), 0.0F, 1.0F
      );
      int bg = new Color(0.0F, 0.0F, 0.0F, 0.4F * alpha).getRGB();
      float hurtPercent = target.hurtTime / 10.0F;
      float scale;
      if (hurtPercent == 0.0F) {
         scale = 1.0F;
      } else if (hurtPercent < 0.5F) {
         scale = 1.0F - 0.1F * hurtPercent * 2.0F;
      } else {
         scale = 0.9F + 0.1F * (hurtPercent - 0.5F) * 2.0F;
      }

      if (blur) {
         Gui.drawRect2(x, y, width, height, new Color(0, 0, 0).getRGB());
         return;
      }

      Gui.drawRect2(x, y, width, height, bg);
      Gui.drawRect2(x + 2.5, y + 31.0F, width - 6.0, 1.5, bg);
      Gui.drawRect2(x + 2.5, y + 34.0F, width - 6.0, 1.5, bg);
      float endWidth = (float)Math.max(0.0, (width - 6.0) * healthPercentage);
  // ContinualAnimation.animate(endWidth, 18)：18ms 平滑步进，几乎即时
      float bar = animate(target, endWidth, 2.5F);
      if (bar > 0.0F) {
         hGradient(x + 2.5, y + 31.0F, 1.5 + bar - 2.5, 1.5, ColorUtil.applyOpacity(-16737215, alpha), ColorUtil.applyOpacity(-7405631, alpha));
      }

      double armorValue = target.getArmorValue() / 20.0;
      if (armorValue > 0.0) {
         hGradient(
            x + 2.5, y + 34.0F, 1.5 + (width - 6.0) * armorValue - 2.5, 1.5, ColorUtil.applyOpacity(-16750672, alpha), ColorUtil.applyOpacity(-12986881, alpha)
         );
      }

      GlStateManager.pushMatrix();
      int textColor = ColorUtil.applyOpacity(-1, alpha);
      float f = 0.8125F;
      GlStateManager.scale(f, f, f);
      RenderUtil.scaleStart(x / f + 3.0F + 16.0F, y / f + 3.0F + 16.0F, scale);
      GlStateManager.color(1.0F, 1.0F - hurtPercent, 1.0F - hurtPercent, 1.0F);
      drawBigHead(x / f + 3.0F, y / f + 3.0F, 32.0F, 32.0F, target);
      RenderUtil.scaleEnd();
      GlStateManager.popMatrix();
      arial(18.0F).drawStringWithShadow(target.getName(), x + 31.0F, y + 5.0F, textColor);
      arial(14.0F).drawStringWithShadow("Health: " + DF_1.format(TargetHealth.health(target)), x + 31.0F, y + 15.0F, textColor);
      arial(14.0F).drawStringWithShadow("Distance: " + DF_1.format(mc.player.distanceTo(target)) + "m", x + 31.0F, y + 22.0F, textColor);
  // animatedHealthBar += (health - animatedHealthBar) / 2^6 * deltaTime(ms)
      long[] last = barTimes.computeIfAbsent(target, k -> new long[]{System.currentTimeMillis()});
      float delta = Math.min(System.currentTimeMillis() - last[0], 64L);
      wtfNovoBars.put(target, animated + (float)((TargetHealth.health(target) - animated) / Math.pow(2.0, 6.0) * Math.max(delta, 16.0F)));
   }

   private static void exire(float x, float y, float alpha, Player target, boolean blur, Color firstColor, Color secondColor) {
      float hurtPercent = target.hurtTime / 10.0F;
      float width = width("Exire (Classic)", target);
      float height = 32.0F;
      if (blur) {
         Gui.drawRect2(x, y, width, height, new Color(0, 0, 0, 255).getRGB());
         return;
      }

      Gui.drawRect2(x, y, width, height, new Color(19, 19, 19, 220).getRGB());
      float hp = animate(target, TargetHealth.health(target), 0.15F);
      arial(24.0F).drawStringWithShadow(target.getName(), x + 32.0F, y + 6.0F, Color.WHITE.getRGB());
      Gui.drawRect2(x + 33.0F, y + 22.0F, width - 38.0, 6.0, new Color(0, 0, 0, 230).getRGB());
      float barWidth = TargetHealth.ratio(hp, TargetHealth.max(target)) * (width - 38.0F);
      if (barWidth > 0.0F) {
  // RoundedUtils.drawGradientCornerLR
         Color mixed = ColorUtil.interpolateColorC(firstColor, secondColor, 0.5F);
         RoundedUtil.drawGradientRound(x + 33.0F, y + 23.0F, barWidth, 4.0F, 0.0F, mixed, firstColor, secondColor, mixed);
      }

      int textColor = ColorUtil.applyOpacity(-1, alpha);
      GlStateManager.pushMatrix();
      RenderUtil.color(textColor);
      float f = 0.8125F;
      GlStateManager.scale(f, f, f);
      GlStateManager.color(1.0F, 1.0F - hurtPercent, 1.0F - hurtPercent, 1.0F);
      drawBigHead(x / f + 3.0F, y / f + 3.5F, 32.0F, 32.0F, target);
      GlStateManager.popMatrix();
      GlStateManager.resetColor();
   }

   private static void moon(float x, float y, Player target, boolean blur, Color mainColor) {
      float getMaxHel = moonMaxHel(target);
      float width = width("Moon (Classic)", target);
      if (blur) {
         RoundedUtil.drawRound(x, y, width, 36.0F, 5.0F, new Color(0, 0, 0));
         return;
      }

      RoundedUtil.drawRound(x, y, width, 36.0F, 5.0F, new Color(0, 0, 0, 100));
      drawBigHeadRound(x + 3.0F, y + 3.0F, 30.0F, 30.0F, target);
      arial(18.0F).drawString(target.getName(), x + 36.0F, y + 6.0F, new Color(255, 255, 255).getRGB());
      double nmsl = TargetHealth.health(target) - Math.floor(TargetHealth.health(target)) >= 0.5 ? 0.5 : 0.0;
      arial(14.0F).drawString(Math.floor(TargetHealth.health(target)) + nmsl + " HP", x + 36.0F, y + 6.0F + arial(18.0F).getHeight(), new Color(255, 255, 255).getRGB());
      float hp = animate(target, TargetHealth.health(target), 0.15F);
      float barWidth = TargetHealth.ratio(hp, TargetHealth.max(target)) * Math.max(getMaxHel * 3.0F, (float)arial(18.0F).getStringWidth(target.getName().getString()));
      if (barWidth > 0.0F) {
         RoundedUtil.drawRound(x + 36.0F, y + 16.0F + arial(16.0F).getHeight(), barWidth, 5.0F, 2.5F, mainColor);
      }
   }

  // ---------------- Classic 工具方法 ----------------

  /** RenderUtil.drawHGradientRect(x, y, width, height, start, end)。 */
   private static void hGradient(double x, double y, double width, double height, int startColor, int endColor) {
      if (width <= 0.0) {
         return;
      }

      RenderUtil.drawGradientRect(x, y, width, height, true, startColor, endColor);
   }

   private static void drawBigHead(float x, float y, float width, float height, Player player) {
      if (!(player instanceof net.minecraft.client.player.AbstractClientPlayer acp)) {
         return;
      }

      int offset = -(player.hurtTime * 23);
      GlStateManager.color(1.0F, Math.max(0, 255 + offset) / 255.0F, Math.max(0, 255 + offset) / 255.0F, 1.0F);
      GlStateManager.enableBlend();
      GlStateManager.blendFunc(770, 771);
      RenderUtil.bindHeadTexture(acp.getSkin().body().texturePath());
      Gui.drawScaledCustomSizeModalRect(x, y, 8.0F, 8.0F, 8, 8, width, height, 64.0F, 64.0F);
      if (player.isModelPartShown(PlayerModelPart.HAT)) {
         Gui.drawScaledCustomSizeModalRect(x, y, 40.0F, 8.0F, 8, 8, width, height, 64.0F, 64.0F);
      }

      GlStateManager.disableBlend();
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static void drawBigHeadRound(float x, float y, float width, float height, Player player) {
      StencilUtil.initStencilToWrite();
      RenderUtil.drawRoundedRect(x, y, width, height, 4.0F, -1);
      StencilUtil.readStencilBuffer(1);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      drawBigHead(x, y, width, height, player);
      StencilUtil.uninitStencilBuffer();
      GlStateManager.disableBlend();
   }

  /** drawEquippedShit（盔甲在前）/ drawEquippedShit2（手持在前）。 */
   private static void drawEquipped(double x, double y, Player target, boolean heldFirst) {
      GlStateManager.pushMatrix();
      List<ItemStack> stuff = new ArrayList<>();
      if (heldFirst && target.getMainHandItem() != null) {
         stuff.add(target.getMainHandItem());
      }

      for (int i = 3; i >= 0; i--) {
         ItemStack armor = InventoryUtil.armorSlot(target, i);
         if (armor != null) {
            stuff.add(armor);
         }
      }

      if (!heldFirst && target.getMainHandItem() != null) {
         stuff.add(target.getMainHandItem());
      }

      int cock = -2;

      for (ItemStack yes : stuff) {
         RenderHelper.enableGUIStandardItemLighting();
         cock += 16;
         GlStateManager.pushMatrix();
         GlStateManager.disableAlpha();
         GlStateManager.clear(256);
         GlStateManager.enableBlend();
         GlStateManager.translate(cock + x, y, 0.0);
         wtf.moonlight.util.render.engine.RenderContext.graphics().item(yes, 0, 0);
         wtf.moonlight.util.render.engine.RenderContext.graphics().itemDecorations(mc.font, yes, 0, 0);
         GlStateManager.disableBlend();
         GlStateManager.disableLighting();
         GlStateManager.enableDepth();
         GlStateManager.enableAlpha();
         GlStateManager.popMatrix();
      }

      RenderHelper.disableStandardItemLighting();
      GlStateManager.popMatrix();
   }

   private static void rectangleBordered(double x, double y, double x1, double y1, double width, int internalColor, int borderColor) {
      Gui.drawRect(x + width, y + width, x1 - width, y1 - width, internalColor);
      Gui.drawRect(x + width, y, x1 - width, y + width, borderColor);
      Gui.drawRect(x, y, x + width, y1, borderColor);
      Gui.drawRect(x1 - width, y, x1, y1, borderColor);
      Gui.drawRect(x + width, y1 - width, x1 - width, y1, borderColor);
   }

   private static void borderedRect2(double x, double y, double x1, double y1, double width, int internalColor, int borderColor) {
      rectangleBordered(x, y, x1, y1, width, internalColor, borderColor);
   }

   private static void skeetRect(double x, double y, double x1, double y1, double size) {
      rectangleBordered(x, y - 4.0, x1 + size, y1 + size, 0.5, new Color(60, 60, 60).getRGB(), new Color(10, 10, 10).getRGB());
      rectangleBordered(x + 1.0, y - 3.0, x1 + size - 1.0, y1 + size - 1.0, 1.0, new Color(40, 40, 40).getRGB(), new Color(40, 40, 40).getRGB());
      rectangleBordered(x + 2.5, y - 1.5, x1 + size - 2.5, y1 + size - 2.5, 0.5, new Color(40, 40, 40).getRGB(), new Color(60, 60, 60).getRGB());
      rectangleBordered(x + 2.5, y - 1.5, x1 + size - 2.5, y1 + size - 2.5, 0.5, new Color(22, 22, 22).getRGB(), new Color(255, 255, 255, 0).getRGB());
   }

   private static void skeetRectSmall(double x, double y, double x1, double y1, double size) {
      rectangleBordered(x + 4.35, y + 0.5, x1 + size - 84.5, y1 + size - 4.35, 0.5, new Color(48, 48, 48).getRGB(), new Color(10, 10, 10).getRGB());
      rectangleBordered(x + 5.0, y + 1.0, x1 + size - 85.0, y1 + size - 5.0, 0.5, new Color(17, 17, 17).getRGB(), new Color(255, 255, 255, 0).getRGB());
   }

  /** RenderUtil.drawOutline：Brisk 样式的渐变描边（右下角弧 → 右边 → 右上角弧 → 上边 → 左上角弧 → 下边 → 左下角弧 → 左边）。 */
   private static void drawOutline(float x, float y, float x2, float y2, float radius, float line, float offset, Color c1, Color c2) {
      GlStateManager.enableBlend();
      GlStateManager.disableCull();
      GlStateManager.disableTexture2D();
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GlStateManager.shadeModel(7425);
      GlStateManager.blendFunc(770, 771);
      GlStateManager.pushMatrix();
      GL11.glLineWidth(line);
      float edgeRadius = radius;
      int vertices = (int)Math.min(Math.max(edgeRadius, 10.0F), 90.0F);
      int colorI = 0;
      GL11.glBegin(GL11.GL_LINE_STRIP);
      float centerX = x2;
      float centerY = y2 + edgeRadius;

      for (int i = 0; i <= vertices; i++) {
         RenderUtil.color(fadeBetween(c1.getRGB(), c2.getRGB(), 20L * colorI));
         double a = Math.PI * 2 * i / (vertices * 4);
         GL11.glVertex2d(centerX + Math.sin(a) * edgeRadius, centerY + Math.cos(a) * edgeRadius);
         colorI++;
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_LINE_STRIP);
      centerX = x2 + edgeRadius;
      centerY = y2 + edgeRadius;

      for (int i = 0; i <= y2 - y; i++) {
         RenderUtil.color(fadeBetween(c1.getRGB(), c2.getRGB(), 20L * colorI));
         GL11.glVertex2d(centerX, centerY - i);
         colorI++;
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_LINE_STRIP);
      centerX = x2;
      centerY = y + edgeRadius;

      for (int i = 0; i <= vertices; i++) {
         RenderUtil.color(fadeBetween(c1.getRGB(), c2.getRGB(), 20L * colorI));
         double a = Math.PI * 2 * (i + 90) / (vertices * 4);
         GL11.glVertex2d(centerX + Math.sin(a) * edgeRadius, centerY + Math.cos(a) * edgeRadius);
         colorI++;
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_LINE_STRIP);
      centerX = x2;
      centerY = y;

      for (int i = 0; i <= x2 - x; i++) {
         RenderUtil.color(fadeBetween(c1.getRGB(), c2.getRGB(), 20L * colorI));
         GL11.glVertex2d(centerX - i, centerY);
         colorI++;
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_LINE_STRIP);
      centerX = x;
      centerY = y + edgeRadius;

      for (int i = 0; i <= vertices; i++) {
         RenderUtil.color(fadeBetween(c1.getRGB(), c2.getRGB(), 20L * colorI));
         double a = Math.PI * 2 * (i + 180) / (vertices * 4);
         GL11.glVertex2d(centerX + Math.sin(a) * edgeRadius, centerY + Math.cos(a) * edgeRadius);
         colorI++;
      }

      colorI = 0;
      GL11.glEnd();
      GL11.glBegin(GL11.GL_LINE_STRIP);
      centerX = x2;
      centerY = y2 + vertices + offset;

      for (int i = 0; i <= x2 - x; i++) {
         RenderUtil.color(fadeBetween(c1.getRGB(), c2.getRGB(), 20L * colorI));
         GL11.glVertex2d(centerX - i, centerY);
         colorI++;
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_LINE_STRIP);
      centerX = x;
      centerY = y2 + edgeRadius;

      for (int i = 0; i <= vertices; i++) {
         RenderUtil.color(fadeBetween(c1.getRGB(), c2.getRGB(), 20L * colorI));
         double a = Math.PI * 2 * (i + 180) / (vertices * 4);
         GL11.glVertex2d(centerX + Math.sin(a) * edgeRadius, centerY - Math.cos(a) * edgeRadius);
         colorI++;
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_LINE_STRIP);
      centerX = x - edgeRadius;
      centerY = y2 + edgeRadius;

      for (int i = 0; i <= y2 - y; i++) {
         RenderUtil.color(fadeBetween(c1.getRGB(), c2.getRGB(), 20L * colorI));
         GL11.glVertex2d(centerX, centerY - i);
         colorI++;
      }

      GL11.glEnd();
      GlStateManager.popMatrix();
      GlStateManager.enableCull();
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.shadeModel(7424);
      GlStateManager.disableBlend();
      GlStateManager.enableTexture2D();
   }

   private static int fadeBetween(int start, int end, long offset) {
      double progress = (System.currentTimeMillis() + offset) % 2000L / 1000.0;
      if (progress > 1.0) {
         progress = 1.0 - progress % 1.0;
      }

      double invert = 1.0 - progress;
      int r = (int)((start >> 16 & 0xFF) * invert + (end >> 16 & 0xFF) * progress);
      int g = (int)((start >> 8 & 0xFF) * invert + (end >> 8 & 0xFF) * progress);
      int b = (int)((start & 0xFF) * invert + (end & 0xFF) * progress);
      int a = (int)((start >> 24 & 0xFF) * invert + (end >> 24 & 0xFF) * progress);
      return (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF;
   }

   private static Color getBlendColor(double current, double max) {
      long base = Math.round(max / 5.0);
      if (current >= base * 5L) {
         return new Color(15, 255, 15);
      } else if (current >= base * 4L) {
         return new Color(165, 255, 0);
      } else if (current >= base * 3L) {
         return new Color(255, 190, 0);
      } else {
         return current >= base * 2L ? new Color(255, 90, 0) : new Color(255, 0, 0);
      }
   }

  /** RenderUtil.getHealthColor → Colors.blendColors({0, .5, 1}, {暗红, 橙, 绿}).brighter()。 */
   private static Color getHealthColor(float health, float maxHealth) {
      float[] fractions = {0.0F, 0.5F, 1.0F};
      Color[] colors = {new Color(108, 0, 0), new Color(255, 51, 0), Color.GREEN};
      float progress = TargetHealth.ratio(health, maxHealth);
      int start = 0;

      while (start < fractions.length && fractions[start] <= progress) {
         start++;
      }

      start = Math.max(1, Math.min(start, fractions.length - 1));
      float weight = (progress - fractions[start - 1]) / (fractions[start] - fractions[start - 1]);
      float r = 1.0F - weight;
      float[] a = colors[start - 1].getColorComponents(null);
      float[] b = colors[start].getColorComponents(null);
      Color blended = new Color(
         Mth.clamp(a[0] * r + b[0] * (1.0F - r), 0.0F, 1.0F),
         Mth.clamp(a[1] * r + b[1] * (1.0F - r), 0.0F, 1.0F),
         Mth.clamp(a[2] * r + b[2] * (1.0F - r), 0.0F, 1.0F)
      );
      return blended.brighter();
   }

   private static Color reAlpha(Color color, int alpha) {
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), Mth.clamp(alpha, 0, 255));
   }

   private static double round(double value, int places) {
      return new java.math.BigDecimal(value).setScale(places, java.math.RoundingMode.HALF_UP).doubleValue();
   }

  /** TargetHud.Particle / ParticleRender：受击时从头像中心炸开的小圆点，每 16ms 走两步、速度 *0.97。 */
   private static void renderParticles(List<Particle> particles, float x, float y) {
      long now = System.currentTimeMillis();
      Iterator<Particle> it = particles.iterator();

      while (it.hasNext()) {
         Particle p = it.next();
         if (p.opacity > 4.0F) {
            RoundedUtil.drawRound(x + 20.0F + p.adjustedX, y + 20.0F + p.adjustedY, p.size, p.size, p.size / 2.0F, p.color);
         }

         while (now - p.lastUpdate >= 16L) {
            p.lastUpdate += 16L;

            for (int i = 1; i <= 2; i++) {
               p.adjustedX += p.deltaX;
               p.adjustedY += p.deltaY;
               p.deltaY *= 0.97F;
               p.deltaX *= 0.97F;
               p.opacity--;
            }
         }

  // 原版把 opacity 夹到 1 导致永远不移除；这里到 4 以下（已不再绘制）就丢掉
         if (p.opacity <= 4.0F) {
            it.remove();
         }
      }
   }

   private static final class Particle {
      float adjustedX;
      float adjustedY;
      float deltaX;
      float deltaY;
      final float size;
      float opacity = 254.0F;
      final Color color;
      long lastUpdate = System.currentTimeMillis();

      Particle(float deltaX, float deltaY, float size, Color color) {
         this.deltaX = deltaX;
         this.deltaY = deltaY;
         this.size = size;
         this.color = color;
      }
   }
}
