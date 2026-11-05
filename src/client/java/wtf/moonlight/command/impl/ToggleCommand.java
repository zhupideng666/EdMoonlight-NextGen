package wtf.moonlight.command.impl;

import java.util.Collections;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.DebugUtil;

public final class ToggleCommand extends Command {
   @Override
   public String[] getAliases() {
      return new String[]{"toggle", "t"};
   }

   @Override
   public List<String> getCompletions(String[] args) {
      return args.length == 1 ? moduleNames() : Collections.emptyList();
   }

   @Override
   public void execute(String[] arguments) throws CommandExecutionException {
      if (arguments.length == 2) {
         String moduleName = arguments[1];

         for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            if (module.getName().replaceAll(" ", "").equalsIgnoreCase(moduleName)) {
               module.toggle();
               DebugUtil.sendMessage(module.getName() + " has been " + (module.isEnabled() ? "§AEnabled§7." : "§CDisabled§7."));
               return;
            }
         }
      }

      throw new CommandExecutionException(this.getUsage());
   }

   @Override
   public String getUsage() {
      return "toggle/t <module name>";
   }
}
