package wtf.moonlight.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.DebugUtil;

public abstract class Command {
   public abstract String[] getAliases();

   public abstract void execute(String[] var1) throws CommandExecutionException;

   public abstract String getUsage();

   /**
    * Completion candidates for the argument currently being typed.
    * {@code args} holds the tokens after the command name; its last element is the token being completed (may be empty).
    * Also used by the command manager to expand unique prefix abbreviations of arguments before execution.
    */
   public List<String> getCompletions(String[] args) {
      return Collections.emptyList();
   }

   /** True: an ambiguous abbreviation is passed through to {@link #execute} instead of being reported. */
   public boolean acceptsAmbiguousArguments() {
      return false;
   }

   protected final void info(String message) {
      DebugUtil.sendMessage("§7" + message);
   }

   protected final void success(String message) {
      DebugUtil.sendMessage("§a" + message);
   }

   protected final void error(String message) {
      DebugUtil.sendMessage("§c" + message);
   }

   protected final void usage() {
      this.usage(this.getUsage());
   }

   protected final void usage(String usage) {
      DebugUtil.sendMessage("§7用法：§f." + usage);
   }

   protected static List<String> moduleNames() {
      List<String> names = new ArrayList<>();

      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         names.add(module.getName().replace(" ", ""));
      }

      return names;
   }
}
