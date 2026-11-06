package wtf.moonlight.gui.widget.impl;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.util.render.animations.advanced.Animation;

public class TargetHUDWidget extends Widget {
   private final TargetHUD targetHUD = INSTANCE.getModuleManager().getModule(TargetHUD.class);

   public TargetHUDWidget() {
      super("Target HUD");
      this.x = 0.5F;
      this.y = 0.8F;
   }

   @Override
   public void render() {
      if (wtf.moonlight.script.HudStyles.drawWidget("targethud", this, c -> wtf.moonlight.script.HudStyleData.targethud(c, TargetHUD.animationEntityPlayerMap))) {
         return;
      }

      TargetDisplay.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      TargetCards.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      XylitolTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      OnyxNavenTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      SouthsideTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      int count = 0;
      float lastTargetWidth = 0.0F;

      for (Player target : TargetHUD.animationEntityPlayerMap.keySet()) {
         Animation animation = TargetHUD.animationEntityPlayerMap.get(target);
         if (this.targetHUD.targetHudMode.is("Rhythm") ? TargetDisplay.getRhythmProgress(animation) <= 0.0F : animation.getOutput() <= 0.03) {
            continue;
         }

         float hudScale = this.targetHUD.hudScale.getValue();
         this.height = this.getTHUDHeight() * hudScale;
         float currentTargetWidth = this.getTHUDWidth(target) * hudScale;
         this.width = currentTargetWidth;
         if (this.targetHUD.targetHudMode.is("Rhythm")) {
            KillAura aura = this.targetHUD.getModule(KillAura.class);
            if (aura.target != null && TargetHUD.animationEntityPlayerMap.containsKey(aura.target)) {
               if (aura.target != target) {
                  continue;
               }
            } else if (count > 0) {
               break;
            }
         }
         if (count <= 9) {
            float xPos = this.renderX + count % 3 * (lastTargetWidth + 4.0F);
            float yPos = this.renderY + (float)(Math.floor(count / 3.0) * (this.height + 4.0F));
            TargetDisplay targetHUD = new TargetDisplay(xPos, yPos, target, TargetHUD.animationEntityPlayerMap.get(target), false, this.targetHUD.targetHudMode);
            targetHUD.render();
            lastTargetWidth = currentTargetWidth;
            count++;
         }
      }
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (wtf.moonlight.script.HudStyles.active("targethud")) {
         return;
      }

      int count = 0;
      float lastTargetWidth = 0.0F;

      for (Player target : TargetHUD.animationEntityPlayerMap.keySet()) {
         Animation animation = TargetHUD.animationEntityPlayerMap.get(target);
         if (this.targetHUD.targetHudMode.is("Rhythm") ? TargetDisplay.getRhythmProgress(animation) <= 0.0F : animation.getOutput() <= 0.03) {
            continue;
         }

         float hudScale = this.targetHUD.hudScale.getValue();
         this.height = this.getTHUDHeight() * hudScale;
         float currentTargetWidth = this.getTHUDWidth(target) * hudScale;
         this.width = currentTargetWidth;
         if (this.targetHUD.targetHudMode.is("Rhythm")) {
            KillAura aura = this.targetHUD.getModule(KillAura.class);
            if (aura.target != null && TargetHUD.animationEntityPlayerMap.containsKey(aura.target)) {
               if (aura.target != target) {
                  continue;
               }
            } else if (count > 0) {
               break;
            }
         }
         if (count <= 9) {
            float xPos = this.renderX + count % 3 * (lastTargetWidth + 4.0F);
            float yPos = this.renderY + (float)(Math.floor(count / 3.0) * (this.height + 4.0F));
            TargetDisplay targetHUD = new TargetDisplay(xPos, yPos, target, TargetHUD.animationEntityPlayerMap.get(target), true, this.targetHUD.targetHudMode);
            targetHUD.render();
            lastTargetWidth = currentTargetWidth;
            count++;
         }
      }
   }

   public float getTHUDWidth(Entity entity) {
      String var2 = this.targetHUD.targetHudMode.getValue();
      if (XylitolTargets.is(var2)) {
         return XylitolTargets.width(var2, (Player)entity);
      }

      if (SouthsideTargets.is(var2)) {
         return SouthsideTargets.width((Player)entity);
      }

      if (OnyxNavenTargets.is(var2)) {
         return OnyxNavenTargets.width(var2, (Player)entity);
      }

      return switch (var2) {
         case "Astolfo" -> Math.max(130, mc.font.width(entity.getName()) + 60);
         case "Type 2" -> Math.max(100, mc.font.width(entity.getDisplayName().getString())) + 11;
         case "Exhi" -> Math.max(124.0F, Fonts.interBold.get(17.0F).getStringWidth(entity.getName().getString()) + 54.0F);
         case "Adjust" -> 130.0F;
         case "Moon", "Augustus" -> 35 + Fonts.interSemiBold.get(18.0F).getStringWidth(entity.getName().getString()) + 33;
         case "Type 3", "NeverLose" -> 125.0F;
         case "Rise" -> Math.max(160, Fonts.interSemiBold.get(17.0F).getStringWidth(entity.getName().getString()) + 30);
         case "Novo 1", "Novo 2" -> 35 + mc.font.width(entity.getName()) + 33;
         case "Novo 3" -> 35 + mc.font.width(entity.getName()) + 34;
         case "Novo 4" -> 135.0F;
         case "Novo 5" -> Math.max(118, Fonts.interSemiBold.get(17.0F).getStringWidth(entity.getName().getString()) + 38) + 27.0F;
         case "Akrien" -> 114.0F + (35 + Fonts.interSemiBold.get(21.0F).getStringWidth(entity.getName().getString())) / 25.0F;
         case "Duel" -> TargetCards.duelWidth((Player)entity);
         case "Armor" -> TargetCards.bodyWidth((Player)entity);
         case "Rhythm" -> Math.max(
            180.0F, 58.0F + Fonts.interSemiBold.get(23.0F).getStringWidth("Name: " + entity.getName()) + 50.0F
         );
         default -> 0.0F;
      };
   }

   public float getTHUDHeight() {
      String var1 = this.targetHUD.targetHudMode.getValue();
      if (XylitolTargets.is(var1)) {
         return XylitolTargets.height(var1);
      }

      if (SouthsideTargets.is(var1)) {
         return SouthsideTargets.HEIGHT;
      }

      if (OnyxNavenTargets.is(var1)) {
         return OnyxNavenTargets.height(var1);
      }

      return switch (var1) {
         case "Astolfo" -> 56.0F;
         case "Type 2" -> 38.0F;
         case "Exhi" -> 38.0F;
         case "Adjust" -> 35.0F;
         case "Moon", "Augustus", "Rise" -> 40.5F;
         case "Type 3", "NeverLose" -> 32.5F;
         case "Novo 1" -> 37.5F;
         case "Novo 2", "Novo 3" -> 36.0F;
         case "Novo 4" -> 45.0F;
         case "Novo 5" -> 47.0F;
         case "Akrien" -> 39.5F;
         case "Rhythm" -> 56.0F;
         case "Duel" -> TargetCards.duelHeight();
         case "Armor" -> TargetCards.bodyHeight();
         default -> 0.0F;
      };
   }

   @Override
   public boolean shouldRender() {
      return this.targetHUD.isEnabled();
   }
}
