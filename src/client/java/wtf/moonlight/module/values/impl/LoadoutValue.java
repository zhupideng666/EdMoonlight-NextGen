package wtf.moonlight.module.values.impl;

import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

/**
 * Marker value for the inline Loadout widget card (hotbar preview strip / keep & toss lists).
 * Holds no data of its own: the widget edits the module's hidden {@code HotbarLayout} / {@code FilterList}
 * values directly, so configs need no new format.
 */
public class LoadoutValue extends Value {
   public enum Kind {
      /** 9 hotbar cells + backpack dropdown + keep/toss chips（副手不在卡片里，用它自己的 Offhand 设置）。 */
      INV_MANAGER,
  /** Blacklist / Whitelist chips only. */
      CHEST_STEALER
   }

   private final Module module;
   private final Kind kind;

   public LoadoutValue(String name, Module module, Kind kind) {
      super(name, module, () -> true);
      this.module = module;
      this.kind = kind;
   }

   public Module module() {
      return this.module;
   }

   public Kind kind() {
      return this.kind;
   }
}
