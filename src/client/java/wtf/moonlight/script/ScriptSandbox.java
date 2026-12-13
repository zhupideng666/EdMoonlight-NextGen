package wtf.moonlight.script;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.mozilla.javascript.ClassShutter;

/**
 * 脚本沙箱：限制脚本能碰的文件和 Java 类。
 *
 * <p><b>文件</b>：脚本只能写自己的沙箱目录，读的范围多一个脚本所在目录（只读，取自带资源）。
 * <ul>
 *   <li>文件夹脚本（scripts/foo/main.js）：沙箱 = scripts/foo/</li>
 *   <li>单文件脚本（scripts/foo.js）、控制台：沙箱 = scripts/data/files/foo/</li>
 * </ul>
 * 相对路径相对于沙箱；绝对路径、{@code ..}、符号链接 / 目录联接跳出去的一律拒绝。
 * scripts/data/ 下别的脚本的存储读不到。单次写入、沙箱总量都有上限。
 *
 * <p><b>Java 类</b>：{@link #SHUTTER} 装在每个 Rhino Context 上，Packages / java.* / importClass /
 * 包装 Java 对象时都会检查；Java.type / Java.get / Java.call 等反射入口另外调用 {@link #checkClass}。
 * 被禁的是能绕过上面文件限制、启动进程、加载代码、读账号令牌的类。
 */
final class ScriptSandbox {
   static final long MAX_WRITE = 1L << 20;
   static final long MAX_TOTAL = 16L << 20;
   static final long MAX_READ = 4L << 20;

  /** 按前缀匹配（包名以 . 结尾，类名精确或其内部类 $）。 */
   private static final String[] DENY = {
  // 文件 / 网络 / 进程 / 本地库
      "java.io.",
      "java.nio.file.",
      "java.nio.channels.",
      "java.net.",
      "java.lang.Runtime",
      "java.lang.Process",
      "java.lang.ProcessBuilder",
      "java.lang.ProcessHandle",
      "java.lang.System",
      "java.lang.foreign.",
  // 反射 / 类加载：能拿到任意类，等于绕过整个名单
      "java.lang.Class",
      "java.lang.ClassLoader",
      "java.lang.Module",
      "java.lang.ModuleLayer",
      "java.lang.StackWalker",
      "java.lang.reflect.",
      "java.lang.invoke.",
      "java.lang.instrument.",
      "java.lang.SecurityManager",
      "java.security.SecureClassLoader",
      "java.util.ServiceLoader",
      "java.util.prefs.",
      "java.util.jar.",
      "java.util.zip.",
      "java.rmi.",
      "javax.script.",
      "javax.tools.",
      "javax.management.",
      "javax.naming.",
      "java.awt.Desktop",
      "sun.",
      "com.sun.",
      "jdk.",
      "org.mozilla.javascript.",
      "net.fabricmc.loader.",
      "org.spongepowered.",
      "org.objectweb.asm.",
      "org.lwjgl.system.",
  // Minecraft：打开文件 / 网址（Windows 上能启动程序）、正版账号令牌
      "net.minecraft.Util",
      "net.minecraft.client.User",
      "com.mojang.authlib.",
  // 客户端自己的登录令牌、小号、云配置发布密钥、本类
      "wtf.moonlight.auth.",
      "wtf.moonlight.irc.IrcAuth",
      "wtf.moonlight.gui.main.alt.",
      "wtf.moonlight.config.CloudConfigStore",
      "wtf.moonlight.script.ScriptSandbox",
   };

  /** Windows 设备名：写 "nul.txt" 之类会打到设备上。 */
   private static final Set<String> DEVICES = Set.of(
      "con", "prn", "aux", "nul", "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
      "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9", "conin$", "conout$"
   );

   private static final java.util.regex.Pattern PROXY = java.util.regex.Pattern.compile("(jdk\\.proxy\\d+\\.|com\\.sun\\.proxy\\.)\\$Proxy\\d+");

   static final ClassShutter SHUTTER = ScriptSandbox::allowed;

   private ScriptSandbox() {
   }

   static boolean allowed(String className) {
      if (className == null) {
         return false;
      }

      String n = className;
  // 数组类名 "[Ljava.io.File;" → 元素类
      while (n.startsWith("[")) {
         n = n.substring(1);
      }

      if (n.startsWith("L") && n.endsWith(";")) {
         n = n.substring(1, n.length() - 1);
      }

  // Java.proxy 生成的代理类（jdk.proxyN.$ProxyM）：只转发到脚本自己的函数，放行
      if (PROXY.matcher(n).matches()) {
         return true;
      }

      for (String d : DENY) {
         if (d.endsWith(".")) {
            if (n.startsWith(d)) {
               return false;
            }
         } else if (n.equals(d) || n.startsWith(d + "$")) {
            return false;
         }
      }

      return true;
   }

  /** 反射入口用：类（含数组元素类型）被禁就抛 JS 错误。 */
   static Class<?> checkClass(Class<?> c) {
      Class<?> k = c;
      while (k != null && k.isArray()) {
         k = k.getComponentType();
      }

      if (k != null && !allowed(k.getName())) {
         throw Js.error("sandbox: class " + c.getName() + " is not available to scripts");
      }

      return c;
   }

  // ---------------------------------------------------------------- 文件

  /** 脚本可写的目录（不存在时不创建）。 */
   static File writeRoot(Script s) {
      File scripts = s.manager.dir;
      if (s.file != null && s.dir != null && !same(s.dir, scripts) && same(s.dir.getParentFile(), scripts)) {
         return s.dir;
      }

      return new File(new File(s.manager.dataDir, "files"), safeName(s.name));
   }

   private static String safeName(String name) {
      String n = name == null ? "" : name.replaceAll("[^A-Za-z0-9_\\-\\p{IsHan}]", "_");
      return n.isEmpty() ? "_" : n;
   }

   private static boolean same(File a, File b) {
      return a != null && b != null && a.toPath().toAbsolutePath().normalize().equals(b.toPath().toAbsolutePath().normalize());
   }

  /** 读：先沙箱，再脚本目录（scripts/data/ 除外）。找不到时返回沙箱里的路径（让 exists 返回 false）。 */
   static File forRead(Script s, String path) {
      Path inSandbox = resolve(writeRoot(s), path);
      if (Files.exists(inSandbox, LinkOption.NOFOLLOW_LINKS) || s.dir == null) {
         return inSandbox.toFile();
      }

      Path inDir = resolve(s.dir, path);
      if (inside(inDir, s.manager.dataDir.toPath())) {
         throw Js.error("sandbox: cannot read other scripts' data: " + path);
      }

      return Files.exists(inDir, LinkOption.NOFOLLOW_LINKS) ? inDir.toFile() : inSandbox.toFile();
   }

  /** 写：只在沙箱里，检查大小和总量，自动建父目录。 */
   static File forWrite(Script s, String path, long bytes, boolean append) {
      if (bytes > MAX_WRITE) {
         throw Js.error("sandbox: write too large (" + bytes + " bytes, limit " + MAX_WRITE + ")");
      }

      File root = writeRoot(s);
      Path target = resolve(root, path);
      if (lower(target.getFileName()).endsWith(".js") && same(root, s.dir)) {
  // 文件夹脚本不能改自己的代码（防止一次加载后把自己改成别的东西）
         throw Js.error("sandbox: scripts cannot write .js files");
      }

      long existing = 0;
      try {
         if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            existing = Files.size(target);
         }
      } catch (IOException ignored) {
      }

      long after = usage(root) - (append ? 0 : existing) + bytes;
      if (after > MAX_TOTAL) {
         throw Js.error("sandbox: storage quota exceeded (" + MAX_TOTAL / (1 << 20) + " MB)");
      }

      try {
         Files.createDirectories(target.getParent());
      } catch (IOException e) {
         throw Js.error("sandbox: cannot create folder: " + e.getMessage());
      }

  // 建目录之后再查一次真实路径（防止中间有人放了目录联接）
      checkReal(root.toPath(), target);
      return target.toFile();
   }

   static void checkReadSize(File f) {
      if (f.length() > MAX_READ) {
         throw Js.error("sandbox: file too large to read (limit " + MAX_READ / (1 << 20) + " MB)");
      }
   }

  /** 把脚本给的路径解析到 root 下；跳出去就抛错。 */
   static Path resolve(File rootFile, String path) {
      if (path == null) {
         throw Js.error("sandbox: path expected");
      }

      Path root = rootFile.toPath().toAbsolutePath().normalize();
      Path rel;
      try {
         rel = Path.of(path.replace('\\', '/'));
      } catch (InvalidPathException e) {
         throw Js.error("sandbox: bad path: " + path);
      }

      if (rel.isAbsolute() || rel.getRoot() != null) {
         throw Js.error("sandbox: absolute paths are not allowed: " + path);
      }

      for (Path part : rel) {
         String p = part.toString();
         String base = lower(part);
         int dot = base.indexOf('.');
         if (dot >= 0) {
            base = base.substring(0, dot);
         }

  // ":" = 盘符 / NTFS 备用数据流；结尾的点和空格 Windows 会悄悄去掉
         if (p.indexOf(':') >= 0 || DEVICES.contains(base.trim()) || p.endsWith(" ") || p.endsWith(".") && !p.equals(".") && !p.equals("..")) {
            throw Js.error("sandbox: bad path: " + path);
         }
      }

      Path target = root.resolve(rel).normalize();
      if (!target.startsWith(root)) {
         throw Js.error("sandbox: path escapes the script folder: " + path);
      }

      checkReal(root, target);
      return target;
   }

  /** 符号链接 / 目录联接：最深的已存在祖先的真实路径必须还在 root 的真实路径里。 */
   private static void checkReal(Path root, Path target) {
      Path existing = target;
      while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
         existing = existing.getParent();
      }

      if (existing == null || !existing.startsWith(root)) {
  // 沙箱目录本身还没建：没有可跟随的链接
         return;
      }

      try {
         Path realRoot = Files.exists(root) ? root.toRealPath() : root;
         if (!existing.toRealPath().startsWith(realRoot) || Files.isSymbolicLink(existing)) {
            throw Js.error("sandbox: links out of the script folder are not allowed");
         }
      } catch (IOException e) {
         throw Js.error("sandbox: cannot check path: " + e.getMessage());
      }
   }

   private static boolean inside(Path p, Path dir) {
      return p.toAbsolutePath().normalize().startsWith(dir.toAbsolutePath().normalize());
   }

   private static String lower(Path p) {
      return p == null ? "" : p.toString().toLowerCase(Locale.ROOT);
   }

   private static long usage(File root) {
      if (!root.isDirectory()) {
         return 0;
      }

      try (Stream<Path> files = Files.walk(root.toPath())) {
         return files.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).mapToLong(p -> p.toFile().length()).sum();
      } catch (IOException | RuntimeException e) {
         return 0;
      }
   }
}
