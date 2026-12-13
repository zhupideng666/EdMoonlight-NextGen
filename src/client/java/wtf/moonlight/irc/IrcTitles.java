package wtf.moonlight.irc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@code .irc title ...}: custom titles bought with website points (backend: titles.py, /api/irc/titles*).
 * The backend owns everything (price, ownership, which title is worn); this only sends the request with the
 * IRC token and prints the answer. Calls run on a daemon thread, results go to {@code out}.
 */
public final class IrcTitles {
  /** colour ids the backend accepts, for tab completion */
   public static final List<String> COLORS = List.of("light_purple", "dark_purple", "yellow", "red", "dark_red", "green", "dark_green", "aqua",
      "dark_aqua", "blue", "white", "gray");

   private IrcTitles() {
   }

   public static void list(IrcAuth auth, Consumer<String> out) {
      run(auth, out, token -> {
         JsonObject r = IrcAuth.post("/titles", body(token));
         if (!ok(r, out)) {
            return;
         }
         JsonArray titles = r.getAsJsonArray("titles");
         int balance = r.getAsJsonObject("points").get("balance").getAsInt();
         int price = r.get("price").getAsInt();
         if (titles.isEmpty()) {
            out.accept("§7You have no titles yet. Balance: §f" + balance + "§7 points, a title costs §f" + price
               + "§7. Buy one: §f.irc title buy <text> [colour]");
            return;
         }
         List<String> parts = new ArrayList<>();
         for (JsonElement e : titles) {
            JsonObject t = e.getAsJsonObject();
            String color = IrcClient.titleColor(t.get("color").getAsString()).toString();
            parts.add("§f#" + t.get("id").getAsInt() + " " + color + "[" + IrcClient.plain(t.get("text").getAsString()) + "]"
               + (t.get("equipped").getAsBoolean() ? " §a(worn)" : ""));
         }
         JsonObject ch = r.has("changes") ? r.getAsJsonObject("changes") : null;
         String changes = ch == null ? "" : "§7, changes left today §f" + ch.get("left").getAsInt() + "/" + ch.get("limit").getAsInt();
         out.accept("§7Your titles: " + String.join("§7, ", parts) + "§7. Balance §f" + balance + changes + "§7. Wear: §f.irc title wear <#>§7, take off: §f.irc title off");
      });
   }

   public static void buy(IrcAuth auth, String text, String color, Consumer<String> out) {
      run(auth, out, token -> {
         JsonObject b = body(token);
         b.addProperty("text", text);
         if (color != null) {
            b.addProperty("color", color);
         }
         b.addProperty("requestId", UUID.randomUUID().toString());
         JsonObject r = IrcAuth.post("/titles/purchase", b);
         if (!ok(r, out)) {
            return;
         }
         JsonObject t = r.getAsJsonObject("title");
         out.accept("§aBought " + IrcClient.titleColor(t.get("color").getAsString()) + "[" + IrcClient.plain(t.get("text").getAsString())
            + "]§a (#" + t.get("id").getAsInt() + ") for " + r.get("price").getAsInt() + " point. Balance §f"
            + r.getAsJsonObject("points").get("balance").getAsInt() + "§a."
            + (r.get("equipped").getAsBoolean() ? " You are wearing it now." : " Wear it with §f.irc title wear " + t.get("id").getAsInt()));
      });
   }

   public static void wear(IrcAuth auth, Integer titleId, Consumer<String> out) {
      run(auth, out, token -> {
         JsonObject b = body(token);
         if (titleId == null) {
            b.add("titleId", com.google.gson.JsonNull.INSTANCE);
         } else {
            b.addProperty("titleId", titleId);
         }
         JsonObject r = IrcAuth.post("/titles/equip", b);
         if (!ok(r, out)) {
            return;
         }
         JsonElement eq = r.get("equipped");
         out.accept(eq == null || eq.isJsonNull()
            ? "§aTitle taken off. IRC shows your account name again."
            : "§aNow wearing " + IrcClient.titleColor(eq.getAsJsonObject().get("color").getAsString()) + "["
               + IrcClient.plain(eq.getAsJsonObject().get("text").getAsString()) + "]§a.");
      });
   }

   private interface Call {
      void run(String token) throws Exception;
   }

   private static void run(IrcAuth auth, Consumer<String> out, Call call) {
      String token = auth.getToken();
      if (token == null || !wtf.moonlight.auth.OnlineGuard.check("称号")) {
         out.accept("§c称号：需要登录后使用（主菜单 → 登录，或 §f.irc login§c）。");
         return;
      }
      Thread t = new Thread(() -> {
         try {
            call.run(token);
         } catch (Exception e) {
            out.accept("§cTitle request failed: " + e.getMessage());
         }
      }, "EdMoonlight-IRC-Titles");
      t.setDaemon(true);
      t.start();
   }

   private static JsonObject body(String token) {
      JsonObject b = new JsonObject();
      b.addProperty("token", token);
      return b;
   }

   private static boolean ok(JsonObject r, Consumer<String> out) {
      if (r == null) {
         out.accept("§cedmoonlight.store is unreachable right now.");
         return false;
      }
      if (r.has("ok") && r.get("ok").getAsBoolean()) {
         return true;
      }
      String code = r.has("error") ? r.get("error").getAsString() : "";
      String reason = r.has("reason") ? r.get("reason").getAsString() : "";
      out.accept("§c" + switch (code) {
         case "insufficient_points" -> "Not enough points (balance " + r.get("balance").getAsInt() + ", need " + r.get("price").getAsInt()
            + "). Top up on edmoonlight.store.";
         case "title_owned" -> "You already own that title (#" + r.get("titleId").getAsInt() + ").";
         case "title_taken" -> "Someone else already has that title. Titles are unique, try another one.";
         case "title_limit" -> "You own the maximum number of titles.";
         case "title_not_found" -> "No title with that number in your list. See §f.irc title";
         case "title_cooldown" -> "You've changed your title twice today. Next change: "
            + java.time.format.DateTimeFormatter.ofPattern("MMM d HH:mm").format(java.time.Instant.parse(r.get("nextChangeAt").getAsString())
               .atZone(java.time.ZoneId.systemDefault())) + ". Taking it off is always allowed.";
         case "invalid_color" -> "Unknown colour. Use one of: " + String.join(", ", COLORS);
         case "invalid_title" -> switch (reason) {
            case "length" -> "Too long: at most " + (r.has("maxLength") ? r.get("maxLength").getAsInt() : 8) + " characters.";
            case "blocked" -> "That title is not allowed.";
            case "empty" -> "The title is empty.";
            default -> "Only letters, digits and - _ · ★ ☆ ♪ ♥ are allowed (no spaces, brackets or colour codes).";
         };
         case "unauthorized" -> "Your IRC sign-in expired. Type §f.irc login§c again.";
         case "account_disabled" -> "Your account is disabled.";
         case "rate_limited" -> "Too many requests, wait a moment.";
         default -> "Failed (" + code + ").";
      });
      return false;
   }
}
