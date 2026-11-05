package wtf.moonlight.module.values;

import java.awt.Color;
import java.util.Optional;
import java.util.function.Supplier;
import wtf.moonlight.module.Module;

public abstract class Value {
   private final String name;
   public Supplier<Boolean> visible;
   public Color color = Color.WHITE;

   public Value(String name, Module module, Supplier<Boolean> visible) {
      this.name = name;
      this.visible = visible;
      Optional.ofNullable(module).ifPresent(m -> m.addValue(this));
   }

   public Boolean canDisplay() {
      return this.visible.get();
   }

   public String getName() {
      return this.name;
   }

   public Color getColor() {
      return this.color;
   }

   public Supplier<Boolean> getVisible() {
      return this.visible;
   }
}
