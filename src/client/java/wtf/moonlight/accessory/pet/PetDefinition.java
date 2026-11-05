package wtf.moonlight.accessory.pet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import wtf.moonlight.accessory.AccessoryAssets;
import wtf.moonlight.accessory.pet.Molang.Node;
import wtf.moonlight.accessory.pet.Molang.Scope;

/**
 * 一只 Lunar 宠物的静态数据：.gek.json（状态机 / 资源路径） + 几何 + 动画。在后台线程加载，之后只读。
 * 运行时状态在 {@link PetInstance}。
 */
public final class PetDefinition {
   /** 宿主每帧写入的查询槽位（先于脚本编译注册，见 {@link #HOST}）。 */
   static final String[] HOST = {
      "q.life_time", "q.anim_time", "q.is_in_gui", "q.is_in_preview_model", "q.is_swimming", "q.is_elytra_flying", "q.is_in_water", "q.is_flying",
      "q.is_crouching", "q.is_sneaking", "q.is_running", "q.is_sprinting", "q.is_moving", "q.is_raining", "q.is_on_ground", "q.distance_from_surface",
      "q.surface_blocked", "q.local_x_velocity", "q.local_y_velocity", "q.local_z_velocity", "q.ground_speed", "q.head_x_rotation",
      "q.head_y_rotation", "q.body_x_rotation", "q.body_y_rotation", "q.health", "q.max_health",
      "c.local_x_velocity_smoothed", "c.local_y_velocity_smoothed", "c.local_z_velocity_smoothed", "c.y_velocity_smoothed", "c.lvs_x", "c.lvs_y",
      "c.lvs_z", "c.ground_speed_smoothed", "c.is_moving_smoothed", "c.is_swimming_smoothed", "c.is_moving_backwards", "c.distance_moved",
      "c.tick_delta", "c.afk_timer", "c.in_special_env", "c.tick_random_int", "c.in_nether", "c.in_end", "c.in_ocean", "c.in_desert", "c.biome_id",
      "c.light_level", "c.timer1", "c.timer2", "c.timer3", "option.hide_platform", "v.is_slim_skin"
   };

   static final class State {
      final int anim;
      final Node condition;
      final float transitionTicks;
      final int easing;

      State(int anim, Node condition, float transitionTicks, int easing) {
         this.anim = anim;
         this.condition = condition;
         this.transitionTicks = transitionTicks;
         this.easing = easing;
      }
   }

   public final String id;
   public final PetGeometry geometry;
   public final Scope scope;
   final int[] host;
   final List<PetAnimation> animations = new ArrayList<>();
   final List<State[]> controllers = new ArrayList<>();
   /** 纹理路径（相对 ROOT），由调用方用 TextureCache 加载。 */
   public final String texture;
   public final boolean head;

   private PetDefinition(String id, PetGeometry geometry, Scope scope, String texture, boolean head) {
      this.id = id;
      this.geometry = geometry;
      this.scope = scope;
      this.texture = texture;
      this.head = head;
      this.host = new int[HOST.length];
      for (int i = 0; i < HOST.length; i++) {
         this.host[i] = scope.slot(HOST[i]);
      }
   }

   /** gek 路径相对 pets/。 */
   public static PetDefinition load(String id, String gekPath) {
      JsonObject gek = AccessoryAssets.json("pets/" + gekPath);
      if (gek == null) {
         throw new IllegalArgumentException("missing " + gekPath);
      }

      JsonObject geoJson = AccessoryAssets.json(lunarPath(gek, "model"));
      if (geoJson == null) {
         throw new IllegalArgumentException("missing geometry for " + gekPath);
      }

      PetGeometry geo = PetGeometry.parse(geoJson);
      Scope scope = new Scope();
      boolean head = gek.has("attached_bone") && gek.get("attached_bone").getAsString().equalsIgnoreCase("HEAD");
      PetDefinition def = new PetDefinition(id, geo, scope, lunarPath(gek, "texture"), head);
      Map<String, PetAnimation> anims = PetAnimation.parseAll(AccessoryAssets.json(lunarPath(gek, "animation")), geo, scope);
      List<String> names = new ArrayList<>(anims.keySet());
      for (String n : names) {
         def.animations.add(anims.get(n));
      }

      JsonObject sm = gek.has("state_machine") && gek.get("state_machine").isJsonObject() ? gek.getAsJsonObject("state_machine") : new JsonObject();
      if (sm.has("controllers") && sm.get("controllers").isJsonArray()) {
         for (JsonElement ce : sm.getAsJsonArray("controllers")) {
            if (!ce.isJsonObject()) {
               continue;
            }

            JsonObject c = ce.getAsJsonObject();
            float defTicks = c.has("default_transition_ticks") ? number(c.get("default_transition_ticks"), 0.0F)
               : c.has("transition_ticks") ? number(c.get("transition_ticks"), 0.0F) : 0.0F;
            List<State> states = new ArrayList<>();
            JsonArray arr = c.has("states") && c.get("states").isJsonArray() ? c.getAsJsonArray("states") : new JsonArray();
            for (JsonElement se : arr) {
               if (!se.isJsonObject()) {
                  continue;
               }

               JsonObject s = se.getAsJsonObject();
               int anim = s.has("anim") ? names.indexOf(s.get("anim").getAsString().toLowerCase()) : -1;
               Node cond = s.has("plays_when") ? condition(s.get("plays_when"), scope) : Molang.constant(1.0);
               float ticks = s.has("transition_ticks") ? number(s.get("transition_ticks"), defTicks) : defTicks;
               int easing = s.has("transition_easing") ? Easing.id(s.get("transition_easing").getAsString()) : Easing.LINEAR;
               states.add(new State(anim, cond, ticks, easing));
            }

            if (!states.isEmpty()) {
               def.controllers.add(states.toArray(new State[0]));
            }
         }
      } else if (sm.has("anim")) {
         int anim = names.indexOf(sm.get("anim").getAsString().toLowerCase());
         def.controllers.add(new State[]{new State(anim, Molang.constant(1.0), 0.0F, Easing.LINEAR)});
      }

      if (def.controllers.isEmpty() && !names.isEmpty()) {
         int main = names.contains("main") ? names.indexOf("main") : names.contains("idle") ? names.indexOf("idle") : 0;
         def.controllers.add(new State[]{new State(main, Molang.constant(1.0), 0.0F, Easing.LINEAR)});
      }

      return def;
   }

   private static Node condition(JsonElement e, Scope scope) {
      if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean()) {
         return Molang.constant(e.getAsBoolean() ? 1.0 : 0.0);
      } else if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()) {
         return Molang.constant(e.getAsDouble());
      }

      return Molang.compile(e.getAsString(), scope);
   }

   private static float number(JsonElement e, float def) {
      try {
         return e.isJsonPrimitive() ? Float.parseFloat(e.getAsString().trim()) : def;
      } catch (NumberFormatException ex) {
         return def;
      }
   }

   /** "lunar:cosmetics/models/gek/pets/x/y.json" → "pets/x/y.json"。 */
   private static String lunarPath(JsonObject gek, String key) {
      if (!gek.has(key)) {
         return null;
      }

      String p = gek.get(key).getAsString();
      int colon = p.indexOf(':');
      if (colon >= 0) {
         p = p.substring(colon + 1);
      }

      String prefix = "cosmetics/models/gek/pets/";
      return p.startsWith(prefix) ? "pets/" + p.substring(prefix.length()) : null;
   }
}
