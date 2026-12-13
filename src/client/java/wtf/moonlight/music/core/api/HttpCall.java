// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import java.util.Map;

/**
 * pcClient：额外带上 PC 客户端的设备 cookie（os=pc / appver / deviceId 等）。只用于扫码登录：
 * 网页扫码在手机确认后会被风控拒绝（code 8821），PC 客户端扫码正常；但其余网页接口带上 os=pc 反而会被判 -462。
 */
public record HttpCall(String method, String url, Map<String, String> form, boolean followRedirects, boolean sendCookies, boolean storeCookies, boolean pcClient) {
   public static HttpCall get(String url) {
      return new HttpCall("GET", url, Map.of(), true, true, true, false);
   }

   public static HttpCall post(String url, Map<String, String> form) {
      return new HttpCall("POST", url, Map.copyOf(form), true, true, true, false);
   }

   public HttpCall noRedirects() {
      return new HttpCall(this.method, this.url, this.form, false, this.sendCookies, this.storeCookies, this.pcClient);
   }

   public HttpCall noCookies() {
      return new HttpCall(this.method, this.url, this.form, this.followRedirects, false, false, this.pcClient);
   }

  /** 收到的 Set-Cookie 不写进 CookieJar（refreshToken 要先落盘再换内存）。 */
   public HttpCall noStore() {
      return new HttpCall(this.method, this.url, this.form, this.followRedirects, this.sendCookies, false, this.pcClient);
   }

   public HttpCall asPcClient() {
      return new HttpCall(this.method, this.url, this.form, this.followRedirects, this.sendCookies, this.storeCookies, true);
   }
}
