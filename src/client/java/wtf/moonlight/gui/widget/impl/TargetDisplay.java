package wtf.moonlight.gui.widget.impl;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.awt.Color;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.click.neverlose.NeverLose;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.ContinualAnimation;

class TargetDisplay implements InstanceAccess {
   private static final Map<Player, Integer> lastHurtTimes = new HashMap<>();
   private static final Map<Player, List<HurtParticle>> hurtParticlesMap = new HashMap<>();
   private static final Map<Player, Map<String, ContinualAnimation>> healthAnimations = new java.util.WeakHashMap<>();
   private static final Random random = new Random();
   private float x;
   private float y;
   private float width;
   private float height;
   private Player target;
   private Animation animation;
   private boolean shader;
   private ListValue style;
  /** 元件传进来的动画尺寸（未乘 hudScale）；<= 0 表示用当前样式的固定尺寸。 */
   private float sizeWidth = -1.0F;
   private float sizeHeight = -1.0F;
   private Interface setting = INSTANCE.getModuleManager().getModule(Interface.class);
   private final TargetHUD targetHUD = INSTANCE.getModuleManager().getModule(TargetHUD.class);
   private final DecimalFormat decimalFormat = new DecimalFormat("0.0");

   public TargetDisplay(float x, float y, Player target, Animation animation, boolean shader, ListValue style) {
      this.x = x;
      this.y = y;
      this.target = target;
      this.animation = animation;
      this.shader = shader;
      this.style = style;
   }

   public static void cleanup(Set<Player> activeTargets) {
      lastHurtTimes.keySet().removeIf(target -> !activeTargets.contains(target));
      hurtParticlesMap.keySet().removeIf(target -> !activeTargets.contains(target));
      healthAnimations.keySet().removeIf(target -> !activeTargets.contains(target));
   }

   private ContinualAnimation healthAnimation() {
      return healthAnimations.computeIfAbsent(this.target, target -> new HashMap<>())
         .computeIfAbsent(this.style.getValue(), style -> new ContinualAnimation());
   }

   private boolean hurtAnims() {
      return this.targetHUD.fluidAnimations.get() && this.targetHUD.moreHurtAnims.get();
   }

   private boolean switchAnims() {
      return this.targetHUD.fluidAnimations.get() && this.targetHUD.moreSwitchAnims.get();
   }

   private float switchFactor() {
      return this.switchAnims() ? (float)this.animation.getOutput() : 1.0F;
   }

   private float hurtPercent() {
      return this.target.hurtTime == 0
         ? 0.0F
         : Mth.clamp((this.target.hurtTime - mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) / 10.0F, 0.0F, 1.0F);
   }

   private boolean fluidSwitch() {
      return this.switchAnims() && this.style.getValue().startsWith("Type");
   }

   public static float getRhythmProgress(Animation animation) {
      float raw = Math.max(0.0F, (float)animation.getOutput());
      return animation.getDirection().forwards() ? raw : (float)(2.0 * Math.sqrt(raw) - raw);
   }

   private float contentAlpha() {
      return this.fluidSwitch() ? (float)this.animation.getOutput() : 1.0F;
   }

   private void updateHurtParticles(float originX, float originY) {
      if (!this.hurtAnims()) {
         lastHurtTimes.put(this.target, this.target.hurtTime);
         return;
      }

      int lastHurtTime = lastHurtTimes.getOrDefault(this.target, 0);
      if (this.target.hurtTime > lastHurtTime) {
         List<HurtParticle> particles = hurtParticlesMap.computeIfAbsent(this.target, t -> new ArrayList<>());
         int count = 6 + random.nextInt(4);

         for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            float speed = 4.0F + random.nextFloat() * 4.0F;
            particles.add(
               new HurtParticle(
                  originX + (random.nextFloat() - 0.5F) * 10.0F,
                  originY + (random.nextFloat() - 0.5F) * 10.0F,
                  (float)Math.cos(angle) * speed,
                  (float)Math.sin(angle) * speed,
                  1.5F + random.nextFloat() * 3.0F,
                  Color.getHSBColor(random.nextFloat(), 0.55F, 1.0F)
               )
            );
         }
      }

      lastHurtTimes.put(this.target, this.target.hurtTime);
   }

   private void renderHurtParticles() {
      List<HurtParticle> particles = hurtParticlesMap.get(this.target);
      if (particles == null || particles.isEmpty()) {
         return;
      }

      long now = System.currentTimeMillis();
      Iterator<HurtParticle> iterator = particles.iterator();

      while (iterator.hasNext()) {
         HurtParticle particle = iterator.next();
         float dt = Math.min(now - particle.lastUpdate, 50L) / 16.667F;
         particle.lastUpdate = now;
         particle.x += particle.vx * dt;
         particle.y += particle.vy * dt;
         float friction = (float)Math.pow(0.92, dt);
         particle.vx *= friction;
         particle.vy *= friction;
         boolean inside = particle.x >= 0.0F && particle.x <= this.width && particle.y >= 0.0F && particle.y <= this.height;
         particle.opacity -= (inside ? 0.03F : 0.07F) * dt;

         if (particle.opacity <= 0.0F) {
            iterator.remove();
         } else {
            int alpha = (int)(255.0F * Mth.clamp(particle.opacity, 0.0F, 1.0F) * this.animation.getOutput());
            RoundedUtil.drawRound(
               this.x + particle.x - particle.radius,
               this.y + particle.y - particle.radius,
               particle.radius * 2.0F,
               particle.radius * 2.0F,
               particle.radius,
               new Color(particle.color.getRed(), particle.color.getGreen(), particle.color.getBlue(), alpha)
            );
         }
      }
   }

   private static class HurtParticle {
      float x;
      float y;
      float vx;
      float vy;
      final float radius;
      final Color color;
      float opacity = 1.0F;
      long lastUpdate = System.currentTimeMillis();

      HurtParticle(float x, float y, float vx, float vy, float radius, Color color) {
         this.x = x;
         this.y = y;
         this.vx = vx;
         this.vy = vy;
         this.radius = radius;
         this.color = color;
      }
   }

   public void setSizeOverride(float width, float height) {
      this.sizeWidth = width;
      this.sizeHeight = height;
   }

   public void render() {
      this.setWidth(this.sizeWidth > 0.0F ? this.sizeWidth : INSTANCE.getWidgetManager().get(TargetHUDWidget.class).getTHUDWidth(this.target));
      this.setHeight(this.sizeHeight > 0.0F ? this.sizeHeight : INSTANCE.getWidgetManager().get(TargetHUDWidget.class).getTHUDHeight());
  /**
  * 进入 / 退出统一成同一套动作：卡片从 88% 中心放大到 100%（退出时反向缩回），
  * 同时从下方 4px 处升上来（退出时沉回去）。方向感知的缓动让退出不是线性消失。
  */
      float openProgress = getRhythmProgress(this.animation);
  // 这两类自己就带进出动画（Quiet 淡入滑入、Type 系靠内容透明度），不要再叠一层缩放
      boolean ownMotion = this.fluidSwitch() || this.style.is("Quiet");
      float contentScale = ownMotion ? 1.0F : 0.88F + 0.12F * openProgress;
      float contentShift = ownMotion ? 0.0F : (1.0F - openProgress) * 4.0F;
      float hudScale = this.targetHUD.hudScale.getValue();
      GlStateManager.pushMatrix();
      if (hudScale != 1.0F) {
         GlStateManager.translate(this.x, this.y, 0.0F);
         GlStateManager.scale(hudScale, hudScale, 1.0F);
         GlStateManager.translate(-this.x, -this.y, 0.0F);
      }

      if (!this.style.is("Exhibition") && (contentScale != 1.0F || contentShift != 0.0F)) {
         GlStateManager.translate(this.x + this.width / 2.0F, this.y + this.height / 2.0F + contentShift, 0.0F);
         GlStateManager.scale(contentScale, contentScale, contentScale);
         GlStateManager.translate(-(this.x + this.width / 2.0F), -(this.y + this.height / 2.0F), 0.0F);
      }

      this.renderStyle();
      GlStateManager.popMatrix();
   }

   private void renderStyle() {
      String var1 = this.style.getValue();
      if (QuietTargets.MODE.equals(var1)) {
         QuietTargets.render(this.x, this.y, this.target, (float)this.animation.getOutput(), this.shader);
         return;
      }
      if (LiquidTargets.MODE.equals(var1)) {
         LiquidTargets.render(this.x, this.y, this.target, (float)this.animation.getOutput(), this.shader);
         return;
      }
      if (ClassicTargets.is(var1)) {
         ClassicTargets.render(var1, this.x, this.y, this.target, this.shader, this.setting);
         return;
      }

      if (EdgeTargets.is(var1)) {
         EdgeTargets.render(this.x, this.y, this.target, getRhythmProgress(this.animation), this.shader);
         return;
      }

      if (SurgeTargets.is(var1)) {
         SurgeTargets.render(var1, this.x, this.y, this.target, this.shader);
         return;
      }

      if (JelloTargets.is(var1)) {
         JelloTargets.render(this.x, this.y, this.target, (float)this.animation.getOutput(), this.shader);
         return;
      }

      if (ModernTargets.is(var1)) {
         ModernTargets.render(this.x, this.y, this.target, this.shader);
         return;
      }

      if (InkTargets.is(var1)) {
         InkTargets.render(var1, this.x, this.y, this.target, getRhythmProgress(this.animation), this.shader, this.setting);
         return;
      }

      switch (var1) {
         case "MD3 Wavy":
            M3Targets.render(this.x, this.y, this.target, getRhythmProgress(this.animation), this.shader, this.setting);
            break;
         case "Duel":
         case "Armor":
  // 物理像素在 HUD 缩放后的大小，用于抗锯齿羽化宽度
            float cardPixel = 1.0F / Math.max(1, new wtf.moonlight.util.render.ScaledResolution(mc).getScaleFactor()) / Math.max(0.25F, this.targetHUD.hudScale.getValue());
            if (this.style.is("Duel")) {
               TargetCards.duel(this.target, this.x, this.y, this.width, getRhythmProgress(this.animation), this.shader, this.setting, cardPixel);
            } else {
               TargetCards.body(this.target, this.x, this.y, this.width, getRhythmProgress(this.animation), this.shader, this.setting, cardPixel);
            }
            break;
         case "Astolfo":
            if (!this.shader) {
               RoundedUtil.drawRound(
                  this.x, this.y, this.width, this.height, 0.0F, ColorUtil.applyOpacity(new Color(0, 0, 0), (float)(0.4 * this.animation.getOutput()))
               );
               GlStateManager.pushMatrix();
               RenderUtil.drawEntityOnScreen(
                  (int)(this.x + 22.0F), (int)(this.y + 51.0F), 24.0F, mc.player.yRot, -mc.player.xRot, this.target
               );
               RenderUtil.drawVanillaShadow(mc.font, this.target.getName().getString(), this.x + 50.0F, this.y + 6.0F, -1);
               GlStateManager.scale(1.5, 1.5, 1.5);
               RenderUtil.drawVanillaShadow(mc.font, 
                     String.format("%.1f", TargetHealth.health(this.target)) + " ❤", (this.x + 50.0F) / 1.5F, (this.y + 22.0F) / 1.5F, this.setting.color(1)
                  );
               GlStateManager.popMatrix();
               float healthWidth = this.width - 54.0F;
               this.healthAnimation().animate(healthWidth * TargetHealth.ratio(this.target), 30);
               RoundedUtil.drawRound(
                  this.x + 48.0F,
                  this.y + 42.0F,
                  this.width - 54.0F,
                  7.0F,
                  0.0F,
                  ColorUtil.applyOpacity(new Color(this.setting.color(1)).darker().darker().darker(), (float)(1.0 * this.animation.getOutput()))
               );
               RoundedUtil.drawRound(
                  this.x + 48.0F,
                  this.y + 42.0F,
                  this.healthAnimation().getOutput(),
                  7.0F,
                  0.0F,
                  ColorUtil.applyOpacity(new Color(this.setting.color(1)), (float)(1.0 * this.animation.getOutput()))
               );
            } else {
               RoundedUtil.drawRound(
                  this.x, this.y, this.width, this.height, 0.0F, new Color(0, 0, 0)
               );
            }
            break;
         case "Type 2":
            if (!this.shader) {
               float switchFactor2 = this.switchFactor();
               float contentAlpha2 = this.contentAlpha();
               this.healthAnimation().animate(
                     (this.width - 46.5F) * TargetHealth.ratio(this.target), 30
                  );
               float hurtPercent2 = this.hurtAnims() ? this.hurtPercent() : 0.0F;
               float avatarShrink = hurtPercent2 * 3.5F;
               RoundedUtil.drawRound(
                  this.x, this.y, this.width, this.height, 4.0F, ColorUtil.applyOpacity(new Color(this.setting.bgColor(), true), contentAlpha2)
               );
               RenderUtil.renderPlayer2D(
                  this.target,
                  this.x + 5.0F + avatarShrink / 2.0F,
                  this.y + 6.8F + avatarShrink / 2.0F,
                  26.5F - avatarShrink,
                  6.0F,
                  ColorUtil.applyOpacity(ColorUtil.interpolateColor2(Color.WHITE, new Color(255, 90, 90), hurtPercent2), contentAlpha2)
               );
               RoundedUtil.drawRound(this.x + 10.0F + 26.5F, this.y + 6.8F, 0.5F, 26.5F, 2.0F, ColorUtil.applyOpacity(new Color(30, 30, 30), contentAlpha2));
               Fonts.Regular
                  .get(14.0F)
                  .drawString(
                     this.target.getDisplayName().getString(),
                     this.x + 15.0F + 26.5F,
                     this.y + 6.8F + Fonts.interSemiBold.get(14.0F).getHeight() / 2.0F,
                     ColorUtil.applyOpacity(-1, contentAlpha2)
                  );
               Fonts.interRegular
                  .get(12.0F)
                  .drawString(
                     (int)MathUtil.roundToHalf(TargetHealth.health(this.target)) + "HP",
                     (double)(this.x + 15.0F + 26.5F),
                     this.y + 15.300000429153442 + Fonts.interSemiBold.get(14.0F).getHeight() / 2.0F,
                     ColorUtil.applyOpacity(-1, contentAlpha2)
                  );
               RoundedUtil.drawGradientHorizontal(
                  this.x + 15.0F + 26.5F,
                  this.y + 26.5F,
                  this.healthAnimation().getOutput() * switchFactor2,
                  3.8F,
                  2.0F,
                  ColorUtil.applyOpacity(new Color(this.setting.color(0)), contentAlpha2),
                  ColorUtil.applyOpacity(new Color(this.setting.color(90)), contentAlpha2)
               );
               RenderUtil.drawRect(
                  this.x + 15.0F + 26.5F + Fonts.interRegular.get(12.0F).getStringWidth((int)MathUtil.roundToHalf(TargetHealth.health(this.target)) + "HP") + 2.0F,
                  this.y + 15.3F + 1.5F,
                  0.5F,
                  Fonts.psRegular.get(12.0F).getHeight(),
                  ColorUtil.applyOpacity(new Color(128, 128, 128).getRGB(), contentAlpha2)
               );
               List<ItemStack> items = new ArrayList<>();
               if (!this.target.getMainHandItem().isEmpty()) {
                  items.add(this.target.getMainHandItem());
               }

               for (int indexxx = 3; indexxx >= 0; indexxx--) {
                  ItemStack stack = InventoryUtil.armor(this.target)[indexxx];
                  if (stack != null && !stack.isEmpty()) {
                     items.add(stack);
                  }
               }

               float i = 0.0F;

               for (ItemStack stack : items) {
                  float iconX = i
                     + this.x
                     + 15.0F
                     + 26.5F
                     + Fonts.interRegular.get(12.0F).getStringWidth((int)MathUtil.roundToHalf(TargetHealth.health(this.target)) + "HP")
                     + 2.0F
                     + 1.0F;
                  float iconY = this.y + 15.3F + 1.5F;
                  GlStateManager.pushMatrix();
                  GlStateManager.translate(iconX + 4.0F, iconY + 4.0F, 0.0F);
                  GlStateManager.scale(contentAlpha2, contentAlpha2, 1.0F);
                  GlStateManager.translate(-iconX - 4.0F, -iconY - 4.0F, 0.0F);
                  RenderUtil.renderItemStack(stack, (double)iconX, (double)iconY, 0.5F);
                  GlStateManager.popMatrix();
                  i += 7.5F;
               }
            } else {
               RoundedUtil.drawGradientHorizontal(
                  this.x, this.y, this.width, this.height, 4.0F, new Color(this.setting.color(0)), new Color(this.setting.color(90))
               );
            }
            break;
         case "Exhibition":
            if (this.shader) {
               RenderUtil.drawRect(this.x, this.y - 2.0F, this.width, this.height, Color.BLACK);
               break;
            }
            float totalHealth = TargetHealth.health(this.target) + TargetHealth.absorption(this.target);
            this.healthAnimation().animate(60.5F * TargetHealth.ratio(this.target), 30);
            float healthLocation = this.healthAnimation().getOutput();
            Color color = new Color(ColorUtil.getHealthColor(this.target));
            GlStateManager.pushMatrix();
            GlStateManager.translate((double)this.x, (double)this.y, 0.0);
            RenderUtil.drawExhiRect(0.0F, -2.0F, this.width, this.height, 1.0F);
            RenderUtil.drawRect(42.5F, 9.5F, 60.5F, 3.5F, ColorUtil.darker(color.getRGB(), 0.2F));
            RenderUtil.drawRect(42.5F, 9.5F, healthLocation, 3.5F, color.getRGB());
            RenderUtil.drawBorderedRect(42.0F, 9.0F, 61.5F, 4.5F, 0.5F, new Color(0, 0, 0, 0).getRGB(), new Color(0, 0, 0).getRGB());

            for (int i = 1; i < 10; i++) {
               RenderUtil.drawRect(42.5F + 6.05F * i, 9.0F, 0.5F, 4.5F, Color.BLACK.getRGB());
            }

            Fonts.Bold.get(17.0F).drawString(this.target.getName(), 42.0F, 1.0F, -1);
            Fonts.interRegular
               .get(10.0F, false)
               .drawString("HP: " + (int)totalHealth + " | Dist: " + (int)mc.player.distanceTo(this.target), 42.5F, 15.5F, -1);
            List<ItemStack> items = new ArrayList<>();
            if (!this.target.getMainHandItem().isEmpty()) {
               items.add(this.target.getMainHandItem());
            }

            for (int indexx = 3; indexx >= 0; indexx--) {
               ItemStack stack = InventoryUtil.armor(this.target)[indexx];
               if (stack != null && !stack.isEmpty()) {
                  items.add(stack);
               }
            }

            float i = 0.0F;

            for (ItemStack stack : items) {
               RenderUtil.renderItemStack(stack, i + 28.0F + 16.0F, 19.0, 1.0F, true, 0.5F);
               i += 16.0F;
            }

            GlStateManager.scale(0.31, 0.31, 0.31);
            GlStateManager.translate(73.0F, 102.0F, 40.0F);
            RenderUtil.drawEntityOnScreen(this.target.yRot, this.target.xRot, this.target);
            GlStateManager.popMatrix();
            break;
         case "Adjust":
            float padding = 2.0F;
            float healthX = this.x + padding;
            float healthPercentagexxxxxxxxxx = TargetHealth.ratio(this.target);
            float healthWidth = (this.width - padding * 2.0F) * healthPercentagexxxxxxxxxx;
            this.healthAnimation().animate(healthWidth, 25);
            String sheesh = this.decimalFormat.format(Math.abs(mc.player.getHealth() - TargetHealth.health(this.target)));
            String healthDiff = mc.player.getHealth() < TargetHealth.health(this.target) ? "-" + sheesh : "+" + sheesh;
            if (!this.shader) {
               RenderUtil.drawRect(this.x, this.y, this.width, this.height, new Color(0, 0, 0, 150).getRGB());
               RenderUtil.drawRect(healthX, this.y + this.height - 5.0F, this.width - padding * 2.0F, 4.0F, ColorUtil.darker(this.setting.color(0), 0.3F));
               RenderUtil.drawRect(healthX, this.y + this.height - 5.0F, this.healthAnimation().getOutput(), 4.0F, this.setting.color(0));
               RenderUtil.renderPlayer2D(this.target, this.x + padding, this.y + padding, 28.0F - padding, 0.0F, -1);
               Fonts.Regular.get(15.0F).drawStringWithShadow(this.target.getName(), this.x + padding + 30.0F, this.y + 3.0F + padding, -1);
               Fonts.interRegular
                  .get(15.0F)
                  .drawStringWithShadow(
                     healthDiff,
                     this.x + this.width - padding - Fonts.interRegular.get(15.0F).getStringWidth(healthDiff),
                     this.y + this.height - 10.0F - padding,
                     -1
                  );
               List<ItemStack> itemsAdjust = new ArrayList<>();
               if (!this.target.getMainHandItem().isEmpty()) {
                  itemsAdjust.add(this.target.getMainHandItem());
               }

               for (int index = 3; index >= 0; index--) {
                  ItemStack stack = InventoryUtil.armor(this.target)[index];
                  if (stack != null && !stack.isEmpty()) {
                     itemsAdjust.add(stack);
                  }
               }

               float iAdjust = this.x + 30.0F + padding;

               for (ItemStack stack : itemsAdjust) {
                  RenderUtil.renderItemStack(stack, iAdjust, this.y + 10.0F + padding, 1.0F, true, 0.5F);
                  iAdjust += 16.0F;
               }
            }
            break;
         case "Moon":
            float healthPercentagexxxxxxxxx = TargetHealth.ratio(this.target);
            float spacexxxxxxxxx = (this.width - 48.0F) / 100.0F;
            this.healthAnimation().animate(100.0F * spacexxxxxxxxx * Mth.clamp(healthPercentagexxxxxxxxx, 0.0F, 1.0F), 30);
            if (!this.shader) {
               RoundedUtil.drawRound(this.x, this.y, this.width, this.height, 8.0F, new Color(this.setting.bgColor(), true));
               RoundedUtil.drawRound(this.x + 42.0F, this.y + 26.5F, 100.0F * spacexxxxxxxxx, 8.0F, 4.0F, new Color(0, 0, 0, 150));
               String textx = String.format("%.1f", TargetHealth.health(this.target));
               RoundedUtil.drawRound(this.x + 42.0F, this.y + 26.5F, this.healthAnimation().getOutput(), 8.5F, 4.0F, new Color(this.setting.color(0)));
               RenderUtil.renderPlayer2D(this.target, this.x + 2.5F, this.y + 2.5F, 35.0F, 10.0F, -1);
               Fonts.interSemiBold.get(13.0F).drawStringWithShadow(textx + "HP", this.x + 40.0F, this.y + 17.0F, -1);
               Fonts.Regular.get(18.0F).drawStringWithShadow(this.target.getName(), this.x + 40.0F, this.y + 6.0F, -1);
            } else {
               RoundedUtil.drawRound(this.x, this.y, this.width, this.height, 8.0F, new Color(this.setting.color()));
            }
            break;
         case "Type 3":
         case "Type 4":
            float healthPercentagexxxxxxxx = TargetHealth.ratio(this.target);
            float typeBarWidth = Math.max(0.0F, this.width - 40.0F);
            float hurtTimexx = (this.target.hurtTime == 0 ? 0.0F : this.target.hurtTime - mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) * 0.5F;
            float switchFactor3 = this.switchFactor();
            float contentAlpha3 = this.contentAlpha();
            this.healthAnimation().animate(typeBarWidth * healthPercentagexxxxxxxx, 30);
            if (!this.shader) {
               this.updateHurtParticles(16.5F, 16.5F);
               RoundedUtil.drawRound(
                  this.x, this.y, this.width, this.height, 3.0F, ColorUtil.applyOpacity(new Color(this.setting.bgColor(), true), contentAlpha3)
               );
               RoundedUtil.drawRound(this.x + 35.0F, this.y + 20.5F, typeBarWidth, 8.0F, 1.0F, ColorUtil.applyOpacity(new Color(0, 0, 0, 150), contentAlpha3));
               String textx = String.format("%.1f", TargetHealth.health(this.target));
               RoundedUtil.drawRound(
                  this.x + 35.0F, this.y + 20.5F, this.healthAnimation().getOutput() * switchFactor3, 8.0F, 1.0F, ColorUtil.applyOpacity(new Color(this.setting.color(0)), contentAlpha3)
               );
               RenderUtil.renderPlayer2D(
                  this.target,
                  this.x + 2.5F + hurtTimexx / 2.0F,
                  this.y + 2.5F + hurtTimexx / 2.0F,
                  28.0F - hurtTimexx,
                  4.0F,
                  ColorUtil.applyOpacity(ColorUtil.interpolateColor2(Color.WHITE, Color.RED, hurtTimexx / 7.0F), contentAlpha3)
               );
               Fonts.interRegular
                  .get(14.0F)
                  .drawCenteredString(textx + "HP", this.x + 35.0F + typeBarWidth / 2.0F, this.y + 23.0F, ColorUtil.applyOpacity(new Color(255, 255, 255, 200), contentAlpha3).getRGB());
               Fonts.Regular.get(18.0F).drawStringWithShadow(this.target.getName(), this.x + 34.0F, this.y + 6.0F, ColorUtil.applyOpacity(-1, contentAlpha3));
               this.renderHurtParticles();
            } else {
               RoundedUtil.drawRound(this.x, this.y, this.width, this.height, 8.0F, new Color(this.setting.color()));
            }
            break;
         case "NeverLose":
            float xoffset = 0.0F;
            float yoffset = 0.0F;
            float hurtTimex = (this.target.hurtTime == 0 ? 0.0F : this.target.hurtTime - mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) * 0.5F;
            float dynamicWidth = this.width;
            float circleX = this.x + dynamicWidth - 34.0F;
            String text = String.format("%.0f", TargetHealth.health(this.target));
            float textWidth = Fonts.interRegular.get(14.0F).getStringWidth(text);
            float textX = circleX - textWidth / 2.0F;
            float textY = this.y + yoffset + 16.0F;
            if (!this.shader) {
               this.healthAnimation().animate(TargetHealth.ratio(this.target), 30);
               float animatedHealth = this.healthAnimation().getOutput();
               Color bgColor = ColorUtil.applyOpacity(NeverLose.bgColor, (float)this.animation.getOutput());
               RoundedUtil.drawRound(this.x + xoffset, this.y + yoffset, dynamicWidth, this.height, 4.0F, bgColor);
               RenderUtil.renderPlayer2D(
                  this.target,
                  this.x + xoffset + 3.0F + hurtTimex / 2.0F,
                  this.y + yoffset + 3.0F + hurtTimex / 2.0F,
                  26.0F - hurtTimex,
                  24.0F,
                  ColorUtil.applyOpacity(ColorUtil.interpolateColor2(Color.WHITE, Color.RED, hurtTimex / 7.0F), (float)this.animation.getOutput())
               );
               RoundedUtil.drawCircle(
                  circleX, this.y + yoffset + 2.5F, 20.0F, 1.0F, 1, ColorUtil.applyOpacity(Color.BLACK, (float)(0.5 * this.animation.getOutput())), 1.0F
               );
               RoundedUtil.drawCircle(
                  circleX,
                  this.y + yoffset + 2.5F,
                  20.0F,
                  animatedHealth,
                  1,
                  ColorUtil.applyOpacity(new Color(this.setting.color()), (float)this.animation.getOutput()),
                  1.0F
               );
               Fonts.MuseBold
                  .get(16.0F)
                  .drawStringWithShadow(
                     this.target.getName(), this.x + xoffset + 34.0F, this.y + yoffset + 8.0F, ColorUtil.applyOpacity(-1, (float)this.animation.getOutput())
                  );
               Fonts.MuseBold
                  .get(16.0F)
                  .drawStringWithShadow(
                     "Distance: " + String.format("%.1f", this.target.distanceTo(mc.player)) + "m",
                     this.x + xoffset + 34.0F,
                     this.y + yoffset + 20.0F,
                     ColorUtil.applyOpacity(this.setting.color(), (float)this.animation.getOutput())
                  );
               Fonts.interRegular
                  .get(14.0F)
                  .drawStringWithShadow(
                     text, textX + 15.0F, textY, ColorUtil.applyOpacity(new Color(255, 255, 255, 200).getRGB(), (float)this.animation.getOutput())
                  );
            } else {
               RoundedUtil.drawRound(this.x + xoffset, this.y + yoffset, dynamicWidth, this.height, 4.0F, Color.BLACK);
            }
            break;
         case "Nova":
            float hurtTime = (this.target.hurtTime == 0 ? 0.0F : this.target.hurtTime - mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) * 0.5F;
            float healthPercentagexxxxxxx = TargetHealth.ratio(this.target);
            float spacexxxxxxx = (this.width - 51.0F) / 100.0F;
            this.healthAnimation().animate(100.0F * spacexxxxxxx * Mth.clamp(healthPercentagexxxxxxx, 0.0F, 1.0F), 30);
            if (!this.shader) {
               RoundedUtil.drawRound(this.x, this.y, this.width, this.height, 8.0F, new Color(0, 0, 0, 100));
               RoundedUtil.drawRound(this.x + 45.0F, this.y + 23.0F, 100.0F * spacexxxxxxx, 10.0F, 5.0F, new Color(0, 0, 0, 255));
               RoundedUtil.drawRound(this.x + 45.0F, this.y + 23.0F, this.healthAnimation().getOutput(), 10.0F, 4.0F, new Color(this.setting.color()));
               RenderUtil.renderPlayer2D(
                  this.target,
                  this.x + 2.5F + hurtTime / 2.0F,
                  this.y + 2.5F + hurtTime / 2.0F,
                  35.0F - hurtTime,
                  15.0F,
                  ColorUtil.interpolateColor2(Color.WHITE, Color.RED, hurtTime / 7.0F)
               );
               Fonts.Regular.get(18.0F).drawString(this.target.getName(), this.x + 52.5F, this.y + 10.5F, -1);
            } else {
               RoundedUtil.drawRound(this.x, this.y, this.width, this.height, 8.0F, new Color(this.setting.color()));
            }
            break;
         case "Prime":
            float healthPercentagexxxxxx = TargetHealth.ratio(this.target);
            float spacexxxxxx = (this.width - 48.0F) / 100.0F;
            this.healthAnimation().animate(100.0F * spacexxxxxx * Mth.clamp(healthPercentagexxxxxx, 0.0F, 1.0F), 30);
            if (!this.shader) {
               RoundedUtil.drawRound(this.x, this.y, this.width, this.height, 8.0F, new Color(this.setting.bgColor(), true));
               RoundedUtil.drawRound(this.x + 42.0F, this.y + 22.0F, 100.0F * spacexxxxxx, 6.0F, 3.0F, new Color(0, 0, 0, 120));
               String textRise = String.format("%.1f", TargetHealth.health(this.target));
               RoundedUtil.drawRound(this.x + 42.0F, this.y + 22.0F, this.healthAnimation().getOutput(), 6.0F, 3.0F, new Color(this.setting.color(0)));
               RoundedUtil.drawRoundOutline(this.x, this.y, this.width, this.height, 5.0F, 0.1F, new Color(0, 0, 0, 0), new Color(this.setting.color(0)));
               RenderUtil.renderPlayer2D(this.target, this.x + 4.0F, this.y + 3.3F, 33.0F, 12.0F, -1);
               Fonts.interSemiBold.get(19.0F).drawString(textRise, this.x + this.width - 6.0F - Fonts.interSemiBold.get(19.0F).getStringWidth(textRise), this.y + 9.0F, this.setting.color());
               Fonts.Regular.get(17.0F).drawString(this.target.getName(), this.x + 42.0F, this.y + 9.0F, this.setting.color());
            } else {
               RoundedUtil.drawRound(this.x, this.y, this.width, this.height, 3.0F, new Color(this.setting.color()));
               RoundedUtil.drawRoundOutline(this.x, this.y, this.width, this.height, 5.0F, 0.1F, new Color(0, 0, 0, 0), new Color(this.setting.color(0)));
            }
            break;
         case "Novo 1":
            float healthPercentagexxxxx = TargetHealth.ratio(this.target);
            float spacexxxxx = (this.width - 50.0F) / 100.0F;
            this.healthAnimation().animate(100.0F * spacexxxxx * Mth.clamp(healthPercentagexxxxx, 0.0F, 1.0F), 30);
            if (!this.shader) {
               RenderUtil.drawEntityOnScreen(this.x + 18.0F, this.y + 32.0F, 15.0F, this.target);
               RenderUtil.drawBorderedRect(this.x, this.y, this.width, this.height, 1.0F, new Color(0, 0, 0, 50).getRGB(), new Color(40, 40, 40, 178).getRGB());
               RenderUtil.drawRect(this.x, this.y, this.width, this.height, new Color(40, 40, 40, 178).getRGB());
               RenderUtil.drawRect(this.x + 40.0F, this.y + 14.0F, 100.0F * spacexxxxx, 10.0F, new Color(30, 30, 30, 203).getRGB());
               RenderUtil.drawRect(this.x + 40.0F, this.y + 15.5F, this.healthAnimation().getOutput(), 8.5F, new Color(0, 255, 0, 255).getRGB());
               String textNovo1 = String.format("%.1f", TargetHealth.health(this.target) / 2.0F);
               RenderUtil.drawVanillaShadow(mc.font, textNovo1, this.x + 40.0F, this.y + 27.0F, -1);
               RenderUtil.drawVanillaShadow(mc.font, this.target.getName().getString(), this.x + 40.0F, this.y + 4.0F, -1);
               RenderUtil.drawVanillaShadow(mc.font, "❤", this.x + 40.0F + 23.0F, this.y + 27.0F, new Color(255, 100, 100).getRGB());
            }
            break;
         case "Novo 2":
            float healthPercentagexxxx = TargetHealth.ratio(this.target);
            float spacexxxx = (this.width - 50.0F) / 100.0F;
            this.healthAnimation().animate(100.0F * spacexxxx * Mth.clamp(healthPercentagexxxx, 0.0F, 1.0F), 30);
            if (!this.shader) {
               RenderUtil.drawBorderedRect(this.x, this.y, this.width, this.height, 1.0F, new Color(0, 0, 0, 50).getRGB(), new Color(29, 29, 29, 180).getRGB());
               RenderUtil.drawRect(this.x, this.y, this.width, this.height, new Color(40, 40, 40, 180).getRGB());
               RenderUtil.renderPlayer2D(this.target, this.x + 1.5F + 1.0F, (float)(this.y + 0.4), 35.0F, 0.0F, -1);
               String textNovo2 = String.format("%.1f", TargetHealth.health(this.target));
               RenderUtil.drawVanillaShadow(mc.font, "❤", this.x + 62.0F + 1.0F, this.y + 26.6F, this.setting.color(0));
               RenderUtil.drawRect(this.x + 40.0F + 1.0F, this.y + 16.5F, this.healthAnimation().getOutput(), 8.8F, this.setting.color(0));
               RenderUtil.drawVanillaShadow(mc.font, textNovo2, this.x + 40.0F + 1.0F, this.y + 28.0F, -1);
               RenderUtil.drawVanillaShadow(mc.font, this.target.getName().getString(), this.x + 40.0F, this.y + 4.0F, -1);
            }
            break;
         case "Novo 3":
            float healthPercentagexxx = TargetHealth.ratio(this.target);
            float spacexxx = (this.width - 50.0F) / 100.0F;
            this.healthAnimation().animate(100.0F * spacexxx * Mth.clamp(healthPercentagexxx, 0.0F, 1.0F), 30);
            if (!this.shader) {
               RenderUtil.drawBorderedRect(this.x, this.y, this.width, this.height, 1.0F, new Color(0, 0, 0, 50).getRGB(), new Color(29, 29, 29, 180).getRGB());
               RenderUtil.drawRect(this.x, this.y, this.width, this.height, new Color(40, 40, 40, 130).getRGB());
               RenderUtil.drawRect(this.x + 40.0F + 1.0F, this.y + 16.5F, 100.0F * spacexxx + 1.0F, 10.8F, new Color(0, 0, 0, 50).getRGB());
               RenderUtil.drawRect(this.x + 40.0F + 1.0F, this.y + 16.5F, this.healthAnimation().getOutput(), 10.8F, this.setting.color());
               RenderUtil.renderPlayer2D(this.target, this.x + 1.5F + 1.0F, (float)(this.y + 0.4), 35.0F, 0.0F, -1);
               String textNovo3 = String.format("%.1f", healthPercentagexxx * 100.0F) + "%";
               RenderUtil.drawVanillaShadow(mc.font, textNovo3, this.x + 1.0F + 40.0F + 50.0F * spacexxx - mc.font.width(textNovo3) / 2.0F, this.y + 18.0F, -1);
               RenderUtil.drawVanillaShadow(mc.font, this.target.getName().getString(), this.x + 1.0F + 40.0F, this.y + 4.0F, -1);
            }
            break;
         case "Novo 4":
            float healthPercentagexx = TargetHealth.ratio(this.target);
            float spacexx = this.width;
            this.healthAnimation().animate(spacexx * Mth.clamp(healthPercentagexx, 0.0F, 1.0F), 30);
            if (!this.shader) {
               RenderUtil.drawRect(this.x, this.y, this.width, this.height, new Color(0, 0, 0, 150));
               RenderUtil.drawVanillaShadow(mc.font, this.target.getName().getString(), this.x + 30.0F, this.y + 13.0F, -1);
               RenderUtil.renderItemStack(this.target, this.x + 13.0F, this.y + 25.0F, 1.0F, 0.5F);
               RenderUtil.drawEntityOnScreen(this.x + 15.0F, this.y + 40.0F, 15.0F, this.target.yRot, -this.target.xRot, this.target);
               RenderUtil.drawRect(this.x, this.y + this.height - 2.0F, this.healthAnimation().getOutput(), 2.0F, ColorUtil.getHealthColor(this.target));
            }
            break;
         case "Novo 5":
            float healthPercentagex = TargetHealth.ratio(this.target);
            float spacex = this.width - Fonts.interRegular.get(17.0F).getStringWidth(String.format("%.1f", TargetHealth.health(this.target))) - 6.0F - 3.2F;
            this.healthAnimation().animate(spacex * Mth.clamp(healthPercentagex, 0.0F, 1.0F), 30);
            if (!this.shader) {
               RenderUtil.drawRect(this.x, this.y, this.width, this.height, this.setting.bgColor());
               Fonts.Regular.get(20.0F).drawStringWithShadow(this.target.getName(), this.x + 40.0F, this.y + 3.2F + 1.0F, -1);
               String textNovo5 = String.format("%.1f", TargetHealth.health(this.target));
               Fonts.interRegular.get(17.0F).drawString(textNovo5, this.x + this.healthAnimation().getOutput() + 6.0F, this.y + 39.0F, -1);
               RenderUtil.renderPlayer2D(this.target, this.x + 3.2F, this.y + 3.2F, 33.0F, 0.0F, -1);
               RenderUtil.drawGradientRect(
                  this.x + 3.2F, this.y + 40.0F, this.healthAnimation().getOutput(), 4.0, true, this.setting.color(0), this.setting.color(90)
               );
               RenderUtil.renderItemStack(this.target, this.x + 40.0F, this.y + 15.0F, 1.0F, false, true);
            } else {
               RenderUtil.drawRect(this.x, this.y, this.width, this.height, this.setting.color(0));
            }
            break;
         case "Akrien":
            float healthPercentage = TargetHealth.ratio(this.target);
            float space = this.width - 2.0F;
            if (!this.shader) {
               this.healthAnimation().animate(space * Mth.clamp(healthPercentage, 0.0F, 1.0F), 30);
               RenderUtil.drawRect(this.x, this.y, this.width, this.height, this.setting.bgColor());
               RenderUtil.drawBorderedRect(
                  this.x + 1.0F, this.y + 34.5F, space, 2.5F, 0.74F, new Color(0, 0, 0, 100).getRGB(), new Color(0, 0, 0, 100).getRGB()
               );
               RenderUtil.drawBorderedRect(
                  this.x + 1.0F, this.y + 38.5F, space, 2.5F, 0.74F, new Color(0, 0, 0, 100).getRGB(), new Color(0, 0, 0, 100).getRGB()
               );
               RenderUtil.drawHorizontalGradientSideways(
                  this.x + 1.0F,
                  this.y + 34.5F,
                  this.healthAnimation().getOutput(),
                  2.5,
                  new Color(40, 145, 90).getRGB(),
                  new Color(170, 255, 220).getRGB()
               );
               if (this.target.getArmorValue() > 0) {
                  RenderUtil.drawHorizontalGradientSideways(
                     this.x + 1.0F,
                     this.y + 38.5F,
                      space * Mth.clamp(this.target.getArmorValue() / 20.0F, 0.0F, 1.0F),
                     2.5,
                     new Color(40, 110, 160).getRGB(),
                     new Color(100, 225, 255).getRGB()
                  );
               }

               String textAkrien = String.format("%.1f", TargetHealth.health(this.target));
               String text2 = String.format("%.1f", mc.player.distanceTo(this.target));
               Fonts.psRegular.get(15.0F).drawStringWithShadow("Health: " + textAkrien, this.x + 32.5F, this.y + 16.0F + 2.0F, -1);
               Fonts.psRegular.get(15.0F).drawStringWithShadow("Distance: " + text2 + "m", this.x + 32.5F, this.y + 24.5F + 2.0F, -1);
               Fonts.psBold.get(21.0F).drawStringWithShadow(this.target.getName(), this.x + 32.5F, this.y + 3.0F + 2.0F, -1);
               RenderUtil.renderPlayer2D(this.target, this.x + 1.0F, this.y + 3.0F, 30.0F, 0.0F, -1);
            } else {
               RenderUtil.drawRect(this.x, this.y, this.width, this.height, this.setting.color());
            }
            break;
         case "Rhythm":
            float rhythmProgress = getRhythmProgress(this.animation);
            float rhythmHealthPct = TargetHealth.ratio(this.target);
            String rhythmHp = this.decimalFormat.format(TargetHealth.health(this.target));
            float rhythmHpWidth = Fonts.interBold.get(22.0F).getStringWidth(rhythmHp);
            float rhythmBarMax = this.width - 58.0F - 14.0F;
            this.healthAnimation().animate(rhythmBarMax * rhythmHealthPct, this.targetHUD.rhythmHealthSpeed.getValue().intValue());
            float rhythmBarWidth = Mth.clamp(this.healthAnimation().getOutput() * rhythmProgress, 0.0F, rhythmBarMax);
            float rhythmHurt = (this.target.hurtTime == 0 ? 0.0F : this.target.hurtTime - mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) * 0.5F;
            Color rhythmPink = new Color(245, 168, 224);
            Color rhythmBlue = new Color(168, 192, 245);
            Color rhythmNameColor = new Color(227, 184, 242);
            if (!this.shader) {
               this.updateHurtParticles(28.0F, 28.0F);
               RoundedUtil.drawRound(
                  this.x, this.y, this.width, this.height, 6.0F, ColorUtil.applyOpacity(new Color(20, 20, 20), 0.4F * rhythmProgress)
               );
               RoundedUtil.drawRoundOutline(
                  this.x,
                  this.y,
                  this.width,
                  this.height,
                  6.0F,
                  0.7F,
                  new Color(0, 0, 0, 0),
                  ColorUtil.applyOpacity(new Color(226, 214, 255), 0.85F * rhythmProgress)
               );
               RenderUtil.renderPlayer2D(
                  this.target,
                  this.x + 5.0F + rhythmHurt / 2.0F,
                  this.y + 5.0F + rhythmHurt / 2.0F,
                  46.0F - rhythmHurt,
                  8.0F,
                  ColorUtil.applyOpacity(ColorUtil.interpolateColor2(Color.WHITE, Color.RED, rhythmHurt / 7.0F), rhythmProgress)
               );
               float rhythmPrefixWidth = Fonts.interSemiBold.get(23.0F).getStringWidth("Name: ");
               Fonts.interSemiBold
                  .get(23.0F)
                  .drawString("Name: ", this.x + 58.0F, this.y + 13.0F, ColorUtil.applyOpacity(Color.WHITE, rhythmProgress).getRGB());
               Fonts.interSemiBold
                  .get(23.0F)
                  .drawString(
                     this.target.getName(),
                     this.x + 58.0F + rhythmPrefixWidth,
                     this.y + 13.0F,
                     ColorUtil.applyOpacity(rhythmNameColor, rhythmProgress).getRGB()
                  );
               Fonts.interBold
                  .get(22.0F)
                  .drawString(
                     rhythmHp,
                     this.x + this.width - 12.0F - rhythmHpWidth,
                     this.y + 13.5F,
                     ColorUtil.applyOpacity(Color.WHITE, rhythmProgress).getRGB()
                  );
               RoundedUtil.drawRound(
                  this.x + 58.0F,
                  this.y + 36.0F,
                  rhythmBarMax,
                  8.0F,
                  4.0F,
                  ColorUtil.applyOpacity(Color.BLACK, 0.45F * rhythmProgress)
               );
               if (rhythmBarWidth > 0.5F) {
                  RoundedUtil.drawGradientHorizontal(
                     this.x + 58.0F,
                     this.y + 36.0F,
                     rhythmBarWidth,
                     8.0F,
                     4.0F,
                     ColorUtil.applyOpacity(rhythmPink, rhythmProgress),
                     ColorUtil.applyOpacity(rhythmBlue, rhythmProgress)
                  );
               }

               this.renderHurtParticles();
            } else {
               RoundedUtil.drawRound(
                  this.x, this.y, this.width, this.height, 6.0F, Color.BLACK
               );
            }
            break;
      }
   }

   public float getX() {
      return this.x;
   }

   public float getY() {
      return this.y;
   }

   public float getWidth() {
      return this.width;
   }

   public float getHeight() {
      return this.height;
   }

   public Player getTarget() {
      return this.target;
   }

   public Animation getAnimation() {
      return this.animation;
   }

   public boolean isShader() {
      return this.shader;
   }

   public ListValue getStyle() {
      return this.style;
   }

   public Interface getSetting() {
      return this.setting;
   }

   public DecimalFormat getDecimalFormat() {
      return this.decimalFormat;
   }

   public void setX(float x) {
      this.x = x;
   }

   public void setY(float y) {
      this.y = y;
   }

   public void setWidth(float width) {
      this.width = width;
   }

   public void setHeight(float height) {
      this.height = height;
   }

   public void setTarget(Player target) {
      this.target = target;
   }

   public void setAnimation(Animation animation) {
      this.animation = animation;
   }

   public void setShader(boolean shader) {
      this.shader = shader;
   }

   public void setStyle(ListValue style) {
      this.style = style;
   }

   public void setSetting(Interface setting) {
      this.setting = setting;
   }
}
