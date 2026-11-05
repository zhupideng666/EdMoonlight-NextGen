package wtf.moonlight.ingameime;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;
import wtf.moonlight.ingameime.gui.OverlayScreen;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Mouse;

/**
 * IngameIME-PVP 1.0.1 io.live.ingameime.ClientProxy 的移植。
 * 原版的 preInit 改成 {@link #ensure()}（窗口建好后懒加载；模块开关/切 API 时重建），
 * DrawScreenEvent.Post 改成 EntityRenderer 在 drawScreen 之后直接调 {@link #onRenderScreen()}。
 * 按键绑定在 GameSettings 里注册（跟原版一样能在控制设置里改键并存进 options.txt）。
 */
public class ClientProxy implements IMEventHandler {
   public static ClientProxy INSTANCE = new ClientProxy();
   public static OverlayScreen Screen = new OverlayScreen();
   public static KeyMapping KeyBind = new KeyMapping("Toggle Input Method", GLFW.GLFW_KEY_HOME, KeyMapping.Category.MISC);
   public static IMEventHandler IMEventHandler = IMStates.Disabled;
   private static boolean IsKeyDown = false;
   /** 对应的模块；开关状态直接读它（构造期 setEnabled(true) 时通知系统未就绪，onEnable 不会被调到） */
   public static wtf.moonlight.module.Module module;
   private static boolean libraryTried = false;
   private static String builtApi;
   private static boolean builtUiLess;

   /** 原版 preInit 里的 loadLibrary + createInputCtx；每帧调用，只在需要时真正做事 */
   public static void ensure() {
      if (!isEnabled()) {
         if (Internal.InputCtx != null) {
            shutdown();
         }

         return;
      }

      if (Minecraft.getInstance().getWindow().handle() == 0L || Config.API_Windows == null) {
         return;
      }

      if (!libraryTried) {
         libraryTried = true;
         Internal.loadLibrary();
      }

      if (!Internal.LIBRARY_LOADED) {
         return;
      }

      String api = Config.API_Windows.getString();
      boolean uiLess = Config.UiLess_Windows.getBoolean();
      if (Internal.InputCtx != null && (!api.equals(builtApi) || uiLess != builtUiLess)) {
         // 原版改 API / UiLess 要重启游戏，这里直接重建上下文
         boolean activated = Internal.getActivated();
         Internal.destroyInputCtx();
         build();
         Internal.setActivated(activated);
      } else if (Internal.InputCtx == null) {
         build();
         IMEventHandler = IMStates.Disabled;
      }
   }

   public static boolean isEnabled() {
      wtf.moonlight.module.Module m = module;
      return m != null && m.isEnabled();
   }

   private static void build() {
      Internal.createInputCtx();
      builtApi = Config.API_Windows.getString();
      builtUiLess = Config.UiLess_Windows.getBoolean();
   }

   public static void shutdown() {
      Internal.setActivated(false);
      Internal.destroyInputCtx();
      IMEventHandler = IMStates.Disabled;
      IMStates.ActiveControl = null;
      IMStates.ActiveScreen = null;
   }

   /** 原版 onRenderScreen(DrawScreenEvent.Post) */
   public static void onRenderScreen() {
      if (isEnabled() && Internal.InputCtx != null) {
         INSTANCE.renderScreen();
      }
   }

   private void renderScreen() {
      TextInputs.endFrame();
      Screen.draw();
      int key = InputConstants.getKey(KeyBind.saveString()).getValue();
      if (key > 0 && Keyboard.isKeyDown(key)) {
         IsKeyDown = true;
      } else if (IsKeyDown) {
         IsKeyDown = false;
         this.onToggleKey();
      }

      if (Config.TurnOffOnMouseMove.getBoolean() && IMEventHandler == IMStates.OpenedManual && (Mouse.getDX() > 0 || Mouse.getDY() > 0)) {
         this.onMouseMove();
      }
   }

   @Override
   public IMStates onScreenClose() {
      IMEventHandler = IMEventHandler.onScreenClose();
      return null;
   }

   @Override
   public IMStates onControlFocus(@NotNull Object control, boolean focused) {
      IMEventHandler = IMEventHandler.onControlFocus(control, focused);
      return null;
   }

   @Override
   public IMStates onScreenOpen(Object screen) {
      IMEventHandler = IMEventHandler.onScreenOpen(screen);
      return null;
   }

   @Override
   public IMStates onToggleKey() {
      IMEventHandler = IMEventHandler.onToggleKey();
      return null;
   }

   @Override
   public IMStates onMouseMove() {
      IMEventHandler = IMEventHandler.onMouseMove();
      return null;
   }
}
