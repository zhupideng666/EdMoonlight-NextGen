package wtf.moonlight.ingameime;

import ingameime.API;
import ingameime.CandidateListCallback;
import ingameime.CandidateListCallbackImpl;
import ingameime.CandidateListContext;
import ingameime.CandidateListState;
import ingameime.CommitCallback;
import ingameime.CommitCallbackImpl;
import ingameime.CompositionState;
import ingameime.IngameIME;
import ingameime.InputContext;
import ingameime.InputMode;
import ingameime.InputModeCallback;
import ingameime.InputModeCallbackImpl;
import ingameime.PreEditCallback;
import ingameime.PreEditCallbackImpl;
import ingameime.PreEditContext;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFWNativeWin32;

/**
 * IngameIME-PVP 1.0.1 io.live.ingameime.Internal 的实现。
 * 差异：窗口句柄直接取 LWJGL3/GLFW 的 HWND（原版按 lwjgl3ify 反射分支）；没有 NEI，提交直接走 GuiScreen.keyTyped。
 */
public class Internal {
   public static final Logger LOG = LogManager.getLogger("IngameIME-PVP");
   public static boolean LIBRARY_LOADED = false;
   public static InputContext InputCtx = null;
   static PreEditCallbackImpl preEditCallbackProxy = null;
   static CommitCallbackImpl commitCallbackProxy = null;
   static CandidateListCallbackImpl candidateListCallbackProxy = null;
   static InputModeCallbackImpl inputModeCallbackProxy = null;
   static PreEditCallback preEditCallback = null;
   static CommitCallback commitCallback = null;
   static CandidateListCallback candidateListCallback = null;
   static InputModeCallback inputModeCallback = null;

   private static void tryLoadLibrary(String libName) {
      if (!LIBRARY_LOADED) {
         try {
            InputStream lib = IngameIME.class.getClassLoader().getResourceAsStream(libName);
            if (lib == null) {
               throw new RuntimeException("Required library resource not exist!");
            }

            Path path = Files.createTempFile("IngameIME-Native", null);

            try {
               Files.copy(lib, path, StandardCopyOption.REPLACE_EXISTING);

               try {
                  path.toFile().deleteOnExit();
               } catch (Throwable var12) {
               }

               System.load(path.toString());
            } finally {
               try {
                  lib.close();
               } catch (Throwable var11) {
               }
            }

            LIBRARY_LOADED = true;
            LOG.info("Library [{}] has loaded!", libName);
         } catch (Throwable var14) {
            LOG.warn("Try to load library [{}] but failed: {}", libName, var14.getClass().getSimpleName());
         }
      } else {
         LOG.info("Library has loaded, skip loading of [{}]", libName);
      }
   }

   private static long getWindowHandle() {
      try {
         long glfwWindow = Minecraft.getInstance().getWindow().handle();
         return glfwWindow == 0L ? 0L : GLFWNativeWin32.glfwGetWin32Window(glfwWindow);
      } catch (Throwable var3) {
         LOG.error("Failed to get window handle", var3);
         return 0L;
      }
   }

   public static void destroyInputCtx() {
      if (InputCtx != null) {
         try {
            InputCtx.setCallback((PreEditCallback)null);
            InputCtx.setCallback((CommitCallback)null);
            InputCtx.setCallback((CandidateListCallback)null);
            InputCtx.setCallback((InputModeCallback)null);
         } catch (Throwable var1) {
         }

         InputCtx.delete();
         InputCtx = null;
         LOG.info("InputContext has destroyed!");
      }
   }

   public static void createInputCtx() {
      if (LIBRARY_LOADED) {
         LOG.info("Using IngameIME-Native: {}", InputContext.getVersion());
         long hWnd = getWindowHandle();
         if (hWnd != 0L) {
            if (Minecraft.getInstance().getWindow().isFullscreen()) {
               Config.UiLess_Windows.set(true);
            }

            API api = Config.API_Windows.getString().equals("TextServiceFramework") ? API.TextServiceFramework : API.Imm32;
            LOG.info("Using API: {}, UiLess: {}", api, Config.UiLess_Windows.getBoolean());
            InputCtx = IngameIME.CreateInputContextWin32(hWnd, api, Config.UiLess_Windows.getBoolean());
            LOG.info("InputContext has created!");
            preEditCallbackProxy = new PreEditCallbackImpl() {
               @Override
               protected void call(CompositionState arg0, PreEditContext arg1) {
                  try {
                     if (arg0 == CompositionState.Begin) {
                        ClientProxy.Screen.WInputMode.setActive(false);
                     }

                     if (arg1 != null) {
                        ClientProxy.Screen.PreEdit.setContent(arg1.getContent(), arg1.getSelStart());
                     } else {
                        ClientProxy.Screen.PreEdit.setContent(null, -1);
                     }
                  } catch (Throwable var4) {
                     LOG.error("Exception thrown during callback handling", var4);
                  }
               }
            };
            preEditCallback = new PreEditCallback(preEditCallbackProxy);
            commitCallbackProxy = new CommitCallbackImpl() {
               @Override
               protected void call(String arg0) {
                  try {
                     Screen screen = Minecraft.getInstance().gui.screen();
                     if (screen != null) {
  // 26.2 delivers code points (1.21: char + modifiers)
                        arg0.codePoints().forEach(cp -> screen.charTyped(new CharacterEvent(cp)));
                     }
                  } catch (Throwable var8) {
                     LOG.error("Exception thrown during callback handling", var8);
                  }
               }
            };
            commitCallback = new CommitCallback(commitCallbackProxy);
            candidateListCallbackProxy = new CandidateListCallbackImpl() {
               @Override
               protected void call(CandidateListState arg0, CandidateListContext arg1) {
                  try {
                     if (arg1 != null) {
                        ClientProxy.Screen.CandidateList.setContent(new ArrayList<>(arg1.getCandidates()), arg1.getSelection());
                     } else {
                        ClientProxy.Screen.CandidateList.setContent(null, -1);
                     }
                  } catch (Throwable var4) {
                     LOG.error("Exception thrown during callback handling", var4);
                  }
               }
            };
            candidateListCallback = new CandidateListCallback(candidateListCallbackProxy);
            inputModeCallbackProxy = new InputModeCallbackImpl() {
               @Override
               protected void call(InputMode arg0) {
                  try {
                     ClientProxy.Screen.WInputMode.setMode(arg0);
                  } catch (Throwable var3) {
                     LOG.error("Exception thrown during callback handling", var3);
                  }
               }
            };
            inputModeCallback = new InputModeCallback(inputModeCallbackProxy);
            InputCtx.setCallback(preEditCallback);
            InputCtx.setCallback(commitCallback);
            InputCtx.setCallback(candidateListCallback);
            InputCtx.setCallback(inputModeCallback);
         } else {
            LOG.error("InputContext could not init as the hWnd is NULL!");
         }
      }
   }

   static void loadLibrary() {
      boolean isWindows = System.getProperty("os.name", "").toLowerCase().startsWith("windows");
      if (!isWindows) {
         LOG.info("Unsupported platform: {}", System.getProperty("os.name"));
      } else {
         tryLoadLibrary("IngameIME_Java-arm64.dll");
         tryLoadLibrary("IngameIME_Java-x64.dll");
         tryLoadLibrary("IngameIME_Java-x86.dll");
         if (!LIBRARY_LOADED) {
            LOG.error("Unsupported arch: {}", System.getProperty("os.arch"));
         }
      }
   }

   public static boolean getActivated() {
      return InputCtx != null ? InputCtx.getActivated() : false;
   }

   public static void setActivated(boolean activated) {
      if (InputCtx != null && getActivated() != activated) {
         InputCtx.setActivated(activated);
         LOG.info("IM active state: {}", activated);
      }
   }
}
