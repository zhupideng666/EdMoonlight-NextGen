package wtf.moonlight.auth;

/**
 * Outcome of a sign-in step. {@link #message()} is the text shown to the user (Chinese), {@link #code()} the server
 * error code or a local one (network, timeout, cancelled), kept for logs.
 */
public record AuthResult(Kind kind, String code, String message) {
   public enum Kind {
      OK,
  /** wrong e-mail or password */
      INVALID_CREDENTIALS,
  /** the stored token or the browser code was rejected or expired */
      INVALID_TOKEN,
      ACCOUNT_DISABLED,
      EMAIL_NOT_VERIFIED,
      RATE_LIMITED,
  /** site unreachable, DNS, TLS, connection reset */
      NETWORK,
  /** browser sign-in was not approved in time */
      TIMEOUT,
      CANCELLED,
  /** unexpected answer (5xx, not JSON, endpoint missing) */
      SERVER
   }

   public static AuthResult ok() {
      return new AuthResult(Kind.OK, "", "登录成功");
   }

   public boolean isOk() {
      return this.kind == Kind.OK;
   }

  /** The user can simply try again (as opposed to having to fix the account on the website). */
   public boolean retryable() {
      return switch (this.kind) {
         case ACCOUNT_DISABLED, EMAIL_NOT_VERIFIED -> false;
         default -> true;
      };
   }

   public static AuthResult network(Throwable t) {
      return new AuthResult(Kind.NETWORK, "network", "无法连接登录服务器，请检查网络后重试（" + simple(t) + "）");
   }

   public static AuthResult timeout() {
      return new AuthResult(Kind.TIMEOUT, "timeout", "网页授权超时，请重新发起授权");
   }

   public static AuthResult cancelled() {
      return new AuthResult(Kind.CANCELLED, "cancelled", "已取消");
   }

   public static AuthResult server(String detail) {
      return new AuthResult(Kind.SERVER, "server", "登录服务器返回异常，请稍后重试（" + detail + "）");
   }

  /** Maps a server error code ({@code {"ok":false,"error":...}}) to a result. */
   public static AuthResult fromServer(int status, String error) {
      String e = error == null ? "" : error;
      return switch (e) {
         case "invalid_credentials" -> new AuthResult(Kind.INVALID_CREDENTIALS, e, "邮箱或密码错误");
         case "invalid_token", "unauthorized" -> new AuthResult(Kind.INVALID_TOKEN, e, "登录已失效，请重新登录");
         case "account_disabled" -> new AuthResult(Kind.ACCOUNT_DISABLED, e, "账号已被禁用，请联系管理员");
         case "email_not_verified" -> new AuthResult(Kind.EMAIL_NOT_VERIFIED, e, "邮箱尚未验证，请先在网站完成验证");
         case "rate_limited" -> new AuthResult(Kind.RATE_LIMITED, e, "尝试次数过多，请稍等一分钟再试");
         default -> {
            if (status == 401) {
               yield new AuthResult(Kind.INVALID_TOKEN, "unauthorized", "登录已失效，请重新登录");
            }
            yield server(e.isEmpty() ? "HTTP " + status : e);
         }
      };
   }

   private static String simple(Throwable t) {
      Throwable c = t;
      while (c.getCause() != null && c.getCause() != c) {
         c = c.getCause();
      }
      String m = c.getMessage();
      return c.getClass().getSimpleName() + (m == null || m.isBlank() ? "" : ": " + m);
   }
}
