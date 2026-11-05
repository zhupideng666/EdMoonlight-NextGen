package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.RenderUtil;

import net.minecraft.util.Util;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import wtf.moonlight.util.render.engine.RenderContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import wtf.moonlight.util.render.ScaledResolution;

import wtf.moonlight.util.render.legacy.GlStateManager;

import com.cubk.EventTarget;
import java.awt.Color;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Random;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.RenderGuiEvent;
import wtf.moonlight.module.Module;

public final class Health extends Module {
   private final DecimalFormat decimalFormat = new DecimalFormat("0.#", new DecimalFormatSymbols(Locale.ENGLISH));
   private final Random random = new Random();
   private int width;
   private int lastPlayerHealth;
   private int healthUpdateCounter;
   private int lastHealth;
   private long lastHealthTime;

   @EventTarget
   public void onRenderGui(RenderGuiEvent event) {
      if (mc.gui.screen() instanceof InventoryScreen || mc.gui.screen() instanceof ContainerScreen || mc.gui.screen() instanceof CreativeModeInventoryScreen) {
         this.renderHealth();
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (!(mc.gui.screen() instanceof InventoryScreen) && !(mc.gui.screen() instanceof ContainerScreen)) {
         this.renderHealth();
      }
   }

   public static int getHealthColor(LivingEntity player) {
      float f = player.getHealth();
      float f1 = player.getMaxHealth();
      float f2 = Math.max(0.0F, Math.min(f, f1) / f1);
      return Color.HSBtoRGB(f2 / 3.0F, 0.75F, 1.0F) | 0xFF000000;
   }

   private void renderHealth() {
      ScaledResolution scaledResolution = new ScaledResolution(mc);
      Screen screen = mc.gui.screen();
      float absorptionHealth = mc.player.getAbsorptionAmount();
      String string = this.decimalFormat.format(mc.player.getHealth() / 2.0F)
         + "§c❤ "
         + (absorptionHealth <= 0.0F ? "" : "§e" + this.decimalFormat.format(absorptionHealth / 2.0F) + "§6❤");
      int offsetY = 0;
      if (mc.player.getHealth() >= 0.0F && mc.player.getHealth() < 10.0F || mc.player.getHealth() >= 10.0F && mc.player.getHealth() < 100.0F) {
         this.width = 3;
      }

      if (screen instanceof InventoryScreen) {
         offsetY = 70;
      } else if (screen instanceof CreativeModeInventoryScreen) {
         offsetY = 80;
      } else if (screen instanceof ContainerScreen) {
         offsetY = (114 + ((ContainerScreen)screen).getMenu().getRowCount() * 18) / 2 - 15;
      }

      int x = new ScaledResolution(mc).getScaledWidth() / 2 - this.width;
      int y = new ScaledResolution(mc).getScaledHeight() / 2 + 25 + offsetY;
      Color color = new Color(getHealthColor(mc.player));
      RenderUtil.drawVanillaString(mc.font, string, absorptionHealth > 0.0F ? x - 15.5F : x - 3.5F, y, color.getRGB(), true);
      GlStateManager.pushMatrix();
      // 1.21: the hearts of 1.8 icons.png are GUI sprites (hud/heart/*), see heart(...)
      this.random.setSeed(mc.gui.hud.getGuiTicks() * 312871L);
      float width = scaledResolution.getScaledWidth() / 2.0F - mc.player.getMaxHealth() / 2.5F * 10.0F / 2.0F;
      float maxHealth = mc.player.getMaxHealth();
      int healthInt = Mth.ceil(mc.player.getHealth());
      long now = Util.getMillis();
      if (healthInt < this.lastHealth && mc.player.invulnerableTime > 0) {
         this.lastHealthTime = now;
         this.healthUpdateCounter = mc.gui.hud.getGuiTicks() + 20;
      } else if (healthInt > this.lastHealth && mc.player.invulnerableTime > 0) {
         this.lastHealthTime = now;
         this.healthUpdateCounter = mc.gui.hud.getGuiTicks() + 10;
      }

      if (now - this.lastHealthTime > 1000L) {
         this.lastPlayerHealth = healthInt;
         this.lastHealthTime = now;
      }

      this.lastHealth = healthInt;
      int lastPlayerHealth = this.lastPlayerHealth;
      int l2 = -1;
      boolean flag = this.healthUpdateCounter > mc.gui.hud.getGuiTicks()
         && (this.healthUpdateCounter - mc.gui.hud.getGuiTicks()) / 3L % 2L == 1L;
      if (mc.player.hasEffect(MobEffects.REGENERATION)) {
         l2 = mc.gui.hud.getGuiTicks() % Mth.ceil(maxHealth + 5.0F);
      }

      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

      for (int i6 = Mth.ceil(maxHealth / 2.0F) - 1; i6 >= 0; i6--) {
         int xOffset = 16;
         if (mc.player.hasEffect(MobEffects.POISON)) {
            xOffset += 36;
         } else if (mc.player.hasEffect(MobEffects.WITHER)) {
            xOffset += 72;
         }

         int k3 = 0;
         if (flag) {
            k3 = 1;
         }

         float renX = width + i6 % 10 * 8;
         float renY = scaledResolution.getScaledHeight() / 2.0F + 15.0F + offsetY;
         if (healthInt <= 4) {
            renY += this.random.nextInt(2);
         }

         if (i6 == l2) {
            renY -= 2.0F;
         }

         int yOffset = 0;
         if (mc.level.getLevelData().isHardcore()) {
            yOffset = 5;
         }

         // 1.8 icons.png: u = 16 + k3 * 9 container, xOffset + 54/63 blinking full/half, xOffset + 36/45 full/half; v = 45 hardcore
         boolean hardcore = yOffset != 0;
         String type = xOffset == 52 ? "poisoned_" : xOffset == 88 ? "withered_" : "";
         this.drawHeart("container" + (hardcore ? "_hardcore" : "") + (k3 == 1 ? "_blinking" : ""), renX, renY);
         if (flag) {
            if (i6 * 2 + 1 < lastPlayerHealth) {
               this.drawHeart(heart(type, hardcore, false, true), renX, renY);
            }

            if (i6 * 2 + 1 == lastPlayerHealth) {
               this.drawHeart(heart(type, hardcore, true, true), renX, renY);
            }
         }

         if (i6 * 2 + 1 < healthInt) {
            this.drawHeart(heart(type, hardcore, false, false), renX, renY);
         }

         if (i6 * 2 + 1 == healthInt) {
            this.drawHeart(heart(type, hardcore, true, false), renX, renY);
         }
      }

      GlStateManager.popMatrix();
   }

   private static String heart(String type, boolean hardcore, boolean half, boolean blinking) {
      return type + (hardcore ? "hardcore_" : "") + (half ? "half" : "full") + (blinking ? "_blinking" : "");
   }

   private void drawHeart(String sprite, float x, float y) {
      if (RenderContext.graphics() == null) {
         return;
      }

      RenderContext.graphics().pose().pushMatrix();
      RenderContext.graphics().pose().translate(x, y);
      RenderContext.graphics().blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("hud/heart/" + sprite), 0, 0, 9, 9);
      RenderContext.graphics().pose().popMatrix();
   }
}
