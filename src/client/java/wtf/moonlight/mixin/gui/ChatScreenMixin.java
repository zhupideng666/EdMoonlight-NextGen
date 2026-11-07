package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.events.render.ChatGUIEvent;
import wtf.moonlight.hook.Hooks;
import wtf.moonlight.util.render.engine.RenderContext;

/** 1.8 GuiChat.drawScreen: ChatGUIEvent after the chat screen (HUD elements are dragged with the chat open). */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
   @Inject(method = "extractRenderState", at = @At("TAIL"))
   private void ed$chatGui(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
      GuiGraphicsExtractor prev = RenderContext.push(graphics);
      try {
         Hooks.call(new ChatGUIEvent(mouseX, mouseY));
      } finally {
         RenderContext.pop(prev);
      }
   }
}
