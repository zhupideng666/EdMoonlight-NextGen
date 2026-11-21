package wtf.moonlight.command.impl;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.config.impl.ModuleConfig;

public class ConfigCommand extends Command {
   @Override
   public String getUsage() {
      return "config <load|save|create|remove> <配置> | config list | config openfolder | config current";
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
         this.usage();
         return;
      }

      ConfigCommand.Action action = ConfigCommand.Action.fromString(args[1]);
      if (action == null) {
         this.error("未知配置操作：" + args[1] + "。");
         this.usage();
         return;
      }

      switch (action) {
         case LIST:
            this.handleList();
            return;
         case OPENFOLDER:
            this.handleOpenFolder();
            return;
         case CURRENT:
            this.handleCurrent();
            return;
         default:
            if (args.length < 3) {
               this.error("操作 " + action.name().toLowerCase(Locale.ROOT) + " 需要指定配置名称。");
               this.usage("config " + action.name().toLowerCase(Locale.ROOT) + " <配置>");
               return;
            }

            String configName = args[2];
            switch (action) {
               case LOAD -> this.handleLoad(configName);
               case SAVE -> this.handleSave(configName, true);
               case CREATE -> this.handleCreate(configName);
               case REMOVE -> this.handleRemove(configName);
               default -> this.usage();
            }
      }
   }

   private void handleList() {
      String[] configs = this.getConfigList();
      if (configs.length == 0) {
         this.info("当前没有可用配置。");
      } else {
         this.info("配置列表（" + configs.length + "）：§f" + String.join("§7，§f", configs));
      }
   }

   private void handleOpenFolder() {
      File directory = Client.INSTANCE.getConfigDir();
      // EdMoonlight 1.21: the game runs AWT headless (no java.awt.Desktop); the platform opener starts explorer
      net.minecraft.util.Util.getPlatform().openFile(directory);
      this.success("已打开配置文件夹。");
   }

   private void handleCurrent() {
      String currentConfig = Client.INSTANCE.getConfigManager().getCurrentConfig();
      if (currentConfig != null) {
         this.info("当前配置：§f" + currentConfig);
      } else {
         this.info("当前未加载配置。");
      }
   }

   private void handleLoad(String configName) {
      ModuleConfig cfg = new ModuleConfig(configName);
      if (Client.INSTANCE.getConfigManager().loadConfig(cfg)) {
         Client.INSTANCE.getConfigManager().setCurrentConfig(configName);
         this.success("已加载配置：" + configName + "。");
      } else {
         this.error("无法加载配置：" + configName + "。");
      }
   }

   private boolean handleSave(String configName, boolean notify) {
      boolean saved = Client.INSTANCE.getConfigManager().saveModuleConfig(configName);
      if (notify) {
         if (saved) {
            this.success("已保存并切换为当前配置：" + configName + "。");
         } else {
            this.error("保存配置失败：" + configName + "。");
         }
      }

      return saved;
   }

   private void handleCreate(String configName) {
      File configFile = new File(Client.INSTANCE.getConfigDir(), configName + ".json");

      try {
         if (configFile.createNewFile()) {
            if (this.handleSave(configName, false)) {
               this.success("已创建配置并设为当前配置：" + configName + "。");
            } else {
               configFile.delete();
               this.error("创建配置失败：" + configName + "。");
            }
         } else {
            this.error("配置已存在：" + configName + "。");
         }
      } catch (IOException var4) {
         this.error("创建配置失败：" + configName + "。");
         var4.printStackTrace();
      }
   }

   private void handleRemove(String configName) {
      File configFile = new File(Client.INSTANCE.getConfigDir(), configName + ".json");
      if (!configFile.exists()) {
         this.error("配置不存在：" + configName + "。");
      } else if (configFile.delete()) {
         this.success("已删除配置：" + configName + "。");
      } else {
         this.error("删除配置失败：" + configName + "。");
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
