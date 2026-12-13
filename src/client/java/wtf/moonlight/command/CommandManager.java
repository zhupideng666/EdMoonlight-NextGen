package wtf.moonlight.command;

import com.cubk.EventTarget;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.SharedSuggestionProvider;
import wtf.moonlight.Client;
import wtf.moonlight.command.impl.BindCommand;
import wtf.moonlight.command.impl.ConfigCommand;
import wtf.moonlight.command.impl.FriendCommand;
import wtf.moonlight.command.impl.HelpCommand;
import wtf.moonlight.command.impl.HideCommand;
import wtf.moonlight.command.impl.KillSayCommand;
import wtf.moonlight.command.impl.ModuleCommand;
import wtf.moonlight.command.impl.MoonCommand;
import wtf.moonlight.command.impl.ReleaseCommand;
import wtf.moonlight.command.impl.ToggleCommand;
import wtf.moonlight.events.misc.SendMessageEvent;
import wtf.moonlight.util.DebugUtil;

public final class CommandManager {
   public List<Command> cmd = new ArrayList<>();

   public CommandManager() {
      this.addCommands(new HelpCommand(), new ToggleCommand(), new BindCommand(), new HideCommand(), new FriendCommand(), new ConfigCommand(), new KillSayCommand(), new ReleaseCommand(), new MoonCommand(), new wtf.moonlight.command.impl.VictoryCommand(), new wtf.moonlight.music.command.MusicCommand(), new wtf.moonlight.command.impl.IrcCommand());
      Client.INSTANCE.getModuleManager().getModules().forEach(module -> {
         if (!module.getValues().isEmpty()) {
            this.cmd.add(new ModuleCommand(module, module.getValues()));
         }
      });
      Client.INSTANCE.getEventManager().register(this);
   }

   @EventTarget
   public void onSendMessageEvent(SendMessageEvent event) {
      String message;
      if ((message = event.getMessage()).startsWith(".")) {
         event.setCancelled(true);
         String removedPrefix = message.substring(1);
         String[] arguments = removedPrefix.split(" ");
         if (!removedPrefix.isEmpty() && arguments.length > 0) {
            Command command = this.findExact(arguments[0]);
            if (command == null) {
  // Named commands take precedence over module commands for prefix abbreviations,
  // so short prefixes like ".c" stay usable despite the large module count.
               List<Command> matches = this.findByPrefix(arguments[0], false);
               if (matches.isEmpty()) {
                  matches = this.findByPrefix(arguments[0], true);
               }

               if (matches.size() == 1) {
                  command = matches.get(0);
               } else if (!matches.isEmpty()) {
                  this.reportAmbiguous(arguments[0], this.describe(matches));
                  return;
               }
            }

            if (command == null) {
               DebugUtil.sendMessage("§c未知指令：§f" + arguments[0] + "§c。输入 §f.help §c查看可用指令。");
               return;
            }

            String[] resolved = this.expandArguments(command, arguments);
            if (resolved == null) {
               return;
            }

            try {
               command.execute(resolved);
            } catch (CommandExecutionException var12) {
               String feedback = var12.getMessage();
               if (feedback.equals(command.getUsage())) {
                  DebugUtil.sendMessage("§c用法：§f." + feedback);
               } else {
                  DebugUtil.sendMessage("§c" + feedback);
               }
            }
         } else {
            DebugUtil.sendMessage("§7请输入指令。输入 §f.help §7查看可用指令。");
         }
      }
   }

  /**
  * Candidates for the token currently being typed. {@code raw} is the chat input without the leading '.'.
  * The top level only offers named commands; module commands stay reachable by full name.
  */
   public List<String> getCompletions(String raw) {
      List<String> result = new ArrayList<>();
      String[] tokens = raw.split(" ", -1);
      if (tokens.length == 1) {
         String prefix = tokens[0].toLowerCase(Locale.ROOT);

         for (Command command : this.cmd) {
            if (!(command instanceof ModuleCommand)) {
               String name = command.getAliases()[0];
               if (name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                  result.add(name);
               }
            }
         }
      } else {
         Command command = this.resolveSilently(tokens[0]);
         if (command != null) {
            String[] args = Arrays.copyOfRange(tokens, 1, tokens.length);
            this.expandSilently(command, args);
            String token = args[args.length - 1].toLowerCase(Locale.ROOT);
            List<String> candidates = command.getCompletions(args);
            result = prefixMatches(candidates, token);
            if (result.isEmpty()) {
               result = containsMatches(candidates, token);
            }
         }
      }

      result.sort(String.CASE_INSENSITIVE_ORDER);
      return result;
   }

   public CompletableFuture<Suggestions> autoComplete(String input, int cursor) {
      if (cursor < 1 || !input.startsWith(".")) {
         return Suggestions.empty();
      }

      String partial = input.substring(0, cursor);
      String raw = partial.substring(1);
      int start = raw.lastIndexOf(' ') + 2;
      return SharedSuggestionProvider.suggest(this.getCompletions(raw), new SuggestionsBuilder(partial, start));
   }

   public void addCommands(Command... checks) {
      this.cmd.addAll(Arrays.asList(checks));
   }

   private Command findExact(String name) {
      for (Command command : this.cmd) {
         for (String alias : command.getAliases()) {
            if (alias.equalsIgnoreCase(name)) {
               return command;
            }
         }
      }

      return null;
   }

   private Command resolveSilently(String name) {
      Command exact = this.findExact(name);
      if (exact != null) {
         return exact;
      }

      List<Command> matches = this.findByPrefix(name, false);
      if (matches.isEmpty()) {
         matches = this.findByPrefix(name, true);
      }

      return matches.size() == 1 ? matches.get(0) : null;
   }

   private List<Command> findByPrefix(String prefix, boolean moduleCommands) {
      String lower = prefix.toLowerCase(Locale.ROOT);
      List<Command> matches = new ArrayList<>();

      for (Command command : this.cmd) {
         if (command instanceof ModuleCommand != moduleCommands) {
            continue;
         }

         for (String alias : command.getAliases()) {
            if (alias.toLowerCase(Locale.ROOT).startsWith(lower)) {
               matches.add(command);
               break;
            }
         }
      }

      return matches;
   }

   private List<String> describe(List<Command> commands) {
      List<String> names = new ArrayList<>();

      for (Command command : commands) {
         names.add(command.getAliases()[0]);
      }

      return names;
   }

   private void reportAmbiguous(String token, List<String> options) {
      DebugUtil.sendMessage("§c“" + token + "”匹配多个选项：§f" + String.join(", ", options) + "§c。请输入更完整的内容。");
   }

  /**
  * Expands unique prefix/contains abbreviations of arguments (sub commands, module names, ...) using the
  * command's completion candidates. Returns null and reports an error when an argument is ambiguous.
  */
   private String[] expandArguments(Command command, String[] arguments) {
      String[] resolved = arguments.clone();

      for (int i = 1; i < resolved.length; i++) {
         String token = resolved[i];
         if (token.isEmpty()) {
            continue;
         }

         List<String> candidates = command.getCompletions(Arrays.copyOfRange(resolved, 1, i + 1));
         if (candidates.isEmpty()) {
            continue;
         }

         String lower = token.toLowerCase(Locale.ROOT);
         boolean exact = false;

         for (String candidate : candidates) {
            if (candidate.equalsIgnoreCase(token)) {
               exact = true;
               break;
            }
         }

         if (exact) {
            continue;
         }

         List<String> matches = prefixMatches(candidates, lower);
         if (matches.isEmpty()) {
            matches = containsMatches(candidates, lower);
         }

         if (matches.size() == 1) {
            resolved[i] = matches.get(0);
         } else if (!matches.isEmpty()) {
            if (command.acceptsAmbiguousArguments()) {
               continue;
            }
            this.reportAmbiguous(token, matches);
            return null;
         }
      }

      return resolved;
   }

  /**
  * Silently expands every token except the last one so completions for deeper argument levels
  * resolve against the correct context.
  */
   private void expandSilently(Command command, String[] args) {
      for (int i = 0; i < args.length - 1; i++) {
         String token = args[i];
         if (token.isEmpty()) {
            continue;
         }

         List<String> candidates = command.getCompletions(Arrays.copyOf(args, i + 1));
         String lower = token.toLowerCase(Locale.ROOT);
         boolean exact = false;

         for (String candidate : candidates) {
            if (candidate.equalsIgnoreCase(token)) {
               exact = true;
               break;
            }
         }

         if (exact) {
            continue;
         }

         List<String> matches = prefixMatches(candidates, lower);
         if (matches.isEmpty()) {
            matches = containsMatches(candidates, lower);
         }

         if (matches.size() == 1) {
            args[i] = matches.get(0);
         }
      }
   }

   private static List<String> prefixMatches(List<String> candidates, String token) {
      List<String> matches = new ArrayList<>();

      for (String candidate : candidates) {
         if (candidate.toLowerCase(Locale.ROOT).startsWith(token)) {
            matches.add(candidate);
         }
      }

      return matches;
   }

   private static List<String> containsMatches(List<String> candidates, String token) {
      List<String> matches = new ArrayList<>();

      for (String candidate : candidates) {
         if (candidate.toLowerCase(Locale.ROOT).contains(token)) {
            matches.add(candidate);
         }
      }

      return matches;
   }
}
