package wtf.moonlight.command.impl;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.DebugUtil;

public final class HideCommand extends Command {
   @Override
   public String[] getAliases() {
      return new String[]{"hide", "h", "visible", "v"};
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
      if (arguments.length != 2) {
         throw new CommandExecutionException(this.getUsage());
      } else {
         String arg = arguments[1];
         if (arg.equalsIgnoreCase("clear")) {
            for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
               module.setHidden(false);
            }

            DebugUtil.sendMessage("Cleared all hidden module.");
         } else if (arg.equalsIgnoreCase("list")) {
            DebugUtil.sendMessage("Hidden Modules");

            for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
               if (module.isHidden()) {
                  DebugUtil.sendMessage(ChatFormatting.GRAY + "- " + ChatFormatting.RED + module.getName());
               }
            }
         } else {
            Optional<Module> module2 = Optional.ofNullable(Client.INSTANCE.getModuleManager().getModule(arg));
            if (module2.isPresent()) {
               Module m = module2.get();
               m.setHidden(!m.isHidden());
               DebugUtil.sendMessage(m.getName() + " is now " + (m.isHidden() ? "§Chidden§7." : "§Ashown§7."));
            }
         }
      }
   }

   @Override
   public String getUsage() {
      return "hide <module> | clear | list";
   }
}
