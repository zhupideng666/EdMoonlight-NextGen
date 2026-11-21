package wtf.moonlight.command.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import wtf.moonlight.command.Command;
import wtf.moonlight.irc.IrcClient;
import wtf.moonlight.irc.IrcTitles;
import wtf.moonlight.module.impl.misc.IRC;

/**
 * .irc chat <message> sends to EdMoonlight IRC; .irc list shows who is online; .irc login / logout;
 * .irc title [list | buy <text> [colour] | wear <#> | off] manages custom titles (1 point each, see IrcTitles).
 */
public class IrcCommand extends Command {
   @Override
   public String[] getAliases() {
      return new String[]{"irc"};
   }

   private static final List<String> SUBCOMMANDS = List.of("chat", "list", "login", "logout", "title");
   private static final List<String> TITLE_SUBCOMMANDS = List.of("list", "buy", "wear", "off");

   /** Sub commands (and title colours) are completed; message words after "chat" are never touched. */
   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length == 1) {
         return SUBCOMMANDS;
      }
      if (args[0].equalsIgnoreCase("title")) {
         if (args.length == 2) {
            return TITLE_SUBCOMMANDS;
         }
         if (args.length == 4 && args[1].equalsIgnoreCase("buy")) {
            return IrcTitles.COLORS;
         }
      }
      return List.of();
   }

   @Override
   public void execute(String[] arguments) {
      IRC irc = IRC.get();
      if (arguments.length < 2) {
         this.usage();
         return;
      }

      if (irc != null && arguments.length == 2 && arguments[1].equalsIgnoreCase("login")) {
         irc.login();
         return;
      }

      if (irc != null && arguments.length == 2 && arguments[1].equalsIgnoreCase("logout")) {
         irc.logout();
         return;
      }

      if (irc != null && arguments[1].equalsIgnoreCase("title")) {
         this.title(irc, Arrays.copyOfRange(arguments, 2, arguments.length));
         return;
      }

      if (irc == null || !irc.isEnabled()) {
         this.error("IRC 模块未开启，请先在 Misc > IRC 中开启。");
         return;
      }

      IrcClient client = irc.getClient();
      if (!client.isConnected()) {
         this.error("IRC 尚未连接，请稍后重试。");
         return;
      }

      if (arguments.length == 2 && (arguments[1].equalsIgnoreCase("list") || arguments[1].equalsIgnoreCase("online"))) {
         List<String> parts = new ArrayList<>();
         for (IrcClient.User user : client.getUsers()) {
            String friend = IRC.isIrcFriend(user.name()) ? " §a[好友]" : "";
            parts.add(user.display() + (user.server().isEmpty() ? "" : " §8" + user.server()) + friend);
         }

         parts.sort(String.CASE_INSENSITIVE_ORDER);
         this.info("在线用户（" + parts.size() + "）：§f" + String.join("§7，", parts));
         return;
      }

      if (!arguments[1].equalsIgnoreCase("chat")) {
         this.usage();
         return;
      }

      String message = String.join(" ", Arrays.copyOfRange(arguments, 2, arguments.length)).trim();
      if (message.isEmpty()) {
         this.usage("irc chat <消息>");
         return;
      }
      if (!client.isSignedIn()) {
         this.error("只有已登录 EdMoonlight 网站账户的玩家才能聊天，请先输入 §f.irc login§c。");
         return;
      }

      client.sendChat(message);
   }

   /** Works without the IRC module on: titles live on the website account, only the IRC sign-in token is needed. */
   private void title(IRC irc, String[] args) {
      String sub = args.length == 0 ? "list" : args[0].toLowerCase(java.util.Locale.ROOT);
      switch (sub) {
         case "list" -> IrcTitles.list(irc.getClient().getAuth(), IRC::print);
         case "buy" -> {
            if (args.length < 2 || args.length > 3) {
               this.usage("irc title buy <称号文字> [颜色]");
               return;
            }
            IrcTitles.buy(irc.getClient().getAuth(), args[1], args.length == 3 ? args[2] : null, IRC::print);
         }
         case "wear" -> {
            Integer id = args.length == 2 ? parseId(args[1]) : null;
            if (id == null) {
               this.usage("irc title wear <编号>");
               return;
            }
            IrcTitles.wear(irc.getClient().getAuth(), id, IRC::print);
         }
         case "off" -> IrcTitles.wear(irc.getClient().getAuth(), null, IRC::print);
         default -> this.usage("irc title [list | buy <称号> [颜色] | wear <编号> | off]");
      }
   }

   private static Integer parseId(String s) {
      try {
         int id = Integer.parseInt(s.startsWith("#") ? s.substring(1) : s);
         return id > 0 ? id : null;
      } catch (NumberFormatException e) {
         return null;
      }
   }

   @Override
   public String getUsage() {
      return "irc chat <消息> | irc list | irc login | irc logout | irc title [list | buy <称号> [颜色] | wear <编号> | off]";
   }
}
