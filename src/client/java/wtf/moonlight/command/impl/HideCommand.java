package wtf.moonlight.command.impl;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.module.Module;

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
      }

      String arg = arguments[1];
      if (arg.equalsIgnoreCase("clear")) {
         for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            module.setHidden(false);
         }

         this.success("已显示所有隐藏模块。");
      } else if (arg.equalsIgnoreCase("list")) {
         this.info("已隐藏的模块：");
         boolean found = false;
         for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            if (module.isHidden()) {
               this.info("§8- §f" + module.getName());
               found = true;
            }
         }

         if (!found) {
            this.info("当前没有隐藏模块。");
         }
      } else {
         Optional<Module> module = Optional.ofNullable(Client.INSTANCE.getModuleManager().getModule(arg));
         if (module.isEmpty()) {
            this.error("未找到模块：" + arg + "。");
            return;
         }

         Module target = module.get();
         target.setHidden(!target.isHidden());
         this.success(target.getName() + " 已" + (target.isHidden() ? "隐藏" : "显示") + "。");
      }
   }

   @Override
   public String getUsage() {
      return "hide <模块> | hide clear | hide list";
   }
}
