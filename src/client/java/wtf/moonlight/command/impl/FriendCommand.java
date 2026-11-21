package wtf.moonlight.command.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.config.impl.friend.Friend;
import wtf.moonlight.util.misc.InstanceAccess;

public class FriendCommand extends Command {
   @Override
   public String[] getAliases() {
      return new String[]{"friend", "f", "fr"};
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length == 1) {
         return Arrays.asList("add", "remove", "list", "clear");
      }

      if (args.length == 2) {
         List<String> names = new ArrayList<>();
         if (args[0].equalsIgnoreCase("remove")) {
            for (Friend friend : Client.INSTANCE.getFriendManager().getFriends()) {
               names.add(friend.getUsername());
            }
         }

         return names;
      }

      return Collections.emptyList();
   }

   @Override
   public void execute(String[] arguments) throws CommandExecutionException {
      if (arguments.length == 1) {
         this.usage();
         return;
      }

      String action = arguments[1].toLowerCase();
      if (arguments.length == 2) {
         switch (action) {
            case "clear":
               Client.INSTANCE.getFriendManager().getFriends().clear();
               this.success("已清空好友列表。");
               break;
            case "list":
               if (Client.INSTANCE.getFriendManager().getFriends().isEmpty()) {
                  this.info("好友列表为空。");
               } else {
                  this.info("好友列表（" + Client.INSTANCE.getFriendManager().getFriends().size() + "）：§f"
                     + Client.INSTANCE.getFriendManager().getFriendsName());
               }
               break;
            default:
               this.usage();
         }
         return;
      }

      if (arguments.length != 3) {
         throw new CommandExecutionException(this.getUsage());
      }

      if (arguments[2].contains(InstanceAccess.mc.player.getName().getString())) {
         this.error("不能将自己添加或移除为好友。");
         return;
      }

      switch (action) {
         case "add":
            Client.INSTANCE.getFriendManager().add(arguments[2]);
            this.success("已添加好友：" + arguments[2] + "。");
            break;
         case "remove":
            Client.INSTANCE.getFriendManager().remove(arguments[2]);
            this.success("已移除好友：" + arguments[2] + "。");
            break;
         default:
            this.usage();
      }
   }

   @Override
   public String getUsage() {
      return "friend add <玩家> | friend remove <玩家> | friend list | friend clear";
   }
}
