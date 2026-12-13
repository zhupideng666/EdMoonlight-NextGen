package wtf.moonlight.auth;

import wtf.moonlight.util.JsonUtil;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The one website sign-in of the client: the pre-launch login window, the in-game login screen, IRC and the config
 * market all read it. Every network call runs on a background thread; methods return futures and never block the
 * caller. Listeners are called on the thread that changed the state: Minecraft code must hop to the render thread.
 *
 * <p>No Minecraft classes are used, so this runs in {@code preLaunch} before the game window is created.
 */
public final class AuthService {
   private static final Logger LOGGER = LoggerFactory.getLogger("EdMoonlight/Auth");
   private static final SecureRandom RANDOM = new SecureRandom();
   private static volatile AuthService instance;

   private final AuthApi api;
   private final TokenStore store;
   private final ExecutorService io = Executors.newCachedThreadPool(r -> {
      Thread t = new Thread(r, "EdMoonlight-Auth");
      t.setDaemon(true);
      return t;
   });
   private final List<Consumer<AuthState>> listeners = new CopyOnWriteArrayList<>();

   private volatile AuthState state = AuthState.UNKNOWN;
   private volatile String token;
   private volatile String username;
  /** The site confirmed the token during this launch (false when it was unreachable at startup). */
   private volatile boolean verified;
  /** Why the user is signed out (shown on the login screens), or null. */
   private volatile String notice;
   private volatile BrowserLogin browser;
   private final AccountInfo account;

  /** Standalone instance (tests, design preview); the game uses {@link #get()}. */
   public AuthService(Path dataDir, String apiBase, String version) {
      this.api = new AuthApi(apiBase, version);
      this.store = new TokenStore(dataDir);
      this.account = new AccountInfo(this, this.api, this.io);
      TokenStore.Session s = this.store.load();
      if (s != null) {
         this.token = s.token();
         this.username = s.username();
  // 有存储的 session 就先按“已登录但未验证”处理。否则 verifyStored() 回来之前
  // state 停在 UNKNOWN，isSignedIn() 是 false，IRC / 配置市场 / 称号都会显示
  // “需要登录后使用”，而用户明明是登录状态。verify 失败时 invalidate() 会把它改回
  // SIGNED_OUT，所以这里放宽不会留下错误状态。
         this.state = AuthState.SIGNED_IN;
      }
      LOGGER.info("[Auth] Initialised, stored session: {}, state {}",
         s != null ? "yes (" + s.username() + ")" : "no", this.state);
   }

  /** Creates the service (pre-launch). Later calls return the existing one. */
   public static synchronized AuthService init(Path dataDir, String version) {
      if (instance == null) {
         instance = new AuthService(dataDir, System.getProperty("edmoonlight.auth.api", AuthApi.DEFAULT_BASE), version);
      }
      return instance;
   }

  /** The service; created on first use when pre-launch did not run (dev runs, tests). */
   public static AuthService get() {
      AuthService s = instance;
      if (s != null) {
         return s;
      }
      var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      String version = loader.getModContainer("edmoonlight").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");
      return init(loader.getGameDir().resolve("EdMoonlight-NextGen"), version);
   }

  // ---------------------------------------------------------------- state

   public AuthState state() {
      return this.state;
   }

   public boolean isSignedIn() {
      return this.state == AuthState.SIGNED_IN && this.token != null;
   }

   public boolean isGuest() {
      return this.state == AuthState.GUEST;
   }

   public boolean hasStoredSession() {
      return this.token != null;
   }

  /** Token for online calls, or null when not signed in (restricted mode included). */
   public String token() {
      return this.isSignedIn() ? this.token : null;
   }

   public String username() {
      return this.username;
   }

   public boolean isVerified() {
      return this.verified;
   }

   public String notice() {
      return this.notice;
   }

  /**
  * GameTest only (no-op without {@code -Dedmoonlight.gametest}): pretend to be signed in as {@code name} with
  * {@code profile}, for screenshots. Nothing is stored, listeners are not told (they would fetch with a fake token).
  */
   public void previewSignIn(String name, AccountProfile profile) {
      if (System.getProperty("edmoonlight.gametest") == null) {
         return;
      }
      this.token = "gametest-preview";
      this.username = name;
      this.verified = true;
      this.state = AuthState.SIGNED_IN;
      this.account.preview(this.token, profile);
   }

  /** Profile of the signed-in website account (points, subscription, HWID), fetched on demand. */
   public AccountInfo account() {
      return this.account;
   }

   public boolean isBrowserLoginRunning() {
      BrowserLogin b = this.browser;
      return b != null && b.isRunning();
   }

   public void addListener(Consumer<AuthState> listener) {
      this.listeners.add(listener);
   }

   public void removeListener(Consumer<AuthState> listener) {
      this.listeners.remove(listener);
   }

   private void setState(AuthState next) {
      AuthState prev = this.state;
      this.state = next;
      if (prev != next) {
         LOGGER.info("[Auth] State {} -> {}", prev, next);
      }
      for (Consumer<AuthState> l : this.listeners) {
         try {
            l.accept(next);
         } catch (RuntimeException e) {
            LOGGER.warn("[Auth] Listener failed", e);
         }
      }
   }

   private synchronized void signedIn(String token, String username) {
      this.token = token;
      this.username = username;
      this.verified = true;
      this.notice = null;
      this.store.save(new TokenStore.Session(token, username));
      LOGGER.info("[Auth] Signed in as {}", username);
      this.setState(AuthState.SIGNED_IN);
   }

  // ---------------------------------------------------------------- startup check

  /**
  * Checks the stored token with the site. Accepted -> SIGNED_IN. Rejected -> SIGNED_OUT (token deleted). Site
  * unreachable -> SIGNED_IN but unverified, so a network problem does not lock a signed-in user out; the next
  * online call that is rejected signs them out ({@link #invalidate}).
  */
   public CompletableFuture<AuthResult> verifyStored(Duration timeout) {
      String t = this.token;
      if (t == null) {
         this.setState(AuthState.SIGNED_OUT);
         return CompletableFuture.completedFuture(new AuthResult(AuthResult.Kind.INVALID_TOKEN, "no_session", "请登录 EdMoonlight 账号"));
      }
      return CompletableFuture.supplyAsync(() -> {
         long start = System.nanoTime();
         JsonObject body = new JsonObject();
         body.addProperty("token", t);
         try {
            AuthApi.Response r = this.api.post("/verify", body, timeout);
            long ms = (System.nanoTime() - start) / 1_000_000L;
            if (r.ok()) {
               String name = JsonUtil.str(r.json(), "username");
               LOGGER.info("[Auth] Stored session verified in {} ms ({})", ms, name);
               this.signedIn(t, name.isEmpty() ? this.username : name);
               return AuthResult.ok();
            }
            if (r.status() == 401 || r.status() == 403) {
               AuthResult f = r.failure();
               LOGGER.info("[Auth] Stored session rejected in {} ms: {}", ms, f.code());
               this.invalidate(t, f.message());
               return f;
            }
            LOGGER.warn("[Auth] Verify returned HTTP {}, keeping the session unverified", r.status());
            return this.keepUnverified(t);
         } catch (IOException e) {
            LOGGER.warn("[Auth] Site unreachable during verify ({}), keeping the session unverified", e.toString());
            return this.keepUnverified(t);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return this.keepUnverified(t);
         }
      }, this.io);
   }

   private AuthResult keepUnverified(String t) {
      synchronized (this) {
         if (t.equals(this.token)) {
            this.verified = false;
            this.setState(AuthState.SIGNED_IN);
         }
      }
      return AuthResult.ok();
   }

  // ---------------------------------------------------------------- password

  /** E-mail + password. The password array is wiped after the request is built. */
   public CompletableFuture<AuthResult> loginPassword(String email, char[] password) {
      String mail = email == null ? "" : email.trim();
      if (mail.isEmpty() || password == null || password.length == 0) {
         if (password != null) {
            Arrays.fill(password, '\0');
         }
         return CompletableFuture.completedFuture(new AuthResult(AuthResult.Kind.INVALID_CREDENTIALS, "empty", "请输入邮箱和密码"));
      }
      JsonObject body = new JsonObject();
      body.addProperty("email", mail);
      body.addProperty("password", new String(password));
      Arrays.fill(password, '\0');
      LOGGER.info("[Auth] Password sign-in started");
      return CompletableFuture.supplyAsync(() -> {
         try {
            AuthApi.Response r = this.api.post("/auth/password", body, Duration.ofSeconds(20));
            if (r.ok() && !JsonUtil.str(r.json(), "token").isEmpty()) {
               this.signedIn(JsonUtil.str(r.json(), "token"), JsonUtil.str(r.json(), "username"));
               return AuthResult.ok();
            }
            if (r.status() == 404 || r.status() == 405) {
               LOGGER.warn("[Auth] Password endpoint missing on the server (HTTP {})", r.status());
               return new AuthResult(AuthResult.Kind.SERVER, "not_deployed", "服务器暂不支持账号密码登录，请使用网页授权");
            }
            AuthResult f = r.json() == null ? AuthResult.server("HTTP " + r.status()) : r.failure();
            LOGGER.info("[Auth] Password sign-in failed: {}", f.code());
            return f;
         } catch (HttpTimeoutException e) {
            LOGGER.warn("[Auth] Password sign-in timed out");
            return AuthResult.network(e);
         } catch (IOException e) {
            LOGGER.warn("[Auth] Password sign-in network error: {}", e.toString());
            return AuthResult.network(e);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return AuthResult.cancelled();
         }
      }, this.io);
   }

  // ---------------------------------------------------------------- browser

  /**
  * Browser sign-in: asks the site for a code, opens the authorize page with a loopback callback, then polls until
  * approved, timed out or cancelled. Starting a new one cancels the previous one.
  *
  * @param openUrl opens a URL in the system browser (Swing: Desktop, in game: Util.getPlatform())
  * @param timeout overall limit; the site's code lifetime is used when it is shorter
  */
   public BrowserLogin loginBrowser(Consumer<String> openUrl, BrowserLogin.Listener listener, Duration timeout) {
      BrowserLogin old = this.browser;
      if (old != null) {
         old.cancel();
      }
      BrowserLogin b = new BrowserLogin();
      this.browser = b;
      Thread t = new Thread(() -> b.result.complete(this.runBrowser(b, openUrl, listener, timeout)), "EdMoonlight-Auth-Browser");
      t.setDaemon(true);
      b.worker = t;
      t.start();
      return b;
   }

   private AuthResult runBrowser(BrowserLogin b, Consumer<String> openUrl, BrowserLogin.Listener listener, Duration timeout) {
      LOGGER.info("[Auth] Browser sign-in started");
      try {
         AuthApi.Response start = this.api.post("/auth/start", new JsonObject(), Duration.ofSeconds(15));
         if (!start.ok() || JsonUtil.str(start.json(), "requestId").isEmpty()) {
            AuthResult f = start.json() == null ? AuthResult.server("HTTP " + start.status()) : start.failure();
            LOGGER.warn("[Auth] Browser sign-in could not start: {}", f.code());
            return f;
         }
         String requestId = JsonUtil.str(start.json(), "requestId");
         String code = JsonUtil.str(start.json(), "code");
         long expiresMs = AuthApi.num(start.json(), "expiresIn", 600L) * 1000L;
         long intervalMs = Math.max(1L, AuthApi.num(start.json(), "interval", 2L)) * 1000L;
         long deadline = System.currentTimeMillis() + Math.min(expiresMs, timeout.toMillis());
         String state = token(18);

         LoopbackCallback cb = null;
         try {
            cb = LoopbackCallback.open(state);
            LOGGER.info("[Auth] Loopback callback listening on 127.0.0.1:{}", cb.port());
         } catch (IOException | LinkageError e) {
  // no jdk.httpserver or no free port: polling alone still works
            LOGGER.warn("[Auth] Loopback callback unavailable ({}), using polling only", e.toString());
         }

         try (LoopbackCallback ignored = cb) {
            String url = JsonUtil.str(start.json(), "url");
            if (cb != null) {
               url += (url.contains("?") ? "&" : "?") + "cb=" + cb.port() + "&state=" + URLEncoder.encode(state, StandardCharsets.UTF_8);
            }
            listener.started(code, url, deadline);
            try {
               openUrl.accept(url);
            } catch (RuntimeException e) {
               LOGGER.warn("[Auth] Could not open the browser: {}", e.toString());
            }

            JsonObject body = new JsonObject();
            body.addProperty("requestId", requestId);
            while (true) {
               if (b.cancelled) {
                  LOGGER.info("[Auth] Browser sign-in cancelled");
                  return AuthResult.cancelled();
               }
               long left = deadline - System.currentTimeMillis();
               if (left <= 0) {
                  LOGGER.info("[Auth] Browser sign-in timed out");
                  return AuthResult.timeout();
               }
               long wait = Math.min(intervalMs, left);
               if (cb != null && !cb.hit().isDone()) {
                  try {
                     cb.hit().get(wait, TimeUnit.MILLISECONDS);
                     LOGGER.info("[Auth] Browser callback received");
                  } catch (TimeoutException | ExecutionException | java.util.concurrent.CancellationException ignoredWait) {
  // poll anyway
                  }
               } else {
                  Thread.sleep(wait);
               }

               AuthApi.Response poll;
               try {
                  poll = this.api.post("/auth/poll", body, Duration.ofSeconds(10));
               } catch (IOException e) {
  // network hiccup while the user is in the browser: keep trying until the deadline
                  LOGGER.debug("[Auth] Poll failed: {}", e.toString());
                  continue;
               }
               if (poll.json() == null) {
                  continue;
               }
               if (!poll.ok()) {
                  AuthResult f = poll.failure();
                  LOGGER.info("[Auth] Browser sign-in failed: {}", f.code());
                  return f.kind() == AuthResult.Kind.INVALID_TOKEN ? new AuthResult(AuthResult.Kind.INVALID_TOKEN, f.code(), "授权码已失效，请重新发起网页授权") : f;
               }
               if ("approved".equals(JsonUtil.str(poll.json(), "status"))) {
                  this.signedIn(JsonUtil.str(poll.json(), "token"), JsonUtil.str(poll.json(), "username"));
                  return AuthResult.ok();
               }
            }
         }
      } catch (InterruptedException e) {
         LOGGER.info("[Auth] Browser sign-in cancelled");
         return AuthResult.cancelled();
      } catch (IOException e) {
         if (b.cancelled) {
            return AuthResult.cancelled();
         }
         LOGGER.warn("[Auth] Browser sign-in network error: {}", e.toString());
         return AuthResult.network(e);
      } catch (RuntimeException e) {
         LOGGER.warn("[Auth] Browser sign-in failed", e);
         return AuthResult.server(e.getClass().getSimpleName());
      }
   }

   public void cancelBrowserLogin() {
      BrowserLogin b = this.browser;
      if (b != null) {
         b.cancel();
      }
   }

  // ---------------------------------------------------------------- skip / logout / invalidate

  /** "Skip sign-in" after the user confirmed it: restricted mode for this launch only (nothing is saved). */
   public synchronized void continueAsGuest() {
      if (this.state == AuthState.SIGNED_IN) {
         return;
      }
      this.cancelBrowserLogin();
      LOGGER.info("[Auth] Sign-in skipped, restricted mode (online features disabled)");
      this.setState(AuthState.GUEST);
   }

  /** Signs out here and revokes the token on the site (best effort). */
   public void logout() {
      String old;
      synchronized (this) {
         old = this.token;
         this.token = null;
         this.verified = false;
         this.notice = null;
         this.store.clear();
      }
      LOGGER.info("[Auth] Signed out");
      this.setState(AuthState.SIGNED_OUT);
      if (old != null) {
         JsonObject body = new JsonObject();
         body.addProperty("token", old);
         this.io.execute(() -> {
            try {
               this.api.post("/logout", body, Duration.ofSeconds(10));
            } catch (Exception e) {
               LOGGER.debug("[Auth] Revoke failed: {}", e.toString());
            }
         });
      }
   }

  /** An online service rejected the current token (401/403): forget it and ask for a new sign-in. */
   public void invalidate(String reason) {
      String t = this.token;
      if (t != null) {
         this.invalidate(t, reason);
      }
   }

   void invalidate(String t, String reason) {
      synchronized (this) {
         if (!t.equals(this.token)) {
            return; // already replaced by a newer sign-in
         }
         this.token = null;
         this.verified = false;
         this.notice = reason;
         this.store.clear();
      }
      LOGGER.info("[Auth] Session invalidated: {}", reason);
      this.setState(AuthState.SIGNED_OUT);
   }

   private static String token(int bytes) {
      byte[] b = new byte[bytes];
      RANDOM.nextBytes(b);
      return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
   }
}
