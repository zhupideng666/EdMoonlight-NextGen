D = 'src/client/java/wtf/moonlight/script/'


def edit(name, pairs):
    p = D + name
    s = open(p, encoding='utf-8').read()
    for a, b in pairs:
        if a not in s:
            raise SystemExit(name + ': missing ' + repr(a[:80]))
        s = s.replace(a, b)
    open(p, 'w', encoding='utf-8').write(s)


edit('ScriptModes.java', [
    ('      final LuaValue fn;\n      final Scriptable handle = Js.obj();', '      final Object fn;\n      final Scriptable handle = Js.obj();'),
    ('Entry(Script script, String name, LuaValue fn)', 'Entry(Script script, String name, Object fn)'),
    ('static LuaValue register(Script s, Slot slot, Args a, String what) {', 'static Scriptable register(Script s, Slot slot, Args a, String what) {'),
    ('      LuaValue fn = a.fn(2);', '      Object fn = a.fn(2);'),
    ('Js.def(e.handle, "selected", b -> LuaValue.valueOf(slot.list.is(name)));', 'Js.def(e.handle, "selected", b -> slot.list.is(name));'),
    ('''         LuaValue inner = e.handle.get(m);
         e.handle.set(m, Lua.fn(m, b -> {
            int from = target.size();
            Args r = inner.invoke(b);''', '''         Object inner = Js.get(e.handle, m);
         Js.def(e.handle, m, b -> {
            int from = target.size();
            Object r = Js.call(inner, Js.scope(), e.handle, b.raw());'''),
    ('''            s.manager.state.applyMode(s, slot, e);
            return r;
         }));''', '''            s.manager.state.applyMode(s, slot, e);
            return r;
         });'''),
    ('''      Args res;
      try {
         res = e.script.invoke("block anim " + e.name, e.fn, LuaValue.varargsOf(ctx, e.handle), Script.FRAME_BUDGET);''', '''      Object res;
      try {
         res = e.script.invoke("block anim " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);'''),
    ('''      if (res == null) {
         pose.last().set(before);''', '''      if (res == Script.FAILED) {
         pose.last().set(before);'''),
    ('''      Args r = e.script.invoke("chest view " + e.name, e.fn, LuaValue.varargsOf(ctx, e.handle), Script.FRAME_BUDGET);
      if (r == null || r.arg1().isnil()) {
         return null;
      }

      LuaValue t = r.arg1().istable() ? r.arg1() : null;
      float progress = (float)(t != null ? t.get("value").optdouble(value) : r.arg(1).optdouble(value));
      float a = (float)(t != null ? t.get("alpha").optdouble(alpha) : r.arg(2).optdouble(alpha));
      float scale = (float)(t != null ? t.get("scale").optdouble(1.0) : r.arg(3).optdouble(1.0));
      float dx = (float)(t != null ? t.get("x").optdouble(0.0) : r.arg(4).optdouble(0.0));
      float dy = (float)(t != null ? t.get("y").optdouble(0.0) : r.arg(5).optdouble(0.0));''', '''      Object r = e.script.invoke("chest view " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);
      if (r == Script.FAILED || !Js.isObj(r)) {
         return null;
      }

      // 返回 {value, alpha, scale, x, y}（都可省略）或数组 [value, alpha, scale, x, y]
      boolean arr = Js.isArr(r);
      float progress = arr ? num(Js.get(r, 0), value) : Js.f(r, "value", value);
      float a = arr ? num(Js.get(r, 1), alpha) : Js.f(r, "alpha", alpha);
      float scale = arr ? num(Js.get(r, 2), 1.0F) : Js.f(r, "scale", 1.0F);
      float dx = arr ? num(Js.get(r, 3), 0.0F) : Js.f(r, "x", 0.0F);
      float dy = arr ? num(Js.get(r, 4), 0.0F) : Js.f(r, "y", 0.0F);'''),
    ('e.script.invoke("chest click " + e.name, e.fn, LuaValue.varargsOf(ctx, e.handle), Script.FRAME_BUDGET);', 'e.script.invoke("chest click " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);'),
    ('e.script.invoke("counter " + e.name, e.fn, LuaValue.varargsOf(ctx, e.handle), Script.FRAME_BUDGET);', 'e.script.invoke("counter " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);'),
    ('''   // ---------------------------------------------------------------- 方块计数''', '''   private static float num(Object v, float def) {
      return v instanceof Number n ? n.floatValue() : def;
   }

   // ---------------------------------------------------------------- 方块计数'''),
])

edit('HudStyles.java', [
    ('static LuaValue register(Script s, Args a) {', 'static Scriptable register(Script s, Args a) {'),
    ('e.script.invoke(target + " style " + e.name, e.fn, LuaValue.varargsOf(ctx, e.handle), Script.FRAME_BUDGET);', 'e.script.invoke(target + " style " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);'),
])
s = open(D + 'HudStyles.java', encoding='utf-8').read()
s = s.replace('e.script.invoke(target + " style " + e.name, e.fn, LuaValue.varargsOf(ctx, e.handle), Script.FRAME_BUDGET);', 'e.script.invoke(target + " style " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);')
s = s.replace('(float)ctx.rawget("width").optdouble(w.width)', 'Js.f(ctx, "width", w.width)').replace('(float)ctx.rawget("height").optdouble(w.height)', 'Js.f(ctx, "height", w.height)')
open(D + 'HudStyles.java', 'w', encoding='utf-8').write(s)

edit('HudStyleData.java', [
    ('public static LuaValue stackOf(ItemStack s) {', 'public static Object stackOf(ItemStack s) {'),
])
print('ok')
