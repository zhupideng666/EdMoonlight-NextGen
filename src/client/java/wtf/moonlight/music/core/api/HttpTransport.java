// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import java.util.concurrent.CompletableFuture;

public interface HttpTransport {
  /** 网络失败时以 ApiException(NETWORK) 异常完成；HTTP 非 2xx 正常返回，由调用方判断。 */
   CompletableFuture<HttpResult> send(HttpCall call);

   CookieJar cookies();
}
