package wtf.moonlight.script;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.mozilla.javascript.RhinoException;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;

/** .script <list|reload|load|unload|enable|disable|info|new|folder|autoreload> 和 .js <代码>。 */
final class ScriptMainCommand extends Command {
   private static final List<String> SUBS = List.of("list", "reload", "load", "unload", "enable", "disable", "info", "new", "folder", "prompt", "autoreload");
   private final ScriptManager manager;

   ScriptMainCommand(ScriptManager manager) {
      this.manager = manager;
   }

   @Override
   public String[] getAliases() {
      return new String[]{"script", "scripts"};
   }

   @Override
   public String getUsage() {
      return "script <list|reload [名称]|load|unload|enable|disable|info <名称>|new <名称>|folder|prompt|autoreload [on|off]>";
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length == 1) {
         return SUBS;
      }

      if (args.length == 2 && !args[0].equalsIgnoreCase("new") && !args[0].equalsIgnoreCase("folder")) {
         if (args[0].equalsIgnoreCase("autoreload")) {
            return List.of("on", "off");
         }

         List<String> names = new ArrayList<>();
         for (Script s : this.manager.scripts()) {
            names.add(s.name);
         }

         return names;
      }

      return Collections.emptyList();
   }

   private Script need(String[] a) throws CommandExecutionException {
      if (a.length < 3) {
         throw new CommandExecutionException(this.getUsage());
      }

      Script s = this.manager.find(a[2]);
      if (s == null) {
         this.manager.rescan(false);
         s = this.manager.find(a[2]);
      }

      if (s == null) {
         throw new CommandExecutionException("未找到脚本“" + a[2] + "”。脚本目录：" + this.manager.dir.getAbsolutePath());
      }

      return s;
   }

   @Override
   public void execute(String[] a) throws CommandExecutionException {
      String sub = a.length > 1 ? a[1].toLowerCase() : "list";
      switch (sub) {
         case "list" -> this.list();
         case "reload" -> {
            if (a.length > 2) {
               this.manager.reload(a[2], true);
            } else {
               this.manager.reloadAll();
            }
         }
         case "load", "enable" -> this.manager.setDisabled(this.need(a), false);
         case "disable" -> this.manager.setDisabled(this.need(a), true);
         case "unload" -> this.manager.unload(this.need(a), true);
         case "info" -> this.info(this.need(a));
         case "new" -> this.create(a);
         case "folder", "open" -> ScriptManager.openFolder();
         case "prompt", "ai" -> ScriptManager.copyAiPrompt();
         case "autoreload" -> {
            boolean on = a.length > 2 ? a[2].equalsIgnoreCase("on") || a[2].equalsIgnoreCase("true") : !this.manager.state.autoReload();
            this.manager.state.setAutoReload(on);
            ScriptLog.chat("§7脚本自动重载已" + (on ? "§a开启" : "§c关闭") + "§7。");
         }
         default -> throw new CommandExecutionException(this.getUsage());
      }
   }

   private void list() {
      if (this.manager.scripts().isEmpty()) {
         ScriptLog.chat("§7当前没有脚本。请将 .js 文件放入 §f" + this.manager.dir.getAbsolutePath() + "§7，或输入 §f.script new <名称> §7创建。");
         return;
      }

      ScriptLog.chat("§7脚本列表（共 §f" + this.manager.scripts().size() + " §7个）：");
      for (Script s : this.manager.scripts()) {
         String status = s.suspended ? "§6已停止" : s.loaded ? "§a已加载" : this.manager.state.disabled(s.name) ? "§8已禁用" : s.loadError != null ? "§c加载失败" : "§7未加载";
         String details = s.loaded ? " §8（§7" + s.modules.size() + " 个模块，" + s.huds.size() + " 个 HUD，" + s.commands.size() + " 条指令§8）" : "";
         ScriptLog.chat("§f" + s.name + " §8— " + status + details);
      }
   }

   private void info(Script s) {
      ScriptLog.chat("§f" + s.name + (s.version.isEmpty() ? "" : " §7v" + s.version) + (s.author.isEmpty() ? "" : " §7作者：" + s.author));
      if (!s.info.isEmpty()) {
         ScriptLog.chat("§7" + s.info);
      }

      ScriptLog.chat("§7文件：§f" + (s.file == null ? "-" : s.file.getAbsolutePath()));
      for (ScriptModule m : s.modules) {
         ScriptLog.chat("§7模块：§f" + m.getName() + " §8（§7" + m.getCategory().getName() + "，" + (m.isEnabled() ? "§a已开启" : "§c已关闭") + "§8）");
      }

      for (ScriptHud h : s.huds) {
         ScriptLog.chat("§7HUD：§f" + h.name);
      }

      ScriptLog.chat("§7事件：§f" + String.join(", ", s.listeners.names()) + " §7；定时器：§f" + s.scheduler.size());
      if (s.loadError != null) {
         ScriptLog.chat("§c错误：§f" + s.loadError.split("\n", 2)[0]);
      }
   }

   private void create(String[] a) throws CommandExecutionException {
      if (a.length < 3 || !a[2].matches("[A-Za-z0-9_\\-]+")) {
         throw new CommandExecutionException("用法：.script new <名称>（仅支持字母、数字、_ 和 -）");
      }

      File f = new File(this.manager.dir, a[2] + ".js");
      if (f.exists()) {
         throw new CommandExecutionException("脚本文件已存在：" + f.getName());
      }

      try (InputStream in = ScriptMainCommand.class.getResourceAsStream(ScriptResources.ROOT + "template.js")) {
         String text = in == null ? "// " + a[2] + "\n" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
         Files.write(f.toPath(), text.replace("{{name}}", a[2]).getBytes(java.nio.charset.StandardCharsets.UTF_8));
      } catch (Exception e) {
         throw new CommandExecutionException("创建脚本失败：" + e.getMessage());
      }

      ScriptLog.chat("§a脚本已创建：§f" + f.getAbsolutePath());
      this.manager.reload(a[2], true);
   }

   /** .js <代码>：在控制台脚本里执行（变量保留到 .js reset），表达式会打印结果。 */
   static final class Eval extends Command {
      private final ScriptManager manager;

      Eval(ScriptManager manager) {
         this.manager = manager;
      }

      @Override
      public String[] getAliases() {
         return new String[]{"js", "lua", "eval"};
      }

      @Override
      public String getUsage() {
         return "js <代码> | js reset（清空控制台）";
      }

      @Override
      public void execute(String[] a) throws CommandExecutionException {
         if (a.length < 2) {
            throw new CommandExecutionException(this.getUsage());
         }

         String code = String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length));
         if (code.equals("reset") && this.manager.console != null) {
            this.manager.console.unload();
            this.manager.console = null;
            this.manager.rebuild();
            ScriptManager.refreshGui();
            ScriptLog.chat("§7脚本控制台已重置。");
            return;
         }

         if (this.manager.console == null) {
            this.manager.console = new Script(this.manager, "console", this.manager.dir);
            this.manager.console.initConsole();
            this.manager.rebuild();
         }

         try {
            String r = this.manager.console.eval(code);
            if (r != null && !r.isEmpty() && !r.equals("null") && !r.equals("undefined")) {
               ScriptLog.chat("§7= §f" + r);
            }
         } catch (RhinoException e) {
            ScriptLog.chat("§c执行失败：§f" + e.getMessage().split("\n", 2)[0]);
         }

         this.manager.rebuild();
         ScriptManager.refreshGui();
      }
   }
}
