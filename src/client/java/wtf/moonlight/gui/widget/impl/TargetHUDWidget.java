package wtf.moonlight.gui.widget.impl;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.util.render.animations.advanced.Animation;

public class TargetHUDWidget extends Widget {
   private static final int MAX_TARGETS = 9;
   private static final float GRID_GAP = 4.0F;
   private final TargetHUD targetHUD = INSTANCE.getModuleManager().getModule(TargetHUD.class);

   public static void releaseM3Indicators() {
      M3Targets.cleanup(java.util.Set.of());
   }

   public static void releaseTargetResources() {
      releaseM3Indicators();
      ZenTargets.clear();
      LiquidTargets.clear();
   }

   public TargetHUDWidget() {
      super("Target HUD");
      this.x = 0.5F;
      this.y = 0.8F;
   }

   @Override
   public void updatePos() {
      super.updatePos();
      Player target = this.primaryTarget();
      if (target != null && this.width > 0.0F && this.height > 0.0F) {
         // Follow the complete widget.  Applying this once here keeps a multi-target
         // grid together; applying it per card made every card overwrite the grid
         // position with its own projected target.
         float[] position = this.followPosition(target, this.width, this.height);
         if (position != null) {
            this.renderX = position[0];
            this.renderY = position[1];
         }
      }
   }

   @Override
   public void render() {
      if (wtf.moonlight.script.HudStyles.drawWidget("targethud", this, c -> wtf.moonlight.script.HudStyleData.targethud(c, TargetHUD.animationEntityPlayerMap))) {
         return;
      }

      TargetDisplay.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      LiquidTargets.cleanup(this.targetHUD.targetHudMode.is(LiquidTargets.MODE) ? TargetHUD.animationEntityPlayerMap.keySet() : java.util.Set.of());
      TargetCards.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      XylitolTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      OnyxNavenTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      SouthsideTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      FluxTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      RemixTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      ZenTargets.cleanup(this.targetHUD.targetHudMode.is(ZenTargets.MODE) ? TargetHUD.animationEntityPlayerMap.keySet() : java.util.Set.of());
      // Cards below the visibility threshold must also replay the ring on their next appearance.
      M3Targets.cleanup(this.targetHUD.targetHudMode.is(M3Targets.MODE) ? new java.util.HashSet<>(this.targetsForLayout()) : java.util.Set.of());
      this.renderTargets(false);
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (wtf.moonlight.script.HudStyles.active("targethud")) {
         return;
      }

      this.renderTargets(true);
   }

   private void renderTargets(boolean shader) {
      List<Player> targets = this.targetsForLayout();
      if (targets.isEmpty()) {
         return;
      }

      GridLayout grid = this.gridLayout(targets);
      this.width = grid.width();
      this.height = grid.height();

      for (int count = 0; count < targets.size(); count++) {
         Player target = targets.get(count);
         Animation animation = TargetHUD.animationEntityPlayerMap.get(target);
         int column = count % 3;
         int row = count / 3;
         float xPos = this.renderX;
         float yPos = this.renderY;
         for (int i = 0; i < column; i++) {
            xPos += grid.columnWidths()[i] + GRID_GAP;
         }
         for (int i = 0; i < row; i++) {
            yPos += grid.rowHeights()[i] + GRID_GAP;
         }

         TargetDisplay targetDisplay = new TargetDisplay(xPos, yPos, target, animation, shader, this.targetHUD.targetHudMode);
         targetDisplay.render();
      }
   }

   /**
    * Measure the complete widget before Widget.updatePos() applies alignment and
    * clamping.  Previously renderTargets overwrote width/height once per target,
    * so the final card determined the editor bounds and cards with different
    * widths overlapped.
    */
   @Override
   protected void updateSize() {
      if (wtf.moonlight.script.HudStyles.active("targethud")) {
         return;
      }

      List<Player> targets = this.targetsForLayout();
      if (targets.isEmpty()) {
         if (mc.player != null) {
            float hudScale = this.targetHUD.hudScale.getValue();
            this.width = this.getTHUDWidth(mc.player) * hudScale;
            this.height = this.getTHUDHeight() * hudScale;
         }
         return;
      }

      GridLayout grid = this.gridLayout(targets);
      this.width = grid.width();
      this.height = grid.height();
   }

   private List<Player> targetsForLayout() {
      List<Player> targets = new ArrayList<>();
      boolean rhythm = this.targetHUD.targetHudMode.is("Rhythm");
      KillAura aura = this.targetHUD.getModule(KillAura.class);
      Player rhythmTarget = rhythm && aura.isEnabled() && aura.target instanceof Player player && TargetHUD.animationEntityPlayerMap.containsKey(player)
         ? player
         : wtf.moonlight.gui.click.dropdown.HudEditor.isEditing() && mc.player != null
            && TargetHUD.animationEntityPlayerMap.containsKey(mc.player) ? mc.player : null;

      // Rhythm is a single-target style.  A missing aura target must not fall
      // back to old closing animations from previous targets.
      if (rhythm && rhythmTarget == null) {
         return targets;
      }

      for (Player target : TargetHUD.animationEntityPlayerMap.keySet()) {
         if (target == null || rhythm && target != rhythmTarget) {
            continue;
         }

         Animation animation = TargetHUD.animationEntityPlayerMap.get(target);
         if (animation == null || (rhythm ? TargetDisplay.getRhythmProgress(animation) <= 0.0F : animation.getOutput() <= 0.03)) {
            continue;
         }

         targets.add(target);
         if (rhythm || targets.size() >= MAX_TARGETS) {
            break;
         }
      }
      return targets;
   }

   private GridLayout gridLayout(List<Player> targets) {
      float hudScale = this.targetHUD.hudScale.getValue();
      float[] columnWidths = new float[3];
      float[] rowHeights = new float[3];
      for (int i = 0; i < targets.size(); i++) {
         Player target = targets.get(i);
         int column = i % 3;
         int row = i / 3;
         columnWidths[column] = Math.max(columnWidths[column], this.getTHUDWidth(target) * hudScale);
         rowHeights[row] = Math.max(rowHeights[row], this.getTHUDHeight() * hudScale);
      }

      float width = 0.0F;
      int columns = Math.min(3, targets.size());
      for (int i = 0; i < columns; i++) {
         width += columnWidths[i];
      }
      width += Math.max(0, columns - 1) * GRID_GAP;

      float height = 0.0F;
      int rows = (targets.size() + 2) / 3;
      for (int i = 0; i < rows; i++) {
         height += rowHeights[i];
      }
      height += Math.max(0, rows - 1) * GRID_GAP;
      return new GridLayout(columnWidths, rowHeights, width, height);
   }

   private record GridLayout(float[] columnWidths, float[] rowHeights, float width, float height) {
   }

   private Player primaryTarget() {
      KillAura aura = this.targetHUD.getModule(KillAura.class);
      if (aura.target instanceof Player player && TargetHUD.animationEntityPlayerMap.containsKey(player)) {
         return player;
      }
      for (Player target : TargetHUD.animationEntityPlayerMap.keySet()) {
         if (target != mc.player) {
            return target;
         }
      }
      return null;
   }

   private float[] followPosition(Player target, float width, float height) {
      if (!this.targetHUD.followTarget.get() || target == mc.player || wtf.moonlight.gui.click.dropdown.HudEditor.isEditing()) {
         return null;
      }

      float partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
      double x = target.xOld + (target.getX() - target.xOld) * partialTicks;
      double y = target.yOld + (target.getY() - target.yOld) * partialTicks;
      double z = target.zOld + (target.getZ() - target.zOld) * partialTicks;
      double halfWidth = target.getBbWidth() / 2.0;
      double targetHeight = target.getBbHeight();
      float minX = Float.MAX_VALUE;
      float maxX = -Float.MAX_VALUE;
      float minY = Float.MAX_VALUE;
      float maxY = -Float.MAX_VALUE;
      boolean projected = false;

      for (int corner = 0; corner < 8; corner++) {
         double cornerX = x + ((corner & 1) == 0 ? -halfWidth : halfWidth);
         double cornerY = y + ((corner & 2) == 0 ? 0.0 : targetHeight);
         double cornerZ = z + ((corner & 4) == 0 ? -halfWidth : halfWidth);
         float[] screen = wtf.moonlight.util.render.engine.Projection.project2D(cornerX, cornerY, cornerZ);
         if (screen == null || screen[2] < 0.0F || screen[2] > 1.0F) {
            continue;
         }
         minX = Math.min(minX, screen[0]);
         maxX = Math.max(maxX, screen[0]);
         minY = Math.min(minY, screen[1]);
         maxY = Math.max(maxY, screen[1]);
         projected = true;
      }

      if (!projected) {
         return null;
      }

       width *= this.getScale();
       height *= this.getScale();
       float gap = 6.0F;
      float xPos;
      float yPos;
      switch (this.targetHUD.followPosition.getValue()) {
         case "Left" -> {
            xPos = minX - width - gap;
            yPos = (minY + maxY - height) / 2.0F;
         }
         case "Above" -> {
            xPos = (minX + maxX - width) / 2.0F;
            yPos = minY - height - gap;
         }
         case "Below" -> {
            xPos = (minX + maxX - width) / 2.0F;
            yPos = maxY + gap;
         }
         default -> {
            xPos = maxX + gap;
            yPos = (minY + maxY - height) / 2.0F;
         }
      }

      float screenWidth = mc.getWindow().getGuiScaledWidth();
      float screenHeight = mc.getWindow().getGuiScaledHeight();
       xPos = Math.max(0.0F, Math.min(xPos, Math.max(0.0F, screenWidth - width)));
       yPos = Math.max(0.0F, Math.min(yPos, Math.max(0.0F, screenHeight - height)));
      return new float[]{xPos, yPos};
   }

   public float getTHUDWidth(Entity entity) {
      String var2 = this.targetHUD.targetHudMode.getValue();
      if (XylitolTargets.is(var2)) {
         return XylitolTargets.width(var2, (Player)entity);
      }

      if (SouthsideTargets.is(var2)) {
         return SouthsideTargets.width((Player)entity);
      }

      if (FluxTargets.is(var2)) {
         return FluxTargets.width(var2, (Player)entity);
      }

      if (RemixTargets.is(var2)) {
         return RemixTargets.WIDTH;
      }

      if (OnyxNavenTargets.is(var2)) {
         return OnyxNavenTargets.width(var2, (Player)entity);
      }

      return switch (var2) {
         case "Zen" -> ZenTargets.width((Player)entity);
         case "Liquid" -> LiquidTargets.width((Player)entity);
         case "MD3 Wavy" -> M3Targets.width((Player)entity);
         case "Astolfo" -> Math.max(130, mc.font.width(entity.getName()) + 60);
         case "Type 2" -> Math.max(111.0F, Fonts.Regular.get(14.0F).getStringWidth(entity.getDisplayName().getString()) + 47.0F);
         case "Exhi" -> Math.max(124.0F, Fonts.interBold.get(17.0F).getStringWidth(entity.getName().getString()) + 54.0F);
         case "Adjust" -> Math.max(130.0F, Fonts.Regular.get(15.0F).getStringWidth(entity.getName().getString()) + 36.0F);
         case "Moon" -> Math.max(100.0F, Fonts.Regular.get(18.0F).getStringWidth(entity.getName().getString()) + 46.0F);
         case "Augustus" -> Math.max(110.0F, Fonts.Regular.get(18.0F).getStringWidth(entity.getName().getString()) + 59.0F);
         case "Type 3", "Type 4" -> Math.max(125.0F, Fonts.Regular.get(18.0F).getStringWidth(entity.getName().getString()) + 40.0F);
         case "NeverLose" -> Math.max(125.0F, 76.0F + Math.max(
            Fonts.MuseBold.get(16.0F).getStringWidth(entity.getName().getString()),
            Fonts.MuseBold.get(16.0F).getStringWidth("Distance: " + String.format("%.1f", entity.distanceTo(mc.player)) + "m")));
         case "Rise" -> Math.max(160.0F, Fonts.Regular.get(17.0F).getStringWidth(entity.getName().getString()) + 58.0F
            + Fonts.interSemiBold.get(19.0F).getStringWidth(String.format("%.1f", TargetHealth.health((Player)entity))));
         case "Novo 1", "Novo 2" -> 35 + mc.font.width(entity.getName()) + 33;
         case "Novo 3" -> 35 + mc.font.width(entity.getName()) + 34;
         case "Novo 4" -> Math.max(135.0F, mc.font.width(entity.getName()) + 36.0F);
         case "Novo 5" -> Math.max(118, Fonts.interSemiBold.get(17.0F).getStringWidth(entity.getName().getString()) + 38) + 27.0F;
         case "Akrien" -> Math.max(120.0F, Fonts.psBold.get(21.0F).getStringWidth(entity.getName().getString()) + 39.0F);
         case "Duel" -> TargetCards.duelWidth((Player)entity);
         case "Armor" -> TargetCards.bodyWidth((Player)entity);
         case "Rhythm" -> Math.max(
             180.0F, 58.0F + Fonts.interSemiBold.get(23.0F).getStringWidth("Name: " + entity.getName().getString())
                + 24.0F + Fonts.interBold.get(22.0F).getStringWidth(String.format("%.1f", TargetHealth.health((Player)entity)))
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

      if (FluxTargets.is(var1)) {
         return FluxTargets.height(var1);
      }

      if (RemixTargets.is(var1)) {
         return RemixTargets.HEIGHT;
      }

      if (OnyxNavenTargets.is(var1)) {
         return OnyxNavenTargets.height(var1);
      }

      return switch (var1) {
         case "Zen" -> ZenTargets.HEIGHT;
         case "Liquid" -> LiquidTargets.HEIGHT;
         case "MD3 Wavy" -> M3Targets.HEIGHT;
         case "Astolfo" -> 56.0F;
         case "Type 2" -> 38.0F;
         case "Exhi" -> 38.0F;
         case "Adjust" -> 35.0F;
         case "Moon", "Augustus", "Rise" -> 40.5F;
         case "Type 3", "Type 4", "NeverLose" -> 32.5F;
         case "Novo 1" -> 37.5F;
         case "Novo 2", "Novo 3" -> 36.0F;
         case "Novo 4" -> 45.0F;
         case "Novo 5" -> 47.0F;
         case "Akrien" -> 43.5F;
         case "Rhythm" -> 56.0F;
         case "Duel" -> TargetCards.duelHeight();
         case "Armor" -> TargetCards.bodyHeight();
         default -> 0.0F;
      };
   }

   @Override
   public boolean shouldRender() {
      return this.targetHUD.isEnabled() && mc.player != null && mc.level != null;
   }
}
