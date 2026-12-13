package wtf.moonlight.module.submode;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * 把一组 Prime 子模式挂到 Moonlight 父模块上。
 * <ul>
 *  <li>{@link #of(Module, ListValue)}：单选（父模块的 Mode 下拉框选中某个名字）；</li>
 *  <li>{@link #of(Module, MultiBoolValue)}：多选（例如 Disabler 的 Options 勾选项）。</li>
 * </ul>
 * 同步时机：父模块 enable / disable 时立即同步；另外每 tick 由 SubModeComponent 调 {@link #syncAll()}，
 * 处理开着模块时在 ClickGUI 里切换模式、加载配置等情况。
 */
public final class ModeHost implements InstanceAccess {
   private static final List<ModeHost> HOSTS = new CopyOnWriteArrayList<>();
   private final Module parent;
   private final Predicate<String> selector;
   private final List<Mode<?>> modes = new ArrayList<>();

   private ModeHost(Module parent, Predicate<String> selector) {
      this.parent = parent;
      this.selector = selector;
      parent.addModeHost(this);
      HOSTS.add(this);
   }

   public static ModeHost of(Module parent, ListValue mode) {
      return new ModeHost(parent, mode::is);
   }

   public static ModeHost of(Module parent, MultiBoolValue options) {
      return new ModeHost(parent, options::isEnabled);
   }

   public <M extends Mode<?>> M add(M mode) {
      mode.host = this;
      this.modes.add(mode);
      return mode;
   }

   public boolean isSelected(Mode<?> mode) {
      return this.selector.test(mode.getName());
   }

  /** 当前被选中的第一个子模式（不论父模块是否开启），对应 Prime 的 {@code getMode().getValue()}。 */
   public Mode<?> getSelected() {
      for (Mode<?> mode : this.modes) {
         if (this.isSelected(mode)) {
            return mode;
         }
      }

      return null;
   }

   public boolean isAnySelected() {
      return this.getSelected() != null;
   }

   public void sync() {
      if (!this.parent.isEnabled()) {
         this.deactivate();
      } else {
         boolean inGame = mc.player != null && mc.level != null;

         for (Mode<?> mode : this.modes) {
            if (!this.isSelected(mode)) {
               mode.unregister();
            } else if (inGame && this.parent.isEnabled()) {
               mode.register();
            }
         }
      }
   }

   public void deactivate() {
      for (Mode<?> mode : this.modes) {
         mode.unregister();
      }
   }

   public static void syncAll() {
      for (ModeHost host : HOSTS) {
         host.sync();
      }
   }
}
