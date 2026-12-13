// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.config;



import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.music.core.api.model.Quality;
import wtf.moonlight.music.core.player.PlayerController;
import wtf.moonlight.music.core.util.AtomicFiles;

/** EdMoonlight/music/config.json。字段名就是 JSON 键；缺失的键用默认值补齐。 */
public final class MusicConfig {
   public enum IslandMode {
      OFF,
      MINI,
  /** 迷你条 + 切歌时弹出大卡（M4）。 */
      AUTO_CARD
   }

   public enum IslandInfo {
      LYRIC,
      TIME
   }

  /** 快捷键动作名 → 键码（26.2：GLFW 键码，0 = 未绑定；keybindVersion 缺失的是 1.8 的 LWJGL2 键码，读取时转换）。 */
   public static final String OPEN_PANEL = "openPanel";
   public static final String TOGGLE_PLAY = "togglePlay";
   public static final String NEXT = "next";
   public static final String PREV = "prev";
   public static final String VOL_UP = "volUp";
   public static final String VOL_DOWN = "volDown";
   private static final int KEY_M = org.lwjgl.glfw.GLFW.GLFW_KEY_M;
  /** 1 = hotkeys are GLFW codes. 1.8 saved LWJGL2 codes (M = 50, which is '2' in GLFW). */
   private static final int GLFW_KEYBIND_VERSION = 1;
   private static final Logger LOGGER = LogManager.getLogger("MoonlightMusic");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

   public Quality defaultQuality = Quality.EXHIGH;
   public boolean autoLogin = true;
   public IslandMode islandMode = IslandMode.AUTO_CARD;
   public IslandInfo islandMusicInfo = IslandInfo.TIME;
   public float volume = 0.6F;
   public PlayerController.Mode mode = PlayerController.Mode.SEQUENTIAL;
   public boolean hotkeysEnabled = true;
   public boolean openPanelKeyEnabled = true;
   public Map<String, Integer> hotkeys = defaultHotkeys();
  /** Missing (0) in configs written by 1.8 or before this fix: hotkeys are LWJGL2 codes. */
   public int keybindVersion = GLFW_KEYBIND_VERSION;

   private transient Path file;

   static Map<String, Integer> defaultHotkeys() {
      Map<String, Integer> keys = new LinkedHashMap<>();
      keys.put(OPEN_PANEL, KEY_M);
      keys.put(TOGGLE_PLAY, 0);
      keys.put(NEXT, 0);
      keys.put(PREV, 0);
      keys.put(VOL_UP, 0);
      keys.put(VOL_DOWN, 0);
      return keys;
   }

   public static MusicConfig load(Path file) {
      MusicConfig config = null;
      if (Files.isRegularFile(file)) {
         try {
            String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            config = GSON.fromJson(json, MusicConfig.class);
            if (config != null && !json.contains("\"keybindVersion\"")) {
               config.keybindVersion = 0;
            }
         } catch (IOException | JsonParseException e) {
            LOGGER.warn("Music config is unreadable, using defaults", e);
         }
      }

      if (config == null) {
         config = new MusicConfig();
      }

      config.file = file;
      config.fillDefaults();
      if (config.keybindVersion < GLFW_KEYBIND_VERSION) {
         config.hotkeys.replaceAll((k, v) -> v == null || v <= 0 ? 0 : wtf.moonlight.config.impl.ModuleConfig.lwjgl2ToGlfw(v));
         config.keybindVersion = GLFW_KEYBIND_VERSION;
         config.save();
         LOGGER.info("Music hotkeys converted from 1.8 key codes: {}", config.hotkeys);
      }
      return config;
   }

   private void fillDefaults() {
      MusicConfig d = new MusicConfig();
      if (this.defaultQuality == null) {
         this.defaultQuality = d.defaultQuality;
      }

      if (this.islandMode == null) {
         this.islandMode = d.islandMode;
      }

      if (this.islandMusicInfo == null) {
         this.islandMusicInfo = d.islandMusicInfo;
      }

      if (this.mode == null) {
         this.mode = d.mode;
      }

      this.volume = Math.max(0.0F, Math.min(1.0F, this.volume));
      Map<String, Integer> keys = defaultHotkeys();
      if (this.hotkeys != null) {
         this.hotkeys.forEach((k, v) -> {
            if (keys.containsKey(k) && v != null) {
               keys.put(k, v);
            }
         });
      }

      this.hotkeys = keys;
   }

   public int key(String action) {
      Integer code = this.hotkeys.get(action);
      return code == null ? 0 : code;
   }

   public void save() {
      if (this.file == null) {
         return;
      }

      try {
         AtomicFiles.write(this.file, GSON.toJson(this).getBytes(StandardCharsets.UTF_8));
      } catch (IOException e) {
         LOGGER.warn("Failed to save music config", e);
      }
   }
}
