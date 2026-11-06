package wtf.moonlight.gui.hud;

import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.module.impl.display.NotificationHud;

/**
 * 通知区域的锚点与代表框（原坐标系）：各样式原本的出现位置不同（右下角 / 屏幕中部），
 * 缩放以锚点为原点，编辑器里拖的是这个代表框。
 */
public final class NotificationAnchor {
   private static final float W = 150.0F;
   private static final float H = 32.0F;

   private NotificationAnchor() {
   }

   private static boolean centered(NotificationHud ui) {
      return ui.mode.is("Default") || ui.mode.is("Exhi") && ui.center.get();
   }

   /** {ax, ay} */
   public static float[] anchor(NotificationHud ui, ScaledResolution sr) {
      float sw = sr.getScaledWidth();
      float sh = sr.getScaledHeight();
      if (ui.mode.is("Default")) {
         return new float[]{sw / 2.0F, sh / 2.0F + 55.0F};
      }

      if (centered(ui)) {
         return new float[]{sw / 2.0F, sh / 2.0F + 43.0F};
      }

      return new float[]{sw, sh};
   }

   /** 代表框 {x, y, w, h}（原坐标系）。 */
   public static float[] box(NotificationHud ui, ScaledResolution sr) {
      float[] a = anchor(ui, sr);
      if (centered(ui)) {
         return new float[]{a[0] - W / 2.0F, a[1] - H / 2.0F, W, H};
      }

      // 右下角：各样式离边缘 2~43 不等，取常见的 18
      return new float[]{a[0] - W - 5.0F, a[1] - 18.0F - H, W, H};
   }
}
