import re
p = 'src/client/java/wtf/moonlight/script/ScriptEvents.java'
s = open(p, encoding='utf-8').read()
s = s.replace('import org.luaj.vm2.LuaValue;\nimport org.luaj.vm2.Varargs;\n', '')
s = s.replace(' * 客户端事件 → 脚本事件。没有脚本监听某个事件时不创建任何 Lua 对象。\n * 处理函数返回 false 会取消可取消的事件（和 e:setCancelled(true) 一样）。',
              ' * 客户端事件 → 脚本事件。没有脚本监听某个事件时不创建任何 JS 对象。\n * 处理函数返回 false 会取消可取消的事件（和 e.setCancelled(true) 一样）。')
s = s.replace('private boolean fire(String name, Supplier<Varargs> args) {', 'private static final Object[] NONE = new Object[0];\n\n   private boolean fire(String name, Supplier<Object[]> args) {')
s = s.replace('      Varargs a = null;\n      boolean keep = true;', '      Object[] a = null;\n      boolean keep = true;')
s = s.replace('() -> Lua.of(e)', '() -> new Object[]{e}')
s = s.replace('() -> LuaValue.NONE', '() -> NONE')
s = s.replace('RavenLua.toLua(st)', 'new Object[]{st}').replace('RavenLua.toLua(v)', 'new Object[]{v}').replace('RavenLua.toLua(in)', 'new Object[]{in}')
s = s.replace('() -> RavenLua.toLua(wrapped)', '() -> new Object[]{wrapped}')
# varargsOf(...) -> new Object[]{...}
s = s.replace('LuaValue.varargsOf(new LuaValue[]{', 'new Object[]{{')
s = s.replace('LuaValue.varargsOf(', 'new Object[]{')
s = s.replace('LuaValue.valueOf(', '(').replace('Lua.of(', '(')
s = s.replace('LuaValue.NIL', 'null').replace('LuaValue.TRUE', 'true').replace('LuaValue.FALSE', 'false')
open(p, 'w', encoding='utf-8').write(s)
