package wtf.moonlight.script;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.Client;
import wtf.moonlight.gui.hud.HudItem;

/**
 * Lua 脚本系统入口：EdMoonlight/scripts 下的 *.lua（或 子目录/main.lua）各是一个脚本。
 * 负责加载 / 卸载 / 热重载、保存脚本模块和 HUD 的状态（scripts/scripts-state.json）、把客户端事件转给脚本。
 */
public final class ScriptManager {
   private static ScriptManager instance;
   private static final Set<String> RESERVED = Set.of("lib", "data", "examples");
   final File dir;
   final File libDir;
   final File dataDir;
   final ScriptState state;
   private final Map<String, Script> scripts = new LinkedHashMap<>();
   private volatile Script[] active = new Script[0];
   Script console;
   private boolean initialized;

   private ScriptManager() {
      this.dir = new File(Client.INSTANCE.getMainDir(), "scripts");
      this.libDir = new File(this.dir, "lib");
      this.dataDir = new File(this.dir, "data");
      this.state = new ScriptState(new File(this.dir, "scripts-state.json"));
   }

   public static ScriptManager get() {
      if (instance == null) {
         instance = new ScriptManager();
      }

      return instance;
   }

   /** HudManager 用：所有已加载脚本的 HUD 元素（脚本系统没初始化时为空）。 */
   public static List<HudItem> hudItems() {
      List<HudItem> out = new ArrayList<>();
      if (instance != null) {
         for (Script s : instance.active) {
            out.addAll(s.huds);
         }
      }

      return out;
   }

   /** 游戏退出：脚本收到 unload，状态写盘。 */
   public static void shutdownIfLoaded() {
      if (instance != null && instance.initialized) {
         instance.shutdown();
      }
   }

   public void init() {
      this.dir.mkdirs();
      this.libDir.mkdirs();
      ScriptResources.install(this.dir);
      this.state.load();
      Client.INSTANCE.getEventManager().register(new ScriptEvents(this));
      Client.INSTANCE.getCommandManager().cmd.add(new ScriptMainCommand(this));
      Client.INSTANCE.getCommandManager().cmd.add(new ScriptMainCommand.Eval(this));
      this.initialized = true;
      int ok = 0;
      for (File f : this.discover()) {
         Script s = new Script(this, f);
         this.scripts.put(key(s.name), s);
         if (!this.state.disabled(s.name) && this.load(s, false)) {
            ok++;
         }
      }

      this.rebuild();
      Client.LOGGER.info("[Script] {} of {} Lua script(s) loaded from {}", ok, this.scripts.size(), this.dir.getAbsolutePath());
   }

   static String key(String name) {
      return name.toLowerCase(Locale.ROOT);
   }

   public File getDir() {
      return this.dir;
   }

   public Collection<Script> scripts() {
      return this.scripts.values();
   }

   public Script find(String name) {
      return this.scripts.get(key(name));
   }

   Script[] active() {
      return this.active;
   }

   private static final Script[] NONE = new Script[0];

   /** 脚本系统还没初始化时为空数组（原版类里的挂钩可能很早就被调用）。 */
   static Script[] activeScripts() {
      ScriptManager m = instance;
      return m == null ? NONE : m.active;
   }

   void markDirty() {
      this.state.dirty = true;
   }

   List<File> discover() {
      List<File> out = new ArrayList<>();
      File[] fs = this.dir.listFiles();
      if (fs == null) {
         return out;
      }

      Arrays.sort(fs);
      for (File f : fs) {
         if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".lua")) {
            out.add(f);
         } else if (f.isDirectory() && !RESERVED.contains(f.getName().toLowerCase(Locale.ROOT))) {
            File main = new File(f, "main.lua");
            if (main.isFile()) {
               out.add(main);
            }
         }
      }

      return out;
   }

   void rebuild() {
      List<Script> list = new ArrayList<>();
      for (Script s : this.scripts.values()) {
         if (s.loaded) {
            list.add(s);
         }
      }

      if (this.console != null && this.console.loaded) {
         list.add(this.console);
      }

      this.active = list.toArray(new Script[0]);
   }

   /** ClickGUI Scripts 分类的 Folder 按钮 / .script folder：用系统文件管理器打开脚本目录。 */
   public static void openFolder() {
      File dir = get().dir;
      dir.mkdirs();
      Thread t = new Thread(() -> {
         try {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)) {
               java.awt.Desktop.getDesktop().open(dir);
               return;
            }
         } catch (Exception ignored) {
         }

         try {
            new ProcessBuilder(System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win") ? "explorer" : "xdg-open", dir.getAbsolutePath()).start();
         } catch (Exception e) {
            ScriptLog.chat("§7folder: §f" + dir.getAbsolutePath());
         }
      }, "EdMoonlight-OpenFolder");
      t.setDaemon(true);
      t.start();
   }

   /** Reload 按钮。 */
   public static void reloadAllScripts() {
      if (instance != null && instance.initialized) {
         instance.reloadAll();
      }
   }

   /** AI Prompt 按钮 / .script prompt：把给 AI 用的脚本系统说明（scripts/AI_PROMPT.md）复制到剪贴板。 */
   public static void copyAiPrompt() {
      File f = new File(get().dir, "AI_PROMPT.md");
      try {
         String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
         net.minecraft.client.Minecraft.getInstance().keyboardHandler.setClipboard(text);
         wtf.moonlight.gui.notification.NotificationManager.post(
            wtf.moonlight.gui.notification.NotificationType.OKAY, "AI prompt copied", "Paste it into your AI chat, then describe the script you want"
         );
      } catch (Exception e) {
         ScriptLog.chat("§cno " + f.getAbsolutePath() + " (" + e.getMessage() + ")");
      }
   }

   static void refreshGui() {
      if (Client.INSTANCE.getDropdownGUI() != null) {
         Client.INSTANCE.getDropdownGUI().refreshModules();
      }
   }

   // ---------------------------------------------------------------- 加载 / 卸载

   boolean load(Script s, boolean announce) {
      if (s.loaded) {
         this.unload(s, false);
      }

      boolean ok = s.load();
      if (!ok) {
         ScriptLog.chat("§c" + s.name + " failed to load: §f" + String.valueOf(s.loadError).split("\n", 2)[0]);
         Client.LOGGER.warn("[Script] {} failed to load: {}", s.name, s.loadError);
         this.rebuild();
         refreshGui();
         return false;
      }

      this.state.apply(s);
      ScriptRegister.moduleCommands(s);
      this.rebuild();
      s.fire("load", LuaValue.NONE);
      refreshGui();
      if (announce) {
         ScriptLog.chat("§a" + s.name + " loaded§7 (" + s.modules.size() + " modules, " + s.huds.size() + " huds)");
      }

      return true;
   }

   void unload(Script s, boolean announce) {
      if (!s.loaded) {
         return;
      }

      this.state.capture(s);
      s.unload();
      this.rebuild();
      refreshGui();
      this.state.save();
      if (announce) {
         ScriptLog.chat("§7" + s.name + " unloaded");
      }
   }

   /** 按名字重载；名字找不到时先重新扫一遍目录（刚新建的文件）。 */
   boolean reload(String name, boolean announce) {
      Script s = this.find(name);
      if (s == null) {
         this.rescan(false);
         s = this.find(name);
      }

      if (s == null || s.file == null) {
         ScriptLog.chat("§cno script '" + name + "'");
         return false;
      }

      return this.load(s, announce);
   }

   void unload(String name, boolean announce) {
      Script s = this.find(name);
      if (s != null) {
         this.unload(s, announce);
      }
   }

   void reloadAll() {
      for (Script s : new ArrayList<>(this.scripts.values())) {
         if (s.loaded) {
            this.unload(s, false);
         }
      }

      this.rescan(false);
      int ok = 0;
      for (Script s : this.scripts.values()) {
         if (!this.state.disabled(s.name) && this.load(s, false)) {
            ok++;
         }
      }

      ScriptLog.chat("§a" + ok + "§7/" + this.scripts.size() + " scripts loaded");
   }

   /** disabled = 不自动加载（持久保存）。 */
   void setDisabled(Script s, boolean disabled) {
      this.state.setDisabled(s.name, disabled);
      if (disabled) {
         this.unload(s, true);
      } else {
         this.load(s, true);
      }

      this.state.save();
   }

   /** 目录有变化：新文件加载、改过的文件重载、删掉的卸载。autoLoad=false 时只登记不加载。 */
   void rescan(boolean autoLoad) {
      Set<String> seen = new HashSet<>();
      long now = System.currentTimeMillis();
      for (File f : this.discover()) {
         Script probe = new Script(this, f);
         String k = key(probe.name);
         seen.add(k);
         Script s = this.scripts.get(k);
         if (s == null || !s.file.equals(f)) {
            this.scripts.put(k, probe);
            if (autoLoad && !this.state.disabled(probe.name)) {
               this.load(probe, true);
            }
         } else if (autoLoad && f.lastModified() != s.lastModified && now - f.lastModified() > 300L) {
            if (this.state.disabled(s.name)) {
               s.lastModified = f.lastModified();
            } else {
               this.load(s, true);
            }
         }
      }

      Iterator<Map.Entry<String, Script>> it = this.scripts.entrySet().iterator();
      while (it.hasNext()) {
         Map.Entry<String, Script> e = it.next();
         if (!seen.contains(e.getKey())) {
            this.unload(e.getValue(), true);
            it.remove();
         }
      }

      this.rebuild();
   }

   void shutdown() {
      for (Script s : this.scripts.values()) {
         if (s.loaded) {
            this.state.capture(s);
            s.unload();
         }
      }

      if (this.console != null && this.console.loaded) {
         this.console.unload();
      }

      this.state.save();
   }
}
