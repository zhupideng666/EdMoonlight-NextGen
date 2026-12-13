package wtf.moonlight.gui.ext;

/**
 * Out-of-world look of a vanilla widget, set per frame by the orbit pages (implemented on AbstractWidget by
 * {@code mixin.gui.AbstractWidgetMixin}; NextGen added these fields to the game class).
 */
public interface OrbitWidgetExt {
  /** MenuStyle.STYLE_*, -1 = the page decides nothing. */
   int ed$orbitStyle();

   void ed$setOrbitStyle(int style);

   float ed$orbitAlpha();

   void ed$setOrbitAlpha(float alpha);

   static OrbitWidgetExt of(net.minecraft.client.gui.components.AbstractWidget widget) {
      return (OrbitWidgetExt)widget;
   }
}
