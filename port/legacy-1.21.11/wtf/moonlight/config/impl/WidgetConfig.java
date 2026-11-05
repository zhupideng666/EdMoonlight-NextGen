package wtf.moonlight.config.impl;

import com.google.gson.JsonObject;
import wtf.moonlight.Client;
import wtf.moonlight.config.Config;
import wtf.moonlight.gui.hud.HudManager;
import wtf.moonlight.gui.widget.Widget;

public class WidgetConfig extends Config {
   /** HUD 编辑器的自定义实例与内置元素变换放在同一个文件里，键名不会和 Widget 名冲突。 */
   private static final String HUDS = "$huds";

   public WidgetConfig(String name) {
      super(name);
   }

   @Override
   public void loadConfig(JsonObject object) {
      for (Widget widget : Client.INSTANCE.getWidgetManager().widgetList) {
         if (object.has(widget.name)) {
            JsonObject obj = object.get(widget.name).getAsJsonObject();
            widget.x = obj.get("x").getAsFloat();
            widget.y = obj.get("y").getAsFloat();
            if (obj.has("scale")) {
               widget.scaleValue.setValue(obj.get("scale").getAsFloat());
            }
         }
      }

      if (object.has(HUDS) && object.get(HUDS).isJsonObject()) {
         HudManager.get().load(object.getAsJsonObject(HUDS));
      }
   }

   @Override
   public JsonObject saveConfig() {
      JsonObject object = new JsonObject();

      for (Widget widget : Client.INSTANCE.getWidgetManager().widgetList) {
         JsonObject widgetObj = new JsonObject();
         widgetObj.addProperty("x", widget.x);
         widgetObj.addProperty("y", widget.y);
         widgetObj.addProperty("scale", widget.getScale());
         object.add(widget.name, widgetObj);
      }

      object.add(HUDS, HudManager.get().save());
      return object;
   }
}
