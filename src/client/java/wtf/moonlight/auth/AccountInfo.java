package wtf.moonlight.auth;

import wtf.moonlight.util.JsonUtil;
import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cached {@link AccountProfile} of the signed-in website account ({@code GET /api/irc/account}, Bearer token).
 *
 * <p>Fetched once after sign-in and then only on demand, at most every {@link #MIN_INTERVAL_MS} (the server allows 12
 * per minute per account and asks clients to stay at 15–30 s). A 429 / 503 waits out {@code Retry-After} plus a little
 * jitter. A 401 means the token is no longer valid: the session is invalidated like any other rejected online call.
 * Signing out or switching accounts drops the cached profile, and a reply for an older token is discarded.
 *
 * <p>Thread-safe; the request runs on the auth executor, readers just look at {@link #snapshot()} every frame.
 */
public final class AccountInfo {
   private static final Logger LOGGER = LoggerFactory.getLogger("EdMoonlight/Auth");
   static final long MIN_INTERVAL_MS = 20_000L;
  /** A cached profile older than this is fetched again when a screen asks for it. */
   private static final long STALE_MS = 120_000L;

   public enum Status { IDLE, LOADING, OK, ERROR }

  /** What the UI draws. {@code profile} may be the last good one while a refresh is loading or failed. */
   public record Snapshot(Status status, AccountProfile profile, String error, long fetchedAt) {
   }

   private final AuthService auth;
   private final AuthApi api;
   private final Executor io;
   private volatile Snapshot snapshot = new Snapshot(Status.IDLE, null, null, 0L);
   private volatile String forToken;
   private volatile long notBefore;
   private volatile boolean inFlight;

   AccountInfo(AuthService auth, AuthApi api, Executor io) {
      this.auth = auth;
      this.api = api;
      this.io = io;
      auth.addListener(state -> {
         if (state == AuthState.SIGNED_IN) {
            this.refresh(true);
         } else {
            this.clear();
         }
      });
   }

  /** GameTest preview: show {@code profile} for {@code token} as if it had just been fetched. */
   synchronized void preview(String token, AccountProfile profile) {
      this.forToken = token;
      this.notBefore = Long.MAX_VALUE;
      this.snapshot = new Snapshot(Status.OK, profile, null, System.currentTimeMillis());
   }

   public Snapshot snapshot() {
      Snapshot s = this.snapshot;
      String token = this.auth.token();
  // another account signed in since: do not show the old one
      if (s.profile() != null && (token == null || !token.equals(this.forToken))) {
         return new Snapshot(token == null ? Status.IDLE : Status.LOADING, null, null, 0L);
      }
      return s;
   }

  /** Fetches when nothing is cached or the cache is older than two minutes (screens call this when they open). */
   public void ensureFresh() {
      Snapshot s = this.snapshot();
      if (s.profile() == null || System.currentTimeMillis() - s.fetchedAt() > STALE_MS) {
         this.refresh(false);
      }
   }

  /**
  * Starts a fetch unless one is running or the rate gate is closed. {@code userAsked}: the refresh button; still
  * gated, the result says when it can run again.
  *
  * @return seconds until a refresh is allowed (0 = started or already running)
  */
   public long refresh(boolean userAsked) {
      String token = this.auth.token();
      if (token == null) {
         this.clear();
         return 0L;
      }
      long now = System.currentTimeMillis();
      synchronized (this) {
         if (this.inFlight) {
            return 0L;
         }
         if (now < this.notBefore && token.equals(this.forToken)) {
            return Math.max(1L, (this.notBefore - now + 999L) / 1000L);
         }
         this.inFlight = true;
         if (!token.equals(this.forToken)) {
            this.snapshot = new Snapshot(Status.LOADING, null, null, 0L);
         } else {
            Snapshot old = this.snapshot;
            this.snapshot = new Snapshot(Status.LOADING, old.profile(), null, old.fetchedAt());
         }
         this.forToken = token;
         this.notBefore = now + MIN_INTERVAL_MS;
      }
      this.io.execute(() -> this.fetch(token));
      return 0L;
   }

   private void fetch(String token) {
      try {
         AuthApi.GetResponse r = this.api.getAuthorized("/account", token, Duration.ofSeconds(10));
         String error = JsonUtil.str(r.json(), "error");
         if (r.status() == 200 && r.json() != null && r.json().has("ok") && r.json().get("ok").getAsBoolean()) {
            AccountProfile p = AccountProfile.parse(r.json());
            this.publish(token, new Snapshot(Status.OK, p, null, System.currentTimeMillis()));
            return;
         }
         if (r.status() == 401) {
            this.publish(token, new Snapshot(Status.ERROR, null, "登录已失效", 0L));
            this.auth.invalidate(token, "登录已失效，请重新登录");
            return;
         }
         if (r.status() == 429 || r.status() == 503) {
            long wait = r.retryAfter() > 0L ? r.retryAfter() : AuthApi.num(r.json(), "retryAfter", 30L);
            this.notBefore = System.currentTimeMillis() + wait * 1000L + ThreadLocalRandom.current().nextLong(500L, 3000L);
            this.fail(token, r.status() == 429 ? "请求过于频繁，" + wait + " 秒后再试" : "服务暂不可用，稍后再试");
            return;
         }
         this.fail(token, switch (error) {
            case "account_disabled" -> "账号已被停用";
            case "email_not_verified" -> "邮箱未验证，请先在官网验证";
            default -> "读取账号信息失败（HTTP " + r.status() + "）";
         });
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         this.fail(token, "已取消");
      } catch (Exception e) {
         LOGGER.info("[Auth] Account info request failed: {}", e.toString());
         this.fail(token, "无法连接到服务器");
      } finally {
         this.inFlight = false;
      }
  // signed out and in again (other account) while this request ran
      String now = this.auth.token();
      if (now != null && !now.equals(token)) {
         this.refresh(false);
      }
   }

   private void fail(String token, String message) {
      Snapshot old = this.snapshot;
      this.publish(token, new Snapshot(Status.ERROR, old.profile(), message, old.fetchedAt()));
   }

   private synchronized void publish(String token, Snapshot s) {
      if (token.equals(this.forToken)) {
         this.snapshot = s;
      }
   }

   private synchronized void clear() {
      this.snapshot = new Snapshot(Status.IDLE, null, null, 0L);
      this.forToken = null;
      this.notBefore = 0L;
   }
}
