package wtf.moonlight.command.impl;

import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.util.DebugUtil;

public final class HelpCommand extends Command {
   private static final List<String> GROUPS = List.of("基础", "管理", "功能", "脚本");

   @Override
   public String[] getAliases() {
      return new String[]{"help", "h"};
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length != 1) {
         return List.of();
      }

      List<String> names = new ArrayList<>();
      for (Command command : Client.INSTANCE.getCommandManager().cmd) {
         if (!(command instanceof ModuleCommand)) {
            names.add(command.getAliases()[0]);
         }
      }

      return names;
   }

   @Override
   public void execute(String[] arguments) {
      if (arguments.length == 1) {
         this.printOverview();
      } else if (arguments.length == 2) {
         this.printDetails(arguments[1]);
      } else {
         this.usage();
      }
   }

   private void printOverview() {
      List<Command> commands = namedCommands();
      this.info("§d§l指令帮助 §8· §7共 " + commands.size() + " 条指令");
      for (String group : GROUPS) {
         line("");
         line("§d" + group);
         for (Command command : commands) {
            if (group(command).equals(group)) {
               line("  §f." + command.getAliases()[0] + aliases(command) + " §8— §7" + description(command));
            }
         }
      }

      line("");
      line("§7输入 §f.help <指令> §7查看参数与详细用法。");
   }

   private void printDetails(String name) {
      Command command = findCommand(name);
      if (command == null) {
         this.error("未找到指令：" + name + "。");
         return;
      }

      this.info("§d§l指令详情 §8· §f." + command.getAliases()[0]);
      line("  §7说明：§f" + description(command));
      if (command.getAliases().length > 1) {
         line("  §7别名：§f" + String.join("§7, §f", command.getAliases()));
      }

      line("  §7用法：");
      for (String usage : detailedUsages(command)) {
         line("    §f" + usage);
      }
   }

   private static List<Command> namedCommands() {
      List<Command> commands = new ArrayList<>();
      for (Command command : Client.INSTANCE.getCommandManager().cmd) {
         if (!(command instanceof ModuleCommand)) {
            commands.add(command);
         }
      }

      return commands;
   }

   private static Command findCommand(String name) {
      for (Command command : Client.INSTANCE.getCommandManager().cmd) {
         for (String alias : command.getAliases()) {
            if (alias.equalsIgnoreCase(name) || alias.replace(" ", "").equalsIgnoreCase(name)) {
               return command;
            }
         }
      }

      return null;
   }

   private static String aliases(Command command) {
      StringBuilder result = new StringBuilder();
      for (int i = 1; i < command.getAliases().length; i++) {
         result.append("§8 /").append(command.getAliases()[i]);
      }

      return result.toString();
   }

   private static String group(Command command) {
      return switch (command.getAliases()[0]) {
         case "help", "toggle", "bind", "hide" -> "基础";
         case "friend", "config", "killsay", "release" -> "管理";
         case "victory", "music", "irc", "moon" -> "功能";
         default -> "脚本";
      };
   }

   private static String description(Command command) {
      if (command instanceof ModuleCommand) {
         return "设置模块参数";
      }

      return switch (command.getAliases()[0]) {
         case "help" -> "查看指令帮助";
         case "toggle" -> "开启或关闭模块";
         case "bind" -> "查询或设置模块按键";
         case "hide" -> "隐藏或显示模块";
         case "friend" -> "管理好友列表";
         case "config" -> "管理客户端配置";
         case "killsay" -> "管理击杀播报文本";
         case "release" -> "打包客户端发布文件";
         case "victory" -> "预览胜利动画";
         case "moon" -> "领取今日的月亮签语";
         case "music" -> "搜索并播放音乐";
         case "irc" -> "使用 IRC 聊天";
         case "script" -> "管理 JavaScript 脚本";
         case "js" -> "执行 JavaScript 代码";
         default -> "脚本自定义指令";
      };
   }

   private static List<String> detailedUsages(Command command) {
      return switch (command.getAliases()[0]) {
         case "help" -> List.of(".help", ".help <指令>");
         case "toggle" -> List.of(".toggle <模块>");
         case "bind" -> List.of(".bind <模块> <按键>", ".bind list", ".bind clear");
         case "hide" -> List.of(".hide <模块>", ".hide list", ".hide clear");
         case "friend" -> List.of(".friend add <玩家>", ".friend remove <玩家>", ".friend list", ".friend clear");
         case "config" -> List.of(
            ".config load <配置>", ".config save <配置>", ".config create <配置>", ".config remove <配置>",
            ".config list", ".config current", ".config openfolder"
         );
         case "killsay" -> List.of(
            ".killsay [edit]", ".killsay mode <Edge|EdMoonlight|Custom>", ".killsay list",
            ".killsay add <文本>", ".killsay set <序号> <文本>", ".killsay insert <序号> <文本>",
            ".killsay remove <序号>", ".killsay move <原序号> <新序号>", ".killsay swap <序号A> <序号B>",
            ".killsay renumber", ".killsay preview [连杀数] [玩家名]", ".killsay openfolder"
         );
         case "release" -> List.of(".release", ".release settings saveconfig <on|off>");
         case "victory" -> List.of(".victory");
         case "moon" -> List.of(".moon", ".moon help");
         case "music" -> List.of(
            ".music login / logout / status", ".music search <关键词>", ".music play <序号>",
            ".music toggle / next / prev / stop", ".music vol <0-100>", ".music mode <seq|one|shuffle>",
            ".music quality <standard|higher|exhigh|lossless>", ".music bind <动作> <按键|none>",
            ".music hotkeys <on|off>", ".music island <off|mini|card>"
         );
         case "irc" -> List.of(".irc chat <消息>", ".irc list", ".irc login", ".irc logout");
         case "script" -> List.of(
            ".script list", ".script reload [名称]", ".script load <名称>", ".script unload <名称>",
            ".script enable <名称>", ".script disable <名称>", ".script info <名称>", ".script new <名称>",
            ".script folder", ".script prompt", ".script autoreload [on|off]"
         );
         case "js" -> List.of(".js <代码>", ".js reset");
         default -> splitUsage(command.getUsage());
      };
   }

   private static List<String> splitUsage(String usage) {
      List<String> result = new ArrayList<>();
      for (String part : usage.split(" \\| ")) {
         result.add("." + part);
      }

      return result;
   }

   private static void line(String message) {
      DebugUtil.sendMessage(message, false);
   }

   @Override
   public String getUsage() {
      return "help [指令]";
   }
}
