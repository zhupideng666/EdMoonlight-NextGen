import re
D = 'src/client/java/wtf/moonlight/script/'

def edit(name, pairs):
    p = D + name
    s = open(p, encoding='utf-8').read()
    for a, b in pairs:
        if a not in s:
            raise SystemExit(name + ': missing ' + repr(a[:60]))
        s = s.replace(a, b)
    open(p, 'w', encoding='utf-8').write(s)

edit('ScriptModule.java', [
    ('import org.luaj.vm2.LuaTable;\nimport org.luaj.vm2.LuaValue;\n', 'import org.mozilla.javascript.Scriptable;\n'),
    (' * Lua 脚本注册的模块。', ' * JS 脚本注册的模块。'),
    ('final LuaTable handle;', 'final Scriptable handle;'),
    ('String description, LuaTable handle)', 'String description, Scriptable handle)'),
    ('this.script.fireModule(this, "enable", LuaValue.NONE);', 'this.script.fireModule(this, "enable");'),
    ('this.script.fireModule(this, "disable", LuaValue.NONE);', 'this.script.fireModule(this, "disable");'),
])

edit('ScriptHud.java', [
    ('import org.luaj.vm2.LuaTable;\nimport org.luaj.vm2.LuaValue;\n', 'import org.mozilla.javascript.Function;\nimport org.mozilla.javascript.Scriptable;\n'),
    ('final LuaTable handle;', 'final Scriptable handle;'),
    ('String name, LuaTable handle, ScriptModule module)', 'String name, Scriptable handle, ScriptModule module)'),
    ('return "Lua · " + this.script.name;', 'return "JS · " + this.script.name;'),
    ('Lua.f(this.handle, "width", 60.0F)', 'Js.f(this.handle, "width", 60.0F)'),
    ('Lua.f(this.handle, "height", 20.0F)', 'Js.f(this.handle, "height", 20.0F)'),
    ('''   LuaValue drawFn() {
      LuaValue f = this.handle.rawget("draw");
      return f.isfunction() ? f : this.handle.rawget("onDraw");
   }''', '''   Object drawFn() {
      Object f = Js.get(this.handle, "draw");
      return f instanceof Function ? f : Js.get(this.handle, "onDraw");
   }'''),
])

edit('ScriptCommand.java', [
    ('import org.luaj.vm2.LuaTable;\nimport org.luaj.vm2.LuaValue;\nimport org.luaj.vm2.Varargs;\n', ''),
    ('private final LuaValue fn;\n   private final LuaValue complete;', 'private final Object fn;\n   private final Object complete;'),
    ('String usage, LuaValue fn, LuaValue complete)', 'String usage, Object fn, Object complete)'),
    ('''   private static LuaTable args(String[] a, int from) {
      LuaTable t = new LuaTable();
      for (int i = from; i < a.length; i++) {
         t.set(i - from + 1, LuaValue.valueOf(a[i]));
      }

      return t;
   }''', '''   private static List<String> args(String[] a, int from) {
      List<String> t = new ArrayList<>();
      for (int i = from; i < a.length; i++) {
         t.add(a[i]);
      }

      return t;
   }'''),
    ('''      Varargs r = this.script.invoke("command ." + this.aliases[0], this.fn, LuaValue.varargsOf(args(arguments, 1), LuaValue.valueOf(String.join(" ", arguments))));
      if (r != null && r.arg1().isstring()) {
         ScriptLog.chat(r.arg1().tojstring());
      }''', '''      Object r = this.script.invoke("command ." + this.aliases[0], this.fn, null, new Object[]{args(arguments, 1), String.join(" ", arguments)});
      if (Js.isStr(r)) {
         ScriptLog.chat(Js.str(r));
      }'''),
    ('''      if (this.complete == null || !this.complete.isfunction()) {
         return Collections.emptyList();
      }

      Varargs r = this.script.invoke("completion ." + this.aliases[0], this.complete, args(args, 0), Script.FRAME_BUDGET);
      List<String> out = new ArrayList<>();
      if (r != null) {
         for (LuaValue v : Lua.array(r.arg1())) {
            out.add(v.tojstring());
         }
      }''', '''      if (!Js.isFn(this.complete)) {
         return Collections.emptyList();
      }

      Object r = this.script.invoke("completion ." + this.aliases[0], this.complete, null, new Object[]{args(args, 0)}, Script.FRAME_BUDGET);
      List<String> out = new ArrayList<>();
      if (r != Script.FAILED) {
         for (Object v : Js.list(r)) {
            out.add(Js.str(v));
         }
      }'''),
])

edit('ScriptManager.java', [
    ('import org.luaj.vm2.LuaValue;\n', ''),
    (' * Lua 脚本系统入口：EdMoonlight/scripts 下的 *.lua（或 子目录/main.lua）各是一个脚本。', ' * JavaScript 脚本系统入口：EdMoonlight/scripts 下的 *.js（或 子目录/main.js）各是一个脚本。'),
    ('{} Lua script(s) loaded from {}', '{} JavaScript script(s) loaded from {}'),
    ('''         if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".lua")) {
            out.add(f);
         } else if (f.isDirectory() && !RESERVED.contains(f.getName().toLowerCase(Locale.ROOT))) {
            File main = new File(f, "main.lua");''', '''         if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".js")) {
            out.add(f);
         } else if (f.isDirectory() && !RESERVED.contains(f.getName().toLowerCase(Locale.ROOT))) {
            File main = new File(f, "main.js");'''),
    ('s.fire("load", LuaValue.NONE);', 's.fire("load");'),
])
print('ok')
