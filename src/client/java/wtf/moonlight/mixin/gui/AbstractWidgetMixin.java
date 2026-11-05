package wtf.moonlight.mixin.gui;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.gui.ext.OrbitWidgetExt;
import wtf.moonlight.hook.Hooks;

/** widgetRender (MenuStyle buttons / sliders / text fields out of world) and the orbit pages' per-widget look. */
@Mixin(AbstractWidget.class)
public abstract class AbstractWidgetMixin implements OrbitWidgetExt {
   @Unique
   private int ed$orbitStyle = -1;
   @Unique
   private float ed$orbitAlpha = 1.0F;

   @WrapOperation(method = "extractRenderState",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/AbstractWidget;extractWidgetRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
   private void ed$widgetRender(AbstractWidget widget, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, Operation<Void> original) {
      if (!Hooks.handler().widgetRender(widget, graphics, mouseX, mouseY, a)) {
         original.call(widget, graphics, mouseX, mouseY, a);
      }
   }

   @Override
   public int ed$orbitStyle() {
      return this.ed$orbitStyle;
   }

   @Override
   public void ed$setOrbitStyle(int style) {
      this.ed$orbitStyle = style;
   }

   @Override
   public float ed$orbitAlpha() {
      return this.ed$orbitAlpha;
   }

   @Override
   public void ed$setOrbitAlpha(float alpha) {
      this.ed$orbitAlpha = alpha;
   }
}
