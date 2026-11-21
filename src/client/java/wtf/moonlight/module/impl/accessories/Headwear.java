package wtf.moonlight.module.impl.accessories;

import net.minecraft.world.entity.Entity;
import wtf.moonlight.accessory.Catalog;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.CatalogValue;

/** 头饰（Hoplite 的 284 顶帽子 / 眼镜 / 面具），只画在自己身上。 */
@ModuleInfo(name = "Headwear", category = Categor.Accessories)
public class Headwear extends Module {
   public final CatalogValue item = new CatalogValue("Headwear", this, Catalog::headwear,
      () -> wtf.moonlight.util.LunarCompat.isLunar() ? "Off on Lunar Client" : null);
   public final BoolValue shiny = new BoolValue("Shiny", false, this, () -> {
      Catalog.Entry e = this.item.selected();
      return e != null && e.hasShiny;
   });
   public final BoolValue hideHelmet = new BoolValue("Hide Helmet", true, this);

   /** 当前要画的模型路径，没有返回 null。 */
   public String modelPath() {
      Catalog.Entry e = this.item.selected();
      if (!this.isEnabled() || e == null) {
         return null;
      }

      return this.shiny.get() && e.hasShiny ? e.id + "/shiny" : e.path;
   }

   /** 这个实体的头盔 / 头部方块要不要藏起来（只对自己）。 */
   public boolean hidesHelmet(Entity entity) {
      return entity == mc.player && this.hideHelmet.get() && this.modelPath() != null;
   }
}
