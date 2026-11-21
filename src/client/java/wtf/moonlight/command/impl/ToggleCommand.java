package wtf.moonlight.command.impl;

import java.util.Collections;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.module.Module;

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
      if (arguments.length != 2) {
         throw new CommandExecutionException(this.getUsage());
      }

      String moduleName = arguments[1];
      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         if (module.getName().replace(" ", "").equalsIgnoreCase(moduleName)) {
            module.toggle();
            this.success(module.getName() + " 已" + (module.isEnabled() ? "开启" : "关闭") + "。");
            return;
         }
      }

      throw new CommandExecutionException("未找到模块：" + moduleName + "。");
   }

   @Override
   public String getUsage() {
      return "toggle <模块>";
   }
}
