package wtf.moonlight.gui.widget.impl;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.display.ArrayListMod;
import wtf.moonlight.module.impl.display.SurgeHud;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.Gui;

/**
 * Surge-NG（today.surge.module.impl.render.TargetHUD.THud）的两个 TargetHUD，按同样的绘制顺序实现：
 * - "Surge"（原 New）：圆角 3 黑底（模糊时 0.4、否则 0.6）、24px 头像 + 1px 描边（当前目标用 Surge Target Color）、siyuan16 名字、
 *  opensans14 "x hp"、血条（Surge Health Color，掉血时暗色残影 smoothAnimation(30, 0.4)）、蓝色护甲条；
 * - "Surge Classic"：#22252B 0.85 圆角 2、22px 头像 + 0.5px 描边（当前目标绿色）、wqy18 名字、roboto16 "Health: x"、
 *  icon2 的心/盾图标 + 绿色血条（橙色残影）+ 蓝色护甲条。
 * 模糊跟 Arraylist 的 Surge Blur；shader 阶段不画（Surge 没有阴影）。
 */
final class SurgeTargets implements InstanceAccess {
   static final String NEW = "Surge";
   static final String CLASSIC = "Surge Classic";
   private static final int GREEN = -9830551;
   private static final Map<Player, float[]> ANIM = new HashMap<>();

   private SurgeTargets() {
   }

   static boolean is(String mode) {
      return NEW.equals(mode) || CLASSIC.equals(mode);
   }

   static void cleanup(Set<Player> active) {
      ANIM.keySet().removeIf(p -> !active.contains(p));
   }

   private static String name(Player t) {
      return t.getName().getString();
   }

   private static String classicHealth(Player t) {
      return "Health: " + Math.round(TargetHealth.health(t) * 10.0F) / 10.0;
   }

   private static float newWidth(Player t) {
      return Math.max(85.0F, SurgeHud.siyuan16().getStringWidth(name(t)) + 45.0F);
   }

   private static float classicWidth(Player t) {
      return Math.max(SurgeHud.wqy18().getStringWidth(name(t)) + 4.0F, SurgeHud.roboto16().getStringWidth(classicHealth(t)) + 4.0F);
   }

   static float width(String mode, Player t) {
      return CLASSIC.equals(mode) ? 26.0F + classicWidth(t) : 30.0F + newWidth(t);
   }

   static float height(String mode) {
      return CLASSIC.equals(mode) ? 40.0F : 30.0F;
   }

   private static TargetHUD module() {
      return Client.INSTANCE.getModuleManager().getModule(TargetHUD.class);
   }

   private static boolean blur() {
      return Client.INSTANCE.getModuleManager().getModule(ArrayListMod.class).surgeBlur.get();
   }

   private static boolean current(Player t) {
      KillAura aura = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
      return aura != null && aura.target == t;
   }

  /** RenderUtils.drawRect(left, top, right, bottom)。 */
   private static void ltrb(float l, float t, float r, float b, int color) {
      if (r < l) {
         float s = l;
         l = r;
         r = s;
      }

      if (b < t) {
         float s = t;
         t = b;
         b = s;
      }

      RenderUtil.drawRect(l, t, r - l, b - t, color);
   }

   private static void head(Player t, float x, float y, float size) {
      if (!(t instanceof AbstractClientPlayer acp)) {
         return;
      }

      GlStateManager.enableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      RenderUtil.bindHeadTexture(acp.getSkin().body().texturePath());
      Gui.drawScaledCustomSizeModalRect(x, y, 8.0F, 8.0F, 8, 8, size, size, 64.0F, 64.0F);
      if (t.isModelPartShown(PlayerModelPart.HAT)) {
         Gui.drawScaledCustomSizeModalRect(x, y, 40.0F, 8.0F, 8, 8, size, size, 64.0F, 64.0F);
      }

      GlStateManager.resetColor();
   }

   static void render(String mode, float x, float y, Player t, boolean shader) {
      if (shader) {
         return;
      }

      float[] anim = ANIM.computeIfAbsent(t, k -> new float[1]);
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y, 0.0F);
      if (CLASSIC.equals(mode)) {
         renderClassic(t, anim);
      } else {
         renderNew(t, anim);
      }

      GlStateManager.popMatrix();
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static void renderNew(Player t, float[] anim) {
      String playerName = name(t);
      String healthStr = Math.round(TargetHealth.health(t) * 10.0F) / 10.0 + " hp";
      float width = newWidth(t);
      boolean blur = blur();
      if (blur) {
         Draw2D.blur(0.0F, 0.0F, 30.0F + width, 30.0F, 3.0F, 1.0F);
      }

      Draw2D.round(0.0F, 0.0F, 30.0F + width, 30.0F, 3.0F, SurgeHud.reAlpha(0xFF000000, blur ? 0.4F : 0.6F));
      SurgeHud.siyuan16().drawString(playerName, 30.0F, 2.0F, -65794);
      SurgeHud.opensans(14).drawString(healthStr, 28.0F + width - SurgeHud.opensans(14).getStringWidth(healthStr) - 2.0F, 4.0F, 0xFFCCCCCC);
      float healthPercent = Math.max(0.0F, Math.min(1.0F, TargetHealth.ratio(t)));
      RenderUtil.drawRect(31.0F, 15.0F, width - 4.0F, 5.0F, SurgeHud.reAlpha(-16711423, 0.35F));
      float barWidth = width - 6.0F;
      float drawPercent = barWidth / 100.0F * (healthPercent * 100.0F);
      if (anim[0] <= 0.0F) {
         anim[0] = drawPercent;
      }

      if (t.hurtTime <= 6) {
         anim[0] = SurgeHud.smooth(anim[0], drawPercent, 30.0F, 0.4F);
      }

      int col = module().surgeHealthColor.getValue().getRGB() | 0xFF000000;
      RenderUtil.drawRect(32.0F, 16.0F, anim[0], 3.0F, SurgeHud.reAlpha(SurgeHud.darker(col, 25), 0.95F));
      RenderUtil.drawRect(32.0F, 16.0F, drawPercent, 3.0F, SurgeHud.reAlpha(col, 0.95F));
      float f3 = barWidth / 100.0F * (t.getArmorValue() * 5);
      RenderUtil.drawRect(31.0F, 22.0F, width - 4.0F, 5.0F, SurgeHud.reAlpha(-16711423, 0.35F));
      RenderUtil.drawRect(32.0F, 23.0F, Math.min(f3, barWidth), 3.0F, 0xFF4286F5);
  // RenderUtils.drawOutlinedRect(2, 2, 28, 28, 1, color)：right/bottom 是坐标
      int outline = current(t) ? module().surgeTargetColor.getValue().getRGB() | 0xFF000000 : 0xFFFFFFFF;
      ltrb(2.0F, 2.0F, 28.0F, 3.0F, outline);
      ltrb(2.0F, 27.0F, 28.0F, 28.0F, outline);
      ltrb(2.0F, 3.0F, 3.0F, 27.0F, outline);
      ltrb(27.0F, 3.0F, 28.0F, 27.0F, outline);
      head(t, 3.0F, 3.0F, 24.0F);
   }

   private static void renderClassic(Player t, float[] anim) {
      String playerName2 = name(t);
      String healthStr2 = classicHealth(t);
      float width2 = classicWidth(t);
      Draw2D.round(0.0F, 0.0F, 26.0F + width2, 40.0F, 2.0F, SurgeHud.reAlpha(0xFF22252B, 0.85F));
      SurgeHud.wqy18().drawString(playerName2, 26.0F, 2.0F, -65794);
      SurgeHud.roboto16().drawString(healthStr2, 26.0F, 14.0F, -65794);
      float healthPercent = Math.max(0.0F, Math.min(1.0F, TargetHealth.ratio(t)));
      float drawPercent = (16.5F + width2 - 2.0F) / 100.0F * (healthPercent * 100.0F);
      if (anim[0] <= 0.0F) {
         anim[0] = drawPercent;
      }

      if (anim[0] > 25.5F + width2 - 2.0F) {
         anim[0] = drawPercent;
      }

      if (t.hurtTime <= 6) {
         anim[0] = SurgeHud.approach(anim[0], drawPercent, Math.max(10.0F, Math.abs(anim[0] - drawPercent) * 30.0F * 0.4F));
      }

      ltrb(10.0F, 27.5F, 25.5F + width2 - 2.0F, 29.5F, SurgeHud.reAlpha(-16711423, 0.35F));
      if (drawPercent > 0.0F) {
         float f1 = Math.max(10.0F + anim[0] - 1.0F, 10.0F);
         float f2 = Math.max(10.0F + drawPercent - 1.0F, 10.0F);
         ltrb(10.0F, 27.5F, f1, 29.5F, SurgeHud.reAlpha(0xFFFEB647, 0.95F));
         ltrb(10.0F, 27.5F, f2, 29.5F, SurgeHud.reAlpha(0xFF00D17F, 0.95F));
      }

      SurgeHud.icon2(10).drawString("s", 2.5F, 26.0F, -65794);
      SurgeHud.icon2(10).drawString("r", 2.5F, 33.0F, -65794);
      float f3 = Math.max(10.0F + (16.5F + width2 - 2.0F) / 100.0F * Math.min(100, t.getArmorValue() * 5) - 1.0F, 10.0F);
      ltrb(10.0F, 34.5F, 25.5F + width2 - 2.0F, 36.5F, SurgeHud.reAlpha(-16711423, 0.35F));
      ltrb(10.0F, 34.5F, f3, 36.5F, 0xFF4286F5);
  // ESP2D.rectangleBordered(1.5, 1.5, 24.5, 24.5, 0.5, 透明, 边色)
      int border = current(t) ? GREEN : 0xFFFFFFFF;
      ltrb(2.0F, 1.5F, 24.0F, 2.0F, border);
      ltrb(1.5F, 1.5F, 2.0F, 24.5F, border);
      ltrb(24.0F, 1.5F, 24.5F, 24.5F, border);
      ltrb(2.0F, 24.0F, 24.0F, 24.5F, border);
      head(t, 2.0F, 2.0F, 22.0F);
   }
}
