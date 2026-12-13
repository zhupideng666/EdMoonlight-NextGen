// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

public final class ApiException extends RuntimeException {
   public enum Kind {
  /** 连接失败、超时。 */
      NETWORK,
  /** HTTP 非 2xx 或 code != 200（风控、参数被拒）。 */
      BLOCKED,
  /** 拿不到播放地址（会员、下架）。 */
      UNAVAILABLE,
  /** code 301：需要登录或登录已失效。 */
      UNAUTHORIZED,
  /** 响应结构缺字段。 */
      MALFORMED
   }

   private final Kind kind;

   public ApiException(Kind kind, String message) {
      super(message);
      this.kind = kind;
   }

   public ApiException(Kind kind, String message, Throwable cause) {
      super(message, cause);
      this.kind = kind;
   }

   public Kind kind() {
      return this.kind;
   }

   public static Throwable unwrap(Throwable t) {
      Throwable cause = t;
      while ((cause instanceof CompletionException || cause instanceof ExecutionException) && cause.getCause() != null) {
         cause = cause.getCause();
      }

      return cause;
   }
}
