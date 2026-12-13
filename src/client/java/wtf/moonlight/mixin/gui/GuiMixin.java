package wtf.moonlight.mixin.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.hook.Hooks;

/** 1.8 Minecraft.displayGuiScreen edits (26.2 moved screen handling to Gui.setScreen). */
@Mixin(Gui.class)
public abstract class GuiMixin {
   @Shadow @Final private Minecraft minecraft;

  /**
  * replaceScreen: the client's MainMenu instead of the TitleScreen, also for setScreen(null) without a level (vanilla
  * would create a TitleScreen). Replaced at the head, so the screen vanilla stores, adds and initialises is the same object.
  */
   @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
   private Screen ed$replaceScreen(Screen screen) {
  // 诊断：容器界面被换掉/关掉但容器窗口还开着（服务器那边箱子没关，InvManager 会当成残留窗口关掉）
      Screen current = this.minecraft.gui.screen();
      if (current instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>
         && !(screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>)
         && this.minecraft.player != null && this.minecraft.player.containerMenu != this.minecraft.player.inventoryMenu
         && !wtf.moonlight.util.player.MouseGrab.silentHide) {
         StringBuilder trace = new StringBuilder();
         StackTraceElement[] stack = Thread.currentThread().getStackTrace();
         for (int i = 2; i < Math.min(stack.length, 14); i++) {
            trace.append(" <- ").append(stack[i].getClassName().replaceAll(".*\\.", "")).append('.').append(stack[i].getMethodName())
               .append(':').append(stack[i].getLineNumber());
         }
         wtf.moonlight.Client.LOGGER.info("[Screen] container screen {} replaced by {} while window {} open{}", current.getClass().getSimpleName(),
            screen == null ? "null" : screen.getClass().getSimpleName(), this.minecraft.player.containerMenu.containerId, trace);
      }
      if (screen == null && this.minecraft.level == null && !((GuiAccessor) this).ed$teardown()
         && !wtf.moonlight.util.LunarCompat.isLunar()) {
  // Lunar 下保留 null，让原版 / Lunar 自己决定标题界面
         screen = new TitleScreen();
      }
      return screen == null ? null : Hooks.handler().replaceScreen(screen);
   }

  /** screenChanged: after the screen was shown (IngameIME postDisplayScreen). */
   @Inject(method = "setScreen", at = @At("TAIL"))
   private void ed$screenChanged(Screen screen, CallbackInfo ci) {
      Hooks.handler().screenChanged();
   }
}
