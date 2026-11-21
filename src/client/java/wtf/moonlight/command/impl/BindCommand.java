package wtf.moonlight.command.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.gui.bind.BindKeyboardScreen;
import wtf.moonlight.module.Module;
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

         for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            if (module.getName().replace(" ", "").equalsIgnoreCase(moduleName)) {
               module.setKeyBind(Keyboard.getKeyIndex(keyName.toUpperCase()));
               String key = StringUtil.upperSnakeCaseToPascal(Keyboard.getKeyName(module.getKeyBind()));
               this.success("已将 " + module.getName() + " 的按键绑定为 " + key + "。");
               return;
            }
         }

         this.error("未找到模块：" + moduleName + "。");
         return;
      }

      if (arguments.length == 1) {
         BindKeyboardScreen.open(null, "");
         return;
      }

      if (arguments.length != 2) {
         throw new CommandExecutionException(this.getUsage());
      }

      if (arguments[1].equalsIgnoreCase("clear")) {
         for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            module.setKeyBind(0);
         }

         this.success("已清除所有模块的按键绑定。");
      } else if (arguments[1].equalsIgnoreCase("list")) {
         this.info("按键绑定：");
         boolean found = false;
         for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
            if (module.getKeyBind() != 0) {
               this.info("§8- §f" + module.getName() + " §7: §f" + Keyboard.getKeyName(module.getKeyBind()));
               found = true;
            }
         }

         if (!found) {
            this.info("当前没有按键绑定。");
         }
      } else {
         this.openFor(arguments[1]);
      }
   }

   /** .bind &lt;module&gt;: the keyboard with that module in hand; several matches open the search with the text typed in. */
   private void openFor(String query) {
      String q = query.replace(" ", "").toLowerCase(Locale.ROOT);
      List<Module> matches = new ArrayList<>();
      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         String name = module.getName().replace(" ", "").toLowerCase(Locale.ROOT);
         if (name.equals(q)) {
            BindKeyboardScreen.open(module, null);
            return;
         }
         if (name.contains(q)) {
            matches.add(module);
         }
      }

      if (matches.size() == 1) {
         BindKeyboardScreen.open(matches.get(0), null);
      } else if (matches.isEmpty()) {
         this.error("未找到模块：" + query + "。");
      } else {
         BindKeyboardScreen.open(null, query);
      }
   }

   @Override
   public boolean acceptsAmbiguousArguments() {
      return true;
   }

   @Override
   public String getUsage() {
      return "bind [模块] | bind <模块> <按键> | bind clear | bind list";
   }
}
