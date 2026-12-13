// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;



import wtf.moonlight.ingameime.ClientProxy;
import wtf.moonlight.ingameime.Config;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.StringValue;

/**
 * IngameIME-PVP 1.0.1 对齐（全屏下使用输入法）。设置项对应原版 config：
 * API / UiLess / TurnOffOnMouseMove / AlphaModeText / NativeModeText。开关输入法的按键在 控制 → IngameIME 里改（默认 Home）。
 */
@ModuleInfo(
   name = "IngameIME",
   category = Categor.Misc
)
public class IngameIMEModule extends Module {
   public final ListValue api = new ListValue("API", new String[]{"TextServiceFramework", "Imm32"}, "TextServiceFramework", this);
   public final BoolValue uiLess = new BoolValue("UiLess", true, this);
   public final BoolValue turnOffOnMouseMove = new BoolValue("Turn Off On Mouse Move", true, this);
   public final StringValue alphaModeText = new StringValue("Alpha Mode Text", "A", this);
   public final StringValue nativeModeText = new StringValue("Native Mode Text", "中", this);

   public IngameIMEModule() {
      Config.bind(this.api, this.uiLess, this.turnOffOnMouseMove, this.alphaModeText, this.nativeModeText);
      ClientProxy.module = this;
      this.setEnabled(true);
   }

   @Override
   public void onDisable() {
      ClientProxy.shutdown();
   }
}
