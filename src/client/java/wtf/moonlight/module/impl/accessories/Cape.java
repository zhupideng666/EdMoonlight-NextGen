package wtf.moonlight.module.impl.accessories;

import net.minecraft.world.entity.Entity;
import wtf.moonlight.accessory.Catalog;
import wtf.moonlight.accessory.StripTexture;
import wtf.moonlight.accessory.cape.LunarCapes;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.CatalogValue;

/**
 * Lunar 披风（2308 款，含动画）。贴图首次选中时从 Lunar CDN 下载并缓存；只替换自己的披风，
 * 优先于 Interface 里的客户端披风。
 */
@ModuleInfo(name = "Cape", category = Categor.Accessories)
public class Cape extends Module {
   public final CatalogValue item = new CatalogValue("Cape", this, Catalog::capes, this::status);

   private String status() {
      if (wtf.moonlight.util.LunarCompat.isLunar()) {
         return "Off on Lunar Client";
      }

      Catalog.Entry e = this.item.selected();
      return e == null ? null : LunarCapes.status(e.cape);
   }

   /** 自己的 Lunar 披风纹理（已就绪时），否则 null。只在渲染线程调用。 */
   public StripTexture textureFor(Entity entity) {
      if (entity != mc.player || !this.isEnabled()) {
         return null;
      }

      Catalog.Entry e = this.item.selected();
      return e == null ? null : LunarCapes.texture(e.cape);
   }

   @Override
   public void onDisable() {
      LunarCapes.release();
   }
}
