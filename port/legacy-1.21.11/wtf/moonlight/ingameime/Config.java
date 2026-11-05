package wtf.moonlight.ingameime;

import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.StringValue;

/**
 * IngameIME 原版的 Forge Configuration 换成模块设置（{@link wtf.moonlight.module.impl.misc.IngameIMEModule}）。
 * 保留原来的 Property 调用方式（getString / getBoolean / set），移植代码不用改。
 */
public class Config {
   public static Config.Property API_Windows = null;
   public static Config.Property UiLess_Windows = null;
   public static Config.Property TurnOffOnMouseMove = null;
   public static Config.Property AlphaModeText = null;
   public static Config.Property NativeModeText = null;

   public static void bind(ListValue api, BoolValue uiLess, BoolValue turnOffOnMouseMove, StringValue alphaModeText, StringValue nativeModeText) {
      API_Windows = new Config.Property(api);
      UiLess_Windows = new Config.Property(uiLess);
      TurnOffOnMouseMove = new Config.Property(turnOffOnMouseMove);
      AlphaModeText = new Config.Property(alphaModeText);
      NativeModeText = new Config.Property(nativeModeText);
   }

   public static final class Property {
      private final Value value;

      Property(Value value) {
         this.value = value;
      }

      public String getString() {
         if (this.value instanceof ListValue l) {
            return l.getValue();
         } else if (this.value instanceof StringValue s) {
            return s.getText();
         } else {
            return String.valueOf(this.getBoolean());
         }
      }

      public boolean getBoolean() {
         return this.value instanceof BoolValue b && b.get();
      }

      public void set(boolean v) {
         if (this.value instanceof BoolValue b) {
            b.set(v);
         }
      }
   }
}
