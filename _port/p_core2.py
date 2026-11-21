D = 'src/client/java/wtf/moonlight/script/'

def edit(name, pairs):
    p = D + name
    s = open(p, encoding='utf-8').read()
    for a, b in pairs:
        if a not in s:
            raise SystemExit(name + ': missing ' + repr(a[:70]))
        s = s.replace(a, b)
    open(p, 'w', encoding='utf-8').write(s)

edit('RavenSupport.java', [
    ('import org.luaj.vm2.LuaError;\n', ''),
    ('throw new LuaError("no script is running on this thread");', 'throw Js.error("no script is running on this thread");'),
    ('''         org.luaj.vm2.LuaTable handle = new org.luaj.vm2.LuaTable();
         ScriptModule m = new ScriptModule(s, s.name, Categor.Scripts, 0, "", handle);
         if (!Client.INSTANCE.getModuleManager().addModule(m)) {
            throw new LuaError("a module named '" + s.name + "' already exists (rename the script file)");
         }

         handle.set("name", s.name);
         handle.set("raw", Lua.of(m));''', '''         org.mozilla.javascript.Scriptable handle = Js.obj();
         ScriptModule m = new ScriptModule(s, s.name, Categor.Scripts, 0, "", handle);
         if (!Client.INSTANCE.getModuleManager().addModule(m)) {
            throw Js.error("a module named '" + s.name + "' already exists (rename the script file)");
         }

         Js.set(handle, "name", s.name);
         Js.set(handle, "raw", m);'''),
    ('"EdMoonlight-Lua-Async"', '"EdMoonlight-JS-Async"'),
])

edit('RavenHooks.java', [
    ('import org.luaj.vm2.LuaValue;\n', ''),
    ('return RavenRuntime.fire("onMouse", () -> LuaValue.varargsOf(LuaValue.valueOf(button), LuaValue.valueOf(st)));',
     'return RavenRuntime.fire("onMouse", () -> new Object[]{button, st});'),
    ('RavenRuntime.fire("onWorldJoin", () -> RavenRuntime.wrap(entity));', 'RavenRuntime.fire("onWorldJoin", () -> new Object[]{RavenRuntime.wrap(entity)});'),
    ('return RavenRuntime.fire("onChat", () -> LuaValue.valueOf(text));', 'return RavenRuntime.fire("onChat", () -> new Object[]{text});'),
    ('RavenRuntime.fire("onAntiCheatFlag", () -> LuaValue.varargsOf(LuaValue.valueOf(check), RavenRuntime.wrap(player)));',
     'RavenRuntime.fire("onAntiCheatFlag", () -> new Object[]{check, RavenRuntime.wrap(player)});'),
])
print('ok')
