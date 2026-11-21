package wtf.moonlight.script;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.Map;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

/** Lua 表 ↔ JSON。1..n 连续整数键的表编码成数组；空表编码成 {}。 */
final class ScriptJson {
   static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();

   private ScriptJson() {
   }

   static JsonElement toJson(LuaValue v) {
      return toJson(v, 0);
   }

   private static JsonElement toJson(LuaValue v, int depth) {
      if (depth > 64) {
         throw new LuaError("json: table nested too deep (cycle?)");
      }

      switch (v.type()) {
         case LuaValue.TNIL:
            return JsonNull.INSTANCE;
         case LuaValue.TBOOLEAN:
            return new JsonPrimitive(v.toboolean());
         case LuaValue.TNUMBER:
            return v.isint() ? new JsonPrimitive(v.toint()) : (v.islong() ? new JsonPrimitive(v.tolong()) : new JsonPrimitive(v.todouble()));
         case LuaValue.TSTRING:
            return new JsonPrimitive(v.tojstring());
         case LuaValue.TTABLE: {
            LuaTable t = (LuaTable)v;
            int n = t.length();
            int keys = 0;
            for (Varargs k = t.next(LuaValue.NIL); !k.arg1().isnil(); k = t.next(k.arg1())) {
               keys++;
            }

            if (n > 0 && keys == n) {
               JsonArray a = new JsonArray();
               for (int i = 1; i <= n; i++) {
                  a.add(toJson(t.get(i), depth + 1));
               }

               return a;
            }

            JsonObject o = new JsonObject();
            for (Varargs k = t.next(LuaValue.NIL); !k.arg1().isnil(); k = t.next(k.arg1())) {
               o.add(k.arg1().tojstring(), toJson(k.arg(2), depth + 1));
            }

            return o;
         }
         default:
            return new JsonPrimitive(v.tojstring());
      }
   }

   static LuaValue toLua(JsonElement e) {
      if (e == null || e.isJsonNull()) {
         return LuaValue.NIL;
      }

      if (e.isJsonPrimitive()) {
         JsonPrimitive p = e.getAsJsonPrimitive();
         if (p.isBoolean()) {
            return LuaValue.valueOf(p.getAsBoolean());
         }

         if (p.isNumber()) {
            double d = p.getAsDouble();
            return d == Math.rint(d) && Math.abs(d) < Integer.MAX_VALUE ? LuaValue.valueOf((int)d) : LuaValue.valueOf(d);
         }

         return LuaValue.valueOf(p.getAsString());
      }

      LuaTable t = new LuaTable();
      if (e.isJsonArray()) {
         int i = 1;
         for (JsonElement x : e.getAsJsonArray()) {
            t.set(i++, toLua(x));
         }
      } else {
         for (Map.Entry<String, JsonElement> x : e.getAsJsonObject().entrySet()) {
            t.set(x.getKey(), toLua(x.getValue()));
         }
      }

      return t;
   }

   static String encode(LuaValue v, boolean pretty) {
      return (pretty ? PRETTY : COMPACT).toJson(toJson(v));
   }

   static LuaValue decode(String s) {
      try {
         return toLua(new JsonParser().parse(s));
      } catch (Exception e) {
         throw new LuaError("json: " + e.getMessage());
      }
   }
}
