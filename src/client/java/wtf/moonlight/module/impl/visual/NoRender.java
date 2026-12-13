// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.visual;



import java.util.Arrays;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;

@ModuleInfo(
   name = "NoRender",
   category = Categor.Visual
)
public class NoRender extends Module {
   private final MultiBoolValue doList = new MultiBoolValue(
      "Do",
      Arrays.asList(
         new BoolValue("Blinding", true),
         new BoolValue("Nausea", true),
         new BoolValue("Armor", true),
         new BoolValue("Mob In Spawner", true),
         new BoolValue("Enchant Table Book", true),
         new BoolValue("Eat Particles", true),
         new BoolValue("Block Break Particles", true),
         new BoolValue("Block Break Overlay", true),
         new BoolValue("Title", true),
         new BoolValue("Pumpkin Blur", true),
         new BoolValue("Liquids Fog", true),
         new BoolValue("Floating Items", true),
         new BoolValue("Map Contents", true),
         new BoolValue("Map Markers", true),
         new BoolValue("Portal", true),
         new BoolValue("Wall Overlay", true),
         new BoolValue("Falling Blocks", true),
         new BoolValue("Beacon Beams", true),
         new BoolValue("Skylight Updates", true),
         new BoolValue("Gui Background", true),
         new BoolValue("Sign Text", true),
         new BoolValue("Invisible Entities", true),
         new BoolValue("Boss Bars", true),
         new BoolValue("Explosion Particles", true),
         new BoolValue("World Border", true)
      ),
      this
   );

  /**
  * 查询指定选项是否处于「渲染/执行」状态。
  * 勾选 = 正常渲染/执行，未勾选 = 不渲染/不执行。
  */
   public boolean shouldRender(String name) {
      for (BoolValue option : this.doList.getValues()) {
         if (option.getName().equalsIgnoreCase(name)) {
            return option.get();
         }
      }

      return true;
   }

  /**
  * 供渲染代码调用：模块未开启或选项被勾选时返回 true（正常渲染）。
  */
   public static boolean doRender(String name) {
      NoRender module = Client.INSTANCE.getModuleManager().getModule(NoRender.class);
      return module == null || !module.isEnabled() || module.shouldRender(name);
   }
}