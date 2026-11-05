// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.neverlose;



import java.awt.Color;

/**
 * NeverLose 配色（只剩静态颜色）。
 * 旧的 NeverLose ClickGUI 界面已移除，但 HUD 里的 NeverLose 样式（水印、MobEffects HUD、Target HUD、HotKey、Interface 背景色）
 * 仍然引用这些颜色，所以保留类名和字段；值与原界面构造时设置的完全一致。
 */
public final class NeverLose {
   public static final Color bgColor = new Color(3096);
   public static final int textRGB = -1;
   public static final int iconRGB = new Color(48127).getRGB();
   public static final int outlineTextRGB = new Color(48127).getRGB();

   private NeverLose() {
   }
}
