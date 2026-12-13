package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.effect.MobEffectInstance;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.click.neverlose.NeverLose;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.display.PotionHud;
import wtf.moonlight.util.render.HudIcon;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.EffectUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.ContinualAnimation;

public class PotionHUDWidget extends Widget {
   private final ContinualAnimation widthAnimation = new ContinualAnimation();
   private final ContinualAnimation heightAnimation = new ContinualAnimation();
   private final List<MobEffectInstance> potions = new ArrayList<>();
   private float panelWidth = 80.0F;
   private float listHeight;
   private final PotionCard card = new PotionCard();

   private PotionHud hud() {
      return INSTANCE.getModuleManager().getModule(PotionHud.class);
   }

   public PotionHUDWidget() {
      super("Potion HUD");
      this.x = 0.02F;
      this.y = 0.04F;
      this.width = 80.0F;
      this.height = 14.0F;
      List<String> modes = new ArrayList<>(java.util.Arrays.asList(this.hud().mode.modes));
      for (String mode : ClassicPotions.MODES) {
         if (!modes.contains(mode)) {
            modes.add(mode);
         }
      }
      this.hud().mode.modes = modes.toArray(new String[0]);
   }

   private static String name(MobEffectInstance effect) {
      return EffectUtil.name(effect) + (effect.getAmplifier() > 0
         ? " " + I18n.get("enchantment.level." + (effect.getAmplifier() + 1)) : "");
   }

   @Override
   protected void updateSize() {
      if (mc.player == null || wtf.moonlight.script.HudStyles.active("potion")) {
         return;
      }
      String mode = this.hud().mode.getValue();
      if (JelloPotions.is(mode)) {
         float[] size = JelloPotions.size();
         this.width = size[0];
         this.height = size[1];
         return;
      }
      if (ClassicPotions.is(mode)) {
         ClassicPotions.update();
         float[] size = ClassicPotions.size();
         this.width = size[0];
         this.height = size[1];
         return;
      }
      if (mode.equals("Type 1")) {
         this.card.layout(mc.player.getActiveEffects(), PotionHUDWidget::name, true);
         this.width = this.panelWidth = this.card.width();
         this.height = this.card.height();
         return;
      }
      this.potions.clear();
      this.potions.addAll(mc.player.getActiveEffects());
      this.potions.sort(Comparator.comparingDouble(effect -> -nameFont(mode).getStringWidth(name(effect))));
      FontRenderer font = nameFont(mode);
      FontRenderer durationFont = durationFont(mode);
      float minWidth = switch (mode) {
         case "Sexy" -> 92.0F;
         case "Type 2" -> Math.max(80.0F, Fonts.interBold.get(15.0F).getStringWidth("Potions Status") + 10.0F);
         case "NeverLose" -> Math.max(80.0F, Fonts.interSemiBold.get(15.0F).getStringWidth("Potions Status") + 20.0F);
         default -> 80.0F;
      };
      float desiredWidth = minWidth;
      float leading = mode.equals("NeverLose") || mode.equals("Type 2") ? 15.0F : mode.equals("Sexy") ? 8.0F : 5.0F;
      for (MobEffectInstance potion : this.potions) {
         desiredWidth = Math.max(desiredWidth, leading + font.getStringWidth(name(potion))
            + 8.0F + durationFont.getStringWidth(EffectUtil.duration(potion).replaceAll("[0-9]", "0")) + 8.0F); // no wobble as seconds tick
      }
      this.widthAnimation.animate(Math.min(999.0F, desiredWidth), 200);
      this.panelWidth = Math.max(minWidth, this.widthAnimation.getOutput());
      switch (mode) {
         case "Sexy" -> {
            this.heightAnimation.animate(20.0F + this.potions.size() * 10.0F, 200);
            this.height = Math.max(20.0F, this.heightAnimation.getOutput());
         }
         case "Type 2" -> {
            float header = Fonts.interBold.get(15.0F).getHeight() + 14.0F;
            this.heightAnimation.animate(header + this.potions.size() * 13.0F, 200);
            this.height = Math.max(header, this.heightAnimation.getOutput());
         }
         case "NeverLose" -> {
            this.heightAnimation.animate(this.potions.size() * 13.0F, 200);
            this.listHeight = Math.max(0.0F, this.heightAnimation.getOutput());
            this.height = this.listHeight > 1.0F ? 18.0F + this.listHeight : 14.0F;
         }
         default -> this.height = 14.0F;
      }
      this.width = this.panelWidth;
   }

   private static FontRenderer nameFont(String mode) {
      return switch (mode) {
         case "Sexy" -> Fonts.Bold.get(11.0F);
         case "Type 2" -> Fonts.interRegular.get(16.0F);
         default -> Fonts.interSemiBold.get(16.0F);
      };
   }

   private static FontRenderer durationFont(String mode) {
      return switch (mode) {
         case "Sexy" -> Fonts.psBold.get(11.0F);
         case "Type 2" -> Fonts.interRegular.get(14.0F);
         default -> Fonts.interSemiBold.get(14.0F);
      };
   }

   @Override
   public void render() {
      if (!wtf.moonlight.script.HudStyles.drawWidget("potion", this, wtf.moonlight.script.HudStyleData::potion)) {
         this.PotionDisplay(false);
      }
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (!wtf.moonlight.script.HudStyles.active("potion")) {
         this.PotionDisplay(true);
      }
   }

   @Override
   public boolean shouldRender() {
      return this.hud().isEnabled() && mc.player != null && mc.level != null
         && !this.hud().mode.is("Default") && !this.hud().mode.is("Exhibition") && !this.hud().mode.is("Moon") && !this.hud().mode.is("Surge");
   }

   public void PotionDisplay(boolean shadow) {
      String mode = this.hud().mode.getValue();
      if (JelloPotions.is(mode)) {
  // Sigma 的 Jello 药水是纯文字，没有底板，遮罩阶段不用画
         if (!shadow) {
            JelloPotions.render(this.renderX, this.renderY);
         }
         return;
      }
      if (ClassicPotions.is(mode)) {
         if (shadow) ClassicPotions.shader(this.renderX, this.renderY);
         else ClassicPotions.render(mode, this.renderX, this.renderY);
         return;
      }
      if (mode.equals("Type 1")) {
         this.card.draw(this.renderX, this.renderY, shadow, this.setting.bgColor(), this.setting.color(), this,
            this.sr != null ? this.sr.getScaleFactor() : 1, this.getScale(), mc.getWindow().getHeight());
         return;
      }
      boolean neverLose = mode.equals("NeverLose");
      float radius = mode.equals("Sexy") ? 6.0F : 4.0F;
      Color background = shadow ? Color.BLACK : neverLose ? NeverLose.bgColor : new Color(this.setting.bgColor(), true);
      RoundedUtil.drawRound(this.renderX, this.renderY, this.panelWidth, neverLose ? 14.0F : this.height, radius, background);
      if (neverLose && this.listHeight > 1.0F) {
         RoundedUtil.drawRound(this.renderX, this.renderY + 18.0F, this.panelWidth, this.listHeight, radius, background);
      }
  // Mask extraction must never emit text, icons, or step the layout animations.
      if (shadow) {
         return;
      }
      FontRenderer font = nameFont(mode);
      FontRenderer durationFont = durationFont(mode);
      float rowY;
      float rowStep;
      float leading;
      switch (mode) {
         case "Sexy" -> {
            Fonts.interSemiBold.get(13.0F).drawString("Potions", this.renderX + 8.0F, this.renderY + 9.0F, -1);
            HudIcon.draw(HudIcon.Kind.FLASK, this.renderX + this.panelWidth - 12.0F, this.renderY + 11.0F, 9.0F, this.setting.color() | 0xFF000000);
            rowY = this.renderY + 21.0F;
            rowStep = 10.0F;
            leading = 8.0F;
         }
         case "Type 2" -> {
            Fonts.interBold.get(15.0F).drawString("Potions Status", this.renderX + 4.0F, this.renderY + 4.5F, this.setting.color());
            rowY = this.renderY + Fonts.interBold.get(15.0F).getHeight() + 9.0F;
            rowStep = 13.0F;
            leading = 15.0F;
         }
         default -> {
            HudIcon.draw(HudIcon.Kind.FLASK, this.renderX + 9.0F, this.renderY + 9.0F, 10.0F, NeverLose.iconRGB | 0xFF000000);
            Fonts.interSemiBold.get(15.0F).drawString("Potions Status", this.renderX + 16.0F, this.renderY + 5.5F, NeverLose.textRGB);
            rowY = this.renderY + 22.0F;
            rowStep = 13.0F;
            leading = 15.0F;
         }
      }
      float listTop = neverLose ? this.renderY + 18.0F : rowY - 3.0F;
      float clipHeight = this.renderY + this.height - listTop;
      if (clipHeight <= 0.0F) return;
  // startGlScissor ignores the widget scale; this helper maps the clip through it (rows were cut off at Scale != 1)
      HudCard.scissor(this, this.renderX, listTop, this.panelWidth, this.renderY + this.height,
         this.sr != null ? this.sr.getScaleFactor() : 1, this.getScale(), mc.getWindow().getHeight());
      try {
         for (MobEffectInstance potion : this.potions) {
            if (leading == 15.0F) {
               EffectUtil.drawIcon(potion, this.renderX + 2.5F, rowY - 3.0F, 9);
            }
            font.drawString(name(potion), this.renderX + leading, rowY, neverLose ? NeverLose.textRGB : -1);
            String duration = EffectUtil.duration(potion);
            float urgency = potion.isInfiniteDuration() ? 0.0F : Math.max(0.0F, Math.min(1.0F, 1.0F - potion.getDuration() / 200.0F));
            int durationColor = neverLose
               ? ColorUtil.interpolateColor2(new Color(this.setting.color()), new Color(255, 95, 95), urgency) : -1;
            durationFont.drawString(duration, this.renderX + this.panelWidth - 8.0F - durationFont.getStringWidth(duration), rowY, durationColor);
            rowY += rowStep;
         }
      } finally {
         RenderUtil.stopGlScissor();
      }
   }
}
