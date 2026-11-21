package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.luaj.vm2.LuaError;

/**
 * 原版 HUD 各部分的显示开关（hud.vanilla("hotbar", false)）。GuiIngame 渲染前查 {@link #show}。
 * 记录是哪个脚本关的，脚本卸载时自动恢复。
 */
public final class ScriptVanillaHud {
   public static final int CROSSHAIR = 0;
   public static final int HOTBAR = 1;
   public static final int STATS = 2;
   public static final int EXP = 3;
   public static final int BOSSBAR = 4;
   public static final int ITEM_NAME = 5;
   public static final int TITLE = 6;
   public static final int ACTIONBAR = 7;
   public static final int SCOREBOARD = 8;
   public static final int CHAT = 9;
   public static final int TABLIST = 10;
   public static final int VIGNETTE = 11;
   static final List<String> NAMES = List.of(
      "crosshair", "hotbar", "stats", "exp", "bossbar", "itemName", "title", "actionbar", "scoreboard", "chat", "tablist", "vignette"
   );
   private static final Script[] hiddenBy = new Script[NAMES.size()];

   private ScriptVanillaHud() {
   }

   public static boolean show(int part) {
      return hiddenBy[part] == null;
   }

   static int index(String name) {
      for (int i = 0; i < NAMES.size(); i++) {
         if (NAMES.get(i).equalsIgnoreCase(name)) {
            return i;
         }
      }

      if (name.toLowerCase(Locale.ROOT).matches("health|armor|food|air")) {
         return STATS;
      }

      throw new LuaError("unknown vanilla hud part '" + name + "'. Parts: " + String.join(", ", NAMES));
   }

   static void set(Script script, String name, boolean visible) {
      int i = index(name);
      if (visible) {
         if (hiddenBy[i] == script || hiddenBy[i] == null) {
            hiddenBy[i] = null;
         }
      } else {
         hiddenBy[i] = script;
      }
   }

   static boolean visible(String name) {
      return hiddenBy[index(name)] == null;
   }

   static List<String> hidden() {
      List<String> out = new ArrayList<>();
      for (int i = 0; i < hiddenBy.length; i++) {
         if (hiddenBy[i] != null) {
            out.add(NAMES.get(i));
         }
      }

      return out;
   }

   static void release(Script script) {
      for (int i = 0; i < hiddenBy.length; i++) {
         if (hiddenBy[i] == script) {
            hiddenBy[i] = null;
         }
      }
   }
}
