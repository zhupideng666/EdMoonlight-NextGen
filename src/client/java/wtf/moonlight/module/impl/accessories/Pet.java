package wtf.moonlight.module.impl.accessories;

import java.util.concurrent.CompletableFuture;
import wtf.moonlight.accessory.AccessoryAssets;
import wtf.moonlight.accessory.Catalog;
import wtf.moonlight.accessory.pet.PetDefinition;
import wtf.moonlight.accessory.pet.PetInstance;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.CatalogValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** Lunar 肩宠（356 只，Bedrock 模型 + Molang 动画状态机），只画在自己身上。 */
@ModuleInfo(name = "Pet", category = Categor.Accessories)
public class Pet extends Module {
   public final CatalogValue item = new CatalogValue("Pet", this, Catalog::pets, this::status);
   public final ListValue side = new ListValue("Shoulder", new String[]{"Right", "Left"}, "Right", this);
   public final SliderValue offsetX = new SliderValue("Offset X", 0.0F, -0.5F, 0.5F, 0.01F, this);
   public final SliderValue offsetY = new SliderValue("Offset Y", 0.0F, -0.5F, 0.5F, 0.01F, this);
   public final SliderValue offsetZ = new SliderValue("Offset Z", 0.0F, -0.5F, 0.5F, 0.01F, this);
   public final BoolValue hidePlatform = new BoolValue("Hide Platform", false, this);
   private String loadedId;
   private CompletableFuture<PetDefinition> loading;
   private PetDefinition definition;
   private boolean failed;
   private PetInstance world;
   private PetInstance preview;

   private String status() {
      if (wtf.moonlight.util.LunarCompat.isLunar()) {
         return "Off on Lunar Client";
      }

      Catalog.Entry e = this.item.selected();
      if (e == null) {
         return null;
      }

      this.definition();
      return this.failed ? "Failed to load" : this.definition == null ? "Loading…" : null;
   }

   /** 选中宠物的定义（后台加载完才非 null）。只在渲染线程调用。 */
   public PetDefinition definition() {
      Catalog.Entry e = this.item.selected();
      String id = e == null ? null : e.id;
      if (id == null) {
         this.reset(null);
         return null;
      }

      if (!id.equals(this.loadedId)) {
         this.reset(id);
         String gek = e.path;
         this.loading = AccessoryAssets.async(() -> {
            try {
               return PetDefinition.load(id, gek);
            } catch (Exception ex) {
               AccessoryAssets.LOG.warn("[Accessories] pet {} failed: {}", id, ex.toString());
               return null;
            }
         });
      }

      if (this.loading != null && this.loading.isDone()) {
         this.definition = this.loading.getNow(null);
         this.failed = this.definition == null;
         this.loading = null;
      }

      return this.definition;
   }

   private void reset(String id) {
      this.loadedId = id;
      this.loading = null;
      this.definition = null;
      this.failed = false;
      this.world = null;
      this.preview = null;
   }

   /** 世界里 / ClickGUI 预览里各用一个实例，状态机互不干扰。 */
   public PetInstance instance(boolean gui) {
      PetDefinition d = this.isEnabled() ? this.definition() : null;
      if (d == null) {
         return null;
      }

      if (gui) {
         if (this.preview == null || this.preview.def != d) {
            this.preview = new PetInstance(d);
         }

         this.preview.hidePlatform = this.hidePlatform.get();
         return this.preview;
      }

      if (this.world == null || this.world.def != d) {
         this.world = new PetInstance(d);
      }

      this.world.hidePlatform = this.hidePlatform.get();
      return this.world;
   }
}
