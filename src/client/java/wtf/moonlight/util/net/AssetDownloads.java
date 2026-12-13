package wtf.moonlight.util.net;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.gui.font.FontSources;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.music.core.player.FFmpegNatives;

/**
 * 不随 jar 打包、启动时要下载的资源（界面用的思源黑体、FFmpeg 本地库）。客户端初始化时开始下载，
 * 主菜单之前由 {@link wtf.moonlight.gui.main.AssetDownloadScreen} 显示进度，全部完成才进主菜单。
 * 缓存里已有、或设备上有同款字体的不下载；什么都不缺时下载界面不出现。
 */
public final class AssetDownloads {
   private static final Logger LOGGER = LogManager.getLogger("EdMoonlight/Download");

  /** 一项下载：显示名、进度（可能分几个文件）、结果。 */
   public static final class Item {
      public final String label;
      public final String group;
      final MirrorDownload.Progress[] parts;
      private final java.util.function.Supplier<CompletableFuture<Boolean>> starter;
      volatile CompletableFuture<Boolean> future;

      Item(String label, String group, MirrorDownload.Progress[] parts, java.util.function.Supplier<CompletableFuture<Boolean>> starter) {
         this.label = label;
         this.group = group;
         this.parts = parts;
         this.starter = starter;
      }

      void start() {
         this.future = this.starter.get();
      }

      public boolean done() {
         CompletableFuture<Boolean> f = this.future;
         return f != null && f.isDone();
      }

      public boolean failed() {
         CompletableFuture<Boolean> f = this.future;
         return f != null && f.isDone() && !Boolean.TRUE.equals(f.getNow(false));
      }

      public long doneBytes() {
         long n = 0L;
         for (MirrorDownload.Progress p : this.parts) {
            n += Math.min(p.done, p.total);
         }

         return n;
      }

      public long totalBytes() {
         long n = 0L;
         for (MirrorDownload.Progress p : this.parts) {
            n += p.total;
         }

         return n;
      }

      public long speed() {
         long n = 0L;
         for (MirrorDownload.Progress p : this.parts) {
            if (p.done < p.total) {
               n += p.speed;
            }
         }

         return n;
      }

      public String host() {
         for (MirrorDownload.Progress p : this.parts) {
            if (p.done < p.total && !p.host.isEmpty()) {
               return p.host;
            }
         }

         return "";
      }
   }

   private static volatile CompletableFuture<List<Item>> plan;
  /** 用户在下载界面选了"跳过 / 继续"：剩下的在后台接着下，不再拦主菜单 */
   private static volatile boolean dismissed;

   private AssetDownloads() {
   }

  /** 客户端初始化时调用：在后台查缺什么，然后开始下载。 */
   public static synchronized void start() {
      if (plan != null) {
         return;
      }

      String gt = System.getProperty("edmoonlight.gametest", "");
      if (gt.contains("dlpreview")) {
         plan = CompletableFuture.completedFuture(preview());
         return;
      }

      plan = CompletableFuture.supplyAsync(() -> {
         List<Item> items = new ArrayList<>();
         try {
            for (FontSources.Remote remote : Fonts.missing()) {
               items.add(new Item(remote.label(), "fonts", new MirrorDownload.Progress[]{FontSources.progress(remote)},
                  () -> FontSources.download(remote).thenApply(f -> f != null)));
            }

            if (FFmpegNatives.supported() && !FFmpegNatives.cached()) {
               items.add(new Item("FFmpeg", "music", new MirrorDownload.Progress[]{FFmpegNatives.JAVACPP_PROGRESS, FFmpegNatives.FFMPEG_PROGRESS},
                  () -> CompletableFuture.supplyAsync(() -> {
                     try {
                        FFmpegNatives.download();
                        return true;
                     } catch (Exception e) {
                        LOGGER.warn("FFmpeg natives download failed", e);
                        return false;
                     }
                  })));
            }
         } catch (Throwable t) {
            LOGGER.error("Could not check downloadable assets", t);
         }

         for (Item item : items) {
            item.start();
         }

         if (!items.isEmpty()) {
            LOGGER.info("Downloading {} assets: {}", items.size(), items.stream().map(i -> i.label).toList());
         }

         return items;
      });
   }

  /** 主菜单之前要不要显示下载界面。查缺的步骤很快（几十毫秒），这里最多等它一秒。 */
   public static boolean needsScreen() {
      if (dismissed || plan == null) {
         return false;
      }

      try {
         List<Item> items = plan.get(1L, TimeUnit.SECONDS);
         return !items.isEmpty() && !allDone(items);
      } catch (Exception e) {
         return !plan.isDone();
      }
   }

  /** 还在查缺什么时为 null。 */
   public static List<Item> items() {
      CompletableFuture<List<Item>> p = plan;
      return p != null && p.isDone() ? p.getNow(List.of()) : null;
   }

   public static boolean allDone(List<Item> items) {
      for (Item item : items) {
         if (!item.done()) {
            return false;
         }
      }

      return true;
   }

  /** 重新下载失败的项。 */
   public static void retryFailed() {
      List<Item> items = items();
      if (items != null) {
         for (Item item : items) {
            if (item.failed()) {
               item.start();
            }
         }
      }
   }

  /** gametest dlpreview：假的三项下载，约 24 秒走完，用来截图看界面（不联网）。 */
   private static List<Item> preview() {
      long[] sizes = {8800680L, 9036076L, 22000000L};
      String[] labels = {"Source Han Sans Regular", "Source Han Sans Bold", "FFmpeg"};
      List<Item> items = new ArrayList<>();
      for (int i = 0; i < sizes.length; i++) {
         MirrorDownload.Progress p = new MirrorDownload.Progress(sizes[i]);
         p.host = "preview";
         int idx = i;
         items.add(new Item(labels[i], i < 2 ? "fonts" : "music", new MirrorDownload.Progress[]{p}, () -> CompletableFuture.supplyAsync(() -> {
            try {
               Thread.sleep(8000L * idx);
               long step = sizes[idx] / 80L;
               while (p.done < p.total) {
                  Thread.sleep(100L);
                  p.done = Math.min(p.total, p.done + step);
                  p.speed = step * 10L;
               }
            } catch (InterruptedException e) {
               Thread.currentThread().interrupt();
            }

            return true;
         })));
      }

      for (Item item : items) {
         item.start();
      }

      return items;
   }

   public static void dismiss() {
      dismissed = true;
   }
}
