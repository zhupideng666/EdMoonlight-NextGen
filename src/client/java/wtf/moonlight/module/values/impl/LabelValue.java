package wtf.moonlight.module.values.impl;

import wtf.moonlight.module.values.Value;

/** 只显示文字的设置行（Lua 脚本的 modules.registerDescription / registerGroup），不保存。 */
public class LabelValue extends Value {
   private final boolean header;

   public LabelValue(String text, boolean header) {
      super(text, null, () -> true);
      this.header = header;
   }

   public boolean isHeader() {
      return this.header;
   }
}
