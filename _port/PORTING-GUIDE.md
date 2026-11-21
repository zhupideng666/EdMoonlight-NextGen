# Lua (LuaJ) → JavaScript (Rhino 1.9.2) porting guide for `wtf.moonlight.script`

The script system is being converted from LuaJ to Mozilla Rhino. LuaJ is being REMOVED from the
build, so after porting no file may import `org.luaj.*` or use the `Lua` helper class.
The new glue lives in `Js.java` and `Args.java` (same package) — READ THEM FIRST. Also read
`ScriptListeners.java`, `Script.java` (methods `invoke`, `guarded`, `FAILED`, `ok`) which are already ported.

Behaviour must stay identical; only the binding layer changes. Keep every function name and
semantics, keep Chinese comments but say "JS"/"脚本" instead of "Lua". Do not refactor, rename,
or "improve" logic. Keep the 3-space indentation style.

## Mapping table

| Lua / LuaJ | JS / Rhino |
|---|---|
| `LuaTable t = new LuaTable();` | `Scriptable t = Js.obj();` (`org.mozilla.javascript.Scriptable`) |
| array table built with `t.set(i+1, v)` | build a `java.util.List<Object>` then `Js.arr(list)` (0-based JS array) |
| `t.set("k", Lua.fn("k", a -> ...))` | `Js.def(t, "k", a -> ...)` (body returns any Java value; it is auto converted) |
| `t.set("k", Lua.proc("k", a -> ...))` | `Js.defProc(t, "k", a -> ...)` |
| `Lua.method(self, "k", b -> ...)` / `Lua.method1` | `Js.def(self, "k", b -> ...)` — JS passes `this` separately, there is NO self-stripping, args start at 1 |
| `t.set("k", value)` / `t.rawset("k", value)` with plain value | `Js.set(t, "k", javaValue)` (auto converted) |
| `t.get("k")` / `t.rawget("k")` | `Js.get(t, "k")` (returns `null` when missing/undefined) ; `Js.own(t, "k")` = own property only |
| `Lua.f/d/i/b/s(table, "key", def)` | `Js.f/d/i/b/s(obj, "key", def)` |
| `Varargs a` | `Args a` — **still 1-based**: `a.arg(1)`, `a.arg1()`, `a.n()` (was `narg()`), `a.sub(2)` (was `subargs(2)`) |
| `Lua.f(a, 1, def)` `Lua.d` `Lua.i` `Lua.b` `Lua.s` | `a.f(1, def)` `a.d(1, def)` `a.i(1, def)` `a.b(1, def)` `a.s(1, def)` |
| `a.checkjstring(1)` | `a.str(1)` |
| `a.checkdouble(1)` / `checknumber` | `a.num(1)` ; `a.checkint(1)` → `a.integer(1)` |
| `a.checkfunction(1)` | `a.fn(1)` (returns `org.mozilla.javascript.Function`) |
| `a.checktable(1)` | `a.obj(1)` |
| `a.optjstring(1, def)` | `a.s(1, def)` |
| `a.arg(i).isnil()` | `a.nil(i)` ; for arbitrary value `Js.isNil(v)` |
| `isnumber()` / `isstring()` / `isfunction()` / `istable()` / `isuserdata()` / `isboolean()` | `a.isNum(i)` `a.isStr(i)` `a.isFn(i)` `a.isObj(i)` `a.isJava(i)` / `Js.isNum(v)` `Js.isStr(v)` `Js.isFn(v)` `Js.isObj(v)` `Js.isJava(v)` `v instanceof Boolean` |
| `v.toboolean()` | `Js.truthy(v)` (NOTE: in JS 0 and "" are false — fine) |
| `v.tojstring()` | `Js.str(v)` |
| `v.todouble()` / `v.toint()` | `Js.num(v)` / `(int)Js.num(v)` |
| `Lua.userdata(v, Foo.class, "foo")` / `Lua.java(v, Foo.class)` | `Js.unwrap(v, Foo.class, "foo")` or `a.java(i, Foo.class, "foo")` |
| `v.touserdata()` | `Js.java(v)` (unwraps Java wrappers, numbers → Integer/Double) |
| `Lua.java(v)` | `Js.java(v)` |
| `Lua.of(javaObject)` | `Js.of(javaObject)` — or simply return the Java object from a `Js.def` body |
| `LuaValue.valueOf(x)` | just `x` (Java value) |
| `LuaValue.NIL` / `LuaValue.NONE` | `null` (for "no result" from a def body, return `null`) |
| `LuaValue.TRUE/FALSE` | `true/false` |
| `Lua.list(iterable)` / `Lua.list(array)` | `Js.arr(new ArrayList<>(collection))` / `Js.arr(Arrays.asList(array))` |
| `Lua.strings(list)` | `Js.strings(list)` |
| `for (LuaValue e : Lua.array(t))` | `for (Object e : Js.list(t))` |
| iterate table keys `t.next(...)` | `for (Object k : Js.keys(t))` with value `Js.get(t, String.valueOf(k))` |
| `t.length()` | `Js.list(t).size()` |
| `Lua.color(a, i, def)` / `Lua.color(v, def)` | `a.color(i, def)` / `Js.color(v, def)` |
| `Lua.argb` `Lua.parseHex` `Lua.awt` | `Js.argb` `Js.parseHex` `Js.awt` |
| `throw new LuaError("msg")` | `throw Js.error("msg")` |
| `catch (LuaError e)` | `catch (org.mozilla.javascript.RhinoException e)` |
| `Lua.typeName(v)` | `Js.typeName(v)` |
| store a callback: `LuaValue fn` field | `Object fn` (check with `Js.isFn(fn)`) |
| call a callback: `script.invoke(where, fn, LuaValue.varargsOf(x, y), budget)` returns `Varargs r` (null on failure) | `Object r = script.invoke(where, fn, thisObjOrNull, new Object[]{x, y}, budget);` returns JS value or `Script.FAILED`. Truthiness: `Script.ok(r)`. Cancel-check: `Js.isFalse(r)` |
| `r.arg1()` | `r` itself |
| `obj:method()` Lua call convention (self) | gone. Handlers that used `self` are called with `thisObj` = the handle (pass it as 3rd arg of invoke) |

## Multiple return values

JS has no multi-return. Every Lua function that returned several values (`LuaValue.varargsOf(...)`)
now returns ONE object (built with `Js.obj()` + `Js.set`) with these exact field names:

| function | returns |
|---|---|
| `player.pos()` `player.lastPos()` `player.motion()` `player.blockPos()` (any `vec3(x,y,z)` helper), `render.project` (3 values), `render.lerpPos`, `render.camera` | `{x, y, z}` |
| `render.project` when it returned 2 values (screen) | `{x, y}` (keep the 3rd value `depth` if present: `{x, y, depth}`) |
| `player.rotation()` `player.serverRotation()` `player.rotationsTo(...)` (2-value helpers named like rot/pair) | `{yaw, pitch}` — if a helper is generic (used for both), give it a parameter for the field names |
| `player.potion(id)` | `{level, duration}` or `null` |
| `draw.mouse()` | `{x, y}` |
| `draw.imageSize(...)` | `{width, height}` or `null` |
| `color.unpack(c)` | `{r, g, b, a}` |
| `inventory.find(...)` | `{slot, item}` or `null` |
| `world.block(x,y,z)` | `{name, block}` |
| `world.sidebar()` | `{title, lines}` |
| `hud.bounds(id)` | `{x, y, width, height}` or `null` |

## Arrays are 0-based now

Anything the Lua API documented as `t[1]` is `t[0]` in JS. Concretely:
- `{r, g, b, a}` positional colour arrays are `[r, g, b, a]` (handled by `Js.color`).
- `range` setting value → JS object `{low, high, 0: low, 1: high}` is NOT needed; use `{low, high}` plus also put indexes 0 and 1 (`Js.set(t, 0, low)`).
- `draw.polygon({x1, y1, x2, y2...})` → JS array `[x1, y1, x2, y2, ...]` read with `Js.list(v)`.
- `inventory.armor(0..3)` etc. — these are Java-side slot numbers, NOT table indexes, keep them unchanged.
- `world.tabList()` returns an array of objects; just build with `Js.arr`.

## Item / entity tables

Helpers that build a Lua table describing an item (`ScriptInventoryLib.stack(...)`) keep the same
fields but return `Scriptable` (via `Js.obj()`); `raw` field = the Java object via `Js.set(t, "raw", stack)`.
`enchants` = JS object `{sharpness: 2, ...}`.

## Static helper signatures used across files

When a helper's return type was `LuaValue`/`LuaTable`, change it to `Object`/`Scriptable`.
When a parameter was `LuaValue`, change it to `Object`. When it was `Varargs`, change it to `Args`.
Keep the helper names.

## Things that do NOT exist any more
`Lua.java`, `RavenLua.java`, `LuaValue`, `LuaTable`, `Varargs`, `LuaError`, `Globals`,
`CoerceJavaToLua`, `LuaJ debug hooks`. Do not create replacements for them; use `Js`/`Args`.

## Do NOT compile with Gradle
Another process owns the build. Do not run gradlew. Only edit the files you were assigned.
