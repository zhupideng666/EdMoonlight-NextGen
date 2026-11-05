package wtf.moonlight.mixin.gui;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

/** 1.8 GuiSlot out of world: no list background / separators, the client's selection, item text stays vanilla. */
@Mixin(AbstractSelectionList.class)
public abstract class AbstractSelectionListMixin {
   @Inject(method = {"extractListBackground", "extractListSeparators"}, at = @At("HEAD"), cancellable = true)
   private void ed$menuListChrome(GuiGraphicsExtractor graphics, CallbackInfo ci) {
      if (Hooks.handler().menuList((AbstractSelectionList<?>)(Object)this)) {
         ci.cancel();
      }
   }

   @WrapOperation(method = "extractWidgetRenderState",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/AbstractSelectionList;extractListItems(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
   private void ed$listItems(AbstractSelectionList<?> list, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, Operation<Void> original) {
      Hooks.handler().listItems(true);
      try {
         original.call(list, graphics, mouseX, mouseY, a);
      } finally {
         Hooks.handler().listItems(false);
      }
   }

   @Inject(method = "extractSelection", at = @At("HEAD"), cancellable = true)
   private void ed$listSelection(GuiGraphicsExtractor graphics, AbstractSelectionList.Entry<?> entry, int outlineColor, CallbackInfo ci) {
      if (Hooks.handler().menuList((AbstractSelectionList<?>)(Object)this)) {
         Hooks.handler().listSelection(graphics, entry.getX(), entry.getY(), entry.getWidth(), entry.getHeight());
         ci.cancel();
      }
   }
}
