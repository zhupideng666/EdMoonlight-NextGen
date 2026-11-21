package wtf.moonlight.script;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.luaj.vm2.LuaError;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;

/** .script <list|reload|load|unload|enable|disable|info|new|folder|autoreload> 和 .lua <代码>。 */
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
      return "script <list|reload [name]|load|unload|enable|disable|info <name>|new <name>|folder|prompt|autoreload [on|off]>";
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
         throw new CommandExecutionException("no script '" + a[2] + "' in " + this.manager.dir.getAbsolutePath());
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
            ScriptLog.chat("auto reload " + (on ? "§aon" : "§coff"));
         }
         default -> throw new CommandExecutionException(this.getUsage());
      }
   }

   private void list() {
      if (this.manager.scripts().isEmpty()) {
         ScriptLog.chat("§7no scripts. Put .lua files in §f" + this.manager.dir.getAbsolutePath() + " §7(.script new <name>)");
         return;
      }

      for (Script s : this.manager.scripts()) {
         String status = s.suspended ? "§6stopped" : s.loaded ? "§aloaded" : this.manager.state.disabled(s.name) ? "§8disabled" : s.loadError != null ? "§cerror" : "§7off";
         ScriptLog.chat("§f" + s.name + " " + status + (s.loaded ? " §7" + s.modules.size() + "m " + s.huds.size() + "h " + s.commands.size() + "c" : ""));
      }
   }

   private void info(Script s) {
      ScriptLog.chat("§f" + s.name + (s.version.isEmpty() ? "" : " §7v" + s.version) + (s.author.isEmpty() ? "" : " §7by " + s.author));
      if (!s.info.isEmpty()) {
         ScriptLog.chat("§7" + s.info);
      }

      ScriptLog.chat("§7file: §f" + (s.file == null ? "-" : s.file.getAbsolutePath()));
      for (ScriptModule m : s.modules) {
         ScriptLog.chat("§7module §f" + m.getName() + " §7(" + m.getCategory().getName() + ", " + (m.isEnabled() ? "§aon" : "§coff") + "§7)");
      }

      for (ScriptHud h : s.huds) {
         ScriptLog.chat("§7hud §f" + h.name);
      }

      ScriptLog.chat("§7events: §f" + String.join(", ", s.listeners.names()) + " §7timers: §f" + s.scheduler.size());
      if (s.loadError != null) {
         ScriptLog.chat("§cerror: §f" + s.loadError.split("\n", 2)[0]);
      }
   }

   private void create(String[] a) throws CommandExecutionException {
      if (a.length < 3 || !a[2].matches("[A-Za-z0-9_\\-]+")) {
         throw new CommandExecutionException("script new <name> (letters, digits, _ and -)");
      }

      File f = new File(this.manager.dir, a[2] + ".lua");
      if (f.exists()) {
         throw new CommandExecutionException(f.getName() + " already exists");
      }

      try (InputStream in = ScriptMainCommand.class.getResourceAsStream(ScriptResources.ROOT + "template.lua")) {
         String text = in == null ? "-- " + a[2] + "\n" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
         Files.write(f.toPath(), text.replace("{{name}}", a[2]).getBytes(java.nio.charset.StandardCharsets.UTF_8));
      } catch (Exception e) {
         throw new CommandExecutionException(e.toString());
      }

      ScriptLog.chat("§acreated §f" + f.getAbsolutePath());
      this.manager.reload(a[2], true);
   }

   /** .lua <代码>：在控制台脚本里执行（变量保留到 .lua reset），表达式会打印结果。 */
   static final class Eval extends Command {
      private final ScriptManager manager;

      Eval(ScriptManager manager) {
         this.manager = manager;
      }

      @Override
      public String[] getAliases() {
         return new String[]{"lua", "eval"};
      }

      @Override
      public String getUsage() {
         return "lua <code>  (lua reset clears the console)";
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
            ScriptLog.chat("§7console reset");
            return;
         }

         if (this.manager.console == null) {
            this.manager.console = new Script(this.manager, "console", this.manager.dir);
            this.manager.console.initConsole();
            this.manager.rebuild();
         }

         try {
            String r = this.manager.console.eval(code);
            if (r != null && !r.isEmpty() && !r.equals("nil")) {
               ScriptLog.chat("§7= §f" + r);
            }
         } catch (LuaError e) {
            ScriptLog.chat("§c" + e.getMessage().split("\n", 2)[0]);
         }

         this.manager.rebuild();
         ScriptManager.refreshGui();
      }
   }
}
