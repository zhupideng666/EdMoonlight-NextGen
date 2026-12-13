package wtf.moonlight.module.values.impl;

import java.util.Arrays;
import java.util.function.Supplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.module.values.Value;

/**
 * 下拉选择项。模式名统一走 {@link ModeNames}：声明、配置读取和代码比较都用规范名，
 * 旧名字（旧配置、旧脚本、旧测试）在读取时映射到规范名。
 */
public class ListValue extends Value {
   private static final Logger LOGGER = LogManager.getLogger(ListValue.class);
   private int index;
   public String[] modes;
  /** 声明时的默认模式（规范名）。 */
   private final String defaultMode;

   public ListValue(String name, String[] modes, String current, Module module, Supplier<Boolean> visible) {
      super(name, module, visible);
      this.modes = ModeNames.canonicalAll(modes);
      this.index = this.resolve(current, name);
      this.defaultMode = this.modes.length == 0 ? null : this.modes[this.index];
   }

   public ListValue(String name, String[] modes, String current, Module module) {
      super(name, module, () -> true);
      this.modes = ModeNames.canonicalAll(modes);
      this.index = this.resolve(current, name);
      this.defaultMode = this.modes.length == 0 ? null : this.modes[this.index];
   }

  /** 默认值必须落在模式表里；不在就退回第一项，避免 index=-1 让 ClickGUI 选中项和保存值对不上。 */
   private int resolve(String value, String name) {
      if (this.modes.length == 0) {
         return -1;
      }

      int found = this.indexOf(value);
      if (found >= 0) {
         return found;
      }

      if (value != null) {
         LOGGER.warn("Mode '{}' of setting '{}' is not in {}; falling back to '{}'.", value, name, Arrays.toString(this.modes), this.modes[0]);
      }

      return 0;
   }

  /** 先按原字符串找，再按规范名找（旧名字和旧配置走这条）。 */
   private int indexOf(String value) {
      if (value == null) {
         return -1;
      }

      int direct = Arrays.asList(this.modes).indexOf(value);
      if (direct >= 0) {
         return direct;
      }

      String canonical = ModeNames.canonical(value);
      return Arrays.asList(this.modes).indexOf(canonical);
   }

   public boolean is(String mode) {
      String current = this.getValue();
      return current.equals(mode) || current.equals(ModeNames.canonical(mode));
   }

   public String getValue() {
      try {
         return this.index >= 0 && this.index < this.modes.length ? this.modes[this.index] : this.modes[0];
      } catch (ArrayIndexOutOfBoundsException var2) {
         return "ERROR";
      }
   }

   public void setValue(String mode) {
      int i = this.indexOf(mode);
      if (i < 0 && mode != null) {
  // 还没注册的模式（JS 脚本加的模式在配置读取之后才加入）：先记下，setModes 时再选上
         this.pending = ModeNames.canonical(mode);
         return;
      }

      this.pending = null;
      this.index = i;
   }

  /** 配置里选了、但当前没有的模式名（等脚本注册）。 */
   private String pending;

  /** 换一组模式（JS 脚本注册 / 卸载模式时）：尽量保持当前选择；当前选的模式没了就退回第一个，并记下等它回来。 */
   public void setModes(String[] modes) {
      String current = this.pending != null ? this.pending : this.getValue();
      this.modes = ModeNames.canonicalAll(modes);
      int i = this.indexOf(current);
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

   @Override
   public boolean isDefault() {
      return this.defaultMode == null || this.defaultMode.equals(this.getSavedValue());
   }

   @Override
   public void reset() {
      if (this.defaultMode != null) {
         this.setValue(this.defaultMode);
      }
   }
}
