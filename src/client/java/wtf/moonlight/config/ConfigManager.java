package wtf.moonlight.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import wtf.moonlight.Client;
import wtf.moonlight.config.impl.AccountConfig;
import wtf.moonlight.config.impl.ModuleConfig;
import wtf.moonlight.config.impl.WidgetConfig;

public class ConfigManager {
   private static final String DEFAULT_CONFIG = "default";
   private static final String CURRENT_CONFIG_FILE = "current";
   private ModuleConfig setting;
   private final WidgetConfig elements = new WidgetConfig("elements");
   private final AccountConfig account = new AccountConfig("account");
   private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();
   private String currentConfig = DEFAULT_CONFIG;

   public ConfigManager() {
      this.currentConfig = this.readCurrentConfig();
      this.setting = new ModuleConfig(this.currentConfig);
      this.loadConfigs();
   }

   public boolean loadConfig(Config config) {
      if (config instanceof ModuleConfig) {
  // 加载本地配置会覆盖内存：试用结束，不再需要回退
         CloudConfigStore.discardTrial();
      }

      if (config == null) {
         Client.LOGGER.warn("Attempted to load a null configuration.");
         return false;
      } else if (!config.getFile().isFile()) {
  // 首次启动还没有这个配置文件，属于正常情况（不打堆栈）
         Client.LOGGER.info("Config {} not found yet, using defaults", config.getName());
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
      }

      try {
  // 试用市场配置期间，当前配置与 HUD 布局写试用前的状态：试用永远不落盘
         JsonObject override = CloudConfigStore.trialOverride(config);
         JsonObject jsonObject = override != null ? override : config.saveConfig();
         String jsonString = gson.toJson((JsonElement)jsonObject);
         try (FileWriter writer = new FileWriter(config.getFile(), StandardCharsets.UTF_8)) {
            writer.write(jsonString);
         }

         Client.LOGGER.info("Saved config: {}", config.getName());
         return true;
      } catch (Exception e) {
         Client.LOGGER.error("Failed to save config: {}", config.getName(), e);
         return false;
      }
   }

   public boolean saveModuleConfig(String name) {
  // 明确保存本地配置：试用中的市场配置就此转正（存进去的是当前内存状态）
      CloudConfigStore.discardTrial();
      if (!this.saveConfig(new ModuleConfig(name))) {
         return false;
      }

      this.setCurrentConfig(name);
      return true;
   }

   public boolean saveConfigs() {
      boolean success = true;
      if (!this.saveConfig(this.setting)) {
         Client.LOGGER.warn("Failed to save module config: {}", this.currentConfig);
         success = false;
      }

      if (!this.saveConfig(this.elements)) {
         Client.LOGGER.warn("Failed to save elements config.");
         success = false;
      }

      if (!this.saveConfig(this.account)) {
         Client.LOGGER.warn("Failed to save account config.");
         success = false;
      }

      return this.saveCurrentConfig() && success;
   }

   public void loadConfigs() {
      if (!this.loadConfig(this.setting) && this.setting.getFile().isFile()) {
         Client.LOGGER.warn("Failed to load setting config.");
      }

      if (!this.loadConfig(this.elements) && this.elements.getFile().isFile()) {
         Client.LOGGER.warn("Failed to load elements config.");
      }

      if (!this.loadConfig(this.account) && this.account.getFile().isFile()) {
         Client.LOGGER.warn("Failed to load account config.");
      }
      if (this.account.needsResave()) {
  // tokens from an older build were plain text: write them back encrypted now
         if (this.saveConfig(this.account)) {
            this.account.resaved();
            Client.LOGGER.info("[Alt] Encrypted the alt account tokens in {}", this.account.getFile().getName());
         }
      }
   }

   private String readCurrentConfig() {
      java.io.File file = new java.io.File(Client.INSTANCE.getConfigDir(), CURRENT_CONFIG_FILE);
      if (!file.isFile()) {
         return DEFAULT_CONFIG;
      }

      try {
         String name = Files.readString(file.toPath(), StandardCharsets.UTF_8).trim();
         return name.isEmpty() ? DEFAULT_CONFIG : name;
      } catch (IOException e) {
         Client.LOGGER.warn("Failed to read the current config selection; using {}.", DEFAULT_CONFIG, e);
         return DEFAULT_CONFIG;
      }
   }

   private boolean saveCurrentConfig() {
      try {
         Files.writeString(new java.io.File(Client.INSTANCE.getConfigDir(), CURRENT_CONFIG_FILE).toPath(), this.currentConfig, StandardCharsets.UTF_8);
         return true;
      } catch (IOException e) {
         Client.LOGGER.error("Failed to save the current config selection: {}", this.currentConfig, e);
         return false;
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
      this.currentConfig = currentConfig == null || currentConfig.isBlank() ? DEFAULT_CONFIG : currentConfig;
      this.setting = new ModuleConfig(this.currentConfig);
      this.saveCurrentConfig();
   }
}
