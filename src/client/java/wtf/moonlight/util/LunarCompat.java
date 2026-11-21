package wtf.moonlight.util;

/**
 * 检测是否运行在 Lunar Client（Ichor+Fabric）里。Lunar 自带主菜单、Discord RPC、饰品和品牌包，
 * 这些情况下 EdMoonlight 对应的功能让给 Lunar，避免重复或冲突。
 */
public final class LunarCompat {
   private static final boolean LUNAR = detect();

   private LunarCompat() {
   }

   public static boolean isLunar() {
      return LUNAR;
   }

   private static boolean detect() {
      // Lunar 启动参数里一定带 ichor.* 系统属性（-Dichor.fabric.localModPath / -Dichor.logsFile）
      if (System.getProperty("ichor.fabric.localModPath") != null || System.getProperty("ichor.logsFile") != null) {
         return true;
      }

      // Lunar 的启动主类
      for (String name : new String[]{"com.moonsworth.lunar.genesis.Genesis"}) {
         for (ClassLoader loader : new ClassLoader[]{LunarCompat.class.getClassLoader(), Thread.currentThread().getContextClassLoader(), ClassLoader.getSystemClassLoader()}) {
            if (loader == null) {
               continue;
            }

            try {
               Class.forName(name, false, loader);
               return true;
            } catch (ClassNotFoundException | LinkageError ignored) {
            }
         }
      }

      return false;
   }
}
