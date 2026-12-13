// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.Identifier;
import wtf.moonlight.util.render.ScaledResolution;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import net.minecraft.world.level.storage.LevelSummary;
import wtf.moonlight.gui.SplashScreen;

/**
 * 主菜单空闲时预加载单人 / 多人界面要用的东西，免得点进去的那一帧集中做完、卡一下：
 * <ul>
 *  <li>后台线程：读世界列表（每个存档的 level.dat）、读 servers.dat；</li>
 *  <li>主线程每帧一步：生成 Inter 各字号（含 Large+ 界面尺寸的高清副本）的字形、世界名/服务器名里的字。</li>
 * </ul>
 * EdMoonlight 1.21：原版的世界列表本来就异步读、服务器图标按需解码，所以这里只预热字形，不再交出预读结果或上传图标。
 * <ul>
 * </ul>
 * 预读的世界列表 / 服务器列表只给紧接着打开的那一次界面用（take 之后清空），之后照原版同步读。
 */
public final class MenuPrewarm {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final ArrayDeque<Runnable> steps = new ArrayDeque<>();
  /** begin 一次加一；后台线程的结果只在代数没变时才发布，旧的结果作废。 */
   private static volatile int generation;
   private static volatile List<LevelSummary> saves;
   private static volatile ServerList servers;
   private static boolean savesQueued;
   private static boolean serversQueued;

   private MenuPrewarm() {
   }

  /** MainMenu.initGui：重新开始一轮预加载（回到主菜单时存档可能变了）。 */
   public static void begin() {
  // 进入世界过程中主菜单会临时当几帧当前界面（内置服务器正在写存档），这时不读
      if (mc.level != null || MenuSky.joining()) {
         return;
      }

      int gen = ++generation;
      saves = null;
      servers = null;
      savesQueued = false;
      serversQueued = false;
      steps.clear();
      int scale = new ScaledResolution(mc).getScaleFactor();
      String base = MenuStyle.PRELOAD_BASE + localizedTexts();
      for (int i = 0; i < MenuStyle.PRELOAD_FONT_COUNT; i++) {
         int idx = i;
         steps.add(() -> MenuStyle.preloadFont(idx).prewarmRaster(scale, base));
      }

      Thread t = new Thread(() -> load(gen), "Menu Prewarm");
      t.setDaemon(true);
      t.start();
   }

   private static void load(int gen) {
      List<LevelSummary> list = null;
      try {
         list = mc.getLevelSource().loadLevelSummaries(mc.getLevelSource().findLevelCandidates()).join();
      } catch (Exception ignored) {
  // 读不了就让界面自己读（它会弹原版错误界面）
      }

      if (gen == generation) {
         saves = list;
      }

      ServerList serverList = new ServerList(mc);
      serverList.load();
      if (gen == generation) {
         servers = serverList;
      }
   }

  /** 预加载到的存档数（主菜单悬停提示用），还没读完时为 -1 */
   public static int worldCount() {
      List<LevelSummary> list = saves;
      return list == null ? -1 : list.size();
   }

  /** 预加载到的服务器数，还没读完时为 -1 */
   public static int serverCount() {
      ServerList list = servers;
      return list == null ? -1 : list.size();
   }

  /** MainMenu.drawScreen：每帧最多做一步（启动衔接、回程转场期间不做，免得卡在动画里）。 */
   public static void tick() {
      if (SplashScreen.intro() < 1.0F || MenuSky.returnProgress() < 1.0F) {
         return;
      }

      if (!savesQueued && saves != null) {
         savesQueued = true;
         queueTexts(worldTexts(saves));
      }

      if (!serversQueued && servers != null) {
         serversQueued = true;
         ServerList list = servers;
         List<String> names = new ArrayList<>();
         names.add(I18n.get("multiplayer.title"));
         names.add(I18n.get("lanServer.scanning"));
         names.add(I18n.get("lanServer.title"));
         for (int i = 0; i < list.size(); i++) {
            names.add(list.get(i).name);
         }

         queueTexts(String.join("", names));
      }

      Runnable step = steps.poll();
      if (step != null) {
         step.run();
      }
   }

   private static void queueTexts(String text) {
      int scale = new ScaledResolution(mc).getScaleFactor();
      for (int i = 0; i < MenuStyle.PRELOAD_FONT_COUNT; i++) {
         int idx = i;
         steps.add(() -> MenuStyle.preloadFont(idx).prewarmRaster(scale, text));
      }
   }

  /** 世界条目里的文字：世界名 + 游戏模式 + 日期（日期格式与 SelectWorldScreen 一致，取到本地化的月份等字）。 */
   private static String worldTexts(List<LevelSummary> list) {
      StringBuilder sb = new StringBuilder();
      SimpleDateFormat format = new SimpleDateFormat();
      for (LevelSummary save : list) {
         if (save.getLevelName() != null) {
            sb.append(save.getLevelName());
         }

         sb.append(format.format(new Date(save.getLastPlayed())));
      }

      return sb.toString();
   }

  /** 界面里的本地化固定文字（按钮、游戏模式……），中文等语言下不在默认字形页里。 */
   private static String localizedTexts() {
      String[] keys = {
         "selectWorld.title", "selectWorld.world", "selectWorld.conversion", "selectWorld.select", "selectWorld.create",
         "selectWorld.rename", "selectWorld.delete", "selectWorld.recreate", "selectWorld.cheats", "gui.cancel",
         "gameMode.survival", "gameMode.creative", "gameMode.adventure", "gameMode.spectator", "gameMode.hardcore",
         "selectServer.select", "selectServer.add", "selectServer.direct", "selectServer.refresh", "selectServer.delete",
         "selectServer.edit", "multiplayer.title", "lanServer.scanning", "lanServer.title"
      };
      StringBuilder sb = new StringBuilder();
      for (String key : keys) {
         sb.append(I18n.get(key));
      }

      return sb.toString();
   }
}
