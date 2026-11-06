package wtf.moonlight.module.impl.display;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.effect.MobEffectInstance;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.render.EffectUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.legacy.GlStateManager;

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

         for (MobEffectInstance effect : mc.player.getActiveEffects()) {
            MobEffectInstance potion = effect;
            String number = this.intToRomanByGreedy(effect.getAmplifier());
            String name = EffectUtil.name(potion) + " " + number;
            float stringWidth = mc.font.width(name) + mc.font.width("§f" + EffectUtil.duration(effect));
            if (width < stringWidth) {
               width = stringWidth;
            }

            RenderUtil.drawVanillaString(mc.font, name, 2.0F, yPos - 7.0F, Color.white.getRGB(), true);
            RenderUtil.drawVanillaShadow(mc.font, "§f" + EffectUtil.duration(effect), 2.0F, yPos + 4.0F, -1);
            // EdMoonlight: 1.21 效果图标是 GUI 图集里的精灵
            EffectUtil.drawIcon(effect, -20.0F, yPos - 5.0F, 18);

            yPos += mc.font.lineHeight + 15;
         }

         GlStateManager.popMatrix();
      }

      if (this.mode.is("Exhi")) {
         ArrayList<MobEffectInstance> potions = new ArrayList<>(mc.player.getActiveEffects());
         potions.sort(
            Comparator.comparingDouble(effect -> -mc.font.width(EffectUtil.name(effect)))
         );
         float y = mc.gui.screen() instanceof ChatScreen ? -14.0F : -3.0F;

         for (MobEffectInstance potionEffect : potions) {
            MobEffectInstance potionType = potionEffect;
            String potionName = EffectUtil.name(potionType);
            String type = "";
            if (potionEffect.getAmplifier() == 1) {
               potionName = potionName + " II";
            } else if (potionEffect.getAmplifier() == 2) {
               potionName = potionName + " III";
            } else if (potionEffect.getAmplifier() == 3) {
               potionName = potionName + " IV";
            }

            if (potionEffect.getDuration() < 600 && potionEffect.getDuration() > 300) {
               type = type + " §6" + EffectUtil.duration(potionEffect);
            } else if (potionEffect.getDuration() < 300) {
               type = type + " §c" + EffectUtil.duration(potionEffect);
            } else if (potionEffect.getDuration() > 600) {
               type = type + " §7" + EffectUtil.duration(potionEffect);
            }

            GlStateManager.pushMatrix();
            RenderUtil.drawVanillaString(mc.font, 
                  potionName,
                  (float)event.scaledResolution().getScaledWidth() - mc.font.width(type + potionName) - 1.0F,
                  event.scaledResolution().getScaledHeight() - 9 + y,
                  EffectUtil.color(potionType),
                  true
               );
            RenderUtil.drawVanillaString(mc.font, 
                  type,
                  (float)event.scaledResolution().getScaledWidth() - mc.font.width(type) - 1.0F,
                  event.scaledResolution().getScaledHeight() - 9 + y,
                  new Color(255, 255, 255).getRGB(),
                  true
               );
            GlStateManager.popMatrix();
            y -= 9.0F;
         }
      }

      if (this.mode.is("Moon")) {
         ArrayList<MobEffectInstance> potions = new ArrayList<>(mc.player.getActiveEffects());
         potions.sort(
            Comparator.comparingDouble(
               effect -> -Fonts.interMedium.get(19.0F).getStringWidth(EffectUtil.name(effect))
            )
         );
         float y = mc.gui.screen() instanceof ChatScreen ? -14.0F : -3.0F;

         for (MobEffectInstance potionEffect : potions) {
            MobEffectInstance potionTypex = potionEffect;
            String potionNamex = EffectUtil.name(potionTypex);
            String typex = " §7-";
            if (potionEffect.getAmplifier() == 1) {
               potionNamex = potionNamex + " 2";
            } else if (potionEffect.getAmplifier() == 2) {
               potionNamex = potionNamex + " 3";
            } else if (potionEffect.getAmplifier() == 3) {
               potionNamex = potionNamex + " 4";
            }

            if (potionEffect.getDuration() < 600 && potionEffect.getDuration() > 300) {
               typex = typex + " §f" + EffectUtil.duration(potionEffect);
            } else if (potionEffect.getDuration() < 300) {
               typex = typex + " §f" + EffectUtil.duration(potionEffect);
            } else if (potionEffect.getDuration() > 600) {
               typex = typex + " §f" + EffectUtil.duration(potionEffect);
            }

            GlStateManager.pushMatrix();
            Fonts.interMedium
               .get(17.0F)
               .drawStringWithShadow(
                  potionNamex,
                  (float)event.scaledResolution().getScaledWidth() - Fonts.interSemiBold.get(17.0F).getStringWidth(typex + potionNamex) - 2.0F,
                  event.scaledResolution().getScaledHeight() - 9 + y,
                  EffectUtil.color(potionTypex)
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
