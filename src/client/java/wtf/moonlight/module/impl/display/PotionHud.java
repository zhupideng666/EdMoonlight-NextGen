package wtf.moonlight.module.impl.display;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;

/**
 * 药水效果（原 Interface → Elements → Potion HUD）。Default / Exhi / Moon 画在固定位置（这里），
 * 其余样式（含 Xylitol，PotionHUDWidget 构造时追加到 Mode 末尾）由 PotionHUDWidget 绘制、可拖动。
 */
@ModuleInfo(
   name = "Potion HUD",
   category = Categor.Display
)
public class PotionHud extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Default", "Exhi", "Moon", "Sexy", "Type 1", "Type 2", "NeverLose"}, "NeverLose", this);

   public PotionHud() {
      this.setEnabled(true);
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.mode.is("Default")) {
         GlStateManager.pushMatrix();
         GlStateManager.translate(25.0F, event.scaledResolution().getScaledHeight() / 2.0F, 0.0F);
         float yPos = -75.0F;
         float width = 0.0F;

         for (PotionEffect effect : mc.thePlayer.getActivePotionEffects()) {
            Potion potion = Potion.potionTypes[effect.getPotionID()];
            String number = this.intToRomanByGreedy(effect.getAmplifier());
            String name = I18n.format(potion.getName()) + " " + number;
            float stringWidth = mc.fontRendererObj.getStringWidth(name) + mc.fontRendererObj.getStringWidth("§f" + Potion.getDurationString(effect));
            if (width < stringWidth) {
               width = stringWidth;
            }

            mc.fontRendererObj.drawString(name, 2.0F, yPos - 7.0F, Color.white.getRGB(), true);
            mc.fontRendererObj.drawStringWithShadow("§f" + Potion.getDurationString(effect), 2.0F, yPos + 4.0F, -1);
            if (potion.hasStatusIcon()) {
               GlStateManager.pushMatrix();
               boolean is2949 = GL11.glIsEnabled(2929);
               boolean is3042 = GL11.glIsEnabled(3042);
               if (is2949) {
                  GL11.glDisable(2929);
               }

               if (!is3042) {
                  GL11.glEnable(3042);
               }

               GL11.glDepthMask(false);
               OpenGlHelper.glBlendFunc(770, 771, 1, 0);
               GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
               int statusIconIndex = potion.getStatusIconIndex();
               mc.getTextureManager().bindTexture(new ResourceLocation("textures/gui/container/inventory.png"));
               Gui.drawTexturedModalRect(-20.0F, yPos - 5.0F, statusIconIndex % 8 * 18, 198 + statusIconIndex / 8 * 18, 18, 18);
               GL11.glDepthMask(true);
               if (!is3042) {
                  GL11.glDisable(3042);
               }

               if (is2949) {
                  GL11.glEnable(2929);
               }

               GlStateManager.popMatrix();
            }

            yPos += mc.fontRendererObj.FONT_HEIGHT + 15;
         }

         GlStateManager.popMatrix();
      }

      if (this.mode.is("Exhi")) {
         ArrayList<PotionEffect> potions = new ArrayList<>(mc.thePlayer.getActivePotionEffects());
         potions.sort(
            Comparator.comparingDouble(effect -> -mc.fontRendererObj.getStringWidth(I18n.format(Potion.potionTypes[effect.getPotionID()].getName())))
         );
         float y = mc.currentScreen instanceof GuiChat ? -14.0F : -3.0F;

         for (PotionEffect potionEffect : potions) {
            Potion potionType = Potion.potionTypes[potionEffect.getPotionID()];
            String potionName = I18n.format(potionType.getName());
            String type = "";
            if (potionEffect.getAmplifier() == 1) {
               potionName = potionName + " II";
            } else if (potionEffect.getAmplifier() == 2) {
               potionName = potionName + " III";
            } else if (potionEffect.getAmplifier() == 3) {
               potionName = potionName + " IV";
            }

            if (potionEffect.getDuration() < 600 && potionEffect.getDuration() > 300) {
               type = type + " §6" + Potion.getDurationString(potionEffect);
            } else if (potionEffect.getDuration() < 300) {
               type = type + " §c" + Potion.getDurationString(potionEffect);
            } else if (potionEffect.getDuration() > 600) {
               type = type + " §7" + Potion.getDurationString(potionEffect);
            }

            GlStateManager.pushMatrix();
            mc.fontRendererObj
               .drawString(
                  potionName,
                  (float)event.scaledResolution().getScaledWidth() - mc.fontRendererObj.getStringWidth(type + potionName) - 1.0F,
                  event.scaledResolution().getScaledHeight() - 9 + y,
                  new Color(potionType.getLiquidColor()).getRGB(),
                  true
               );
            mc.fontRendererObj
               .drawString(
                  type,
                  (float)event.scaledResolution().getScaledWidth() - mc.fontRendererObj.getStringWidth(type) - 1.0F,
                  event.scaledResolution().getScaledHeight() - 9 + y,
                  new Color(255, 255, 255).getRGB(),
                  true
               );
            GlStateManager.popMatrix();
            y -= 9.0F;
         }
      }

      if (this.mode.is("Moon")) {
         ArrayList<PotionEffect> potions = new ArrayList<>(mc.thePlayer.getActivePotionEffects());
         potions.sort(
            Comparator.comparingDouble(
               effect -> -Fonts.interMedium.get(19.0F).getStringWidth(I18n.format(Potion.potionTypes[effect.getPotionID()].getName()))
            )
         );
         float y = mc.currentScreen instanceof GuiChat ? -14.0F : -3.0F;

         for (PotionEffect potionEffect : potions) {
            Potion potionTypex = Potion.potionTypes[potionEffect.getPotionID()];
            String potionNamex = I18n.format(potionTypex.getName());
            String typex = " §7-";
            if (potionEffect.getAmplifier() == 1) {
               potionNamex = potionNamex + " 2";
            } else if (potionEffect.getAmplifier() == 2) {
               potionNamex = potionNamex + " 3";
            } else if (potionEffect.getAmplifier() == 3) {
               potionNamex = potionNamex + " 4";
            }

            if (potionEffect.getDuration() < 600 && potionEffect.getDuration() > 300) {
               typex = typex + " §f" + Potion.getDurationString(potionEffect);
            } else if (potionEffect.getDuration() < 300) {
               typex = typex + " §f" + Potion.getDurationString(potionEffect);
            } else if (potionEffect.getDuration() > 600) {
               typex = typex + " §f" + Potion.getDurationString(potionEffect);
            }

            GlStateManager.pushMatrix();
            Fonts.interMedium
               .get(17.0F)
               .drawStringWithShadow(
                  potionNamex,
                  (float)event.scaledResolution().getScaledWidth() - Fonts.interSemiBold.get(17.0F).getStringWidth(typex + potionNamex) - 2.0F,
                  event.scaledResolution().getScaledHeight() - 9 + y,
                  new Color(potionTypex.getLiquidColor()).getRGB()
               );
            Fonts.interMedium
               .get(17.0F)
               .drawStringWithShadow(
                  typex,
                  (float)event.scaledResolution().getScaledWidth() - Fonts.interMedium.get(17.0F).getStringWidth(typex) - 2.0F,
                  event.scaledResolution().getScaledHeight() - 9 + y,
                  new Color(255, 255, 255).getRGB()
               );
            GlStateManager.popMatrix();
            y -= 9.5F;
         }
      }
   }

   private String intToRomanByGreedy(int num) {
      int[] values = new int[]{1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
      String[] symbols = new String[]{"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
      StringBuilder stringBuilder = new StringBuilder();

      for (int i = 0; i < values.length && num >= 0; i++) {
         while (values[i] <= num) {
            num -= values[i];
            stringBuilder.append(symbols[i]);
         }
      }

      return stringBuilder.toString();
   }
}
