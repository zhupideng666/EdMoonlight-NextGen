package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.AbstractSliderButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.SliderExt;

@Mixin(AbstractSliderButton.class)
public abstract class AbstractSliderButtonMixin implements SliderExt {
   @Shadow
   protected double value;

   @Override
   public double ed$value() {
      return this.value;
   }
}
