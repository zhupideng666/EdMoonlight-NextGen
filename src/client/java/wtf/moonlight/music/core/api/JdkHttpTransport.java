// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

public final class JdkHttpTransport implements HttpTransport {
   public static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
   private final CookieJar jar = new CookieJar();
  /** 匿名设备 cookie（见 DeviceCookies）；账号 cookie 同名时以账号 / 服务端下发的为准。 */
   private final Map<String, String> device;
   private final HttpClient follow;
   private final HttpClient noFollow;

   public JdkHttpTransport(Executor executor) {
      this(executor, DeviceCookies.generate());
   }

   public JdkHttpTransport(Executor executor, Map<String, String> device) {
      this.device = Map.copyOf(device);
      this.follow = HttpClient.newBuilder().executor(executor).connectTimeout(Duration.ofSeconds(8L)).followRedirects(HttpClient.Redirect.NORMAL).build();
      this.noFollow = HttpClient.newBuilder().executor(executor).connectTimeout(Duration.ofSeconds(8L)).followRedirects(HttpClient.Redirect.NEVER).build();
   }

   @Override
   public CookieJar cookies() {
      return this.jar;
   }

   @Override
   public CompletableFuture<HttpResult> send(HttpCall call) {
      HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(call.url()))
         .timeout(Duration.ofSeconds(12L))
         .header("User-Agent", UA)
         .header("Referer", "https://music.163.com/");
      if (call.sendCookies()) {
         builder.header("Cookie", this.cookieHeader(call.pcClient()));
      }

      if ("POST".equals(call.method())) {
         builder.header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(formEncode(call.form())));
      } else {
         builder.GET();
      }

      HttpClient client = call.followRedirects() ? this.follow : this.noFollow;
      return client.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).handle((response, error) -> {
         if (error != null) {
            Throwable cause = ApiException.unwrap(error);
            throw new ApiException(ApiException.Kind.NETWORK, cause.getClass().getSimpleName() + ": " + cause.getMessage(), cause);
         }

         if (call.storeCookies()) {
            this.jar.apply(CookieJar.parseSetCookies(response.headers().allValues("set-cookie")));
         }

         return new HttpResult(response.statusCode(), response.body(), response.headers().map());
      });
   }

  /** 设备 cookie + CookieJar（后者覆盖前者），按名排序。 */
   String cookieHeader() {
      return this.cookieHeader(false);
   }

   String cookieHeader(boolean pcClient) {
      Map<String, String> merged = new TreeMap<>(this.device);
      if (pcClient) {
         merged.putAll(DeviceCookies.pcClient(this.device));
      }

      merged.putAll(this.jar.snapshot());
      return merged.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("; "));
   }

   static String formEncode(Map<String, String> form) {
      return form.entrySet().stream()
         .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
         .collect(Collectors.joining("&"));
   }
}
