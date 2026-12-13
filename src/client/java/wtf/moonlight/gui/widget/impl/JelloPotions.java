package wtf.moonlight.gui.widget.impl;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.effect.MobEffectInstance;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.jello.JelloDraw;
import wtf.moonlight.gui.jello.JelloTheme;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.EffectUtil;

/**
 * Sigma 5 Jello PotionHUD：纯文字“名字 罗马数字 m:ss”，Medium 20，白 80%，按剩余时间从长到短。
 *
 * <p>Sigma 把它画死在右下角；放到 NextGen 里由 PotionHUDWidget 画，位置 / 缩放跟其它 HUD 元素一样
 * 由 HUD 编辑器控制，所以这里只负责在自己的包围盒左上角 (x, y) 处从上往下排。
 */
public final class JelloPotions implements InstanceAccess {
   public static final String MODE = "Jello";
   /** Sigma 行高 20px；NextGen 1 GUI 单位 = 2px。 */
   private static final float LINE = 10.0F;

   private JelloPotions() {
   }

   public static boolean is(String mode) {
      return MODE.equals(mode);
   }

   private static FontRenderer font() {
      return JelloTheme.medium(20.0F);
   }

   /** 行内容：最长剩余时间在最上。 */
   private static List<String> lines() {
      List<String> lines = new ArrayList<>();
      if (mc.player == null) {
         return lines;
      }

      List<MobEffectInstance> effects = new ArrayList<>(mc.player.getActiveEffects());
      effects.sort((a, b) -> Integer.compare(b.getDuration(), a.getDuration()));
      for (MobEffectInstance effect : effects) {
         lines.add(EffectUtil.name(effect).replaceAll("§.", "") + " " + roman(effect.getAmplifier() + 1) + " " + time(effect.getDuration()));
      }

      return lines;
   }

   /** 包围盒：最宽一行 × 行数 × 行高。没有效果时退回最小尺寸，让编辑器还能点到。 */
   public static float[] size() {
      List<String> lines = lines();
      if (lines.isEmpty()) {
         return new float[]{1.0F, 1.0F};
      }

      FontRenderer font = font();
      float width = 1.0F;
      for (String line : lines) {
         width = Math.max(width, font.getStringWidth(line));
      }

      return new float[]{width, lines.size() * LINE};
   }

   /** 在自己的左上角 (x, y) 处从上往下画；纯文字，没有底板。 */
   public static void render(float x, float y) {
      List<String> lines = lines();
      if (lines.isEmpty()) {
         return;
      }

      FontRenderer font = font();
      int color = JelloTheme.alpha(JelloTheme.HUD_WHITE, 0.8F);
      for (int i = 0; i < lines.size(); i++) {
         JelloDraw.text(font, lines.get(i), x, y + i * LINE, color);
      }
   }

   private static String time(int ticks) {
      if (ticks < 0) {
         return "**:**";
      }

      int total = ticks / 20;
      int seconds = total % 60;
      return total / 60 + ":" + (seconds < 10 ? "0" : "") + seconds;
   }

   private static String roman(int value) {
      String[] numerals = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
      return value > 0 && value < numerals.length ? numerals[value] : Integer.toString(value);
   }
}
