package wtf.moonlight.util.player;

import net.minecraft.client.Minecraft;

/** 原版 MouseHandler.grabMouse 锁鼠标时会 setScreen(null)；这里锁鼠标但保留当前界面（见 MouseHandlerMixin）。 */
public final class MouseGrab {
   public static boolean keepScreen;
   /** ChestStealer Silent 有意关掉界面（锁鼠标），GuiMixin 的诊断日志不记这一种。 */
   public static boolean silentHide;

   private MouseGrab() {
   }

   public static void grabForSilent() {
      silentHide = true;
      try {
         Minecraft.getInstance().mouseHandler.grabMouse();
      } finally {
         silentHide = false;
      }
   }

   public static void grabKeepingScreen() {
      keepScreen = true;
      try {
         Minecraft.getInstance().mouseHandler.grabMouse();
      } finally {
         keepScreen = false;
      }
   }
}
