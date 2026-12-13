package wtf.moonlight.command.impl;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import net.minecraft.client.Minecraft;
import wtf.moonlight.config.CloudConfigStore;
import wtf.moonlight.config.impl.ModuleConfig;

public class ConfigCommand extends Command {
   private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault());

   @Override
   public String getUsage() {
      return "config <load|save|create|remove|publish> <配置> | config list | config openfolder | config current"
         + " | config market [过滤词|open] | config <get|try|share|unpublish> <名字|分享码> | config revert";
   }

   @Override
   public String[] getAliases() {
      return new String[]{"config", "cf", "preset"};
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length == 1) {
         return prefix(Arrays.asList("load", "save", "list", "create", "remove", "openfolder", "current",
            "publish", "market", "get", "try", "share", "unpublish", "revert"), args[0]);
      }

      if (args.length == 2) {
         String action = args[0].toLowerCase(Locale.ROOT);
         if (action.equals("load") || action.equals("remove")) {
            return Arrays.asList(this.getConfigList());
         }

         if (action.equals("publish")) {
  // 发布是公开操作：只按前缀补全，避免把缩写展开成别的配置发出去
            return prefix(Arrays.asList(this.getConfigList()), args[1]);
         }

  // 市场里的名字只按前缀补全：命令管理器会把唯一匹配展开，按“包含”展开可能下架 / 下载到别的配置
         CloudConfigStore store = CloudConfigStore.get();
         List<String> names = new ArrayList<>();
         switch (action) {
            case "get", "try", "share" -> store.entries().forEach(e -> names.add(e.name()));
            case "unpublish" -> store.entries().forEach(e -> {
               if (store.isMine(e)) {
                  names.add(e.name());
               }
            });
            case "market" -> names.add("open");
            default -> {
            }
         }

         return prefix(names.stream().distinct().toList(), args[1]);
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
         case MARKET:
            this.handleMarket(args.length > 2 ? args[2] : "");
            return;
         case REVERT:
            if (CloudConfigStore.revertTrial()) {
               this.success("已撤销试用，回到原来的设置。");
            } else {
               this.info("现在没有在试用市场配置。");
            }

            return;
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
               case PUBLISH, UPLOAD -> this.handlePublish(configName);
               case GET -> this.handleGet(configName, false);
               case TRY -> this.handleGet(configName, true);
               case SHARE -> this.handleShare(configName);
               case UNPUBLISH -> this.handleUnpublish(configName);
               default -> this.usage();
            }
      }
   }

   private static List<String> prefix(List<String> candidates, String token) {
      String t = token.toLowerCase(Locale.ROOT);
      List<String> out = new ArrayList<>();
      for (String c : candidates) {
         if (c.toLowerCase(Locale.ROOT).startsWith(t)) {
            out.add(c);
         }
      }

      return out;
   }

   private static void main(Runnable r) {
      Minecraft.getInstance().execute(r);
   }

  // ---------------------------------------------------------------- 配置市场（登录沿用 IRC 的网站账号）

   private void handleMarket(String filter) {
      if (filter.equalsIgnoreCase("open")) {
         Client.INSTANCE.getDropdownGUI().openMarket();
         return;
      }

      CloudConfigStore store = CloudConfigStore.get();
      store.refresh().whenComplete((changed, err) -> main(() -> {
         String f = filter.toLowerCase(Locale.ROOT);
         List<CloudConfigStore.Entry> rows = new ArrayList<>();
         for (CloudConfigStore.Entry e : store.entries()) {
            if (f.isEmpty() || e.name().toLowerCase(Locale.ROOT).contains(f) || e.by().toLowerCase(Locale.ROOT).contains(f)) {
               rows.add(e);
            }
         }

         if (store.status() == CloudConfigStore.Status.OFFLINE) {
            this.info("离线，显示本地缓存（" + store.lastError() + "）");
         }

         if (rows.isEmpty()) {
            this.info("市场里没有配置" + (f.isEmpty() ? "。" : "匹配 " + filter + "。"));
            return;
         }

         this.info("配置市场（" + rows.size() + "）：");
         for (int i = 0; i < Math.min(20, rows.size()); i++) {
            CloudConfigStore.Entry e = rows.get(i);
            this.info("§f" + e.name() + " §7by " + (store.isMine(e) ? "§a" : "§b") + e.by() + " §7" + Math.max(1L, e.size() / 1024L) + "KB "
               + TIME.format(Instant.ofEpochSecond(e.time())) + " §8" + CloudConfigStore.shareCode(e));
         }

         if (rows.size() > 20) {
            this.info("……还有 " + (rows.size() - 20) + " 个，加过滤词缩小范围。");
         }
      }));
   }

   private void handlePublish(String name) {
      CloudConfigStore store = CloudConfigStore.get();
      if (!store.loggedIn()) {
         this.error("发布需要登录，和 IRC 是同一个账号：.irc login");
         return;
      }

      if (!CloudConfigStore.validName(name)) {
         this.error("市场里的名字只能是 1–32 个字母、数字、汉字、_、-。先 .config save <新名字> 再发布。");
         return;
      }

      if (name.equalsIgnoreCase(Client.INSTANCE.getConfigManager().getCurrentConfig())) {
         Client.INSTANCE.getConfigManager().saveModuleConfig(name);
      }

      byte[] bytes;
      try {
         bytes = CloudConfigStore.snapshotLocal(name);
      } catch (IOException e) {
         this.error("发布失败：" + e.getMessage());
         return;
      }

      this.info("正在发布 " + name + "（" + Math.max(1, bytes.length / 1024) + " KB）…");
      store.upload(name, bytes).whenComplete((entry, err) -> main(() -> {
         if (err != null) {
            this.error("发布失败：" + CloudConfigStore.describe(err));
         } else {
            this.success("已发布 " + entry.name() + "，分享码 " + CloudConfigStore.shareCode(entry) + "（别人 .config get " + CloudConfigStore.shareCode(entry) + "）。");
         }
      }));
   }

  /** get：下载并存成本地配置；try：只应用到内存。 */
   private void handleGet(String key, boolean tryOnly) {
      CloudConfigStore store = CloudConfigStore.get();
      store.refresh().whenComplete((changed, refreshErr) -> main(() -> {
         CloudConfigStore.Entry e = store.find(key);
         if (e == null) {
            this.error("市场里找不到：" + key + "（.config market 查看）");
            return;
         }

         store.fetchEntry(e.id()).whenComplete((payload, err) -> main(() -> {
            if (err != null) {
               this.error("下载失败，保留本地配置：" + CloudConfigStore.describe(err));
               return;
            }

            try {
               if (tryOnly) {
                  try {
                     CloudConfigStore.startTrial(e, payload);
                  } catch (RuntimeException ex) {
                     CloudConfigStore.revertTrial();
                     throw ex;
                  }

                  this.success("正在试用 " + e.name() + " by " + e.by() + "（不写盘；.config revert 恢复，.config get " + e.name() + " 留下）。");
               } else {
                  String saved = CloudConfigStore.saveLocal(payload, e.name());
                  this.success("已存为本地配置 " + saved + "，.config load " + saved + " 使用。");
               }
            } catch (IOException | RuntimeException ex) {
               this.error(tryOnly ? "配置不兼容，已忽略。" : "保存失败：" + ex.getMessage());
            }
         }));
      }));
   }

   private void handleShare(String key) {
      CloudConfigStore.Entry e = CloudConfigStore.get().find(key);
      if (e == null) {
         this.error("市场里找不到：" + key + "（先 .config publish " + key + "）");
         return;
      }

      String text = ".config get " + CloudConfigStore.shareCode(e);
      Minecraft.getInstance().keyboardHandler.setClipboard(text);
      this.success("已复制到剪贴板：" + text);
   }

   private void handleUnpublish(String name) {
      CloudConfigStore store = CloudConfigStore.get();
      if (!store.loggedIn()) {
         this.error("下架需要登录：.irc login");
         return;
      }

      store.delete(name).whenComplete((ok, err) -> main(() -> {
         if (err != null) {
            this.error("下架失败：" + CloudConfigStore.describe(err));
         } else if (ok) {
            this.success("已从市场下架 " + name + "（本地配置不受影响）。");
         } else {
            this.info("你在市场里没有叫 " + name + " 的配置。");
         }
      }));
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
      CURRENT,
      PUBLISH,
      UPLOAD,
      MARKET,
      GET,
      TRY,
      SHARE,
      UNPUBLISH,
      REVERT;

      public static ConfigCommand.Action fromString(String action) {
         try {
            return valueOf(action.toUpperCase());
         } catch (IllegalArgumentException var2) {
            return null;
         }
      }
   }
}
