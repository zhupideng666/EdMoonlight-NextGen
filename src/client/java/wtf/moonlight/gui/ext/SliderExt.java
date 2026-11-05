package wtf.moonlight.gui.ext;

/** AbstractSliderButton.value (0..1) for the MenuStyle slider knob. */
public interface SliderExt {
   double ed$value();

   static SliderExt of(net.minecraft.client.gui.components.AbstractSliderButton slider) {
      return (SliderExt)slider;
   }
}
