package wtf.moonlight.command.impl;

import java.util.Arrays;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.util.DebugUtil;

public final class HelpCommand extends Command {
   @Override
   public String[] getAliases() {
      return new String[]{"help", "h"};
   }

   @Override
   public void execute(String[] arguments) {
      for (Command command : Client.INSTANCE.getCommandManager().cmd) {
         if (!(command instanceof ModuleCommand)) {
            DebugUtil.sendMessage(Arrays.toString((Object[])command.getAliases()) + ": " + command.getUsage());
         }
      }
   }

   @Override
   public String getUsage() {
      return "help/h";
   }
}
