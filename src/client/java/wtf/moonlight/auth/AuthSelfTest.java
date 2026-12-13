package wtf.moonlight.auth;

import wtf.moonlight.util.JsonUtil;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Offline check of the sign-in core against a fake site on 127.0.0.1 (no Minecraft needed):
 * {@code java -cp <client classes + classpath> wtf.moonlight.auth.AuthSelfTest}. Exits 1 on the first failure.
 */
public final class AuthSelfTest {
   private static final AtomicBoolean APPROVE = new AtomicBoolean();
   private static final AtomicBoolean DOWN = new AtomicBoolean();
   private static int checks;

   public static void main(String[] args) throws Exception {
      HttpServer site = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 8);
      site.createContext("/api/irc/", ex -> {
         String path = ex.getRequestURI().getPath().substring("/api/irc".length());
         JsonObject in = JsonParser.parseString(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
         int status = 200;
         JsonObject out = new JsonObject();
         if (DOWN.get()) {
            status = 502;
         } else {
            switch (path) {
               case "/auth/password" -> {
                  if ("pw-ok".equals(JsonUtil.str(in, "password"))) {
                     out.addProperty("ok", true);
                     out.addProperty("token", "tok-pw");
                     out.addProperty("username", "Tester");
                  } else {
                     status = 401;
                     out.addProperty("ok", false);
                     out.addProperty("error", "invalid_credentials");
                  }
               }
               case "/auth/start" -> {
                  out.addProperty("ok", true);
                  out.addProperty("requestId", "req");
                  out.addProperty("code", "ABCD-EFGH");
                  out.addProperty("url", "http://127.0.0.1/authorize/?code=ABCD-EFGH");
                  out.addProperty("expiresIn", 600);
                  out.addProperty("interval", 30); // long: approval must arrive through the loopback callback
               }
               case "/auth/poll" -> {
                  out.addProperty("ok", true);
                  if (APPROVE.get()) {
                     out.addProperty("status", "approved");
                     out.addProperty("token", "tok-web");
                     out.addProperty("username", "WebUser");
                  } else {
                     out.addProperty("status", "pending");
                  }
               }
               case "/verify" -> {
                  if (JsonUtil.str(in, "token").startsWith("tok-")) {
                     out.addProperty("ok", true);
                     out.addProperty("username", "Verified");
                  } else {
                     status = 401;
                     out.addProperty("ok", false);
                     out.addProperty("error", "unauthorized");
                  }
               }
               case "/logout" -> out.addProperty("ok", true);
               default -> status = 404;
            }
         }
         byte[] body = out.toString().getBytes(StandardCharsets.UTF_8);
         ex.sendResponseHeaders(status, body.length);
         try (OutputStream os = ex.getResponseBody()) {
            os.write(body);
         }
      });
      site.start();
      String base = "http://127.0.0.1:" + site.getAddress().getPort() + "/api/irc";
      Path dir = Files.createTempDirectory("edm-auth-test");
      try {
         run(dir, base);
         System.out.println("AuthSelfTest: all " + checks + " checks passed");
      } finally {
         site.stop(0);
      }
      System.exit(0);
   }

   private static void run(Path dir, String base) throws Exception {
      AuthService a = new AuthService(dir, base, "test");
      check(a.verifyStored(Duration.ofSeconds(3)).get().kind() == AuthResult.Kind.INVALID_TOKEN, "no session -> needs sign-in");
      check(a.state() == AuthState.SIGNED_OUT, "state SIGNED_OUT");

  // skip -> restricted
      a.continueAsGuest();
      check(a.isGuest() && a.token() == null, "guest has no token");

  // wrong password, then right one: restriction lifted at once
      AuthResult bad = a.loginPassword("t@x.y", "nope".toCharArray()).get(5, TimeUnit.SECONDS);
      check(bad.kind() == AuthResult.Kind.INVALID_CREDENTIALS && bad.message().contains("密码"), "wrong password message: " + bad.message());
      char[] pw = "pw-ok".toCharArray();
      check(a.loginPassword("t@x.y", pw).get(5, TimeUnit.SECONDS).isOk(), "password sign-in");
      check(new String(pw).equals("\0\0\0\0\0"), "password array wiped");
      check(a.isSignedIn() && "tok-pw".equals(a.token()), "signed in after guest");

  // stored encrypted, not plaintext
      String stored = Files.readString(dir.resolve("auth/session.dat"));
      check(!stored.contains("tok-pw"), "token not stored in plain text");
      AuthService b = new AuthService(dir, base, "test");
      check(b.verifyStored(Duration.ofSeconds(3)).get().isOk() && "Verified".equals(b.username()), "stored session verified on restart");

  // site down at startup: keep the session, unverified
      DOWN.set(true);
      AuthService c = new AuthService(dir, base, "test");
      check(c.verifyStored(Duration.ofSeconds(3)).get().isOk() && c.isSignedIn() && !c.isVerified(), "offline start keeps session");
      AuthResult net = c.loginPassword("t@x.y", "pw-ok".toCharArray()).get(5, TimeUnit.SECONDS);
      check(net.kind() == AuthResult.Kind.SERVER || net.kind() == AuthResult.Kind.NETWORK, "server error reported: " + net.kind());
      DOWN.set(false);

  // invalidation by an online service
      c.invalidate("登录已失效");
      check(c.state() == AuthState.SIGNED_OUT && !Files.exists(dir.resolve("auth/session.dat")), "invalidate clears token");

  // browser: approval through the loopback callback (poll interval is 30 s, so only the callback can be this fast)
      AuthService d = new AuthService(dir, base, "test");
      AtomicReference<String> url = new AtomicReference<>();
      APPROVE.set(false);
      BrowserLogin web = d.loginBrowser(u -> { }, (code, u, dl) -> url.set(u), Duration.ofSeconds(20));
      waitFor(() -> url.get() != null, 5000);
      URI cb = callbackOf(url.get());
      int port = cb.getPort();
      check(get("http://127.0.0.1:" + port + "/edm-callback?state=wrong") == 400, "wrong state rejected");
      APPROVE.set(true);
      long t0 = System.nanoTime();
      check(get(cb.toString()) == 200, "callback accepted");
      AuthResult wr = web.result().get(8, TimeUnit.SECONDS);
      check(wr.isOk() && "tok-web".equals(d.token()), "browser sign-in: " + wr.message());
      check((System.nanoTime() - t0) / 1_000_000L < 3000L, "callback triggered an immediate poll");
      waitFor(() -> portFree(port), 3000);
      check(portFree(port), "callback port released after success");

  // browser: cancel releases the port
      APPROVE.set(false);
      url.set(null);
      BrowserLogin cancel = d.loginBrowser(u -> { }, (code, u, dl) -> url.set(u), Duration.ofSeconds(20));
      waitFor(() -> url.get() != null, 5000);
      int p2 = callbackOf(url.get()).getPort();
      cancel.cancel();
      check(cancel.result().get(5, TimeUnit.SECONDS).kind() == AuthResult.Kind.CANCELLED, "cancel -> CANCELLED");
      waitFor(() -> portFree(p2), 3000);
      check(portFree(p2), "callback port released after cancel");

  // browser: timeout
      url.set(null);
      BrowserLogin slow = d.loginBrowser(u -> { }, (code, u, dl) -> url.set(u), Duration.ofSeconds(2));
      AuthResult to = slow.result().get(10, TimeUnit.SECONDS);
      check(to.kind() == AuthResult.Kind.TIMEOUT && to.message().contains("超时"), "timeout: " + to.kind());
      int p3 = callbackOf(url.get()).getPort();
      check(portFree(p3), "callback port released after timeout");

  // logout
      d.logout();
      check(d.state() == AuthState.SIGNED_OUT && d.token() == null, "logout");
   }

   private static URI callbackOf(String authorizeUrl) {
      String q = URI.create(authorizeUrl).getRawQuery();
      return URI.create("http://127.0.0.1:" + LoopbackCallback.queryParam(q, "cb") + LoopbackCallback.PATH + "?state=" + LoopbackCallback.queryParam(q, "state"));
   }

   private static int get(String url) throws Exception {
      HttpURLConnection c = (HttpURLConnection)URI.create(url).toURL().openConnection();
      c.setConnectTimeout(2000);
      c.setReadTimeout(2000);
      int code = c.getResponseCode();
      c.disconnect();
      return code;
   }

   private static boolean portFree(int port) {
      try (ServerSocket s = new ServerSocket(port, 1, java.net.InetAddress.getLoopbackAddress())) {
         return true;
      } catch (Exception e) {
         return false;
      }
   }

   private static void waitFor(java.util.function.BooleanSupplier c, long ms) throws InterruptedException {
      long end = System.currentTimeMillis() + ms;
      while (!c.getAsBoolean() && System.currentTimeMillis() < end) {
         Thread.sleep(50);
      }
   }

   private static void check(boolean ok, String what) {
      checks++;
      if (!ok) {
         System.out.println("FAIL: " + what);
         System.exit(1);
      }
      System.out.println("ok   " + what);
   }
}
