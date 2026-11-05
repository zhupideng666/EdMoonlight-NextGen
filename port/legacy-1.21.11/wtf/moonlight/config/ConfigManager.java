package wtf.moonlight.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import wtf.moonlight.Client;
import wtf.moonlight.config.impl.AccountConfig;
import wtf.moonlight.config.impl.ModuleConfig;
import wtf.moonlight.config.impl.WidgetConfig;

public class ConfigManager {
   private final ModuleConfig setting = new ModuleConfig("default");
   private final WidgetConfig elements = new WidgetConfig("elements");
   private final AccountConfig account = new AccountConfig("account");
   private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();
   private String currentConfig = "default";

   public ConfigManager() {
      this.loadConfigs();
   }

   public boolean loadConfig(Config config) {
      if (config == null) {
         Client.LOGGER.warn("Attempted to load a null configuration.");
         return false;
      } else {
         try {
            boolean var5;
            try (FileReader reader = new FileReader(config.getFile(), java.nio.charset.StandardCharsets.UTF_8)) {
               JsonParser parser = new JsonParser();
               JsonObject jsonObject = parser.parse(reader).getAsJsonObject();
               config.loadConfig(jsonObject);
               Client.LOGGER.info("Loaded config: {}", config.getName());
               var5 = true;
            }

            return var5;
         } catch (IOException var8) {
            Client.LOGGER.error("Failed to load config: {}", config.getName(), var8);
            return false;
         }
      }
   }

   public boolean loadOnlineConfig(Config config, JsonObject jsonObject) {
      if (config != null && jsonObject != null) {
         try {
            config.loadConfig(jsonObject);
            Client.LOGGER.info("Loaded online config: {}", config.getName());
            return true;
         } catch (Exception var4) {
            Client.LOGGER.error("Failed to load online config: {}", config.getName(), var4);
            return false;
         }
      } else {
         Client.LOGGER.warn("Config or JsonObject is null. Cannot load online config.");
         return false;
      }
   }

   public boolean saveConfig(Config config) {
      if (config == null) {
         Client.LOGGER.warn("Attempted to save a null configuration.");
         return false;
      } else {
         JsonObject jsonObject = config.saveConfig();
         String jsonString = gson.toJson((JsonElement)jsonObject);

         try {
            boolean var5;
            try (FileWriter writer = new FileWriter(config.getFile(), java.nio.charset.StandardCharsets.UTF_8)) {
               writer.write(jsonString);
               Client.LOGGER.info("Saved config: {}", config.getName());
               var5 = true;
            }

            return var5;
         } catch (IOException var9) {
            Client.LOGGER.error("Failed to save config: {}", config.getName(), var9);
            return false;
         }
      }
   }

   public void saveConfigs() {
      if (!this.saveConfig(this.setting)) {
         Client.LOGGER.warn("Failed to save setting config.");
      }

      if (!this.saveConfig(this.elements)) {
         Client.LOGGER.warn("Failed to save elements config.");
      }

      if (!this.saveConfig(this.account)) {
         Client.LOGGER.warn("Failed to save elements config.");
      }
   }

   public void loadConfigs() {
      if (!this.loadConfig(this.setting)) {
         Client.LOGGER.warn("Failed to load setting config.");
      }

      if (!this.loadConfig(this.elements)) {
         Client.LOGGER.warn("Failed to load elements config.");
      }

      if (!this.loadConfig(this.account)) {
         Client.LOGGER.warn("Failed to load elements config.");
      }
   }

   public ModuleConfig getSetting() {
      return this.setting;
   }

   public WidgetConfig getElements() {
      return this.elements;
   }

   public AccountConfig getAccount() {
      return this.account;
   }

   public String getCurrentConfig() {
      return this.currentConfig;
   }

   public void setCurrentConfig(String currentConfig) {
      this.currentConfig = currentConfig;
   }
}
