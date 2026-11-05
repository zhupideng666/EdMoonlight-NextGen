package wtf.moonlight.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.module.Module;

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

   protected static List<String> moduleNames() {
      List<String> names = new ArrayList<>();

      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         names.add(module.getName().replace(" ", ""));
      }

      return names;
   }
}
