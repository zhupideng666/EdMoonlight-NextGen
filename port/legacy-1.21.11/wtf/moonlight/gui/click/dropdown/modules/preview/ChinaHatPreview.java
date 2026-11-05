// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import java.awt.Color;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.module.impl.visual.ChinaHat;

/** ChinaHat：头顶的锥形帽，与游戏内同样的几何（头顶 1.9 格、锥高 = 半径 / 2）和颜色流动（模式 / Points / Size / Off Set）。 */
final class ChinaHatPreview extends PlayerPreview {
   private final ChinaHat hat;

   ChinaHatPreview(ChinaHat hat) {
      super(hat, 16.0F);
      this.hat = hat;
   }

   @Override
   public String subtitle() {
      return this.hat.mode.getValue();
   }

   @Override
   protected void fx3d(Stage s) {
      int points = Math.max(3, this.hat.points.getValue().intValue());
      float radius = this.hat.size.getValue();
      float offset = this.hat.offSetValue.getValue();
      Color[] table = this.hat.palette();
      Color[] colors = new Color[points + 1];
      for (int i = 0; i <= points; i++) {
         colors[i] = offset <= 0.0F ? table[0] : this.hat.fadeBetween(table, offset, i * (offset / points));
      }

      float y = 1.9F;
      // 锥面：半透明（与游戏内 alpha 128 一致）
      GL11.glBegin(GL11.GL_TRIANGLE_FAN);
      Fx3D.color(0xFF000000 | colors[0].getRGB());
      GL11.glVertex3f(0.0F, y + radius / 2.0F, 0.0F);
      for (int i = 0; i <= points; i++) {
         double a = i * Math.PI * 2.0 / points;
         Fx3D.color(128 << 24 | colors[i].getRGB() & 0xFFFFFF);
         GL11.glVertex3f((float)(Math.cos(a) * radius), y, (float)(Math.sin(a) * radius));
      }

      GL11.glEnd();
      // 帽沿：不透明的细线
      float[][] rim = new float[points][];
      int[] rimColors = new int[points];
      for (int i = 0; i < points; i++) {
         double a = i * Math.PI * 2.0 / points;
         rim[i] = new float[]{(float)(Math.cos(a) * radius), y, (float)(Math.sin(a) * radius)};
         rimColors[i] = 0xFF000000 | colors[i].getRGB() & 0xFFFFFF;
      }

      float[][] closed = new float[points + 1][];
      System.arraycopy(rim, 0, closed, 0, points);
      closed[points] = rim[0];
      int[] closedColors = new int[points + 1];
      System.arraycopy(rimColors, 0, closedColors, 0, points);
      closedColors[points] = rimColors[0];
      Fx3D.strip(closed, closedColors, 1.0F);
   }
}
