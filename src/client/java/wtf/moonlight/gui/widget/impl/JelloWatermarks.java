package wtf.moonlight.gui.widget.impl;

import java.util.Locale;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.jello.JelloDraw;
import wtf.moonlight.gui.jello.JelloTheme;
import wtf.moonlight.module.impl.display.Watermark;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Sigma 5 Jello 的两个信息 HUD，作为水印样式（几何按 Sigma 像素 × 0.5）：
 * <ul>
 * <li>{@code Jello Info}（Sigma InfoHUD）：左下角小人（高 114px，脚底在屏幕底上 22px）、护甲竖排 32px 图标 + 耐久条
 * （28×5 半透明暗底，28×耐久 × 3 绿条，低于 20% 变红）、坐标（Medium 20，白 80%，底上 42px）。</li>
 * <li>{@code Jello Coords}（Sigma Coords）：坐标 Light 18，黑 50% 偏移影 + 白 80%，以 x = 85px 居中；
 * 移动 / 跳 / 潜行时 Animation(1500) 正向，easeOutBack 弹到 1.0；静止且进度满后反向，easeInQuad 缩回 0.9。</li>
 * </ul>
 */
public final class JelloWatermarks implements InstanceAccess {
   public static final String INFO = "Jello Info";
   public static final String COORDS = "Jello Coords";
   public static final String[] STYLES = {INFO, COORDS};
   private static final EquipmentSlot[] ARMOR = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
   private static final JelloDraw.Anim COORD_ANIM = new JelloDraw.Anim(1500L, 1500L);
   private static double lastX = Double.NaN;
   private static double lastY;
   private static double lastZ;

   private JelloWatermarks() {
   }

   public static boolean is(String style) {
      return INFO.equals(style) || COORDS.equals(style);
   }

   private static Watermark module() {
      return INSTANCE.getModuleManager().getModule(Watermark.class);
   }

   public static float[] bounds(String style) {
      ScaledResolution sr = new ScaledResolution(mc);
      if (COORDS.equals(style)) {
         return new float[]{0.0F, 0.0F, 85.0F, 12.0F};
      }

      float h = 72.0F;
      return new float[]{0.0F, sr.getScaledHeight() - h, infoWidth(), h};
   }

   public static void draw(String style) {
      if (mc.player == null) {
         return;
      }

      if (COORDS.equals(style)) {
         drawCoords();
      } else {
         drawInfo(new ScaledResolution(mc));
      }
   }

   // ---------------------------------------------------------------- Info

   private static String coordText(boolean precise) {
      if (!precise) {
         return Math.round(mc.player.getX()) + " " + Math.round(mc.player.getY()) + " " + Math.round(mc.player.getZ());
      }

      return String.format(Locale.ROOT, "%.1f %.1f %.1f", mc.player.getX(), mc.player.getY(), mc.player.getZ());
   }

   private static int armorCount() {
      int n = 0;
      for (EquipmentSlot slot : ARMOR) {
         if (!mc.player.getItemBySlot(slot).isEmpty()) {
            n++;
         }
      }

      return n;
   }

   private static float infoWidth() {
      Watermark m = module();
      float x = 7.0F;
      if (m.jelloShowPlayer.get()) {
         x += 45.0F;
      }

      if (m.jelloShowArmor.get()) {
         x += mc.player != null && armorCount() > 0 ? 21.0F : 1.5F;
      }

      if (!m.jelloCoords.is("None") && mc.player != null) {
         x += JelloTheme.medium(20.0F).getStringWidth(coordText(m.jelloCoords.is("Precise"))) + 5.0F;
      }

      return Math.max(20.0F, x);
   }

   private static void drawInfo(ScaledResolution sr) {
      Watermark m = module();
      float h = sr.getScaledHeight();
      float x = 7.0F;
      if (m.jelloShowPlayer.get()) {
  // Sigma drawEntityOnScreen(x + 57, H - 22, 57)：脚底在 H - 11，模型宽 57 / 2
         RenderUtil.drawEntityOnScreen(28.5F, h - 11.0F, 28.5F, mc.player);
         x += 45.0F;
      }

      if (m.jelloShowArmor.get()) {
         int count = 0;
         float baseY = h - 7.0F;
         for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = mc.player.getItemBySlot(slot);
            if (stack.isEmpty()) {
               continue;
            }

            count++;
            float iy = baseY - 16.0F * count;
            RenderUtil.renderItemStack(stack, x, iy, 1.0F);
            if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
               float durability = 1.0F - (float)stack.getDamageValue() / stack.getMaxDamage();
               if (durability != 1.0F) {
                  Draw2D.rect(x + 1.0F, iy + 14.0F, 14.0F, 2.5F, JelloTheme.alpha(JelloTheme.BAR_BG, 0.5F));
                  Draw2D.rect(x + 1.0F, iy + 14.0F, 14.0F * durability, 1.5F,
                     JelloTheme.alpha(durability > 0.2F ? JelloTheme.BAR_OK : JelloTheme.BAR_LOW, 0.9F));
               }
            }
         }

         x += count != 0 ? 21.0F : 1.5F;
      }

      if (!m.jelloCoords.is("None")) {
         String text = coordText(m.jelloCoords.is("Precise"));
         JelloDraw.text(JelloTheme.medium(20.0F), text, x, h - 21.0F, JelloTheme.alpha(JelloTheme.HUD_WHITE, 0.8F));
      }
   }

   // ---------------------------------------------------------------- Coords

   private static void tickCoords() {
      double px = mc.player.getX();
      double py = mc.player.getY();
      double pz = mc.player.getZ();
      boolean moved = Double.isNaN(lastX) || px != lastX || py != lastY || pz != lastZ;
      lastX = px;
      lastY = py;
      lastZ = pz;
      boolean animate = moved || !mc.player.onGround() || mc.player.isShiftKeyDown();
      if (!animate) {
         if (COORD_ANIM.get() == 1.0F && COORD_ANIM.isForward()) {
            COORD_ANIM.forward(false);
         }
      } else {
         COORD_ANIM.forward(true);
      }
   }

   private static void drawCoords() {
      tickCoords();
      float p = COORD_ANIM.get();
      float alphaScale = Math.min(1.0F, 0.6F + p * 2.0F);
      String text = String.format(Locale.ROOT, "%.0f %.0f %.0f", mc.player.getX(), mc.player.getY(), mc.player.getZ());
      FontRenderer font = JelloTheme.light(18.0F);
      float cx = 42.5F;
      float width = font.getStringWidth(text);
      float scale = Math.min(1.0F, 75.0F / Math.max(1.0F, width));
      if (!COORD_ANIM.isForward()) {
         scale *= 0.9F + JelloDraw.easeInQuad(Math.min(1.0F, p * 8.0F)) * 0.1F;
      } else {
         scale *= 0.9F + JelloDraw.easeOutBack(Math.min(1.0F, p * 7.0F)) * 0.1F;
      }

      float tx = cx - width / 2.0F;
      JelloDraw.scale(cx, 5.0F, scale, () -> JelloDraw.shadowText(font, text, tx, 0.0F,
         JelloTheme.alpha(JelloTheme.HUD_WHITE, 0.8F * alphaScale), JelloTheme.alpha(0xFF000000, 0.5F * alphaScale)));
   }
}
