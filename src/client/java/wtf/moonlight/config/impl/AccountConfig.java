package wtf.moonlight.config.impl;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Optional;
import wtf.moonlight.config.Config;
import wtf.moonlight.gui.main.alt.auth.Account;

public class AccountConfig extends Config {
   private static final ArrayList<Account> accounts = new ArrayList<>();

   public AccountConfig(String name) {
      super(name);
   }

   @Override
   public JsonObject saveConfig() {
      JsonArray jsonArray = new JsonArray();

      for (Account account : accounts) {
         JsonObject jsonObject = new JsonObject();
         jsonObject.addProperty("refreshToken", account.getRefreshToken());
         jsonObject.addProperty("accessToken", account.getAccessToken());
         jsonObject.addProperty("username", account.getUsername());
         jsonObject.addProperty("timestamp", account.getTimestamp());
         jsonObject.addProperty("uuid", account.getUUID());
         jsonObject.addProperty("type", account.getType());
         jsonObject.addProperty("favorite", account.isFavorite());
         jsonArray.add(jsonObject);
      }

      JsonObject configObject = new JsonObject();
      configObject.add("accounts", jsonArray);
      return configObject;
   }

   @Override
   public void loadConfig(JsonObject object) {
      accounts.clear();
      JsonArray jsonArray = object.getAsJsonArray("accounts");
      if (jsonArray != null) {
         for (JsonElement jsonElement : jsonArray) {
            JsonObject jsonObject = jsonElement.getAsJsonObject();
            Account account = new Account(
                  Optional.ofNullable(jsonObject.get("refreshToken")).map(JsonElement::getAsString).orElse(""),
                  Optional.ofNullable(jsonObject.get("accessToken")).map(JsonElement::getAsString).orElse(""),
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
