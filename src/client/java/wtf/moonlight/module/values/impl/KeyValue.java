package wtf.moonlight.module.values.impl;

import java.util.function.Supplier;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.util.KeyUtil;

/**
 * 按键设置：存 {@link KeyUtil} 的编码（0 = 未绑定，正数 = GLFW 键码，负数 = 鼠标键）。
 * ClickGUI 里渲染成一个按键按钮：点一下，再按一个键（或按一下鼠标键）就完成绑定。
 * 脚本模块用它存 modules.registerKey 的按键；内置模块用它存功能里的绑定键。
 */
public class KeyValue extends Value {
   private int key;
   private final int defaultKey;
   /** 由模块自己声明（true）还是脚本后来加的（false）：只有前者写进配置。 */
   private final boolean owned;

   /** 脚本模块用：不挂在模块字段上，由 modules.registerKey 手动加进 getValues()。 */
   public KeyValue(String name, int key) {
      super(name, null, () -> true);
      this.defaultKey = KeyUtil.normalize(key);
      this.key = this.defaultKey;
      this.owned = false;
   }

   public KeyValue(String name, int key, Module module) {
      this(name, key, module, () -> true);
   }

   public KeyValue(String name, int key, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.defaultKey = KeyUtil.normalize(key);
      this.key = this.defaultKey;
      this.owned = module != null;
   }

   public int get() {
      return this.key;
   }

   public void set(int key) {
      this.key = KeyUtil.normalize(key);
   }

   public boolean isBound() {
      return this.key != KeyUtil.NONE;
   }

   /** 这一帧这个键 / 鼠标键是否按下。 */
   public boolean isPressed() {
      return KeyUtil.isPressed(this.key);
   }

   /** 按键的可读名字（"A"、"RShift"、"LMB"）；未绑定返回 null。 */
   public String getKeyName() {
      return KeyUtil.name(this.key);
   }

   public boolean isOwned() {
      return this.owned;
   }

   @Override
   public boolean isDefault() {
      return this.key == this.defaultKey;
   }

   @Override
   public void reset() {
      this.key = this.defaultKey;
   }
}
