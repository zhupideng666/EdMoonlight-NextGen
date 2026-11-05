package wtf.moonlight.command.impl;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.config.impl.ModuleConfig;
import wtf.moonlight.util.DebugUtil;

public class ConfigCommand extends Command {
   @Override
   public String getUsage() {
      return "config/cf/preset <load/save/list/create/remove/openfolder/current> <config>";
   }

   @Override
   public String[] getAliases() {
      return new String[]{"config", "cf", "preset"};
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length == 1) {
         return Arrays.asList("load", "save", "list", "create", "remove", "openfolder", "current");
      }

      if (args.length == 2) {
         String action = args[0].toLowerCase(Locale.ROOT);
         if (action.equals("load") || action.equals("remove")) {
            return Arrays.asList(this.getConfigList());
         }
      }

      return Collections.emptyList();
   }

   @Override
   public void execute(String[] args) {
      if (args.length < 2) {
         DebugUtil.sendMessage("Usage: " + this.getUsage());
      } else {
         ConfigCommand.Action action = ConfigCommand.Action.fromString(args[1]);
         if (action == null) {
            DebugUtil.sendMessage("Invalid action. Usage: " + this.getUsage());
         } else {
            switch (action) {
               case LIST:
                  this.handleList();
                  break;
               case OPENFOLDER:
                  this.handleOpenFolder();
                  break;
               case CURRENT:
                  this.handleCurrent();
                  break;
               default:
                  if (args.length < 3) {
                     DebugUtil.sendMessage("Action '" + action.name().toLowerCase() + "' requires an additional argument. Usage: " + this.getUsage());
                     return;
                  }

                  String configName = args[2];
                  switch (action) {
                     case LOAD:
                        this.handleLoad(configName);
                        break;
                     case SAVE:
                        this.handleSave(configName, true);
                        break;
                     case CREATE:
                        this.handleCreate(configName);
                        break;
                     case REMOVE:
                        this.handleRemove(configName);
                        break;
                     default:
                        DebugUtil.sendMessage("Unknown action. Usage: " + this.getUsage());
                  }
            }
         }
      }
   }

   private void handleList() {
      String[] configs = this.getConfigList();
      if (configs.length == 0) {
         DebugUtil.sendMessage("No configurations found.");
      } else {
         DebugUtil.sendMessage("Configs: " + String.join(", ", configs));
      }
   }

   private void handleOpenFolder() {
      File directory = Client.INSTANCE.getConfigDir();
      // EdMoonlight 1.21: the game runs AWT headless (no java.awt.Desktop); the platform opener starts explorer
      net.minecraft.util.Util.getPlatform().openFile(directory);
      DebugUtil.sendMessage("Opened config folder.");
   }

   private void handleCurrent() {
      String currentConfig = Client.INSTANCE.getConfigManager().getCurrentConfig();
      if (currentConfig != null) {
         DebugUtil.sendMessage("Current config: " + currentConfig);
      } else {
         DebugUtil.sendMessage("No config is currently loaded.");
      }
   }

   private void handleLoad(String configName) {
      ModuleConfig cfg = new ModuleConfig(configName);
      if (Client.INSTANCE.getConfigManager().loadConfig(cfg)) {
         Client.INSTANCE.getConfigManager().setCurrentConfig(configName);
         DebugUtil.sendMessage("Loaded config: " + configName);
      } else {
         DebugUtil.sendMessage("Invalid config: " + configName);
      }
   }

   private void handleSave(String configName) {
      this.handleSave(configName, true);
   }

   private void handleSave(String configName, boolean notify) {
      ModuleConfig cfg = new ModuleConfig(configName);
      if (Client.INSTANCE.getConfigManager().saveConfig(cfg)) {
         if (notify) {
            DebugUtil.sendMessage("Saved config: " + configName);
         }
      } else if (notify) {
         DebugUtil.sendMessage("Failed to save config: " + configName);
      }
   }

   private void handleCreate(String configName) {
      File configFile = new File(Client.INSTANCE.getConfigDir(), configName + ".json");

      try {
         if (configFile.createNewFile()) {
            Client.INSTANCE.getConfigManager().setCurrentConfig(configName);
            DebugUtil.sendMessage("Created config and set as current: " + configName);
            this.handleSave(configName, false);
            DebugUtil.sendMessage("Automatically saved config: " + configName);
         } else {
            DebugUtil.sendMessage("Config already exists: " + configName);
         }
      } catch (IOException var4) {
         DebugUtil.sendMessage("Failed to create config: " + configName);
         var4.printStackTrace();
      }
   }

   private void handleRemove(String configName) {
      File configFile = new File(Client.INSTANCE.getConfigDir(), configName + ".json");
      if (configFile.exists()) {
         if (configFile.delete()) {
            DebugUtil.sendMessage("Removed config: " + configName);
         } else {
            DebugUtil.sendMessage("Failed to remove config: " + configName);
         }
      } else {
         DebugUtil.sendMessage("Config does not exist: " + configName);
      }
   }

   private String[] getConfigList() {
      File directory = Client.INSTANCE.getConfigDir();
      File[] files = directory.listFiles((dir, name) -> name.toLowerCase().endsWith(".json"));
      if (files == null) {
         return new String[0];
      } else {
         String[] configs = new String[files.length];

         for (int i = 0; i < files.length; i++) {
            configs[i] = files[i].getName().replaceFirst("\\.json$", "");
         }

         return configs;
      }
   }

   private static enum Action {
      LOAD,
      SAVE,
      LIST,
      CREATE,
      REMOVE,
      OPENFOLDER,
      CURRENT;

      public static ConfigCommand.Action fromString(String action) {
         try {
            return valueOf(action.toUpperCase());
         } catch (IllegalArgumentException var2) {
            return null;
         }
      }
   }
}
