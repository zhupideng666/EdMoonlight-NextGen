package wtf.moonlight.util.misc;

import java.io.File;
import java.util.Locale;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL;

/**
 * 运行环境探测：安卓 Java 启动器（FCL / PojavLauncher / Zalith / Boat 等）、GL 翻译层（gl4es / Zink / ANGLE）。
 *
 * <p>这些环境下 os.name 是 "Linux"，没有 Windows DLL，GPU 弱、内存小，GLFW 由启动器模拟（触屏转鼠标、虚拟键盘）。
 * 低配模式（{@link #isLowEnd()}）据此自动开启，也可以用 -Dmoonlight.lowend=true/false 强制。</p>
 */
public final class Platform {
   private Platform() {
   }

   private static final String OS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
   private static final String ARCH = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
   private static final boolean ANDROID = detectAndroid();
   private static Boolean glTranslated;
   private static String glRenderer = "";

   private static boolean detectAndroid() {
      String forced = System.getProperty("moonlight.android");
      if (forced != null) {
         return Boolean.parseBoolean(forced);
      }

      try {
         // 启动器专有的环境变量（FCL / Pojav / Zalith / Boat）
         String[] envs = {"FCL_NATIVEDIR", "FCL_VERSION_CODE", "POJAV_NATIVEDIR", "POJAV_RENDERER", "BOAT_NATIVEDIR", "ANDROID_ROOT", "ANDROID_DATA"};
         for (String env : envs) {
            if (System.getenv(env) != null) {
               return true;
            }
         }

         String vendor = (System.getProperty("java.vendor", "") + " " + System.getProperty("java.vm.vendor", "")).toLowerCase(Locale.ROOT);
         if (vendor.contains("android")) {
            return true;
         }

         return OS.contains("linux") && new File("/system/build.prop").exists() && new File("/system/bin/app_process").exists();
      } catch (Throwable t) {
         return false;
      }
   }

   public static boolean isWindows() {
      return OS.startsWith("windows");
   }

   public static boolean isMac() {
      return OS.contains("mac");
   }

   /** 安卓 Java 启动器（FCL、PojavLauncher 等）。 */
   public static boolean isAndroid() {
      return ANDROID;
   }

   public static boolean isArm() {
      return ARCH.contains("aarch64") || ARCH.contains("arm");
   }

   /**
    * GL 由翻译层实现（gl4es / Zink / ANGLE / VirGL / Mesa llvmpipe 等）：
    * GL 调用要转换，glGet* 和立即模式代价大，GLSL 兼容性差。需要在 GL 上下文创建后调用。
    */
   public static boolean isTranslatedGL() {
      if (glTranslated == null) {
         // Minecraft 26.2 can run without an OpenGL context (for example on Vulkan).
         // Do not call GL11.glGetString until the active device and thread capabilities
         // prove that this is an OpenGL context.
         try {
            var device = RenderSystem.tryGetDevice();
            if (device == null || !device.getDeviceInfo().backendName().toLowerCase(Locale.ROOT).contains("opengl")
               || GL.getCapabilities() == null) {
               glTranslated = false;
               return ANDROID;
            }
         } catch (Throwable t) {
            glTranslated = false;
            return ANDROID;
         }

         try {
            String renderer = String.valueOf(org.lwjgl.opengl.GL11.glGetString(7937));
            String version = String.valueOf(org.lwjgl.opengl.GL11.glGetString(7938));
            glRenderer = renderer + " / " + version;
            String all = glRenderer.toLowerCase(Locale.ROOT);
            glTranslated = all.contains("gl4es") || all.contains("zink") || all.contains("angle") || all.contains("virgl")
               || all.contains("llvmpipe") || all.contains("softpipe") || all.contains("ltw") || all.contains("mobileglues")
               || all.contains("adreno") || all.contains("mali") || all.contains("powervr");
         } catch (Throwable t) {
            return ANDROID;
         }
      }

      return glTranslated || ANDROID;
   }

   public static String getGLRenderer() {
      return glRenderer;
   }

   /** True only when Minecraft has selected OpenGL and this thread has an active LWJGL GL context. */
   public static boolean isOpenGLContext() {
      try {
         var device = RenderSystem.tryGetDevice();
         return device != null
            && device.getDeviceInfo().backendName().toLowerCase(Locale.ROOT).contains("opengl")
            && GL.getCapabilities() != null;
      } catch (Throwable t) {
         return false;
      }
   }

   /**
    * 低配模式：手机/翻译层上自动开启。开启后默认关掉全屏模糊、降低菜单帧率和着色器分辨率等。
    * -Dmoonlight.lowend=true/false 强制开关。
    */
   public static boolean isLowEnd() {
      String forced = System.getProperty("moonlight.lowend");
      if (forced != null) {
         return Boolean.parseBoolean(forced);
      }

      return ANDROID;
   }
}
