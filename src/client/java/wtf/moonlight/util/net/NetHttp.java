package wtf.moonlight.util.net;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * 小请求（云配置、网站登录、IRC 授权）用的 HTTP 传输。
 *
 * <p>JDK 的 HttpClient 有两个毛病：不读 Windows 系统代理；直连时只连 DNS 给的第一个地址，连不上也不换。
 * edmoonlight.* 在 Cloudflare 后面，国内常有一个 IP 不通（2026-12-11 实测 104.21.38.176 必超时，
 * 172.67.137.27 和 IPv6 正常），于是请求全部 8 秒后超时。</p>
 *
 * <ul>
 *   <li>有系统代理（-Dhttps.proxyHost、Windows 系统代理、HTTPS_PROXY 环境变量）：交给 HttpClient 走代理；
 *       代理本身连不上时退回直连。</li>
 *   <li>直连：把解析出的所有地址错开 250 ms 并发连接并完成 TLS 握手（Happy Eyeballs），用第一个成功的，
 *       记住它下次优先。请求本身是 HTTP/1.1 + Connection: close，证书按主机名校验。</li>
 * </ul>
 */
public final class NetHttp {
   private static final Logger LOGGER = LogManager.getLogger("EdMoonlight/Net");
   private static final long STAGGER_MS = 250L;
   private static final int MAX_BODY = 16 * 1024 * 1024;
   private static final long PROXY_TTL_MS = 30_000L;
   private static final Map<String, InetAddress> PREFERRED = new ConcurrentHashMap<>();
   private static final Map<InetSocketAddress, HttpClient> PROXY_CLIENTS = new ConcurrentHashMap<>();
   private static volatile WinProxy winProxy;
   private static volatile long winProxyAt;

   private NetHttp() {
   }

   /** 响应。头名不区分大小写。 */
   public record Response(int status, Map<String, List<String>> headers, byte[] body) {
      public Optional<String> header(String name) {
         List<String> v = this.headers.get(name);
         return v == null || v.isEmpty() ? Optional.empty() : Optional.of(v.get(0));
      }

      public String text() {
         return new String(this.body, StandardCharsets.UTF_8);
      }
   }

   /** 异步版本：在虚拟线程上跑 {@link #send}。 */
   public static CompletableFuture<Response> sendAsync(String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout) {
      CompletableFuture<Response> f = new CompletableFuture<>();
      Thread.ofVirtual().name("EdMoonlight-Http").start(() -> {
         try {
            f.complete(send(method, uri, headers, body, timeout));
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            f.completeExceptionally(e);
         } catch (Throwable t) {
            f.completeExceptionally(t);
         }
      });
      return f;
   }

   /**
    * 发一个请求。body 为 null 表示没有请求体。连接失败抛 {@link ConnectException}，超时抛 {@link HttpTimeoutException}。
    */
   public static Response send(String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout) throws IOException, InterruptedException {
      String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
      if (!scheme.equals("https") && !scheme.equals("http") || uri.getHost() == null) {
         throw new IllegalArgumentException("unsupported URI: " + uri);
      }

      InetSocketAddress proxy = proxyFor(uri);
      if (proxy != null) {
         try {
            return viaProxy(proxy, method, uri, headers, body, timeout);
         } catch (ConnectException | HttpConnectTimeoutException e) {
            // 代理开关没关但代理程序已退出：退回直连
            LOGGER.info("[Net] proxy {} unreachable ({}), trying direct", proxy, e.toString());
         }
      }

      return direct(method, uri, headers, body, timeout);
   }

   // ---------------------------------------------------------------- 代理

   /** 给 HttpClient.Builder.proxy(...) 用（IRC WebSocket）：按系统代理选，没有就直连。 */
   public static ProxySelector proxySelector() {
      return new ProxySelector() {
         @Override
         public List<Proxy> select(URI uri) {
            InetSocketAddress p = proxyFor(uri);
            return List.of(p == null ? Proxy.NO_PROXY : new Proxy(Proxy.Type.HTTP, p));
         }

         @Override
         public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
         }
      };
   }

   /** 这个地址应该走的 HTTP 代理；直连返回 null。 */
   public static InetSocketAddress proxyFor(URI uri) {
      String host = uri.getHost();
      if (host == null || isLoopback(host)) {
         return null;
      }

      // 1. JVM 参数（-Dhttps.proxyHost 等）和启动时就开了 java.net.useSystemProxies 的情况
      try {
         for (Proxy p : ProxySelector.getDefault().select(uri)) {
            if (p.type() == Proxy.Type.HTTP && p.address() instanceof InetSocketAddress a) {
               return a;
            }
         }
      } catch (RuntimeException ignored) {
      }

      // 2. Windows 系统代理（Clash / v2rayN 的“系统代理”开关写的就是这里）
      WinProxy w = windowsProxy();
      if (w != null && w.server != null && !w.bypass(host)) {
         return w.server;
      }

      // 3. 环境变量
      boolean https = "https".equalsIgnoreCase(uri.getScheme());
      String env = firstEnv(https ? new String[]{"HTTPS_PROXY", "https_proxy", "ALL_PROXY", "all_proxy"} : new String[]{"HTTP_PROXY", "http_proxy", "ALL_PROXY", "all_proxy"});
      if (env != null && !noProxy(host)) {
         return parseHostPort(env);
      }

      return null;
   }

   private static HttpClient proxyClient(InetSocketAddress proxy) {
      return PROXY_CLIENTS.computeIfAbsent(proxy, p -> HttpClient.newBuilder()
         .proxy(ProxySelector.of(p))
         .connectTimeout(Duration.ofSeconds(5))
         .followRedirects(HttpClient.Redirect.NEVER)
         .build());
   }

   private static Response viaProxy(InetSocketAddress proxy, String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout) throws IOException, InterruptedException {
      HttpRequest.Builder b = HttpRequest.newBuilder(uri).timeout(timeout);
      if (headers != null) {
         headers.forEach(b::header);
      }

      b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
      HttpResponse<byte[]> r = proxyClient(proxy).send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
      Map<String, List<String>> h = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      h.putAll(r.headers().map());
      return new Response(r.statusCode(), Collections.unmodifiableMap(h), r.body() == null ? new byte[0] : r.body());
   }

   private static boolean isLoopback(String host) {
      String h = host.toLowerCase(Locale.ROOT);
      return h.equals("localhost") || h.startsWith("127.") || h.equals("[::1]") || h.equals("::1");
   }

   private static String firstEnv(String... names) {
      for (String n : names) {
         String v = System.getenv(n);
         if (v != null && !v.isBlank()) {
            return v.trim();
         }
      }

      return null;
   }

   private static boolean noProxy(String host) {
      String v = firstEnv("NO_PROXY", "no_proxy");
      if (v == null) {
         return false;
      }

      String h = host.toLowerCase(Locale.ROOT);
      for (String part : v.split(",")) {
         String p = part.trim().toLowerCase(Locale.ROOT);
         if (p.equals("*") || !p.isEmpty() && (h.equals(p) || h.endsWith(p.startsWith(".") ? p : "." + p))) {
            return true;
         }
      }

      return false;
   }

   /** "http://127.0.0.1:7897"、"127.0.0.1:7897" 都接受；只认 http 代理。 */
   static InetSocketAddress parseHostPort(String s) {
      String v = s.trim();
      int scheme = v.indexOf("://");
      if (scheme >= 0) {
         if (!v.substring(0, scheme).equalsIgnoreCase("http")) {
            return null;
         }

         v = v.substring(scheme + 3);
      }

      int slash = v.indexOf('/');
      if (slash >= 0) {
         v = v.substring(0, slash);
      }

      int at = v.lastIndexOf('@');
      if (at >= 0) {
         return null; // 带账号密码的代理不支持
      }

      int colon = v.lastIndexOf(':');
      if (colon <= 0) {
         return null;
      }

      try {
         int port = Integer.parseInt(v.substring(colon + 1));
         String host = v.substring(0, colon);
         if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
         }

         if (port <= 0 || port >= 65536) {
            return null;
         }

         InetSocketAddress a = new InetSocketAddress(host, port);
         return a.isUnresolved() ? null : a;
      } catch (NumberFormatException e) {
         return null;
      }
   }

   /** Windows 的 Internet Settings：ProxyEnable / ProxyServer / ProxyOverride。server 为 null 表示没开。 */
   record WinProxy(InetSocketAddress server, List<String> override) {
      boolean bypass(String host) {
         String h = host.toLowerCase(Locale.ROOT);
         for (String o : this.override) {
            if (o.equals("<local>") ? h.indexOf('.') < 0 : glob(o, h)) {
               return true;
            }
         }

         return false;
      }

      private static boolean glob(String pattern, String host) {
         StringBuilder re = new StringBuilder();
         for (char c : pattern.toCharArray()) {
            re.append(c == '*' ? ".*" : Pattern.quote(String.valueOf(c)));
         }

         return host.matches(re.toString());
      }
   }

   private static final Pattern REG_LINE = Pattern.compile("^\\s+(\\S+)\\s+REG_\\w+\\s+(.*?)\\s*$");

   /** 读注册表（reg.exe，30 秒缓存，用户开关代理后很快生效）。非 Windows 返回 null。 */
   private static WinProxy windowsProxy() {
      if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
         return null;
      }

      long now = System.currentTimeMillis();
      if (now - winProxyAt < PROXY_TTL_MS) {
         return winProxy;
      }

      WinProxy result = null;
      try {
         Process p = new ProcessBuilder("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings")
            .redirectErrorStream(true)
            .start();
         byte[] out = p.getInputStream().readNBytes(64 * 1024);
         if (!p.waitFor(3, TimeUnit.SECONDS)) {
            p.destroyForcibly();
         }

         result = parseWinProxy(new String(out, StandardCharsets.ISO_8859_1));
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      } catch (IOException | RuntimeException e) {
         LOGGER.debug("[Net] reading the Windows proxy failed: {}", e.toString());
      }

      winProxy = result;
      winProxyAt = now;
      return result;
   }

   static WinProxy parseWinProxy(String regOutput) {
      String enable = null;
      String server = null;
      String override = "";
      for (String line : regOutput.split("\r?\n")) {
         Matcher m = REG_LINE.matcher(line);
         if (!m.matches()) {
            continue;
         }

         switch (m.group(1)) {
            case "ProxyEnable" -> enable = m.group(2);
            case "ProxyServer" -> server = m.group(2);
            case "ProxyOverride" -> override = m.group(2);
            default -> {
            }
         }
      }

      if (enable == null || !(enable.equalsIgnoreCase("0x1") || enable.equals("1")) || server == null || server.isBlank()) {
         return new WinProxy(null, List.of());
      }

      // "127.0.0.1:7897" 或 "http=a:1;https=b:2;socks=c:3"
      String pick = null;
      if (server.contains("=")) {
         String http = null;
         for (String part : server.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
               String k = part.substring(0, eq).trim().toLowerCase(Locale.ROOT);
               if (k.equals("https")) {
                  pick = part.substring(eq + 1);
               } else if (k.equals("http")) {
                  http = part.substring(eq + 1);
               }
            }
         }

         if (pick == null) {
            pick = http;
         }
      } else {
         pick = server;
      }

      InetSocketAddress addr = pick == null ? null : parseHostPort(pick);
      List<String> list = new ArrayList<>();
      for (String o : override.split(";")) {
         if (!o.isBlank()) {
            list.add(o.trim().toLowerCase(Locale.ROOT));
         }
      }

      return new WinProxy(addr, List.copyOf(list));
   }

   // ---------------------------------------------------------------- 直连

   private static Response direct(String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout) throws IOException, InterruptedException {
      boolean tls = uri.getScheme().equalsIgnoreCase("https");
      String host = uri.getHost();
      if (host.startsWith("[") && host.endsWith("]")) {
         host = host.substring(1, host.length() - 1);
      }

      int port = uri.getPort() > 0 ? uri.getPort() : tls ? 443 : 80;
      long deadline = System.nanoTime() + timeout.toNanos();
      int timeoutMs = (int)Math.max(1L, Math.min(Integer.MAX_VALUE, timeout.toMillis()));
      try (Socket s = connect(host, port, tls, Math.min(timeoutMs, 10_000))) {
         s.setSoTimeout(remainingMs(deadline));
         OutputStream out = s.getOutputStream();
         out.write(requestHead(method, uri, host, port, tls, headers, body).getBytes(StandardCharsets.UTF_8));
         if (body != null) {
            out.write(body);
         }

         out.flush();
         return readResponse(new BufferedInputStream(s.getInputStream()), method, s, deadline);
      } catch (SocketTimeoutException e) {
         throw new HttpTimeoutException("request timed out");
      }
   }

   private static int remainingMs(long deadline) throws HttpTimeoutException {
      long left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
      if (left <= 0L) {
         throw new HttpTimeoutException("request timed out");
      }

      return (int)Math.min(Integer.MAX_VALUE, left);
   }

   private static String requestHead(String method, URI uri, String host, int port, boolean tls, Map<String, String> headers, byte[] body) {
      String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
      if (uri.getRawQuery() != null) {
         path += "?" + uri.getRawQuery();
      }

      boolean defaultPort = port == (tls ? 443 : 80);
      String hostHeader = (host.indexOf(':') >= 0 ? "[" + host + "]" : host) + (defaultPort ? "" : ":" + port);
      StringBuilder sb = new StringBuilder();
      sb.append(method).append(' ').append(path).append(" HTTP/1.1\r\n");
      sb.append("Host: ").append(hostHeader).append("\r\n");
      sb.append("Connection: close\r\n");
      sb.append("Accept-Encoding: identity\r\n");
      if (headers != null) {
         for (Map.Entry<String, String> h : headers.entrySet()) {
            String k = h.getKey();
            if (k.equalsIgnoreCase("Host") || k.equalsIgnoreCase("Connection") || k.equalsIgnoreCase("Content-Length")
               || k.equalsIgnoreCase("Accept-Encoding") || k.equalsIgnoreCase("Transfer-Encoding")) {
               continue;
            }

            String v = h.getValue();
            if (k.indexOf('\r') >= 0 || k.indexOf('\n') >= 0 || v.indexOf('\r') >= 0 || v.indexOf('\n') >= 0) {
               throw new IllegalArgumentException("header contains a line break: " + k);
            }

            sb.append(k).append(": ").append(v).append("\r\n");
         }
      }

      if (body != null) {
         sb.append("Content-Length: ").append(body.length).append("\r\n");
      } else if (method.equals("POST") || method.equals("PUT")) {
         sb.append("Content-Length: 0\r\n");
      }

      return sb.append("\r\n").toString();
   }

   private static Response readResponse(InputStream in, String method, Socket s, long deadline) throws IOException {
      while (true) {
         String status = readLine(in);
         String[] parts = status.split(" ", 3);
         if (parts.length < 2 || !parts[0].startsWith("HTTP/1.")) {
            throw new IOException("bad status line: " + status);
         }

         int code;
         try {
            code = Integer.parseInt(parts[1]);
         } catch (NumberFormatException e) {
            throw new IOException("bad status line: " + status);
         }

         Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
         String line;
         while (!(line = readLine(in)).isEmpty()) {
            int colon = line.indexOf(':');
            if (colon > 0) {
               headers.computeIfAbsent(line.substring(0, colon).trim(), k -> new ArrayList<>()).add(line.substring(colon + 1).trim());
            }
         }

         if (code >= 100 && code < 200) {
            continue; // 100 Continue 等
         }

         s.setSoTimeout(remainingMs(deadline));
         byte[] body;
         if (method.equals("HEAD") || code == 204 || code == 304) {
            body = new byte[0];
         } else if (headers.getOrDefault("Transfer-Encoding", List.of()).stream().anyMatch(v -> v.toLowerCase(Locale.ROOT).contains("chunked"))) {
            body = readChunked(in);
         } else if (headers.containsKey("Content-Length")) {
            long len;
            try {
               len = Long.parseLong(headers.get("Content-Length").get(0));
            } catch (NumberFormatException e) {
               throw new IOException("bad Content-Length");
            }

            if (len < 0 || len > MAX_BODY) {
               throw new IOException("response too large: " + len);
            }

            body = in.readNBytes((int)len);
            if (body.length != len) {
               throw new IOException("connection closed mid-body");
            }
         } else {
            body = readLimited(in, MAX_BODY);
         }

         Map<String, List<String>> frozen = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
         headers.forEach((k, v) -> frozen.put(k, List.copyOf(v)));
         return new Response(code, Collections.unmodifiableMap(frozen), body);
      }
   }

   private static byte[] readChunked(InputStream in) throws IOException {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      while (true) {
         String sizeLine = readLine(in);
         int semi = sizeLine.indexOf(';');
         int size;
         try {
            size = Integer.parseInt((semi >= 0 ? sizeLine.substring(0, semi) : sizeLine).trim(), 16);
         } catch (NumberFormatException e) {
            throw new IOException("bad chunk size: " + sizeLine);
         }

         if (size < 0 || out.size() + (long)size > MAX_BODY) {
            throw new IOException("response too large");
         }

         if (size == 0) {
            while (!readLine(in).isEmpty()) {
               // trailers
            }

            return out.toByteArray();
         }

         byte[] chunk = in.readNBytes(size);
         if (chunk.length != size) {
            throw new IOException("connection closed mid-chunk");
         }

         out.write(chunk);
         readLine(in);
      }
   }

   private static byte[] readLimited(InputStream in, int max) throws IOException {
      byte[] b = in.readNBytes(max + 1);
      if (b.length > max) {
         throw new IOException("response too large");
      }

      return b;
   }

   private static String readLine(InputStream in) throws IOException {
      StringBuilder sb = new StringBuilder();
      while (true) {
         int c = in.read();
         if (c < 0) {
            if (sb.isEmpty()) {
               throw new IOException("connection closed");
            }

            break;
         }

         if (c == '\n') {
            break;
         }

         if (c != '\r') {
            if (sb.length() >= 16 * 1024) {
               throw new IOException("header line too long");
            }

            sb.append((char)c);
         }
      }

      return sb.toString();
   }

   /**
    * Happy Eyeballs：上次成功的地址排第一，其余 IPv4/IPv6 交替；每 250 ms（或前一个失败时立刻）多开一个，
    * 每个连接都做完 TLS 握手才算成功（防止 TCP 通但 TLS 被掐的地址胜出）。
    */
   static Socket connect(String host, int port, boolean tls, int timeoutMs) throws IOException, InterruptedException {
      InetAddress[] resolved;
      try {
         resolved = InetAddress.getAllByName(host);
      } catch (UnknownHostException e) {
         throw new ConnectException("unknown host " + host);
      }

      List<InetAddress> order = order(host, resolved);
      int n = order.size();
      CompletableFuture<Socket> winner = new CompletableFuture<>();
      Object lock = new Object();
      int[] failed = {0};
      long start = System.nanoTime();
      List<String> errors = Collections.synchronizedList(new ArrayList<>());
      for (int i = 0; i < n; i++) {
         int idx = i;
         InetAddress addr = order.get(i);
         Thread.ofVirtual().name("EdMoonlight-Connect").start(() -> {
            try {
               synchronized (lock) {
                  while (!winner.isDone() && failed[0] < idx) {
                     long wait = idx * STAGGER_MS - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                     if (wait <= 0L) {
                        break;
                     }

                     lock.wait(wait);
                  }
               }

               if (winner.isDone()) {
                  return;
               }

               Socket s = open(addr, host, port, tls, timeoutMs);
               if (winner.complete(s)) {
                  PREFERRED.put(host, addr);
               } else {
                  closeQuietly(s);
               }
            } catch (InterruptedException e) {
               Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException e) {
               errors.add(addr.getHostAddress() + ": " + e);
               if (addr.equals(PREFERRED.get(host))) {
                  PREFERRED.remove(host, addr);
               }

               synchronized (lock) {
                  failed[0]++;
                  lock.notifyAll();
                  if (failed[0] >= n) {
                     winner.completeExceptionally(new ConnectException("could not connect to " + host + " " + errors));
                  }
               }
            }
         });
      }

      try {
         Socket s = winner.get(timeoutMs + n * STAGGER_MS, TimeUnit.MILLISECONDS);
         if (failed[0] > 0) {
            LOGGER.info("[Net] {} reached via {} after {} failed address(es): {}", host, s.getInetAddress().getHostAddress(), failed[0], errors);
         }

         return s;
      } catch (TimeoutException e) {
         winner.completeExceptionally(e);
         throw new HttpConnectTimeoutException("connect to " + host + " timed out " + errors);
      } catch (ExecutionException e) {
         throw e.getCause() instanceof IOException io ? io : new ConnectException(String.valueOf(e.getCause()));
      } finally {
         synchronized (lock) {
            lock.notifyAll();
         }
      }
   }

   private static List<InetAddress> order(String host, InetAddress[] resolved) {
      List<InetAddress> v4 = new ArrayList<>();
      List<InetAddress> v6 = new ArrayList<>();
      for (InetAddress a : resolved) {
         (a.getAddress().length == 4 ? v4 : v6).add(a);
      }

      List<InetAddress> out = new ArrayList<>();
      for (int i = 0; i < Math.max(v4.size(), v6.size()); i++) {
         if (i < v4.size()) {
            out.add(v4.get(i));
         }

         if (i < v6.size()) {
            out.add(v6.get(i));
         }
      }

      InetAddress pref = PREFERRED.get(host);
      if (pref != null && out.remove(pref)) {
         out.add(0, pref);
      }

      return out;
   }

   private static Socket open(InetAddress addr, String host, int port, boolean tls, int timeoutMs) throws IOException {
      Socket raw = new Socket();
      try {
         raw.connect(new InetSocketAddress(addr, port), timeoutMs);
         if (!tls) {
            return raw;
         }

         raw.setSoTimeout(timeoutMs);
         SSLSocket ssl;
         try {
            ssl = (SSLSocket)SSLContext.getDefault().getSocketFactory().createSocket(raw, host, port, true);
         } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
         }

         SSLParameters p = ssl.getSSLParameters();
         p.setEndpointIdentificationAlgorithm("HTTPS");
         if (!host.matches("[0-9.]+") && host.indexOf(':') < 0) {
            p.setServerNames(List.of(new SNIHostName(host)));
         }
         p.setApplicationProtocols(new String[]{"http/1.1"});
         ssl.setSSLParameters(p);
         ssl.startHandshake();
         return ssl;
      } catch (IOException | RuntimeException e) {
         closeQuietly(raw);
         throw e;
      }
   }

   private static void closeQuietly(Socket s) {
      try {
         s.close();
      } catch (IOException ignored) {
      }
   }
}
