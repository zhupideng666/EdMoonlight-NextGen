package wtf.moonlight.auth;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import static wtf.moonlight.util.JsonUtil.str;

/**
 * The signed-in website account as {@code GET /api/irc/account} returns it (server: client_account.py). Display
 * only: it grants nothing, the license check stays with the server. Times are UTC instants, null when absent.
 */
public record AccountProfile(
   String id,
   String username,
   String emailMasked,
   boolean emailVerified,
  /** https URL of the profile picture (Google sign-in), empty when the account has none. */
   String avatar,
   String provider,
   Instant createdAt,
   long points,
   Subscription subscription,
   boolean hwidBound,
   String hwidId,
   Instant hwidBoundAt,
   Instant tokenExpiresAt
) {
   private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT).withZone(ZoneId.systemDefault());

  /** {@code status}: active / expired / none. */
   public record Subscription(String status, String plan, boolean lifetime, Instant startedAt, Instant expiresAt) {
      public boolean active() {
         return "active".equals(this.status);
      }

      public boolean expired() {
         return "expired".equals(this.status);
      }

  /** Whole days left (rounded up), or -1 for lifetime / no expiry. */
      public long daysLeft(Instant now) {
         if (this.lifetime || this.expiresAt == null) {
            return -1L;
         }
         long secs = Duration.between(now, this.expiresAt).getSeconds();
         return secs <= 0L ? 0L : (secs + 86399L) / 86400L;
      }

      public String planName() {
         if (this.lifetime) {
            return "终身";
         }
         if (this.plan == null || this.plan.isEmpty()) {
            return "订阅";
         }
         return switch (this.plan.toLowerCase(Locale.ROOT)) {
            case "daily", "day" -> "日卡";
            case "weekly", "week" -> "周卡";
            case "monthly", "month" -> "月卡";
            case "quarterly", "quarter" -> "季卡";
            case "yearly", "annual", "year" -> "年卡";
            case "lifetime" -> "终身";
            default -> this.plan;
         };
      }

  /**
  * Share of the paid period still left, for the subscription ring: 1 for lifetime, 0 once expired or without a
  * subscription. Without a start date the ring counts down over the last 30 days.
  */
      public float remainingFraction(Instant now) {
         if (!this.active()) {
            return 0.0F;
         }
         if (this.lifetime || this.expiresAt == null) {
            return 1.0F;
         }
         long left = Duration.between(now, this.expiresAt).getSeconds();
         long total = this.startedAt != null ? Duration.between(this.startedAt, this.expiresAt).getSeconds() : 30L * 86400L;
         if (total <= 0L) {
            return left > 0L ? 1.0F : 0.0F;
         }
         return (float)Math.max(0.0, Math.min(1.0, (double)left / total));
      }

  /** One short line: "月卡 · 剩 12 天", "终身", "已过期", "未订阅". */
      public String summary(Instant now) {
         if (this.active()) {
            long d = this.daysLeft(now);
            if (d < 0L) {
               return this.planName();
            }
            return d == 0L ? this.planName() + " · 今天到期" : this.planName() + " · 剩 " + d + " 天";
         }
         return this.expired() ? "订阅已过期" : "未订阅";
      }
   }

   public static AccountProfile parse(JsonObject o) {
      JsonObject u = obj(o, "user");
      JsonObject s = obj(o, "subscription");
      JsonObject h = obj(o, "hwid");
      long points;
      try {
         points = o.has("points") && o.get("points").isJsonPrimitive() ? o.get("points").getAsLong() : -1L;
      } catch (RuntimeException e) {
         points = -1L;
      }
      return new AccountProfile(
         str(u, "id"),
         str(u, "username"),
         str(u, "emailMasked"),
         bool(u, "emailVerified"),
         str(u, "avatar"),
         str(u, "provider"),
         time(u, "createdAt"),
         points,
         new Subscription(str(s, "status").isEmpty() ? "none" : str(s, "status"), str(s, "plan"), bool(s, "lifetime"), time(s, "startedAt"), time(s, "expiresAt")),
         bool(h, "bound"),
         str(h, "id"),
         time(h, "boundAt"),
         time(o, "tokenExpiresAt")
      );
   }

  /** Local date (yyyy-MM-dd) or "—". */
   public static String date(Instant t) {
      return t == null ? "—" : DATE.format(t);
   }

   public String providerName() {
      return switch (this.provider == null ? "" : this.provider.toLowerCase(Locale.ROOT)) {
         case "password", "" -> "邮箱密码";
         case "qq" -> "QQ";
         case "github" -> "GitHub";
         case "google" -> "Google";
         case "microsoft" -> "Microsoft";
         default -> this.provider;
      };
   }

   private static JsonObject obj(JsonObject o, String key) {
      return o != null && o.has(key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : new JsonObject();
   }

   private static boolean bool(JsonObject o, String key) {
      JsonElement e = o.get(key);
      try {
         return e != null && e.isJsonPrimitive() && e.getAsBoolean();
      } catch (RuntimeException ex) {
         return false;
      }
   }

   private static Instant time(JsonObject o, String key) {
      String v = str(o, key);
      if (v.isEmpty()) {
         return null;
      }
      try {
         return Instant.parse(v);
      } catch (RuntimeException e) {
         return null;
      }
   }
}
