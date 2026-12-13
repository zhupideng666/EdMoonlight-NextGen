package wtf.moonlight.gui.widget.impl;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.modern.ModernHud;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.Gui;

/**
 * Modern (NTE 1.0-SNAPSHOT) 的 Targethud，照搬 cn.modern.module.impl.render.Targethud：
 * 140×40 的 180 透明黑底，左侧 32px 头像（含帽子层），名字 16 号、"XYZ | Hurt" 与 "Distance" 14 号，
 * 右下角 半心数（血量/2），底部 3px 血条：粉色残影（180/s）+ 蓝→分段色渐变（420/s）。
 */
final class ModernTargets implements InstanceAccess {
   static final String MODE = "Modern";
   static final float WIDTH = 140.0F;
   static final float HEIGHT = 40.0F;
  // {delayedWidth, healthWidth, lastNanos}
   private static final Map<Player, float[]> ANIM = new HashMap<>();

   private ModernTargets() {
   }

   static boolean is(String mode) {
      return MODE.equals(mode);
   }

   static void cleanup(Set<Player> active) {
      ANIM.keySet().removeIf(p -> !active.contains(p));
   }

   static void render(float x, float y, Player target, boolean shader) {
      if (shader) {
         return;
      }

      float[] anim = ANIM.computeIfAbsent(target, k -> new float[]{WIDTH, WIDTH});
      RenderUtil.drawRect(x, y, WIDTH, HEIGHT, 0xB4000000);
      RenderUtil.drawRect(x, y + 37.0F, WIDTH, 3.0F, 0x31000000);
      float health = Math.max(0.0F, target.getHealth() + target.getAbsorptionAmount());
      float maxHealth = Math.max(1.0F, target.getMaxHealth() + target.getAbsorptionAmount());
      float pct = Math.clamp(health / maxHealth, 0.0F, 1.0F);
      float targetWidth = WIDTH * pct;
      int fps = Math.max(1, mc.getFps());
      anim[0] = approach(anim[0], targetWidth, 180.0F / fps);
      anim[1] = approach(anim[1], targetWidth, 420.0F / fps);
      RenderUtil.drawRect(x, y + 37.0F, anim[0], 3.0F, 0xDCFF00D5);
      Draw2D.gradientHorizontal(x, y + 37.0F, anim[1], 3.0F, 0xFF0051B3, healthColor(pct));
      FontRenderer f16 = ModernHud.font(16.0F);
      FontRenderer f14 = ModernHud.font(14.0F);
      String name = target.getName().getString();
      String info = "XYZ:" + Math.round(target.getX()) + " " + Math.round(target.getY()) + " " + Math.round(target.getZ()) + " | Hurt: " + (target.hurtTime > 0);
      String extra = "Distance: " + String.format(Locale.US, "%.1f", mc.player.distanceTo(target));
      String hp = String.format(Locale.US, "%.1f", Math.max(0.0F, target.getHealth()) / 2.0F);
      ModernHud.text(f16, name, x + 36.0F, y + 4.0F, 0xFFFFFFFF);
      ModernHud.text(f14, info, x + 37.0F, y + 15.0F, 0xFFFFFFFF);
      ModernHud.text(f14, extra, x + 37.0F, y + 25.0F, 0xFFFFFFFF);
      ModernHud.text(f16, hp, x + 125.0F - f16.getStringWidth(hp) / 2.0F, y + 26.0F, 0xA0C8C8C8);
      if (target instanceof AbstractClientPlayer acp) {
         GlStateManager.enableBlend();
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         RenderUtil.bindHeadTexture(acp.getSkin().body().texturePath());
         Gui.drawScaledCustomSizeModalRect(x + 3.0F, y + 3.0F, 8.0F, 8.0F, 8, 8, 32.0F, 32.0F, 64.0F, 64.0F);
         Gui.drawScaledCustomSizeModalRect(x + 3.0F, y + 3.0F, 40.0F, 8.0F, 8, 8, 32.0F, 32.0F, 64.0F, 64.0F);
         GlStateManager.resetColor();
      } else {
         RenderUtil.drawRect(x + 3.0F, y + 3.0F, 32.0F, 32.0F, 0xD2232323);
      }
   }

   private static float approach(float current, float target, float speed) {
      return current < target ? Math.min(target, current + speed) : Math.max(target, current - speed);
   }

   private static int healthColor(float pct) {
      if (pct > 0.75F) {
         return 0xFF3ADC5E;
      } else if (pct > 0.5F) {
         return 0xFFF0DC46;
      } else {
         return pct > 0.25F ? 0xFFFF9634 : 0xFFEB4646;
      }
   }
}
