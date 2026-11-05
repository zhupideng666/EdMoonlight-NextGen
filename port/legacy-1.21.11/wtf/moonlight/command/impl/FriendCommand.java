package wtf.moonlight.command.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.config.impl.friend.Friend;
import wtf.moonlight.util.DebugUtil;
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
         DebugUtil.sendMessage("Usage: " + this.getUsage());
      } else {
         String lowerCase = arguments[1].toLowerCase();
         if (arguments.length == 2) {
            switch (lowerCase) {
               case "clear":
                  DebugUtil.sendMessage("Cleared all friended players");
                  Client.INSTANCE.getFriendManager().getFriends().clear();
                  break;
               case "list":
                  if (!Client.INSTANCE.getFriendManager().getFriends().isEmpty()) {
                     DebugUtil.sendMessage(
                        "Friend§7[§f"
                           + Client.INSTANCE.getFriendManager().getFriends().size()
                           + "§7]§f : §a"
                           + Client.INSTANCE.getFriendManager().getFriendsName()
                     );
                  } else {
                     DebugUtil.sendMessage("The friend list is empty");
                  }
            }
         } else {
            if (arguments.length != 3) {
               throw new CommandExecutionException(this.getUsage());
            }

            if (arguments[2].contains(InstanceAccess.mc.player.getName().getString())) {
               DebugUtil.sendMessage("§c§lNO");
               return;
            }

            String lowerCase2 = arguments[1].toLowerCase();
            switch (lowerCase2) {
               case "add":
                  DebugUtil.sendMessage("§b" + arguments[2] + " §7has been §2friended");
                  Client.INSTANCE.getFriendManager().add(arguments[2]);
                  break;
               case "remove":
                  DebugUtil.sendMessage("§b" + arguments[2] + " §7has been §2unfriended");
                  Client.INSTANCE.getFriendManager().remove(arguments[2]);
            }
         }
      }
   }

   @Override
   public String getUsage() {
      return "friend add <name> | remove <name> | list | clear";
   }
}
