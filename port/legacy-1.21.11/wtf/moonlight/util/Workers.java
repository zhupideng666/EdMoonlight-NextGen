package wtf.moonlight.util;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.moonlight.Client;

public final class Workers {
   @NotNull
   public static final ExecutorService Default = createWorker("Default");
   @NotNull
   public static final ExecutorService IO = createIoWorker("IO");

   private Workers() {
   }

   private static int getAvailableBackgroundThreads() {
      int maxCount = 255;

      try {
         maxCount = Integer.parseInt(System.getProperty("max.bg.threads"));
      } catch (NumberFormatException var2) {
      }

      return Mth.clamp(Runtime.getRuntime().availableProcessors() - 1, 1, maxCount);
   }

   private static void uncaughtExceptionHandler(Thread t, Throwable e) {
      Client.LOGGER.error("Uncaught Exception in thread {}", t.getName(), e);
   }

   private static ExecutorService createWorker(String name) {
      AtomicInteger id = new AtomicInteger(1);
      return new ForkJoinPool(getAvailableBackgroundThreads(), pool -> {
         final String threadName = "Worker-" + name + "-" + id.getAndIncrement();
         var forkJoinWorkerThread = new ForkJoinWorkerThread(pool) {
            @Override
            protected void onTermination(@Nullable Throwable throwable) {
               if (throwable != null) {
                  Client.LOGGER.warn("{} died", threadName, throwable);
               } else {
                  Client.LOGGER.debug("{} stopped", threadName);
               }
            }
         };
         forkJoinWorkerThread.setName(threadName);
         return forkJoinWorkerThread;
      }, Workers::uncaughtExceptionHandler, true);
   }

   private static ExecutorService createIoWorker(String name) {
      AtomicInteger id = new AtomicInteger(1);
      return Executors.newCachedThreadPool(runnable -> {
         Thread thread = new Thread(runnable);
         thread.setName(name + "-" + id.getAndIncrement());
         thread.setDaemon(true);
         thread.setUncaughtExceptionHandler(Workers::uncaughtExceptionHandler);
         return thread;
      });
   }
}
