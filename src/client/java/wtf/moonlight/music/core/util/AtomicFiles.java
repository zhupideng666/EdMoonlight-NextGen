// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.util;



import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/** 先写同目录的 .tmp 并刷盘，再原子 rename 覆盖目标：中途失败时目标文件保持原样。 */
public final class AtomicFiles {
   @FunctionalInterface
   public interface Hook {
  /** tmp 已写完、rename 之前调用；测试用它模拟写盘失败。 */
      void beforeReplace(Path tmp) throws IOException;
   }

   public static final Hook NONE = tmp -> {
   };

   private AtomicFiles() {
   }

   public static void write(Path target, byte[] data) throws IOException {
      write(target, data, NONE);
   }

   public static void write(Path target, byte[] data, Hook hook) throws IOException {
      Path absolute = target.toAbsolutePath();
      Files.createDirectories(absolute.getParent());
      Path tmp = absolute.resolveSibling(absolute.getFileName() + ".tmp");
      try {
         try (FileChannel channel = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(data);
            while (buffer.hasRemaining()) {
               channel.write(buffer);
            }

            channel.force(true);
         }

         hook.beforeReplace(tmp);
         try {
            Files.move(tmp, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, absolute, StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException | RuntimeException e) {
         try {
            Files.deleteIfExists(tmp);
         } catch (IOException ignored) {
         }

         throw e;
      }
   }
}
