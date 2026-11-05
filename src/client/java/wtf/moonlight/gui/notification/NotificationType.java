// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.notification;



import java.awt.Color;

public enum NotificationType {
   OKAY("okay", new Color(65, 252, 65)),
   INFO("info", new Color(127, 174, 210)),
   NOTIFY("notify", new Color(255, 255, 94)),
   WARNING("warning", new Color(226, 87, 76));

   private final String name;
   private final Color color;

   public String getName() {
      return this.name;
   }

   public Color getColor() {
      return this.color;
   }

   private NotificationType(String name, Color color) {
      this.name = name;
      this.color = color;
   }
}
