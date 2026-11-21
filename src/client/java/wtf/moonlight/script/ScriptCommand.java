package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import wtf.moonlight.command.Command;

/** script.command 注册的 .命令。处理函数拿到参数表（不含命令名），返回字符串会显示在聊天栏。 */
final class ScriptCommand extends Command {
   private final Script script;
   private final String[] aliases;
   private final String usage;
   private final Object fn;
   private final Object complete;

   ScriptCommand(Script script, String[] aliases, String usage, Object fn, Object complete) {
      this.script = script;
      this.aliases = aliases;
      this.usage = usage;
      this.fn = fn;
      this.complete = complete;
   }

   @Override
   public String[] getAliases() {
      return this.aliases;
   }

   @Override
   public String getUsage() {
      return this.usage;
   }

   private static List<String> args(String[] a, int from) {
      List<String> t = new ArrayList<>();
      for (int i = from; i < a.length; i++) {
         t.add(a[i]);
      }

      return t;
   }

   @Override
   public void execute(String[] arguments) {
      Object r = this.script.invoke("command ." + this.aliases[0], this.fn, null, new Object[]{args(arguments, 1), String.join(" ", arguments)});
      if (Js.isStr(r)) {
         ScriptLog.chat(Js.str(r));
      }
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (!Js.isFn(this.complete)) {
         return Collections.emptyList();
      }

      Object r = this.script.invoke("completion ." + this.aliases[0], this.complete, null, new Object[]{args(args, 0)}, Script.FRAME_BUDGET);
      List<String> out = new ArrayList<>();
      if (r != Script.FAILED) {
         for (Object v : Js.list(r)) {
            out.add(Js.str(v));
         }
      }

      return out;
   }
}
