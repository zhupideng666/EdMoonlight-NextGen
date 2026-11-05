package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import wtf.moonlight.command.Command;

/** script.command 注册的 .命令。处理函数拿到参数表（不含命令名），返回字符串会显示在聊天栏。 */
final class ScriptCommand extends Command {
   private final Script script;
   private final String[] aliases;
   private final String usage;
   private final LuaValue fn;
   private final LuaValue complete;

   ScriptCommand(Script script, String[] aliases, String usage, LuaValue fn, LuaValue complete) {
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

   private static LuaTable args(String[] a, int from) {
      LuaTable t = new LuaTable();
      for (int i = from; i < a.length; i++) {
         t.set(i - from + 1, LuaValue.valueOf(a[i]));
      }

      return t;
   }

   @Override
   public void execute(String[] arguments) {
      Varargs r = this.script.invoke("command ." + this.aliases[0], this.fn, LuaValue.varargsOf(args(arguments, 1), LuaValue.valueOf(String.join(" ", arguments))));
      if (r != null && r.arg1().isstring()) {
         ScriptLog.chat(r.arg1().tojstring());
      }
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (this.complete == null || !this.complete.isfunction()) {
         return Collections.emptyList();
      }

      Varargs r = this.script.invoke("completion ." + this.aliases[0], this.complete, args(args, 0), Script.FRAME_BUDGET);
      List<String> out = new ArrayList<>();
      if (r != null) {
         for (LuaValue v : Lua.array(r.arg1())) {
            out.add(v.tojstring());
         }
      }

      return out;
   }
}
