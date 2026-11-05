package wtf.moonlight.module.values.impl;

import java.util.function.Supplier;
import wtf.moonlight.accessory.Catalog;
import wtf.moonlight.module.Module;

/**
 * 从饰品目录里选一项（ClickGUI 里是带搜索的缩略图网格，见 CatalogComponent）。
 * 存的是条目 id（空 = 不选），继承 StringValue 以沿用模块配置的读写。
 */
public class CatalogValue extends StringValue {
   private final Supplier<Catalog> catalog;
   private final Supplier<String> status;

   public CatalogValue(String name, Module module, Supplier<Catalog> catalog, Supplier<String> status) {
      super(name, "", module, () -> true);
      this.catalog = catalog;
      this.status = status;
   }

   public Catalog catalog() {
      return this.catalog.get();
   }

   /** 选中项的加载状态（下载中 / 失败），没有返回 null。 */
   public String status() {
      return this.status == null ? null : this.status.get();
   }

   public Catalog.Entry selected() {
      return this.catalog().get(this.getValue());
   }

   public void select(String id) {
      this.setText(id == null ? "" : id);
   }
}
