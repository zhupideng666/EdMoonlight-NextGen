package wtf.moonlight.mixin.gui;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

/** Screen mouse input goes to the orbit page first (1.8 GuiScreen.handleMouseInput edits); raw wheel for Mouse.getDWheel. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerGuiMixin {
   @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z"))
   private boolean ed$mouseClicked(Screen screen, MouseButtonEvent event, boolean doubleClick, Operation<Boolean> original) {
      return Hooks.handler().screenMouseClicked(screen, event, doubleClick) || original.call(screen, event, doubleClick);
   }

   @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseReleased(Lnet/minecraft/client/input/MouseButtonEvent;)Z"))
   private boolean ed$mouseReleased(Screen screen, MouseButtonEvent event, Operation<Boolean> original) {
      return Hooks.handler().screenMouseReleased(screen, event) || original.call(screen, event);
   }

   @WrapOperation(method = "handleAccumulatedMovement", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseDragged(Lnet/minecraft/client/input/MouseButtonEvent;DD)Z"))
   private boolean ed$mouseDragged(Screen screen, MouseButtonEvent event, double dx, double dy, Operation<Boolean> original) {
      return Hooks.handler().screenMouseDragged(screen, event, dx, dy) || original.call(screen, event, dx, dy);
   }

   @WrapOperation(method = "onScroll", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseScrolled(DDDD)Z"))
   private boolean ed$mouseScrolled(Screen screen, double x, double y, double h, double v, Operation<Boolean> original) {
      return Hooks.handler().screenMouseScrolled(screen, x, y, h, v) || original.call(screen, x, y, h, v);
   }

   /** onScroll: raw GLFW wheel notches (1.8 Mouse.getDWheel()). */
   @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
   private void ed$rawScroll(long handle, double xoffset, double yoffset, CallbackInfo ci) {
      Hooks.handler().onScroll(xoffset, yoffset);
      Minecraft mc = Minecraft.getInstance();
      if (handle == mc.getWindow().handle() && mc.gui.screen() == null && Hooks.handler().zoomScroll((int) Math.signum(yoffset))) {
         ci.cancel(); // Zoom wheel
      }
   }

   /** Zoom: mouse sensitivity scale (1.8 EntityRenderer.updateCameraAndRender f1 * zoom). */
   @ModifyConstant(method = "turnPlayer", constant = @Constant(doubleValue = 8.0))
   private double ed$sensitivity(double eight) {
      return eight * Hooks.handler().mouseSensitivityMultiplier();
   }

   /** Free look turns the camera, not the player. */
   @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
   private void ed$turn(LocalPlayer player, double dx, double dy, Operation<Void> original) {
      if (!Hooks.handler().turnCamera(dx, dy)) {
         original.call(player, dx, dy);
      }
   }
}
