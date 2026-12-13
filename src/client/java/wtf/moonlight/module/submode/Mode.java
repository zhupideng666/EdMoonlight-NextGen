package wtf.moonlight.module.submode;

import java.util.function.Supplier;
import wtf.moonlight.Client;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * Prime 风格子模式（）的 Moonlight 适配层。
 * <p>
 * 子模式本身不是 Module：由父模块里的 {@link ModeHost} 在“父模块开启 + 该模式被选中”时
 * 注册到 EventManager，并回调 {@link #onEnable()} / {@link #onDisable()}。
 * 子模式的设置项挂在父模块上（随父模块保存 / 加载配置），仅在该模式被选中时显示。
 */
public abstract class Mode<T extends Module> implements InstanceAccess {
   private final String name;
   private final T parent;
   ModeHost host;
   boolean registered;

   protected Mode(String name, T parent) {
      this.name = name;
      this.parent = parent;
   }

   public String getName() {
      return this.name;
   }

   public T getParent() {
      return this.parent;
   }

   public boolean isSelected() {
      return this.host != null && this.host.isSelected(this);
   }

  /** Prime 的 Mode.toggle()：开关所属父模块。 */
   public void toggle() {
      this.parent.toggle();
   }

   public void onEnable() {
   }

   public void onDisable() {
   }

   void register() {
      if (!this.registered) {
         this.registered = true;
         Client.INSTANCE.getEventManager().register(this);

         try {
            this.onEnable();
         } catch (Exception e) {
            e.printStackTrace();
         }
      }
   }

   void unregister() {
      if (this.registered) {
         this.registered = false;
         Client.INSTANCE.getEventManager().unregister(this);

         try {
            this.onDisable();
         } catch (Exception e) {
            e.printStackTrace();
         }
      }
   }

   public <M extends Module> M getModule(Class<M> clazz) {
      return Client.INSTANCE.getModuleManager().getModule(clazz);
   }

  // ---- 设置项工厂：对应 Prime 的 BooleanValue / NumberValue / ModeValue(SubMode) ----
  // hideIf 与 Prime 语义一致：返回 true 时隐藏。

   protected BoolValue bool(String name, boolean value) {
      return this.bool(name, value, () -> false);
   }

   protected BoolValue bool(String name, boolean value, Supplier<Boolean> hideIf) {
      return new BoolValue(this.uniqueName(name), value, this.parent, this.visible(hideIf));
   }

   protected SliderValue number(String name, double value, double min, double max, double increment) {
      return this.number(name, value, min, max, increment, () -> false);
   }

   protected SliderValue number(String name, double value, double min, double max, double increment, Supplier<Boolean> hideIf) {
      return new SliderValue(this.uniqueName(name), (float)value, (float)min, (float)max, (float)increment, this.parent, this.visible(hideIf));
   }

   protected ListValue list(String name, String[] modes, String current) {
      return new ListValue(this.uniqueName(name), modes, current, this.parent, this.visible(() -> false));
   }

   protected ListValue list(String name, String[] modes, String current, Supplier<Boolean> hideIf) {
      return new ListValue(this.uniqueName(name), modes, current, this.parent, this.visible(hideIf));
   }

   private Supplier<Boolean> visible(Supplier<Boolean> hideIf) {
      return () -> this.isSelected() && !hideIf.get();
   }

  /** 设置项按名字存配置：与父模块已有设置重名时追加模式名，避免互相覆盖。 */
   private String uniqueName(String name) {
      String candidate = name;
      if (this.parent.getValue(candidate) != null) {
         candidate = name + " (" + this.name + ")";
      }

      int i = 2;

      while (this.parent.getValue(candidate) != null) {
         candidate = name + " (" + this.name + " " + i++ + ")";
      }

      return candidate;
   }
}
