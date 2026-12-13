package wtf.moonlight.util.net;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * 按需下载的大文件（字体、FFmpeg 本地库）：按顺序试多个镜像，校验哈希后原子替换到缓存位置。
 *
 * <p>缓存里的文件也按哈希核对，坏文件会重新下载。哈希写死在调用方，镜像被换内容也装不进来。</p>
 */
public final class MirrorDownload {
   private static final Logger LOGGER = LogManager.getLogger("EdMoonlight/Download");
   private static final HttpClient CLIENT = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(10))
      .followRedirects(HttpClient.Redirect.NORMAL)
      .build();

   private MirrorDownload() {
   }

  /** 下载进度（任意线程读）。total 先填预计大小，拿到 Content-Length 后更新。 */
   public static final class Progress {
      public volatile long done;
      public volatile long total;
  /** 当前镜像的主机名 */
      public volatile String host = "";
  /** 最近一秒的速度（字节/秒） */
      public volatile long speed;
      private long windowStart;
      private long windowBytes;

      public Progress(long expected) {
         this.total = expected;
      }

      void reset(String url) {
         this.done = 0L;
         this.speed = 0L;
         this.windowStart = System.nanoTime();
         this.windowBytes = 0L;
         try {
            this.host = URI.create(url).getHost();
         } catch (Exception e) {
            this.host = "";
         }
      }

      void add(int n) {
         this.done += n;
         this.windowBytes += n;
         long now = System.nanoTime();
         long dt = now - this.windowStart;
         if (dt >= 1_000_000_000L) {
            this.speed = this.windowBytes * 1_000_000_000L / dt;
            this.windowStart = now;
            this.windowBytes = 0L;
         }
      }

      void complete() {
         this.done = this.total;
      }
   }

   public static Path fetch(Path target, String algorithm, String hash, List<String> urls) throws IOException {
      return fetch(target, algorithm, hash, urls, null);
   }

  /**
  * @param algorithm "SHA-1" / "SHA-256" / "SHA-512"
  * @param hash 小写十六进制
  * @return 已校验的文件
  */
   public static Path fetch(Path target, String algorithm, String hash, List<String> urls, Progress progress) throws IOException {
      if (Files.isRegularFile(target) && hash.equalsIgnoreCase(digest(target, algorithm))) {
         if (progress != null) {
            progress.complete();
         }

         return target;
      }

      Files.createDirectories(target.getParent());
      Path tmp = target.resolveSibling(target.getFileName() + ".part");
      IOException last = null;
      for (String url : urls) {
         long start = System.currentTimeMillis();
         try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
               .timeout(Duration.ofMinutes(5))
               .header("User-Agent", "EdMoonlight-NextGen")
               .GET()
               .build();
            HttpResponse<InputStream> resp = CLIENT.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() != 200) {
               resp.body().close();
               throw new IOException("HTTP " + resp.statusCode());
            }

            if (progress != null) {
               progress.reset(url);
               long len = resp.headers().firstValueAsLong("Content-Length").orElse(-1L);
               if (len > 0L) {
                  progress.total = len;
               }
            }

            MessageDigest md = MessageDigest.getInstance(algorithm);
            try (InputStream in = resp.body(); OutputStream out = Files.newOutputStream(tmp)) {
               byte[] buf = new byte[64 * 1024];
               int n;
               while ((n = in.read(buf)) > 0) {
                  md.update(buf, 0, n);
                  out.write(buf, 0, n);
                  if (progress != null) {
                     progress.add(n);
                  }
               }
            }

            String got = HexFormat.of().formatHex(md.digest());
            if (!hash.equalsIgnoreCase(got)) {
               throw new IOException("hash mismatch: " + got);
            }

            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            if (progress != null) {
               progress.complete();
            }
            LOGGER.info("Downloaded {} from {} in {} ms", target.getFileName(), url, System.currentTimeMillis() - start);
            return target;
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
         } catch (Exception e) {
            LOGGER.warn("Download of {} from {} failed: {}", target.getFileName(), url, e.toString());
            last = e instanceof IOException io ? io : new IOException(e);
         } finally {
            Files.deleteIfExists(tmp);
         }
      }

      throw last != null ? last : new IOException("no mirrors for " + target.getFileName());
   }

   private static String digest(Path file, String algorithm) {
      try (InputStream in = Files.newInputStream(file)) {
         MessageDigest md = MessageDigest.getInstance(algorithm);
         byte[] buf = new byte[64 * 1024];
         int n;
         while ((n = in.read(buf)) > 0) {
            md.update(buf, 0, n);
         }

         return HexFormat.of().formatHex(md.digest());
      } catch (Exception e) {
         return "";
      }
   }
}
