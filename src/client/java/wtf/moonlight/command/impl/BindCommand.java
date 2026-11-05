package wtf.moonlight.command.impl;

import java.util.Collections;
import java.util.List;
import net.minecraft.ChatFormatting;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.StringUtil;

public final class BindCommand extends Command {
   @Override
   public String[] getAliases() {
      return new String[]{"bind", "b"};
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length == 1) {
         List<String> candidates = moduleNames();
         candidates.add("clear");
         candidates.add("list");
         return candidates;
      }

      return Collections.emptyList();
   }

   @Override
   public void execute(String[] arguments) throws CommandExecutionException {
      if (arguments.length == 3) {
         String moduleName = arguments[1];
         String keyName = arguments[2];
         boolean foundModule = false;

         for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            if (module.getName().equalsIgnoreCase(moduleName)) {
               module.setKeyBind(Keyboard.getKeyIndex(keyName.toUpperCase()));
               String string = "Set " + module.getName() + " to " + StringUtil.upperSnakeCaseToPascal(Keyboard.getKeyName(module.getKeyBind())) + ".";
               DebugUtil.sendMessage(string);
               foundModule = true;
               break;
            }
         }

         if (!foundModule) {
            DebugUtil.sendMessage("Cound not find module.");
         }
      } else {
         if (arguments.length != 2) {
            throw new CommandExecutionException(this.getUsage());
         }

         if (arguments[1].equalsIgnoreCase("clear")) {
            for (Module module2 : Client.INSTANCE.getModuleManager().getModules()) {
               module2.setKeyBind(0);
               DebugUtil.sendMessage("Cleared all binds.");
            }
         } else if (arguments[1].equalsIgnoreCase("list")) {
            DebugUtil.sendMessage("Binds");

            for (Module module2 : Client.INSTANCE.getModuleManager().getModules()) {
               if (module2.getKeyBind() != 0) {
                  DebugUtil.sendMessage(
                     ChatFormatting.GRAY + "- " + ChatFormatting.RED + module2.getName() + ": " + Keyboard.getKeyName(module2.getKeyBind())
                  );
               }
            }
         }
      }
   }

   @Override
   public String getUsage() {
      return "bind <module> <key> | clear | list";
   }
}
