// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;



import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.StringValue;

@ModuleInfo(
   name = "NameHider",
   category = Categor.Misc
)
public class NameHider extends Module {
   public final StringValue name = new StringValue("Name", "Randomguy", this);

   public String getFakeName(String s) {
      if (mc.player != null) {
         s = s.replace(mc.player.getName().getString(), this.name.getValue());
      }

      return s;
   }
}
