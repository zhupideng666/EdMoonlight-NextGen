package wtf.moonlight.config.impl;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Optional;
import java.nio.charset.StandardCharsets;
import wtf.moonlight.Client;
import wtf.moonlight.auth.SecretBox;
import wtf.moonlight.config.Config;
import wtf.moonlight.gui.main.alt.auth.Account;

/**
 * Alt accounts. The Microsoft refresh / access tokens are sealed with {@link SecretBox} (DPAPI on Windows) as
 * {@code enc1:<scheme>:<base64>}; plain values written by older builds are read once and re-saved sealed
 * ({@link #needsResave()}). Entries that cannot be opened here (file copied from another PC / Windows user) are kept
 * as they are and written back unchanged, so they are not lost, but they are not listed.
 */
public class AccountConfig extends Config {
   private static final byte[] ENTROPY = "EdMoonlight-NextGen/alt/v1".getBytes(StandardCharsets.UTF_8);
   private static final ArrayList<Account> accounts = new ArrayList<>();
   private static final ArrayList<JsonObject> unreadable = new ArrayList<>();
   private boolean resave;

   public AccountConfig(String name) {
      super(name);
   }

   @Override
   public JsonObject saveConfig() {
      JsonArray jsonArray = new JsonArray();

      for (Account account : accounts) {
         JsonObject jsonObject = new JsonObject();
         jsonObject.addProperty("refreshToken", seal(account.getRefreshToken()));
         jsonObject.addProperty("accessToken", seal(account.getAccessToken()));
         jsonObject.addProperty("username", account.getUsername());
         jsonObject.addProperty("timestamp", account.getTimestamp());
         jsonObject.addProperty("uuid", account.getUUID());
         jsonObject.addProperty("type", account.getType());
         jsonObject.addProperty("favorite", account.isFavorite());
         jsonArray.add(jsonObject);
      }
      for (JsonObject kept : unreadable) {
         jsonArray.add(kept.deepCopy());
      }

      JsonObject configObject = new JsonObject();
      configObject.add("accounts", jsonArray);
      return configObject;
   }

   @Override
   public void loadConfig(JsonObject object) {
      accounts.clear();
      unreadable.clear();
      this.resave = false;
      JsonArray jsonArray = object.getAsJsonArray("accounts");
      if (jsonArray != null) {
         for (JsonElement jsonElement : jsonArray) {
            JsonObject jsonObject = jsonElement.getAsJsonObject();
            String refresh = Optional.ofNullable(jsonObject.get("refreshToken")).map(JsonElement::getAsString).orElse("");
            String access = Optional.ofNullable(jsonObject.get("accessToken")).map(JsonElement::getAsString).orElse("");
            if ((!refresh.isEmpty() && !SecretBox.isSealed(refresh)) || (!access.isEmpty() && !SecretBox.isSealed(access))) {
               this.resave = true; // plain text from an older build
            }
            try {
               refresh = open(refresh);
               access = open(access);
            } catch (Exception | LinkageError e) {
               Client.LOGGER.warn("[Alt] Tokens of {} could not be decrypted on this PC / Windows user ({}); entry kept but hidden",
                  Optional.ofNullable(jsonObject.get("username")).map(JsonElement::getAsString).orElse("?"), e.toString());
               unreadable.add(jsonObject.deepCopy());
               continue;
            }
            Account account = new Account(
                  refresh,
                  access,
                  Optional.ofNullable(jsonObject.get("username")).map(JsonElement::getAsString).orElse(""),
                  Optional.ofNullable(jsonObject.get("timestamp")).map(JsonElement::getAsLong).orElse(System.currentTimeMillis()),
                  Optional.ofNullable(jsonObject.get("uuid")).map(JsonElement::getAsString).orElse("")
            );
            account.setType(Optional.ofNullable(jsonObject.get("type")).map(JsonElement::getAsString).orElse(null));
            account.setFavorite(Optional.ofNullable(jsonObject.get("favorite")).map(JsonElement::getAsBoolean).orElse(false));
            accounts.add(account);
         }
      }
   }

  /** Plain tokens were loaded: save once so they are sealed on disk. */
   public boolean needsResave() {
      return this.resave;
   }

   public void resaved() {
      this.resave = false;
   }

   private static String seal(String plain) {
      if (plain == null || plain.isEmpty()) {
         return "";
      }
      try {
         return SecretBox.sealString(plain, ENTROPY);
      } catch (Exception | LinkageError e) {
  // never fall back to plain text: the account then needs a new Microsoft sign-in after restart
         Client.LOGGER.warn("[Alt] Could not encrypt a token, it is not saved: {}", e.toString());
         return "";
      }
   }

   private static String open(String value) throws Exception {
      return SecretBox.isSealed(value) ? SecretBox.openString(value, ENTROPY) : value;
   }

   public static Account get(int index) {
      return accounts.get(index);
   }

   public static void add(Account account) {
      accounts.add(account);
   }

   public static void remove(int index) {
      accounts.remove(index);
   }

   public static int size() {
      return accounts.size();
   }

   public static java.util.List<Account> list() {
      return accounts;
   }

   public static int indexOf(Account account) {
      return accounts.indexOf(account);
   }

  /** Moves the account at {@code from} to {@code to}, shifting the ones in between (drag to reorder). */
   public static void move(int from, int to) {
      if (from == to || from < 0 || to < 0 || from >= accounts.size() || to >= accounts.size()) {
         return;
      }
      accounts.add(to, accounts.remove(from));
   }

   public static void swap(int i, int j) {
      Collections.swap(accounts, i, j);
   }
}
