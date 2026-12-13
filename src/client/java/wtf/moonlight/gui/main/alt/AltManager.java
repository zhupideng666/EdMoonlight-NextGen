package wtf.moonlight.gui.main.alt;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.core.UUIDUtil;
import org.apache.commons.lang3.StringUtils;
import wtf.moonlight.Client;
import wtf.moonlight.config.impl.AccountConfig;
import wtf.moonlight.gui.main.alt.auth.Account;
import wtf.moonlight.gui.main.alt.auth.MicrosoftAuth;
import wtf.moonlight.gui.main.alt.auth.SessionManager;
import wtf.moonlight.gui.main.alt.elixir.account.MicrosoftAccount;
import wtf.moonlight.gui.main.alt.elixir.compat.Session;
import wtf.moonlight.gui.main.alt.gui.GuiSessionLogin;

/**
 * 等价实现, logging into, favouriting, ordering and
 * removing accounts, plus direct (unsaved) logins and restoring the session the game was started with.
 * Results are reported through {@link #status()} so the screen can show them as toasts.
 */
public final class AltManager {
   private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
      Thread t = new Thread(r, "EdMoonlight AltManager");
      t.setDaemon(true);
      return t;
   });
   private static final AtomicBoolean LOGGING_IN = new AtomicBoolean();
   private static User initialSession;
  /** Microsoft browser login in progress: its URL (null until the local callback server is up). */
   private static volatile CompletableFuture<?> microsoftTask;
   private static volatile String microsoftUrl;
   private static volatile Status status;

   private AltManager() {
   }

  /** A toast for the screen: title + message, error tint, and when it was posted. */
   public record Status(String title, String message, boolean error, boolean progress, long time) {
   }

   public static Status status() {
      return status;
   }

   public static void post(String message, boolean error) {
      status = new Status("AltManager", message, error, false, System.currentTimeMillis());
   }

   private static void progress(String message) {
      status = new Status("AltManager", message, false, true, System.currentTimeMillis());
   }

  /** The session the game was launched with; saved the first time the account manager is used. */
   public static void saveInitial() {
      if (initialSession == null) {
         initialSession = Minecraft.getInstance().getUser();
         Client.LOGGER.info("[AltManager] Initial session saved: {} ({})", initialSession.getName(), initialSession.getProfileId());
      }
   }

   public static boolean isLoggingIn() {
      return LOGGING_IN.get();
   }

   public static boolean isActive(Account account) {
      User user = SessionManager.getSession();
      return user != null && account.getUsername() != null && account.getUsername().equals(user.getName());
   }

   public static String currentType() {
      User user = SessionManager.getSession();
      String token = user.getAccessToken();
      if (token == null || token.isEmpty() || "0".equals(token) || "FabricMC".equals(token)) {
         return "Cracked";
      }
      for (Account account : AccountConfig.list()) {
         if (user.getName().equals(account.getUsername())) {
            return account.getType();
         }
      }
      return "Premium";
   }

   public static void store() {
      try {
         Client.INSTANCE.getConfigManager().saveConfig(Client.INSTANCE.getConfigManager().getAccount());
      } catch (Exception e) {
         Client.LOGGER.warn("[AltManager] Failed to store accounts", e);
      }
   }

   private static boolean exists(String username) {
      for (Account account : AccountConfig.list()) {
         if (username.equalsIgnoreCase(account.getUsername())) {
            return true;
         }
      }
      return false;
   }

   private static String validateName(String username) {
      if (username == null || username.isEmpty()) {
         return "Username is empty!";
      }
      if (username.length() > 16) {
         return "Username is too long!";
      }
      return null;
   }

  // ---------------------------------------------------------------- login

   public static void login(Account account) {
      if (!LOGGING_IN.compareAndSet(false, true)) {
         post("Logging in already started!", true);
         return;
      }
      saveInitial();
      String name = StringUtils.isBlank(account.getUsername()) ? "???" : account.getUsername();
      progress("Logging in... (" + name + ")");
      CompletableFuture.supplyAsync(() -> loginBlocking(account), EXECUTOR).whenComplete((user, error) -> {
         LOGGING_IN.set(false);
         if (error != null) {
            Throwable cause = error.getCause() != null ? error.getCause() : error;
            Client.LOGGER.error("[AltManager] Failed to login into {}", name, cause);
            post("Login failed: " + (cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage()), true);
         } else {
            Minecraft.getInstance().execute(() -> {
               SessionManager.setSession(user);
               store();
               post("Logged in as " + user.getName(), false);
            });
         }
      });
   }

   private static User loginBlocking(Account account) {
      switch (account.getType()) {
         case "Cracked" -> {
            String uuid = account.getUUID();
            return SessionManager.create(account.getUsername(), uuid == null || uuid.isEmpty() ? offlineUuid(account.getUsername()) : uuid, "0", "legacy");
         }
         case "Session" -> {
            if (StringUtils.isBlank(account.getAccessToken())) {
               throw new IllegalStateException("Account has no token");
            }
            try {
               String[] info = GuiSessionLogin.getProfileInfo(account.getAccessToken());
               account.setUsername(info[0]);
               account.setUUID(info[1]);
               account.setTimestamp(System.currentTimeMillis());
               return SessionManager.create(info[0], info[1], account.getAccessToken(), "mojang");
            } catch (Exception e) {
               throw new IllegalStateException("Invalid or expired token", e);
            }
         }
         default -> {
            return loginMicrosoft(account);
         }
      }
   }

  /** Tries the saved access token first, refreshes through the Microsoft → Xbox → Minecraft chain when it expired. */
   private static User loginMicrosoft(Account account) {
      String name = account.getUsername();
      User user = null;
      if (!StringUtils.isBlank(account.getAccessToken())) {
         try {
            user = MicrosoftAuth.login(account.getAccessToken(), EXECUTOR).join();
         } catch (Exception ignored) {
         }
      }
      if (user == null) {
         if (StringUtils.isBlank(account.getRefreshToken())) {
            throw new IllegalStateException("Token expired and no refresh token");
         }
         AtomicReference<String> refresh = new AtomicReference<>(account.getRefreshToken());
         progress("Refreshing tokens... (" + name + ")");
         try {
            user = MicrosoftAuth.refreshMSAccessTokens(refresh.get(), EXECUTOR)
               .thenComposeAsync(ms -> {
                  refresh.set(ms.get("refresh_token"));
                  progress("Xbox Live... (" + name + ")");
                  return MicrosoftAuth.acquireXboxAccessToken(ms.get("access_token"), EXECUTOR);
               }, EXECUTOR)
               .thenComposeAsync(xbox -> MicrosoftAuth.acquireXboxXstsToken(xbox, EXECUTOR), EXECUTOR)
               .thenComposeAsync(xsts -> {
                  progress("Minecraft profile... (" + name + ")");
                  return MicrosoftAuth.acquireMCAccessToken(xsts.get("Token"), xsts.get("uhs"), EXECUTOR);
               }, EXECUTOR)
               .thenComposeAsync(mc -> MicrosoftAuth.login(mc, EXECUTOR), EXECUTOR)
               .join();
         } catch (Exception e) {
  // Refresh tokens pasted from other launchers belong to another client id: the elixir path handles those
            try {
               MicrosoftAccount ms = MicrosoftAccount.buildFromRefreshToken(account.getRefreshToken(), MicrosoftAccount.AuthMethod.TOKENLOGIN);
               Session s = ms.getSession();
               user = SessionManager.create(s.getUsername(), s.getUuid(), s.getToken(), "msa");
            } catch (Exception second) {
               e.addSuppressed(second);
               throw e instanceof RuntimeException r ? r : new IllegalStateException(e);
            }
         }
         account.setRefreshToken(refresh.get());
      }
      account.setAccessToken(user.getAccessToken());
      account.setUsername(user.getName());
      account.setUUID(user.getProfileId().toString());
      account.setTimestamp(System.currentTimeMillis());
      return user;
   }

  /** Direct login (LB "Direct" → Cracked): not saved. */
   public static void loginCracked(String username, boolean online) {
      String invalid = validateName(username);
      if (invalid != null) {
         post(invalid, true);
         return;
      }
      if (!LOGGING_IN.compareAndSet(false, true)) {
         post("Logging in already started!", true);
         return;
      }
      saveInitial();
      progress("Logging in... (" + username + ")");
      CompletableFuture.supplyAsync(() -> crackedUuid(username, online), EXECUTOR).whenComplete((uuid, error) -> {
         LOGGING_IN.set(false);
         Minecraft.getInstance().execute(() -> {
            SessionManager.setSession(SessionManager.create(username, uuid, "0", "legacy"));
            post("Logged in as " + username, false);
         });
      });
   }

  /** Direct login (LB "Direct" → Session): access token or Microsoft refresh token, not saved. */
   public static void loginSession(String token) {
      if (token == null || token.isBlank()) {
         post("Token is empty!", true);
         return;
      }
      if (!LOGGING_IN.compareAndSet(false, true)) {
         post("Logging in already started!", true);
         return;
      }
      saveInitial();
      progress("Logging in...");
      CompletableFuture.supplyAsync(() -> sessionAccount(token.trim()), EXECUTOR).whenComplete((account, error) -> {
         LOGGING_IN.set(false);
         if (error != null) {
            Throwable cause = error.getCause() != null ? error.getCause() : error;
            post("Login failed: " + cause.getMessage(), true);
            return;
         }
         Minecraft.getInstance().execute(() -> {
            SessionManager.setSession(SessionManager.create(account.getUsername(), account.getUUID(), account.getAccessToken(), "mojang"));
            post("Logged in as " + account.getUsername(), false);
         });
      });
   }

   public static void restoreInitial() {
      if (initialSession == null) {
         post("Already using the initial session", false);
         return;
      }
      SessionManager.setSession(initialSession);
      post("Restored " + initialSession.getName(), false);
   }

  // ---------------------------------------------------------------- add

  /** Callback for the add modal: closes it on success. */
   public interface Result {
      void done(boolean success);
   }

   public static void addCracked(String username, boolean online, Result result) {
      String invalid = validateName(username);
      if (invalid == null && exists(username)) {
         invalid = "Account already exists!";
      }
      if (invalid != null) {
         post(invalid, true);
         result.done(false);
         return;
      }
      CompletableFuture.supplyAsync(() -> crackedUuid(username, online), EXECUTOR).whenComplete((uuid, error) -> Minecraft.getInstance().execute(() -> {
         Account account = new Account("", "", username, System.currentTimeMillis(), uuid);
         account.setType("Cracked");
         AccountConfig.add(account);
         store();
         post("Added " + username, false);
         result.done(true);
      }));
   }

   public static void addSession(String token, Result result) {
      if (token == null || token.isBlank()) {
         post("Token is empty!", true);
         result.done(false);
         return;
      }
      progress("Checking token...");
      CompletableFuture.supplyAsync(() -> sessionAccount(token.trim()), EXECUTOR).whenComplete((account, error) -> Minecraft.getInstance().execute(() -> {
         if (error != null) {
            Throwable cause = error.getCause() != null ? error.getCause() : error;
            post("Invalid token: " + cause.getMessage(), true);
            result.done(false);
            return;
         }
         if (exists(account.getUsername())) {
            post("Account already exists!", true);
            result.done(false);
            return;
         }
         AccountConfig.add(account);
         store();
         post("Added " + account.getUsername(), false);
         result.done(true);
      }));
   }

  /** "M.C..." is a Microsoft refresh token, anything else a Minecraft access token (LB newSessionAccount). */
   private static Account sessionAccount(String token) {
      if (token.startsWith("M.")) {
         try {
            MicrosoftAccount ms = MicrosoftAccount.buildFromRefreshToken(token, MicrosoftAccount.AuthMethod.TOKENLOGIN);
            Session s = ms.getSession();
            Account account = new Account(token, s.getToken(), s.getUsername(), System.currentTimeMillis(), s.getUuid());
            account.setType("Microsoft");
            return account;
         } catch (Exception e) {
            throw new IllegalStateException(e.getMessage() == null ? "Invalid refresh token" : e.getMessage(), e);
         }
      }
      try {
         String[] info = GuiSessionLogin.getProfileInfo(token);
         Account account = new Account("", token, info[0], System.currentTimeMillis(), info[1]);
         account.setType("Session");
         return account;
      } catch (Exception e) {
         throw new IllegalStateException("Invalid or expired token", e);
      }
   }

   public static boolean microsoftRunning() {
      CompletableFuture<?> task = microsoftTask;
      return task != null && !task.isDone();
   }

   public static String microsoftUrl() {
      return microsoftUrl;
   }

  /**
  * LB "Link Account": opens the browser (once; a second click just reopens the same URL) and adds the account when
  * the browser login finishes. {@code openBrowser=false} is LB "Copy URL".
  */
   public static void addMicrosoft(boolean openBrowser, Result result) {
      if (microsoftRunning()) {
         String url = microsoftUrl;
         if (url != null) {
            if (openBrowser) {
               net.minecraft.util.Util.getPlatform().openUri(url);
            } else {
               Minecraft.getInstance().keyboardHandler.setClipboard(url);
               post("Copied login URL", false);
            }
         }
         return;
      }
      AtomicReference<String> refresh = new AtomicReference<>("");
      AtomicReference<String> access = new AtomicReference<>("");
      microsoftUrl = null;
      progress("Waiting for browser login...");
      microsoftTask = MicrosoftAuth.acquireMSAuthCode(uri -> {
            microsoftUrl = uri.toString();
            if (openBrowser) {
               net.minecraft.util.Util.getPlatform().openUri(uri);
            } else {
               Minecraft.getInstance().execute(() -> {
                  Minecraft.getInstance().keyboardHandler.setClipboard(uri.toString());
                  post("Copied login URL", false);
               });
            }
         }, EXECUTOR)
         .thenComposeAsync(code -> {
            progress("Microsoft tokens...");
            return MicrosoftAuth.acquireMSAccessTokens(code, EXECUTOR);
         }, EXECUTOR)
         .thenComposeAsync(ms -> {
            refresh.set(ms.get("refresh_token"));
            progress("Xbox Live...");
            return MicrosoftAuth.acquireXboxAccessToken(ms.get("access_token"), EXECUTOR);
         }, EXECUTOR)
         .thenComposeAsync(xbox -> MicrosoftAuth.acquireXboxXstsToken(xbox, EXECUTOR), EXECUTOR)
         .thenComposeAsync(xsts -> {
            progress("Minecraft profile...");
            return MicrosoftAuth.acquireMCAccessToken(xsts.get("Token"), xsts.get("uhs"), EXECUTOR);
         }, EXECUTOR)
         .thenComposeAsync(mc -> {
            access.set(mc);
            return MicrosoftAuth.login(mc, EXECUTOR);
         }, EXECUTOR)
         .whenComplete((user, error) -> Minecraft.getInstance().execute(() -> {
            microsoftUrl = null;
            if (error != null) {
               Throwable cause = error.getCause() != null ? error.getCause() : error;
               Client.LOGGER.error("[AltManager] Microsoft login failed", cause);
               post("Microsoft login failed: " + cause.getMessage(), true);
               result.done(false);
               return;
            }
            Account account = new Account(refresh.get(), access.get(), user.getName(), System.currentTimeMillis(), user.getProfileId().toString());
            account.setType("Microsoft");
  // LB: re-linking an existing Microsoft account replaces it
            List<Account> list = AccountConfig.list();
            int existing = -1;
            for (int i = 0; i < list.size(); i++) {
               if ("Microsoft".equals(list.get(i).getType()) && user.getName().equals(list.get(i).getUsername())) {
                  existing = i;
               }
            }
            if (existing >= 0) {
               account.setFavorite(list.get(existing).isFavorite());
               list.set(existing, account);
            } else {
               AccountConfig.add(account);
            }
            store();
            post("Added " + user.getName(), false);
            result.done(true);
         }));
   }

  // ---------------------------------------------------------------- list edits

   public static void remove(Account account) {
      int i = AccountConfig.indexOf(account);
      if (i >= 0) {
         AccountConfig.remove(i);
         store();
         post("Removed " + account.getUsername(), false);
      }
   }

   public static void toggleFavorite(Account account) {
      account.setFavorite(!account.isFavorite());
      store();
   }

   public static void move(int from, int to) {
      AccountConfig.move(from, to);
      store();
   }

  // ---------------------------------------------------------------- helpers

   private static String offlineUuid(String name) {
      return UUIDUtil.createOfflinePlayerUUID(name).toString();
   }

  /** LB CrackedAccount(online = true): the premium UUID of that name (so skins show), else the offline UUID. */
   private static String crackedUuid(String username, boolean online) {
      if (online) {
         try {
            HttpURLConnection c = (HttpURLConnection)URI.create("https://api.mojang.com/users/profiles/minecraft/" + username).toURL().openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() == 200) {
               try (InputStream in = c.getInputStream()) {
                  JsonObject json = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                  return com.mojang.util.UndashedUuid.fromStringLenient(json.get("id").getAsString()).toString();
               }
            }
         } catch (Exception e) {
            Client.LOGGER.warn("[AltManager] Online UUID lookup failed for {}", username, e);
         }
      }
      return offlineUuid(username);
   }

   private static List<String>[] adjectives;
   private static List<String>[] animals;

  /** LB NameGenerator.randomUsername: adjective + animal (either order), optional digits / '_', a little leetspeak. */
   public static String randomUsername() {
      if (adjectives == null) {
         adjectives = bySize(lines("adjectives.txt"));
         animals = bySize(lines("animals.txt"));
      }
      ThreadLocalRandom rng = ThreadLocalRandom.current();
      int maxLength = rng.nextInt(8, 17);
      boolean adjFirst = rng.nextBoolean();
      List<String>[] first = adjFirst ? adjectives : animals;
      List<String>[] second = adjFirst ? animals : adjectives;
      String a = pick(first, maxLength - 3, rng);
      String b = pick(second, maxLength - a.length(), rng);
      List<String> parts = new ArrayList<>(List.of(a, b));
      int len = a.length() + b.length();
      if (len + 1 < maxLength && rng.nextInt(20) != 0) {
         int until = Math.min(maxLength - len, 3);
         int digits = until <= 2 ? until : rng.nextInt(2, until);
         parts.add(String.valueOf(rng.nextInt((int)Math.pow(10, digits))));
      }
      int used = 0;
      for (String p : parts) {
         used += p.length();
      }
      int allowed = Math.max(0, maxLength - used);
      int delims = rng.nextInt(4);
      while (Integer.bitCount(delims) > allowed) {
         delims = rng.nextInt(4);
      }
      StringBuilder out = new StringBuilder(parts.get(0));
      for (int i = 1; i < parts.size(); i++) {
         if ((delims & 1) == 1) {
            out.append('_');
         }
         delims >>= 1;
         out.append(parts.get(i));
      }
      char[] chars = out.toString().toCharArray();
      String from = "abegiostz";
      String to = "483610572";
      List<Integer> candidates = new ArrayList<>();
      for (int i = 0; i < chars.length; i++) {
         if (from.indexOf(chars[i]) >= 0) {
            candidates.add(i);
         }
      }
      java.util.Collections.shuffle(candidates);
      int leet = Math.min(rng.nextInt(3), candidates.size());
      for (int i = 0; i < leet; i++) {
         int at = candidates.get(i);
         chars[at] = to.charAt(from.indexOf(chars[at]));
      }
      String name = new String(chars);
      return name.length() > 16 ? name.substring(0, 16) : name;
   }

   private static String pick(List<String>[] bySize, int maxLength, ThreadLocalRandom rng) {
      List<String> list = bySize[Math.max(0, Math.min(bySize.length - 1, maxLength))];
      if (list.isEmpty()) {
         for (List<String> l : bySize) {
            if (!l.isEmpty()) {
               list = l;
               break;
            }
         }
      }
      return list.get(rng.nextInt(list.size()));
   }

   private static List<String> lines(String name) {
      List<String> out = new ArrayList<>();
      try (InputStream in = AltManager.class.getResourceAsStream("/edmoonlight/usernames/" + name)) {
         if (in != null) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
               line = line.trim();
               if (!line.isEmpty()) {
                  out.add(line);
               }
            }
         }
      } catch (Exception e) {
         Client.LOGGER.warn("[AltManager] Failed to load {}", name, e);
      }
      if (out.isEmpty()) {
         out.add("Moon");
      }
      return out;
   }

  /** bySize[n] = every word of length <= n (LB buildShorterThanList). */
   @SuppressWarnings("unchecked")
   private static List<String>[] bySize(List<String> words) {
      int max = 0;
      for (String w : words) {
         max = Math.max(max, w.length());
      }
      List<String>[] out = new List[max + 1];
      for (int n = 0; n <= max; n++) {
         out[n] = new ArrayList<>();
         for (String w : words) {
            if (w.length() <= n) {
               out[n].add(w);
            }
         }
      }
      return out;
   }
}
