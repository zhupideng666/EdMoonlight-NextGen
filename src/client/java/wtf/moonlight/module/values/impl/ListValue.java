package wtf.moonlight.module.values.impl;

import java.util.Arrays;
import java.util.function.Supplier;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

public class ListValue extends Value {
   private int index;
   public String[] modes;

   public ListValue(String name, String[] modes, String current, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.modes = modes;
      this.index = Arrays.asList(modes).indexOf(current);
   }

   public ListValue(String name, String[] modes, String current, Module module) {
      super(name, module, () -> true);
      this.modes = modes;
      this.index = Arrays.asList(modes).indexOf(current);
   }

   public boolean is(String mode) {
      return this.getValue().equals(mode);
   }

   public String getValue() {
      try {
         return this.index >= 0 && this.index < this.modes.length ? this.modes[this.index] : this.modes[0];
      } catch (ArrayIndexOutOfBoundsException var2) {
         return "ERROR";
      }
   }

   public void setValue(String mode) {
      int i = Arrays.asList(this.modes).indexOf(mode);
      if (i < 0 && mode != null) {
         // 还没注册的模式（Lua 脚本加的模式在配置读取之后才加入）：先记下，setModes 时再选上
         this.pending = mode;
         return;
      }

      this.pending = null;
      this.index = i;
   }

   /** 配置里选了、但当前没有的模式名（等脚本注册）。 */
   private String pending;

   /** 换一组模式（Lua 脚本注册 / 卸载模式时）：尽量保持当前选择；当前选的模式没了就退回第一个，并记下等它回来。 */
   public void setModes(String[] modes) {
      String current = this.pending != null ? this.pending : this.getValue();
      this.modes = modes;
      int i = Arrays.asList(modes).indexOf(current);
      if (i >= 0) {
         this.index = i;
         this.pending = null;
      } else {
         this.index = 0;
         this.pending = current;
      }
   }

   /** 保存配置时用：选中的模式暂时不在列表里（脚本没加载）也保存原来的名字。 */
   public String getSavedValue() {
      return this.pending != null ? this.pending : this.getValue();
   }

   public void setValue(int mode) {
      this.index = mode;
   }

   public int getIndex() {
      return this.index;
   }

   public String[] getModes() {
      return this.modes;
   }

   public void setIndex(int index) {
      this.index = index;
   }
}
