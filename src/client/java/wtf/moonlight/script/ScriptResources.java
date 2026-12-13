package wtf.moonlight.script;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import wtf.moonlight.Client;

/**
 * 把 jar 里的文档和示例放到 scripts 目录：API.md 每次都更新；
 * examples/ 下的示例缺了才写（用户改过的不覆盖）；第一次运行时把 hello.js 放进 scripts 让分类里有个可以看的例子。
 */
final class ScriptResources {
   static final String ROOT = "/assets/" + Client.RESOURCE_ID + "/scripts/";
   static final String[] EXAMPLES = {
      "hello.js", "targethud.js", "keystrokes.js", "vanilla_hud.js", "esp.js", "auto_gg.js", "speed_graph.js", "packet_logger.js",
      "block_anim.js", "scaffold_counter.js", "brisk_style.js", "chest_view.js", "hud_styles.js"
   };

   private ScriptResources() {
   }

   private static boolean copy(String resource, File target, boolean overwrite) {
      if (target.exists() && !overwrite) {
         return false;
      }

      try (InputStream in = ScriptResources.class.getResourceAsStream(ROOT + resource)) {
         if (in == null) {
            return false;
         }

         byte[] data = in.readAllBytes();
         if (target.isFile() && java.util.Arrays.equals(data, Files.readAllBytes(target.toPath()))) {
            return false;
         }

         target.getParentFile().mkdirs();
         Files.write(target.toPath(), data);
         return true;
      } catch (Exception e) {
         Client.LOGGER.warn("[Script] could not install {}", resource, e);
         return false;
      }
   }

   static void install(File dir) {
      copy("API.md", new File(dir, "API.md"), true);
      copy("AI_PROMPT.md", new File(dir, "AI_PROMPT.md"), true);
      File examples = new File(dir, "examples");
      for (String e : EXAMPLES) {
         copy("examples/" + e, new File(examples, e), false);
      }

      File marker = new File(dir, "data/.installed");
      if (!marker.exists()) {
         copy("examples/hello.js", new File(dir, "hello.js"), false);
         try {
            marker.getParentFile().mkdirs();
            Files.write(marker.toPath(), new byte[0]);
         } catch (Exception ignored) {
         }
      }
   }
}
