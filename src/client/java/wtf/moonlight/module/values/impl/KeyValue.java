package wtf.moonlight.module.values.impl;

import wtf.moonlight.module.values.Value;

/** 按键设置（Lua 脚本的 modules.registerKey）：存 LWJGL 键码，0 = 未绑定；ClickGUI 里点一下再按键。 */
public class KeyValue extends Value {
   private int key;

   public KeyValue(String name, int key) {
      super(name, null, () -> true);
      this.key = key;
   }

   public int get() {
      return this.key;
   }

   public void set(int key) {
      this.key = Math.max(0, key);
   }
}
