// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.utils;



import java.net.URI;

public class SystemUtils {
   public static void openWebLink(URI url) {
  // EdMoonlight 1.21: AWT is headless (no java.awt.Desktop)
      net.minecraft.util.Util.getPlatform().openUri(url);
   }
}
