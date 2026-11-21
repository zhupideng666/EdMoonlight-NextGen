// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.command;

import net.minecraft.client.Minecraft;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.command.Command;
import wtf.moonlight.music.core.MusicCore;
import wtf.moonlight.music.core.api.model.Quality;
import wtf.moonlight.music.core.api.model.SearchResult;
import wtf.moonlight.music.core.api.model.Song;
import wtf.moonlight.music.core.api.model.StreamUrl;
import wtf.moonlight.music.core.auth.LoginManager;
import wtf.moonlight.music.core.config.MusicConfig;
import wtf.moonlight.music.core.player.PlaybackState;
import wtf.moonlight.music.core.player.PlayerController;

/** `.music ...`：M1 的操作入口（M2 有完整面板后保留做快捷操作和调试）。 */
public final class MusicCommand extends Command {
   private static final List<String> SUBCOMMANDS = Arrays.asList(
      "login", "logout", "status", "search", "play", "toggle", "next", "prev", "stop", "vol", "mode", "quality", "bind", "hotkeys", "island"
   );
   private static final List<String> ACTIONS = Arrays.asList(
      MusicConfig.OPEN_PANEL, MusicConfig.TOGGLE_PLAY, MusicConfig.NEXT, MusicConfig.PREV, MusicConfig.VOL_UP, MusicConfig.VOL_DOWN
   );
   private volatile List<Song> lastResults = Collections.emptyList();

   @Override
   public String[] getAliases() {
      return new String[]{"music", "mu"};
   }

   @Override
   public String getUsage() {
      return "music <login|logout|status|search <关键词>|play <序号>|toggle|next|prev|stop|vol <0-100>|mode <seq|one|shuffle>|quality <standard|higher|exhigh|lossless>|bind <动作> <键|none>|hotkeys <on|off>|island <off|mini|card>>";
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length == 1) {
         return SUBCOMMANDS;
      }

      if (args.length == 2) {
         return switch (args[0].toLowerCase(Locale.ROOT)) {
            case "mode" -> Arrays.asList("seq", "one", "shuffle");
            case "quality" -> Arrays.asList("standard", "higher", "exhigh", "lossless");
            case "bind" -> ACTIONS;
            case "hotkeys" -> Arrays.asList("on", "off");
            case "island" -> Arrays.asList("off", "mini", "card");
            default -> Collections.emptyList();
         };
      }

      return Collections.emptyList();
   }

   @Override
   public void execute(String[] args) {
      MusicCore core = MusicCore.get();
      if (core == null) {
         this.error("音乐模块未初始化，请查看日志中的 MoonlightMusic 错误。");
         return;
      }

      if (args.length < 2) {
         this.usage();
         return;
      }

      PlayerController player = core.player();
      MusicConfig config = core.config();
      String sub = args[1].toLowerCase(Locale.ROOT);
      switch (sub) {
         case "login" -> {
            if (core.login().isLoggedIn()) {
               this.info("当前已登录：§f" + core.login().account().nickname());
            } else {
               // 聊天框发送后会自己关掉界面：等下一 tick 再打开扫码页
               Minecraft mc = Minecraft.getInstance();
               mc.execute(() -> {
                  wtf.moonlight.gui.click.dropdown.DropdownGUI gui = wtf.moonlight.Client.INSTANCE.getDropdownGUI();
                  gui.revealMusicLogin();
                  mc.gui.setScreen(gui);
               });
            }
         }
         case "logout" -> {
            core.login().logout();
            this.success("已退出音乐账户。");
         }
         case "status" -> this.status(core);
         case "search" -> this.search(core, args);
         case "play" -> this.play(player, args);
         case "toggle" -> player.toggle();
         case "next" -> player.next();
         case "prev" -> player.prev();
         case "stop" -> player.stop();
         case "vol" -> {
            Integer v = args.length >= 3 ? parseInt(args[2]) : null;
            if (v == null || v < 0 || v > 100) {
               this.error("音量需为 0–100 的整数，当前为 " + Math.round(player.volume() * 100.0F) + "%。");
               this.usage("music vol <0-100>");
               return;
            }

            player.setVolume(v / 100.0F);
            config.volume = player.volume();
            config.save();
            this.success("音乐音量已设为 " + v + "%。");
         }
         case "mode" -> {
            PlayerController.Mode mode = args.length >= 3 ? switch (args[2].toLowerCase(Locale.ROOT)) {
               case "seq" -> PlayerController.Mode.SEQUENTIAL;
               case "one" -> PlayerController.Mode.REPEAT_ONE;
               case "shuffle" -> PlayerController.Mode.SHUFFLE;
               default -> null;
            } : null;
            if (mode == null) {
               this.error("未知播放模式：" + (args.length >= 3 ? args[2] : "未指定") + "。");
               this.usage("music mode <seq|one|shuffle>");
               return;
            }

            player.setMode(mode);
            config.mode = mode;
            config.save();
            this.success("播放模式已设为" + modeName(mode) + "。");
         }
         case "quality" -> {
            Quality q = null;
            if (args.length >= 3) {
               try {
                  q = Quality.valueOf(args[2].toUpperCase(Locale.ROOT));
               } catch (IllegalArgumentException ignored) {
               }
            }

            if (q == null) {
               this.error("未知音质：" + (args.length >= 3 ? args[2] : "未指定") + "。");
               this.usage("music quality <standard|higher|exhigh|lossless>");
               return;
            }

            player.setQuality(q);
            config.defaultQuality = q;
            config.save();
            this.success("默认音质已设为" + qualityName(q) + "。将于下一首生效；账户无权限时会自动降级。");
         }
         case "bind" -> this.bind(config, args);
         case "hotkeys" -> {
            if (args.length < 3 || (!args[2].equalsIgnoreCase("on") && !args[2].equalsIgnoreCase("off"))) {
               this.usage("music hotkeys <on|off>");
               return;
            }

            config.hotkeysEnabled = args[2].equalsIgnoreCase("on");
            config.save();
            this.success("音乐快捷键已" + (config.hotkeysEnabled ? "开启" : "关闭") + "。");
         }
         case "island" -> {
            MusicConfig.IslandMode mode = args.length >= 3 ? switch (args[2].toLowerCase(Locale.ROOT)) {
               case "off" -> MusicConfig.IslandMode.OFF;
               case "mini" -> MusicConfig.IslandMode.MINI;
               case "card" -> MusicConfig.IslandMode.AUTO_CARD;
               default -> null;
            } : null;
            if (mode == null) {
               this.usage("music island <off|mini|card>");
               return;
            }

            config.islandMode = mode;
            config.save();
            this.success("灵动岛音乐显示已设为" + islandModeName(mode) + "。");
         }
         default -> {
            this.error("未知音乐操作：" + sub + "。");
            this.usage();
         }
      }
   }

   private void search(MusicCore core, String[] args) {
      if (args.length < 3) {
         this.usage("music search <关键词>");
         return;
      }

      String keyword = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
      this.info("正在搜索：§f" + keyword);
      core.api().search(keyword, 0, 10).whenComplete((result, error) -> onMain(() -> {
         if (error != null) {
            this.error("搜索失败：" + core.api().lastSearchError());
            return;
         }

         this.printResults(result);
      }));
   }

   private void printResults(SearchResult result) {
      if (result.songs().isEmpty()) {
         this.info("未找到匹配的歌曲。");
         return;
      }

      this.lastResults = result.songs();
      this.info("搜索结果（" + result.songs().size() + " 首）：");
      for (int i = 0; i < result.songs().size(); i++) {
         Song s = result.songs().get(i);
         this.info("§f" + (i + 1) + ". " + s.name() + " §7— " + s.artistText() + feeTag(s.fee()));
      }

      this.info("输入 §f.music play <序号> §7播放，并将本页结果设为播放队列。");
   }

   private void play(PlayerController player, String[] args) {
      List<Song> results = this.lastResults;
      Integer n = args.length >= 3 ? parseInt(args[2]) : null;
      if (results.isEmpty()) {
         this.error("当前没有搜索结果，请先输入 §f.music search <关键词>§c。");
         return;
      }

      if (n == null || n < 1 || n > results.size()) {
         this.error("歌曲序号需为 1–" + results.size() + " 的整数。");
         return;
      }

      player.playQueue(results, n - 1);
   }

   private void bind(MusicConfig config, String[] args) {
      if (args.length < 4 || !ACTIONS.contains(args[2])) {
         this.usage("music bind <" + String.join("|", ACTIONS) + "> <按键|none>");
         return;
      }

      int code = args[3].equalsIgnoreCase("none") ? 0 : Keyboard.getKeyIndex(args[3].toUpperCase(Locale.ROOT));
      if (code == 0 && !args[3].equalsIgnoreCase("none")) {
         this.error("未知按键：" + args[3] + "。");
         return;
      }

      config.hotkeys.put(args[2], code);
      config.save();
      if (code == 0) {
         this.success("已解除音乐快捷键 " + args[2] + " 的绑定。");
      } else {
         this.success("已将音乐快捷键 " + args[2] + " 绑定为 " + Keyboard.getKeyName(code) + "。");
      }
   }

   private void status(MusicCore core) {
      LoginManager login = core.login();
      String account = switch (login.state()) {
         case LOGGED_IN -> "账户：§f" + login.account().nickname() + (login.account().vipType() > 0 ? " §6（会员）" : "");
         case EXPIRED -> "§c登录已过期，请输入 §f.music login §c重新扫码。";
         case QR_WAITING, QR_SCANNED -> "账户：§f等待扫码";
         default -> "账户：§f未登录（仅可播放免费歌曲）";
      };
      this.info(account);
      PlaybackState s = core.player().snapshot();
      if (s.hasTrack()) {
         String source = s.source() == StreamUrl.Source.OUTER ? " · 外链" : "";
         String quality = s.quality() == null ? "" : " · " + qualityName(s.quality());
         this.info(statusName(s.status()) + "：§f" + s.song().name() + " §7— " + s.song().artistText()
            + " §8| §7" + time(s.positionMs()) + "/" + time(s.durationMs()) + quality + source);
      } else {
         this.info("当前没有播放歌曲。");
      }

      if (s.error() != null) {
         this.error(s.error());
      }

      MusicConfig c = core.config();
      this.info("音量 §f" + Math.round(s.volume() * 100.0F) + "% §8| §7" + modeName(s.mode())
         + " §8| §7快捷键" + (c.hotkeysEnabled ? "§a开" : "§c关"));
   }

   private static String feeTag(int fee) {
      return switch (fee) {
         case 1 -> " §6[VIP]";
         case 4 -> " §6[付费专辑]";
         default -> "";
      };
   }

   private static String modeName(PlayerController.Mode mode) {
      return switch (mode) {
         case SEQUENTIAL -> "顺序播放";
         case REPEAT_ONE -> "单曲循环";
         case SHUFFLE -> "随机播放";
      };
   }

   private static String islandModeName(MusicConfig.IslandMode mode) {
      return switch (mode) {
         case OFF -> "关闭";
         case MINI -> "迷你";
         case AUTO_CARD -> "自动卡片";
      };
   }

   private static String qualityName(Quality q) {
      return switch (q) {
         case STANDARD -> "标准";
         case HIGHER -> "较高";
         case EXHIGH -> "极高";
         case LOSSLESS -> "无损";
      };
   }

   private static String statusName(PlaybackState.Status status) {
      return switch (status) {
         case LOADING -> "加载中";
         case PLAYING -> "正在播放";
         case PAUSED -> "已暂停";
         case ERROR -> "播放出错";
         case IDLE -> "空闲";
      };
   }

   private static String time(long ms) {
      long s = Math.max(0L, ms) / 1000L;
      return s / 60L + ":" + String.format("%02d", s % 60L);
   }

   private static Integer parseInt(String s) {
      try {
         return Integer.parseInt(s.trim());
      } catch (NumberFormatException e) {
         return null;
      }
   }

   private static void onMain(Runnable task) {
      Minecraft.getInstance().execute(task);
   }
}
