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
  /**
  * 每张卡片相对元件原点的位置与尺寸动画。坐标是“本地”的（不含 renderX/renderY），
  * 所以编辑器拖动、Follow Target 移动元件时卡片跟着元件走，不会拖出一条延迟。
  */
   private final java.util.Map<Player, CardBox> cardBoxes = new java.util.HashMap<>();

   public static void releaseM3Indicators() {
      M3Targets.cleanup(java.util.Set.of());
   }

   public static void releaseTargetResources() {
      releaseM3Indicators();
      QuietTargets.clear();
      LiquidTargets.clear();
      JelloTargets.clear();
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
      ClassicTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      InkTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      EdgeTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      SurgeTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      JelloTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      ModernTargets.cleanup(TargetHUD.animationEntityPlayerMap.keySet());
      QuietTargets.cleanup(this.targetHUD.targetHudMode.is(QuietTargets.MODE) ? TargetHUD.animationEntityPlayerMap.keySet() : java.util.Set.of());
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
      this.cardBoxes.keySet().retainAll(targets);

      for (int count = 0; count < targets.size(); count++) {
         Player target = targets.get(count);
         Animation animation = TargetHUD.animationEntityPlayerMap.get(target);
         int column = count % 3;
         int row = count / 3;
         float localX = 0.0F;
         float localY = 0.0F;
         for (int i = 0; i < column; i++) {
            localX += grid.columnWidths()[i] + GRID_GAP;
         }
         for (int i = 0; i < row; i++) {
            localY += grid.rowHeights()[i] + GRID_GAP;
         }

         CardBox box = this.cardBoxes.computeIfAbsent(target, t -> new CardBox());
  // 模糊/阴影通道只是重复画一遍掩膜：只取当前动画值，不再推进一次（否则一帧走两步，速度翻倍）
         if (shader) {
            box.ensure(localX, localY, this.getTHUDWidth(target), this.getTHUDHeight());
         } else {
            box.animate(localX, localY, this.getTHUDWidth(target), this.getTHUDHeight());
         }

         TargetDisplay targetDisplay = new TargetDisplay(
            this.renderX + box.x,
            this.renderY + box.y,
            target,
            animation,
            shader,
            this.targetHUD.targetHudMode
         );
  // 尺寸也是动画值（未乘 hudScale，TargetDisplay 自己会按 hudScale 缩放）
         targetDisplay.setSizeOverride(box.w, box.h);
         targetDisplay.render();
      }
   }

  /**
  * 一张卡片的本地矩形：位置和尺寸都平滑跟随目标。第一帧直接落在目标位（不会从上角滑入），
  * 之后换目标、新卡片加入、退出卡片留下的空位都会滑过去，而不是瞬移。
  * 用帧率无关的指数收敛；位置比尺寸略快，尺寸变化不会拖住位置。
  */
   private static final class CardBox {
      private static final float MOVE_SPEED = 26.0F;
      private static final float SIZE_SPEED = 20.0F;
      private float x;
      private float y;
      private float w;
      private float h;
      private boolean placed;

      /** 只保证有初值，不推进动画（供同一帧的第二遍绘制使用）。 */
      void ensure(float tx, float ty, float tw, float th) {
         if (!this.placed) {
            this.placed = true;
            this.x = tx;
            this.y = ty;
            this.w = tw;
            this.h = th;
         }
      }

      void animate(float tx, float ty, float tw, float th) {
         if (!this.placed) {
            this.placed = true;
            this.x = tx;
            this.y = ty;
            this.w = tw;
            this.h = th;
            return;
         }

         if (!this.settled(tx, this.x)) {
            this.x = wtf.moonlight.util.render.RenderUtil.animate(this.x, tx, MOVE_SPEED);
         }

         if (!this.settled(ty, this.y)) {
            this.y = wtf.moonlight.util.render.RenderUtil.animate(this.y, ty, MOVE_SPEED);
         }

         if (!this.settled(tw, this.w)) {
            this.w = wtf.moonlight.util.render.RenderUtil.animate(this.w, tw, SIZE_SPEED);
         }

         if (!this.settled(th, this.h)) {
            this.h = wtf.moonlight.util.render.RenderUtil.animate(this.h, th, SIZE_SPEED);
         }
      }

      private boolean settled(float target, float current) {
         if (Math.abs(target - current) < 0.01F) {
            return true;
         }

         return false;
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
      if (ClassicTargets.is(var2)) {
         return ClassicTargets.width(var2, (Player)entity);
      }

      if (EdgeTargets.is(var2)) {
         return EdgeTargets.width((Player)entity);
      }

      if (SurgeTargets.is(var2)) {
         return SurgeTargets.width(var2, (Player)entity);
      }

      if (ModernTargets.is(var2)) {
         return ModernTargets.WIDTH;
      }

      if (JelloTargets.is(var2)) {
         return JelloTargets.WIDTH;
      }

      if (InkTargets.is(var2)) {
         return InkTargets.width(var2, (Player)entity);
      }

      return switch (var2) {
         case "Quiet" -> QuietTargets.width((Player)entity);
         case "Liquid" -> LiquidTargets.width((Player)entity);
         case "MD3 Wavy" -> M3Targets.width((Player)entity);
         case "Astolfo" -> Math.max(130, mc.font.width(entity.getName()) + 60);
         case "Type 2" -> Math.max(111.0F, Fonts.Regular.get(14.0F).getStringWidth(entity.getDisplayName().getString()) + 47.0F);
         case "Exhibition" -> Math.max(124.0F, Fonts.interBold.get(17.0F).getStringWidth(entity.getName().getString()) + 54.0F);
         case "Adjust" -> Math.max(130.0F, Fonts.Regular.get(15.0F).getStringWidth(entity.getName().getString()) + 36.0F);
         case "Moon" -> Math.max(100.0F, Fonts.Regular.get(18.0F).getStringWidth(entity.getName().getString()) + 46.0F);
         case "Nova" -> Math.max(110.0F, Fonts.Regular.get(18.0F).getStringWidth(entity.getName().getString()) + 59.0F);
         case "Type 3", "Type 4" -> Math.max(125.0F, Fonts.Regular.get(18.0F).getStringWidth(entity.getName().getString()) + 40.0F);
         case "NeverLose" -> Math.max(125.0F, 76.0F + Math.max(
            Fonts.MuseBold.get(16.0F).getStringWidth(entity.getName().getString()),
            Fonts.MuseBold.get(16.0F).getStringWidth("Distance: 00.0m"))); // template: the card must not resize while the distance ticks
         case "Prime" -> Math.max(160.0F, Fonts.Regular.get(17.0F).getStringWidth(entity.getName().getString()) + 58.0F
            + Fonts.interSemiBold.get(19.0F).getStringWidth(digitTemplate(String.format("%.1f", TargetHealth.health((Player)entity)))));
         case "Novo 1", "Novo 2" -> 35 + mc.font.width(entity.getName()) + 33;
         case "Novo 3" -> 35 + mc.font.width(entity.getName()) + 34;
         case "Novo 4" -> Math.max(135.0F, mc.font.width(entity.getName()) + 36.0F);
         case "Novo 5" -> Math.max(118, Fonts.interSemiBold.get(17.0F).getStringWidth(entity.getName().getString()) + 38) + 27.0F;
         case "Akrien" -> Math.max(120.0F, Fonts.psBold.get(21.0F).getStringWidth(entity.getName().getString()) + 39.0F);
         case "Duel" -> TargetCards.duelWidth((Player)entity);
         case "Armor" -> TargetCards.bodyWidth((Player)entity);
         case "Rhythm" -> Math.max(
             180.0F, 58.0F + Fonts.interSemiBold.get(23.0F).getStringWidth("Name: " + entity.getName().getString())
                + 24.0F + Fonts.interBold.get(22.0F).getStringWidth(digitTemplate(String.format("%.1f", TargetHealth.health((Player)entity))))
         );
         default -> 0.0F;
      };
   }

   public float getTHUDHeight() {
      String var1 = this.targetHUD.targetHudMode.getValue();
      if (ClassicTargets.is(var1)) {
         return ClassicTargets.height(var1);
      }

      if (EdgeTargets.is(var1)) {
         return EdgeTargets.HEIGHT;
      }

      if (SurgeTargets.is(var1)) {
         return SurgeTargets.height(var1);
      }

      if (ModernTargets.is(var1)) {
         return ModernTargets.HEIGHT;
      }

      if (JelloTargets.is(var1)) {
         return JelloTargets.HEIGHT;
      }

      if (InkTargets.is(var1)) {
         return InkTargets.height(var1);
      }

      return switch (var1) {
         case "Quiet" -> QuietTargets.HEIGHT;
         case "Liquid" -> LiquidTargets.HEIGHT;
         case "MD3 Wavy" -> M3Targets.HEIGHT;
         case "Astolfo" -> 56.0F;
         case "Type 2" -> 38.0F;
         case "Exhibition" -> 38.0F;
         case "Adjust" -> 35.0F;
         case "Moon", "Nova", "Prime" -> 40.5F;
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

  /** Inter digits are proportional: size by "00.0" (same digit count) so the width only changes with the number of digits. */
   private static String digitTemplate(String s) {
      return s.replaceAll("[0-9]", "0");
   }
}
