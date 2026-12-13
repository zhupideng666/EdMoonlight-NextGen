package wtf.moonlight.gui.jello;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.visual.ClickGUI;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Sigma 5 的 Tab 列表（Sigma-CN net/minecraft/client/gui/overlay/PlayerTabOverlayGui）：
 * 打开时整块从 0.94 缩放到 1；原版 Integer.MIN_VALUE 的黑底换成「背后模糊 + 90 × 进度 的黑底」。
 * 由 PlayerTabOverlayMixin 调用，开关在 ClickGUI 的 Jello Tab List。
 */
public final class JelloTab {
   private static final long OPEN_MS = 150L;
   private static long openedAt;

   private JelloTab() {
   }

   private static boolean enabled() {
      ClickGUI gui = Client.INSTANCE == null || Client.INSTANCE.getModuleManager() == null
         ? null : Client.INSTANCE.getModuleManager().getModule(ClickGUI.class);
      return gui != null && gui.jelloTab.get();
   }

   public static void visible(boolean visible) {
      if (visible) {
         openedAt = System.currentTimeMillis();
      }
   }

   private static float progress() {
      return JelloDraw.easeOutQuad((System.currentTimeMillis() - openedAt) / (float)OPEN_MS);
   }

  /** 套上缩放；返回 true 表示压了一层矩阵，结束时要 pop。 */
   public static boolean begin(GuiGraphicsExtractor graphics, int screenWidth) {
      if (!enabled()) {
         return false;
      }

      float s = 0.94F + 0.06F * progress();
      float cx = screenWidth / 2.0F;
      float cy = 10.0F;
      graphics.pose().pushMatrix();
      graphics.pose().translate(cx, cy);
      graphics.pose().scale(s, s);
      graphics.pose().translate(-cx, -cy);
      return true;
   }

   public static void fill(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color) {
      if (color != Integer.MIN_VALUE || !enabled()) {
         graphics.fill(x0, y0, x1, y1, color);
         return;
      }

      Draw2D.blur(x0, y0, x1 - x0, y1 - y0, 0.0F, 1.0F);
      int alpha = Math.round(90.0F * progress());
      graphics.fill(x0, y0, x1, y1, alpha << 24);
   }
}
