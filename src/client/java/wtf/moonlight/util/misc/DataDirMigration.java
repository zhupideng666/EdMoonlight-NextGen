package wtf.moonlight.util.misc;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * 旧版数据目录（版本文件夹\Moonlight）→ 新目录（版本文件夹\EdMoonlight）。
 * 独立成类、不依赖 Minecraft/Client，方便单独测试。
 */
public final class DataDirMigration {
   private static final Logger LOGGER = LogManager.getLogger(DataDirMigration.class);

   private DataDirMigration() {
   }

   /**
    * 只在新目录还不存在时迁移，已有新目录时不碰旧目录。
    * 优先整体改名（同一磁盘上是原子操作）；改名失败（如文件被占用）时逐个复制，旧目录保留不删。
    *
    * @return 实际做了迁移（改名或复制）返回 true
    */
   public static boolean migrate(File legacy, File target) {
      if (target.exists() || !legacy.isDirectory()) {
         return false;
      }

      if (legacy.renameTo(target)) {
         LOGGER.info("Moved data directory {} -> {}", legacy.getAbsolutePath(), target.getAbsolutePath());
         return true;
      }

      Path from = legacy.toPath();
      Path to = target.toPath();
      try (Stream<Path> walk = Files.walk(from)) {
         for (Path src : (Iterable<Path>)walk::iterator) {
            Path dst = to.resolve(from.relativize(src).toString());
            if (Files.isDirectory(src)) {
               Files.createDirectories(dst);
            } else {
               Files.copy(src, dst, StandardCopyOption.COPY_ATTRIBUTES);
            }
         }

         LOGGER.info("Copied data directory {} -> {} (old directory kept)", legacy.getAbsolutePath(), target.getAbsolutePath());
         return true;
      } catch (Exception e) {
         LOGGER.warn("Failed to migrate data directory {} -> {}", legacy.getAbsolutePath(), target.getAbsolutePath(), e);
         return false;
      }
   }
}
