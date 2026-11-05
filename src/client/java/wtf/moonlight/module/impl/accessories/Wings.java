package wtf.moonlight.module.impl.accessories;

import wtf.moonlight.accessory.Catalog;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.CatalogValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** 背后的翅膀（Hoplite 的 19 对），只画在自己身上。 */
@ModuleInfo(name = "Wings", category = Categor.Accessories)
public class Wings extends Module {
   public final CatalogValue item = new CatalogValue("Wings", this, Catalog::wings, null);
   public final SliderValue offsetY = new SliderValue("Height", 0.0F, -0.5F, 0.5F, 0.02F, this);
   public final SliderValue scale = new SliderValue("Scale", 1.0F, 0.5F, 1.5F, 0.05F, this);

   public String modelPath() {
      Catalog.Entry e = this.item.selected();
      return this.isEnabled() && e != null ? e.path : null;
   }
}
