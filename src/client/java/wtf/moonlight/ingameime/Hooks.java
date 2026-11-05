package wtf.moonlight.ingameime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import wtf.moonlight.util.render.legacy.LegacyTextField;
import net.minecraft.client.gui.screens.Screen;

/**
 * 原版的 mixin（MixinMinecraft / MixinGuiTextField）改成从对应类里直接调这里。MixinGuiScreen 的
 * {@code @Invoker callKeyTyped} 直接写成了 GuiScreen 里的公开方法。
 */
public final class Hooks {
   private static boolean prevImeActivated = false;

   private Hooks() {
   }

   // =================================================================== MixinMinecraft

   /** toggleFullscreen HEAD */
   public static void preToggleFullscreen() {
      if (Internal.InputCtx != null) {
         prevImeActivated = Internal.getActivated();
         Internal.destroyInputCtx();
      }
   }

   /** toggleFullscreen RETURN */
   public static void postToggleFullscreen() {
      if (ClientProxy.isEnabled() && Internal.LIBRARY_LOADED && Internal.InputCtx == null) {
         Internal.createInputCtx();
         Internal.setActivated(prevImeActivated);
      }
   }

   /** displayGuiScreen RETURN */
   public static void postDisplayScreen() {
      if (!ClientProxy.isEnabled()) {
         return;
      }

      ClientProxy.Screen.setCaretPos(0, 0);
      TextInputs.reset();
      Screen currentScreen = Minecraft.getInstance().gui.screen();
      if (currentScreen == null) {
         ClientProxy.INSTANCE.onScreenClose();
         prevImeActivated = false;
      } else {
         ClientProxy.INSTANCE.onScreenOpen(currentScreen);
         if (prevImeActivated) {
            Internal.setActivated(true);
         }
      }
   }

   // =================================================================== MixinGuiTextField

   /** setFocused HEAD */
   public static void onSetFocus(LegacyTextField field, boolean focused) {
      if (ClientProxy.isEnabled()) {
         ClientProxy.INSTANCE.onControlFocus(field, focused);
      }
   }

   /** drawTextBox RETURN（原版字体路径） */
   public static void onDrawCaret(
      LegacyTextField field, Font font, int xPosition, int yPosition, int width, int height, int cursorPosition, int lineScrollOffset, boolean enableBackgroundDrawing
   ) {
      if (IMStates.ActiveControl == field) {
         int availableWidth = enableBackgroundDrawing ? width - 8 : width;
         String visible = font.plainSubstrByWidth(field.getText().substring(Math.max(0, lineScrollOffset)), availableWidth);
         int caretVisibleIndex = Math.max(0, Math.min(visible.length(), cursorPosition - lineScrollOffset));
         int baseX = enableBackgroundDrawing ? xPosition + 4 : xPosition;
         int baseY = enableBackgroundDrawing ? yPosition + (height - 8) / 2 : yPosition;
         int caretX = baseX + font.width(visible.substring(0, caretVisibleIndex));
         ClientProxy.Screen.setCaretPos(caretX, baseY);
      }
   }

   /** drawTextBox RETURN（世界外的 Inter 字体输入框；光标位置已由输入框自己算好） */
   public static void onDrawCaretModern(LegacyTextField field, int caretX, int baseY) {
      if (IMStates.ActiveControl == field) {
         ClientProxy.Screen.setCaretPos(caretX, baseY);
      }
   }
}
