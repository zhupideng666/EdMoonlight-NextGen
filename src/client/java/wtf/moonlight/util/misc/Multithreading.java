package wtf.moonlight.util.misc;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jetbrains.annotations.NotNull;

public class Multithreading {
   private static final ScheduledExecutorService RUNNABLE_POOL = Executors.newScheduledThreadPool(3, new ThreadFactory() {
      private final AtomicInteger counter = new AtomicInteger(0);

      @Override
      public Thread newThread(@NotNull Runnable r) {
         return new Thread(r, "Multithreading Thread " + this.counter.incrementAndGet());
      }
   });
   public static ExecutorService POOL = Executors.newCachedThreadPool(new ThreadFactory() {
      private final AtomicInteger counter = new AtomicInteger(0);

      @Override
      public Thread newThread(@NotNull Runnable r) {
         return new Thread(r, "Multithreading Thread " + this.counter.incrementAndGet());
      }
   });

   public static void schedule(Runnable r, long delay, TimeUnit unit) {
      RUNNABLE_POOL.schedule(r, delay, unit);
   }

   public static int getTotal() {
      return ((ThreadPoolExecutor)POOL).getActiveCount();
   }

   public static void runAsync(Runnable runnable) {
      POOL.execute(runnable);
   }
}
