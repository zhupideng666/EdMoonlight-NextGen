// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.auth;



import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.music.core.api.ApiException;
import wtf.moonlight.music.core.api.CookieJar;
import wtf.moonlight.music.core.api.NeteaseApi;
import wtf.moonlight.music.core.api.model.Account;
import wtf.moonlight.music.core.api.model.QrStatus;

/**
 * 扫码登录、启动恢复与续期。
 * 续期规则：refresh 会轮换 MUSIC_U、旧值立即失效，所以新值先原子落盘再换内存；刷新失败绝不动旧值。
 */
public final class LoginManager {
   public enum State {
      LOGGED_OUT,
      QR_WAITING,
      QR_SCANNED,
      LOGGED_IN,
  /** 本地有会话但服务端判定已失效；按未登录处理，界面提示重新扫码。 */
      EXPIRED
   }

   public static final long POLL_MS = 2000L;
   static final long REFRESH_MS = TimeUnit.HOURS.toMillis(24L);
   private static final Logger LOGGER = LogManager.getLogger("MoonlightMusic");
   private final NeteaseApi api;
   private final CookieJar jar;
   private final SessionStore store;
   private final ScheduledExecutorService scheduler;
   private final long pollMs;
   private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
   private final AtomicReference<CompletableFuture<Void>> refreshing = new AtomicReference<>();
   private volatile State state = State.LOGGED_OUT;
   private volatile Account account = Account.ANONYMOUS;
   private volatile QrImage qr;
   private volatile String error;
   private volatile boolean pendingWrite;
  /** 每次开始/取消扫码都 +1，过期的异步回调据此丢弃。 */
   private int generation;
   private boolean checking;
   private ScheduledFuture<?> poll;
   private ScheduledFuture<?> refreshTask;

   public LoginManager(NeteaseApi api, CookieJar jar, SessionStore store, ScheduledExecutorService scheduler, long pollMs) {
      this.api = api;
      this.jar = jar;
      this.store = store;
      this.scheduler = scheduler;
      this.pollMs = pollMs;
   }

   public void addListener(Runnable listener) {
      this.listeners.add(listener);
   }

   public State state() {
      return this.state;
   }

   public boolean isLoggedIn() {
      return this.state == State.LOGGED_IN;
   }

   public Account account() {
      return this.account;
   }

   public QrImage qr() {
      return this.qr;
   }

   public String error() {
      return this.error;
   }

  // ---------------------------------------------------------------- 扫码

   public synchronized void startQrLogin() {
      this.stopPolling();
      int gen = ++this.generation;
      this.error = null;
      this.qr = null;
      this.set(State.QR_WAITING);
      this.fetchKey(gen);
   }

   private void fetchKey(int gen) {
      this.api.qrKey().whenComplete((key, ex) -> {
         synchronized (this) {
            if (gen != this.generation) {
               return;
            }

            if (ex != null) {
               this.error = "获取二维码失败：" + ApiException.unwrap(ex).getMessage();
               this.set(State.LOGGED_OUT);
               return;
            }

            this.qr = QrImage.encode(key.url());
            this.stopPolling();
            this.poll = this.scheduler.scheduleWithFixedDelay(() -> this.check(gen, key.key()), this.pollMs, this.pollMs, TimeUnit.MILLISECONDS);
            this.notifyListeners();
         }
      });
   }

   private synchronized void check(int gen, String key) {
      if (gen != this.generation || this.checking) {
         return;
      }

      this.checking = true;
      this.api.qrCheck(key).whenComplete((status, ex) -> {
         synchronized (this) {
            this.checking = false;
            if (gen != this.generation) {
               return;
            }

            if (ex != null) {
  // 网络抖动：保留二维码继续轮询
               this.error = "网络异常，正在重试：" + ApiException.unwrap(ex).getMessage();
               this.notifyListeners();
               return;
            }

            switch (status.code()) {
               case QrStatus.EXPIRED -> {
                  this.stopPolling();
                  this.qr = null;
                  this.set(State.QR_WAITING);
                  this.fetchKey(gen);
               }
               case QrStatus.SCANNED -> this.set(State.QR_SCANNED);
               case QrStatus.CONFIRMED -> {
                  this.stopPolling();
                  this.confirm(gen);
               }
               case QrStatus.WAITING -> {
               }
               default -> {
  // 其它码都是服务端拒绝（如 8821 风控）：停止轮询并显示原因，不能当成"等待中"继续轮询
                  this.stopPolling();
                  this.qr = null;
                  String reason = status.message() == null || status.message().isEmpty() ? "登录被拒绝" : status.message();
                  this.error = reason + "（code " + status.code() + "）";
                  this.set(State.LOGGED_OUT);
               }
            }
         }
      });
   }

   private void confirm(int gen) {
      this.api.account().whenComplete((acc, ex) -> {
         synchronized (this) {
            if (gen != this.generation) {
               return;
            }

            if (ex != null || acc.anonymous()) {
               this.jar.clear();
               this.qr = null;
               this.error = "登录确认失败，请重新扫码";
               this.set(State.LOGGED_OUT);
               return;
            }

            this.account = acc;
            this.qr = null;
            this.error = null;
            this.persist(this.jar.snapshot());
            this.set(State.LOGGED_IN);
            this.scheduleRefresh();
         }
      });
   }

   public synchronized void cancel() {
      this.generation++;
      this.stopPolling();
      this.qr = null;
      if (this.state == State.QR_WAITING || this.state == State.QR_SCANNED) {
         this.set(State.LOGGED_OUT);
      }
   }

   private void stopPolling() {
      if (this.poll != null) {
         this.poll.cancel(false);
         this.poll = null;
      }
   }

  // ---------------------------------------------------------------- 恢复

  /** 启动时调用：读本地会话 → account() 校验 → 失败降级为未登录（会话文件保留，下次启动再试）。 */
   public CompletableFuture<Void> restore() {
      Map<String, String> saved = this.store.load();
      if (saved == null || saved.isEmpty()) {
         this.set(State.LOGGED_OUT);
         return CompletableFuture.completedFuture(null);
      }

      this.jar.replaceAll(saved);
      return this.api.account().handle((acc, ex) -> {
         synchronized (this) {
            if (ex == null && !acc.anonymous()) {
               this.account = acc;
               this.error = null;
               this.set(State.LOGGED_IN);
               this.scheduleRefresh();
               this.refreshNow();
            } else {
               this.jar.clear();
               this.account = Account.ANONYMOUS;
               this.error = ex == null ? "登录已过期，请重新扫码" : "登录态校验失败：" + ApiException.unwrap(ex).getMessage();
               this.set(ex == null ? State.EXPIRED : State.LOGGED_OUT);
            }

            return null;
         }
      });
   }

  // ---------------------------------------------------------------- 续期

  /** 同一时刻只跑一次刷新；后来的调用拿到正在跑的那个 future。 */
   public CompletableFuture<Void> refreshNow() {
      CompletableFuture<Void> mine = new CompletableFuture<>();
      while (true) {
         CompletableFuture<Void> running = this.refreshing.get();
         if (running != null) {
            return running;
         }

         if (this.refreshing.compareAndSet(null, mine)) {
            break;
         }
      }

      if (!this.isLoggedIn()) {
         this.finishRefresh(mine);
         return mine;
      }

      if (this.pendingWrite) {
         this.persist(this.jar.snapshot());
      }

      CompletableFuture<Map<String, String>> call;
      try {
         call = this.api.refreshToken();
      } catch (RuntimeException e) {
         call = CompletableFuture.failedFuture(e);
      }

      call.whenComplete((changes, ex) -> {
         try {
            if (ex != null) {
               LOGGER.warn("Music token refresh failed, keeping the current session: {}", ApiException.unwrap(ex).getMessage());
            } else {
               this.applyRefresh(changes);
            }
         } finally {
            this.finishRefresh(mine);
         }
      });
      return mine;
   }

   private void finishRefresh(CompletableFuture<Void> mine) {
      this.refreshing.compareAndSet(mine, null);
      mine.complete(null);
   }

   private synchronized void applyRefresh(Map<String, String> changes) {
      String musicU = changes.get("MUSIC_U");
      if (musicU == null || musicU.isEmpty()) {
  // 没有轮换：旧值仍然有效，什么都不写
         return;
      }

      Map<String, String> merged = new TreeMap<>(this.jar.snapshot());
      changes.forEach((k, v) -> {
         if (v == null || v.isEmpty()) {
            merged.remove(k);
         } else {
            merged.put(k, v);
         }
      });
  // 先落盘（tmp + rename）再换内存；落盘失败也必须换内存，因为旧 MUSIC_U 已作废，pendingWrite 留到下次补写
      this.persist(merged);
      this.jar.replaceAll(merged);
   }

   private void persist(Map<String, String> cookies) {
      try {
         this.store.save(cookies);
         this.pendingWrite = false;
      } catch (IOException e) {
         this.pendingWrite = true;
         this.error = "登录态写盘失败，将在下次续期前重试：" + e.getMessage();
         LOGGER.warn("Failed to persist music session", e);
      }
   }

   private void scheduleRefresh() {
      this.cancelRefresh();
      this.refreshTask = this.scheduler.scheduleAtFixedRate(this::refreshNow, REFRESH_MS, REFRESH_MS, TimeUnit.MILLISECONDS);
   }

   private void cancelRefresh() {
      if (this.refreshTask != null) {
         this.refreshTask.cancel(false);
         this.refreshTask = null;
      }
   }

  /** 任一接口返回 301 时调用。 */
   public void onUnauthorized() {
      if (this.isLoggedIn()) {
         this.refreshNow();
      }
   }

   public synchronized void logout() {
      this.cancel();
      this.cancelRefresh();
      this.jar.clear();
      this.account = Account.ANONYMOUS;
      this.pendingWrite = false;
      this.error = null;
      try {
         this.store.delete();
      } catch (IOException e) {
         LOGGER.warn("Failed to delete music session", e);
      }

      this.set(State.LOGGED_OUT);
   }

   private void set(State next) {
      this.state = next;
      this.notifyListeners();
   }

   private void notifyListeners() {
      for (Runnable listener : this.listeners) {
         try {
            listener.run();
         } catch (RuntimeException e) {
            LOGGER.warn("Login listener failed", e);
         }
      }
   }
}
