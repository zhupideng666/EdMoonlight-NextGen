package wtf.moonlight.gui.main;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import wtf.moonlight.Client;

/**
 * Main menu layout, from JSON: the bundled defaults ({@code assets/edmoonlight/menu/layout.json}) merged with the
 * user's override ({@code <data>/menu-layout.json}, only the keys that differ). Invalid values fall back to the
 * default for that key with a warning in the log; a broken override file falls back to the defaults entirely.
 * The override is re-read when its modification time changes (no restart needed).
 *
 * <p>Sizes are GUI pixels (they follow Minecraft's GUI Scale); {@code minScale}/{@code maxScale} plus the
 * {@code heightRatio}s keep the composition inside small windows and avoid huge items on 4K at GUI Scale 1.
 */
public final class MenuLayout {
  /** What a menu item does. Unknown ids in the config are dropped with a warning. */
   public enum Action {
      SINGLEPLAYER, MULTIPLAYER, ALT_MANAGER, ACCOUNT, SETTINGS, EXIT, ONLINE_CONFIG, IRC;

      static Action parse(String id) {
         return switch (id.toLowerCase(Locale.ROOT).replace('-', '_')) {
            case "singleplayer" -> SINGLEPLAYER;
            case "multiplayer" -> MULTIPLAYER;
            case "alt_manager", "alts" -> ALT_MANAGER;
            case "account", "login" -> ACCOUNT;
            case "settings", "options" -> SETTINGS;
            case "exit", "quit" -> EXIT;
            case "online_config", "market" -> ONLINE_CONFIG;
            case "irc" -> IRC;
            default -> null;
         };
      }

  /** Needs a website sign-in (greyed out in restricted mode). */
      public boolean online() {
         return this == ONLINE_CONFIG || this == IRC;
      }
   }

   public record Item(Action action, String label, int order, boolean visible) {
   }

  // geometry (GUI px)
   public float labelSize = 17.0F;
   public float labelGap = 12.0F;
   public float arcSpan = 84.0F;
   public float itemMinHeight = 18.0F;
   public float moonMinRadius = 36.0F;
   public float moonMaxRadius = 64.0F;
   public float moonHeightRatio = 0.19F;
   public float orbitGap = 34.0F;
  /** extra scale on top of the GUI scale; clamped so the composition never exceeds maxHeightRatio of the screen */
   public float scale = 1.0F;
   public float minScale = 0.7F;
   public float maxScale = 1.6F;
   public float maxHeightRatio = 0.78F;
   public float footerSize = 14.0F;
  // colors (ARGB); accent < 0 = the Interface module's theme color
   public int accent = -1;
   public int text = 0xFFFFFFFF;
   public int dot = 0xFF9696A0;
   public int disabledText = 0x66FFFFFF;
   public boolean showUser = true;
   public boolean showAccount = true;
   public List<Item> items = List.of();

   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final String DEFAULT_RESOURCE = "/assets/edmoonlight/menu/layout.json";
   private static final String OVERRIDE_FILE = "menu-layout.json";
   private static final Set<String> KNOWN = Set.of("version", "geometry", "colors", "footer", "items");
   private static volatile MenuLayout current;
   private static long loadedStamp = Long.MIN_VALUE;
   private static long lastCheck;

  /** Current layout; re-reads the override at most once a second when its file changed. */
   public static MenuLayout get() {
      long now = System.currentTimeMillis();
      if (current == null || now - lastCheck > 1000L) {
         lastCheck = now;
         long stamp = stamp();
         if (current == null || stamp != loadedStamp) {
            loadedStamp = stamp;
            current = load();
         }
      }
      return current;
   }

   public List<Item> visibleItems() {
      List<Item> out = new ArrayList<>();
      for (Item i : this.items) {
         if (i.visible()) {
            out.add(i);
         }
      }
      return out;
   }

   private static Path overridePath() {
      return Client.INSTANCE.getMainDir().toPath().resolve(OVERRIDE_FILE);
   }

   private static long stamp() {
      try {
         Path p = overridePath();
         return Files.isRegularFile(p) ? Files.getLastModifiedTime(p).toMillis() : -1L;
      } catch (Exception e) {
         return -1L;
      }
   }

   static MenuLayout load() {
      JsonObject defaults = readDefaults();
      MenuLayout layout = new MenuLayout();
      layout.apply(defaults, "default");
      Path p = overridePath();
      if (Files.isRegularFile(p)) {
         try {
            JsonElement user = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8));
            if (!user.isJsonObject()) {
               throw new IllegalArgumentException("root is not an object");
            }
            layout.apply(user.getAsJsonObject(), "user");
            Client.LOGGER.info("[MenuLayout] Applied user override {}", p);
         } catch (Exception e) {
            Client.LOGGER.warn("[MenuLayout] Ignoring {} ({}); using the defaults", p, e.toString());
            layout = new MenuLayout();
            layout.apply(defaults, "default");
         }
      } else {
         writeTemplate(p);
      }
      if (layout.visibleItems().isEmpty()) {
         Client.LOGGER.warn("[MenuLayout] No visible items, using the default items");
         MenuLayout d = new MenuLayout();
         d.apply(defaults, "default");
         layout.items = d.items;
      }
      return layout;
   }

   private static JsonObject readDefaults() {
      try (InputStream in = MenuLayout.class.getResourceAsStream(DEFAULT_RESOURCE)) {
         if (in != null) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
         }
      } catch (Exception e) {
         Client.LOGGER.warn("[MenuLayout] Bundled defaults unreadable ({}), using built-in values", e.toString());
      }
      return new JsonObject();
   }

  /** First run: a commented starting point next to the configs, so users know the file exists. */
   private static void writeTemplate(Path p) {
      JsonObject o = new JsonObject();
      o.addProperty("_comment", "Overrides for the main menu. Copy keys from assets/edmoonlight/menu/layout.json "
         + "(geometry, colors, footer, items). Changes apply within a second; invalid values fall back to the default.");
      try {
         Files.createDirectories(p.getParent());
         Files.writeString(p, GSON.toJson(o), StandardCharsets.UTF_8);
      } catch (IOException e) {
         Client.LOGGER.debug("[MenuLayout] Could not write the template: {}", e.toString());
      }
   }

  // ---------------------------------------------------------------- merge

   private void apply(JsonObject root, String source) {
      for (String key : root.keySet()) {
         if (!KNOWN.contains(key) && !key.startsWith("_")) {
            Client.LOGGER.warn("[MenuLayout] {}: unknown key '{}' ignored", source, key);
         }
      }
      JsonObject g = obj(root, "geometry");
      if (g != null) {
         this.labelSize = num(g, "labelSize", this.labelSize, 6, 48, source);
         this.labelGap = num(g, "labelGap", this.labelGap, 0, 60, source);
         this.arcSpan = num(g, "arcSpan", this.arcSpan, 10, 170, source);
         this.itemMinHeight = num(g, "itemMinHeight", this.itemMinHeight, 8, 60, source);
         this.moonMinRadius = num(g, "moonMinRadius", this.moonMinRadius, 10, 200, source);
         this.moonMaxRadius = num(g, "moonMaxRadius", this.moonMaxRadius, this.moonMinRadius, 300, source);
         this.moonHeightRatio = num(g, "moonHeightRatio", this.moonHeightRatio, 0.05F, 0.5F, source);
         this.orbitGap = num(g, "orbitGap", this.orbitGap, 4, 200, source);
         this.scale = num(g, "scale", this.scale, 0.3F, 4, source);
         this.minScale = num(g, "minScale", this.minScale, 0.3F, 1, source);
         this.maxScale = num(g, "maxScale", this.maxScale, 1, 4, source);
         this.maxHeightRatio = num(g, "maxHeightRatio", this.maxHeightRatio, 0.3F, 1, source);
      }
      JsonObject c = obj(root, "colors");
      if (c != null) {
         this.accent = color(c, "accent", this.accent, source);
         this.text = color(c, "text", this.text, source);
         this.dot = color(c, "dot", this.dot, source);
         this.disabledText = color(c, "disabledText", this.disabledText, source);
      }
      JsonObject f = obj(root, "footer");
      if (f != null) {
         this.footerSize = num(f, "size", this.footerSize, 8, 32, source);
         this.showUser = bool(f, "showUser", this.showUser, source);
         this.showAccount = bool(f, "showAccount", this.showAccount, source);
      }
      if (root.has("items")) {
         this.items = this.mergeItems(root.get("items"), source);
      }
   }

  /**
  * Items are keyed by id: an override can hide, rename or reorder one entry without repeating the others.
  * Entries: {@code {"id":"irc","label":"IRC","order":45,"visible":true}}.
  */
   private List<Item> mergeItems(JsonElement el, String source) {
      Map<Action, Item> byId = new LinkedHashMap<>();
      for (Item i : this.items) {
         byId.put(i.action(), i);
      }
      if (!el.isJsonArray()) {
         Client.LOGGER.warn("[MenuLayout] {}: 'items' must be an array, ignored", source);
         return this.items;
      }
      JsonArray arr = el.getAsJsonArray();
      int n = 0;
      for (JsonElement e : arr) {
         n++;
         if (!e.isJsonObject()) {
            Client.LOGGER.warn("[MenuLayout] {}: items[{}] is not an object, ignored", source, n - 1);
            continue;
         }
         JsonObject o = e.getAsJsonObject();
         String id = o.has("id") && o.get("id").isJsonPrimitive() ? o.get("id").getAsString() : "";
         Action a = Action.parse(id);
         if (a == null) {
            Client.LOGGER.warn("[MenuLayout] {}: unknown item id '{}' ignored", source, id);
            continue;
         }
         Item base = byId.getOrDefault(a, new Item(a, id, n * 10, true));
         String label = o.has("label") && o.get("label").isJsonPrimitive() && !o.get("label").getAsString().isBlank()
            ? o.get("label").getAsString().trim() : base.label();
         if (label.length() > 32) {
            Client.LOGGER.warn("[MenuLayout] {}: label of '{}' too long, truncated", source, id);
            label = label.substring(0, 32);
         }
         int order = (int)num(o, "order", base.order(), -1000, 1000, source);
         boolean visible = bool(o, "visible", base.visible(), source);
         byId.put(a, new Item(a, label, order, visible));
      }
      List<Item> out = new ArrayList<>(byId.values());
      out.sort((x, y) -> Integer.compare(x.order(), y.order()));
      return List.copyOf(out);
   }

   private static JsonObject obj(JsonObject o, String key) {
      return o.has(key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : null;
   }

   private static float num(JsonObject o, String key, float fallback, float min, float max, String source) {
      if (!o.has(key)) {
         return fallback;
      }
      try {
         float v = o.get(key).getAsFloat();
         if (Float.isFinite(v) && v >= min && v <= max) {
            return v;
         }
         Client.LOGGER.warn("[MenuLayout] {}: {}={} out of range [{}, {}], using {}", source, key, v, min, max, fallback);
      } catch (RuntimeException e) {
         Client.LOGGER.warn("[MenuLayout] {}: {} is not a number, using {}", source, key, fallback);
      }
      return fallback;
   }

   private static boolean bool(JsonObject o, String key, boolean fallback, String source) {
      if (!o.has(key)) {
         return fallback;
      }
      JsonElement e = o.get(key);
      if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean()) {
         return e.getAsBoolean();
      }
      Client.LOGGER.warn("[MenuLayout] {}: {} is not true/false, using {}", source, key, fallback);
      return fallback;
   }

  /** "#RRGGBB", "#AARRGGBB" or "theme" (accent only). */
   private static int color(JsonObject o, String key, int fallback, String source) {
      if (!o.has(key)) {
         return fallback;
      }
      String s = o.get(key).isJsonPrimitive() ? o.get(key).getAsString().trim() : "";
      if (s.equalsIgnoreCase("theme")) {
         return -1;
      }
      try {
         if (s.startsWith("#") && (s.length() == 7 || s.length() == 9)) {
            long v = Long.parseLong(s.substring(1), 16);
            return (int)(s.length() == 7 ? 0xFF000000L | v : v);
         }
      } catch (NumberFormatException ignored) {
  // falls through to the warning
      }
      Client.LOGGER.warn("[MenuLayout] {}: color {}='{}' invalid (use #RRGGBB / #AARRGGBB), using the default", source, key, s);
      return fallback;
   }
}
