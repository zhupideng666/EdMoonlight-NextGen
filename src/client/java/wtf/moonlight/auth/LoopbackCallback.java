package wtf.moonlight.auth;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One-shot HTTP listener on 127.0.0.1 with a random free port, for the browser sign-in. After the user approves, the
 * authorize page redirects to {@code http://127.0.0.1:<port>/edm-callback?state=<state>}; that only tells the client
 * "poll now". The token itself is still fetched with the secret request id (poll), so a stray request to this port
 * can at most trigger an early poll.
 *
 * {@link #close()} stops the server and its thread and frees the port; it is called on success, timeout, cancel and
 * error alike (try-with-resources in {@link AuthService}).
 */
final class LoopbackCallback implements AutoCloseable {
   static final String PATH = "/edm-callback";

   private final HttpServer server;
   private final ExecutorService executor;
   private final byte[] state;
   private final CompletableFuture<Void> hit = new CompletableFuture<>();

   private LoopbackCallback(HttpServer server, ExecutorService executor, String state) {
      this.server = server;
      this.executor = executor;
      this.state = state.getBytes(StandardCharsets.UTF_8);
   }

   static LoopbackCallback open(String state) throws IOException {
      HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 4);
      ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
         Thread t = new Thread(r, "EdMoonlight-Auth-Callback");
         t.setDaemon(true);
         return t;
      });
      LoopbackCallback cb = new LoopbackCallback(server, executor, state);
      server.createContext(PATH, cb::handle);
      server.setExecutor(executor);
      server.start();
      return cb;
   }

   int port() {
      return this.server.getAddress().getPort();
   }

  /** Completes when the browser came back with the right state. */
   CompletableFuture<Void> hit() {
      return this.hit;
   }

   private void handle(HttpExchange ex) throws IOException {
      try {
         String got = queryParam(ex.getRequestURI().getRawQuery(), "state");
         boolean match = "GET".equals(ex.getRequestMethod()) && got != null
            && MessageDigest.isEqual(this.state, got.getBytes(StandardCharsets.UTF_8));
         String html = match
            ? page("授权完成", "EdMoonlight 已收到授权，可以关闭此页面回到游戏。")
            : page("无效的回调", "这个链接不属于当前的登录请求。");
         byte[] body = html.getBytes(StandardCharsets.UTF_8);
         ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
         ex.getResponseHeaders().set("Cache-Control", "no-store");
         ex.getResponseHeaders().set("Referrer-Policy", "no-referrer");
         ex.sendResponseHeaders(match ? 200 : 400, body.length);
         try (OutputStream os = ex.getResponseBody()) {
            os.write(body);
         }
         if (match) {
            this.hit.complete(null);
         }
      } finally {
         ex.close();
      }
   }

   static String queryParam(String rawQuery, String name) {
      if (rawQuery == null) {
         return null;
      }
      for (String part : rawQuery.split("&")) {
         int eq = part.indexOf('=');
         if (eq > 0 && part.substring(0, eq).equals(name)) {
            return URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8);
         }
      }
      return null;
   }

   private static String page(String title, String text) {
      return "<!doctype html><meta charset=utf-8><title>" + title + "</title>"
         + "<body style=\"background:#0b1020;color:#e6e8f0;font:16px system-ui,'Microsoft YaHei UI',sans-serif;"
         + "display:grid;place-items:center;height:100vh;margin:0\"><div style=\"text-align:center\"><h2>" + title
         + "</h2><p style=\"opacity:.7\">" + text + "</p></div>";
   }

   @Override
   public void close() {
      this.server.stop(0);
      this.executor.shutdownNow();
      this.hit.cancel(false);
   }
}
