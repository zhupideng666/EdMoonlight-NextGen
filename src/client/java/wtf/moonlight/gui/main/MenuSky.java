// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main;

import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ThreadLocalRandom;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.MoonPipelines;
import wtf.moonlight.Client;
import wtf.moonlight.util.render.RenderUtil;
import static wtf.moonlight.util.render.animations.Ease.easeInOutCubic;

/**
 * 菜单夜空：主菜单和所有"世界外"的界面（单人、多人、账号、设置……）共用同一片星空和同一轮月亮。
 * 每个界面是这个场景的一个机位（月亮的位置、大小、光照、星空视差），切换界面时镜头在两个机位之间平滑移动；
 * 月亮周围有偏向亮面的泛光，前面飘着一层被月光照亮的薄云；
 * 时间轴和流星状态是全局的，星星和流星都不会跳。
 */
public final class MenuSky {
  /** 着色器不可用时的纯色底 */
   private static final Color FALLBACK = new Color(14, 18, 40);
   private static final long EPOCH = System.nanoTime();
  // 流星：平时最多 6 颗，隐藏流星雨最多 18 颗；共用方向、轨迹和渲染管线。
   private static final int MAX_METEORS = 6;
   private static final int MAX_SHOWER_METEORS = 18;
   private static final Meteor[] meteors = new Meteor[MAX_SHOWER_METEORS];
   private static float meteorAt = 1.5F;
   private static float meteorShowerUntil;

  /** The title-screen secret briefly increases the existing meteor rate; no extra render pass. */
   public static void meteorShower() {
      float now = time();
      meteorShowerUntil = now + 8.0F;
      meteorAt = now;
   }

  /** 一颗流星：起点（屏幕外）、方向、整条路线长度、尾巴长度、亮度、线宽，均为 GUI 像素 */
   private static final class Meteor {
      float start;
      float x;
      float y;
      float dx;
      float dy;
      float len;
      float dist;
      float tail;
      float alpha;
      float width;
   }

   private MenuSky() {
   }

  /** 夜空的全局时间（秒）。 */
   public static float time() {
      return (System.nanoTime() - EPOCH) / 1.0E9F;
   }

  // ───────────── 场景：同一轮月亮，不同界面是不同的"机位" ─────────────

  /**
  * 月亮在一个界面里的位置（屏幕比例）、大小（相对屏幕高度）、光照和星空的视差平移（GUI 像素）。
  * 光照存成角度（方位 dir、相位 phase，见 {@link #lightVector}）而不是向量：转场时按角度插值，
  * 亮面的转动方向由角度大小决定，永远是同一个方向；向量插值走球面最短弧，方向会随起止点忽左忽右。
  * dir 为 NaN 表示沿用 {@link #setSun} 设定的光照。
  */
   private static final class Pose {
      final float x;
      final float y;
      final float r;
      final float dir;
      final float phase;
      final float[] light;
      final float panX;
      final float panY;

      Pose(float x, float y, float r, float dir, float phase, float panX, float panY) {
         this.x = x;
         this.y = y;
         this.r = r;
         this.dir = dir;
         this.phase = phase;
         this.light = Float.isNaN(dir) ? null : lightVector(dir, phase);
         this.panX = panX;
         this.panY = panY;
      }
   }

  /**
  * 各界面的机位（2026-11-30：内容统一在左侧一列，月亮都在右侧，同主菜单）。旧说明：子界面中间是标题、列表和按钮，月亮只放在两侧留白和角落里，不压在内容上：
  * 单人 = 左侧留白；多人 = 拉远到右上角；设置 = 右侧留白；账号 = 左上角。
  * 光照沿用在主菜单点下按钮那一刻的方向，镜头移动时亮面朝向不变。
  */
  /**
  * 子界面的光照（方位 / 相位，度）：在主菜单点哪个按钮，月亮就朝着那个按钮亮，进入界面后保持这个朝向（{@link #setSun}）。
  * 默认为主菜单静止时的光照。
  */
   private static float sunDir = MainMenu.REST_DIR;
   private static float sunPhase = MainMenu.REST_PHASE;
  /**
  * 单人 / 多人：世界和服务器排在月亮右侧的轨道上（OrbitList），月亮贴着左缘、垂直居中，和主菜单是同一种构图。
  * 多人的月亮更大更近，轨道也更大，镜头在两个界面之间仍然有推近 / 拉远和视差。
  */
   private static final Pose SINGLE = new Pose(0.86F, 0.5F, 0.2F, Float.NaN, 0.0F, -150.0F, -60.0F);
   private static final Pose MULTI = new Pose(0.9F, 0.55F, 0.24F, Float.NaN, 0.0F, -60.0F, 90.0F);
  /** 创建世界 / 添加服务器这类居中的表单：月亮退到留白和角落里，不压在输入框上 */
   private static final Pose SINGLE_FORM = new Pose(0.92F, 0.66F, 0.16F, Float.NaN, 0.0F, -150.0F, -60.0F);
   private static final Pose MULTI_FORM = new Pose(0.945F, 0.12F, 0.09F, Float.NaN, 0.0F, 220.0F, 90.0F);
  /** 设置首页：各个分类排在月亮右侧的轨道上，月亮在左侧偏下（与单人 / 多人 / 账号都错开一点，镜头仍有移动） */
   private static final Pose SETTINGS = new Pose(0.89F, 0.45F, 0.17F, Float.NaN, 0.0F, 140.0F, -40.0F);
  /** 语言：各语言排在月亮右侧的轨道上，镜头比设置首页再拉远一点 */
   private static final Pose LANGUAGE = new Pose(0.9F, 0.5F, 0.15F, Float.NaN, 0.0F, 190.0F, -60.0F);
   private static final Pose OPTIONS = new Pose(0.955F, 0.6F, 0.16F, Float.NaN, 0.0F, 200.0F, -20.0F);
  /** 账号管理：账号排在月亮右侧的轨道上，月亮比单人的小一点、略高（镜头拉远一点） */
   private static final Pose ALT = new Pose(0.88F, 0.42F, 0.17F, Float.NaN, 0.0F, -120.0F, 120.0F);
  /** 离线登录 / Token / 微软登录：月亮在左边，输入框排在它右侧的轨道上（比账号管理推近一点） */
   private static final Pose ALT_FORM = new Pose(0.89F, 0.56F, 0.18F, Float.NaN, 0.0F, -170.0F, 140.0F);
  /** 首次启动的资源下载：月亮在左侧，进度排在它右侧的轨道上（同进入世界的加载界面），比单人略大略近 */
   private static final Pose DOWNLOAD = new Pose(0.82F, 0.5F, 0.22F, Float.NaN, 0.0F, -110.0F, 40.0F);
   private static final long TRANSITION_NS = 1_100_000_000L;
   private static final Color MOON = new Color(250, 247, 240);
  /** 主菜单每帧报上来的机位（取决于布局和悬停光照） */
   private static Pose mainPose = new Pose(0.4F, 0.5F, 0.19F, MainMenu.REST_DIR, MainMenu.REST_PHASE, 0.0F, 0.0F);
   private static Pose from;
   private static Pose current;
   private static String currentView;
   private static long transitionStart;

  /** 主菜单报告自己的月亮（GUI 坐标）和当前光照（方位 / 相位，度）。 */
   public static void setMainPose(float width, float height, float cx, float cy, float radius, float dir, float phase) {
      mainPose = new Pose(cx / width, cy / height, radius / height, dir, phase, 0.0F, 0.0F);
   }

  /** 当前界面对应的机位名；没有专属机位的弹窗（确认删除、断开连接……）沿用上一个机位，不让月亮乱跑。 */
  /**
  * 正在进入世界 / 服务器：镜头停在原地，不切机位。
  * 双击进入时界面会先后换成"空界面 → 主菜单（单人：内置服务器启动期间）→ 连接中 → ……"，
  * 这些过渡界面各自对应不同的机位，而加载画面每 100ms 才重画一次，月亮就会一跳一跳地乱飞，看起来像界面抖了一下。
  */
   private static boolean joining;

   private static long joinStart;
  /** 进入过程中的机位："single" / "multi"（单人 / 多人列表的机位，加载界面排在同一条轨道上） */
   private static String joinView = "multi";
  /** 是从单人 / 多人列表直接进入的：轨道已经在屏幕上，加载界面直接接着用，不再重新展开 */
   private static boolean joinFromList;
  /** 发起进入的那个界面：GuiConnecting 构造时会先画一帧加载画面，那时当前界面还是它 */
   private static Object joinOrigin;

  /** 单人进入世界、连接服务器之前调用（重复调用无害）。 */
   public static void beginJoin(boolean singleplayer) {
      if (!joining) {
         joinFromList = "single".equals(currentView) || "multi".equals(currentView);
         joinOrigin = Minecraft.getInstance().gui.screen();
      }

      joining = true;
      joinStart = System.currentTimeMillis();
      joinView = singleplayer ? "single" : "multi";
   }

   public static void beginJoin() {
      beginJoin(currentView != null && currentView.startsWith("single"));
   }

  /** 进入世界后（下载地形界面关闭时）调用。 */
   public static void endJoin() {
      joining = false;
      joinOrigin = null;
   }

  /** 每次进入过程在界面上结束（没进去）就加一：轨道列表看到它变了就重新展开 */
   private static int listEpoch;

   public static int listEpoch() {
      return listEpoch;
   }

   public static boolean joinFromList() {
      return joinFromList;
   }

  /** 当前（或即将到达的）机位名。 */
   public static String targetView() {
      return currentView != null ? currentView : "main";
   }

  /** 正在进入世界（镜头停住、主菜单不画菜单项）：单人时内置服务器已经启动但还没进入世界，也算。 */
   public static boolean joining() {
      return joining;
   }

  /** 进入过程中的过渡界面：空界面、连接中 / 断开、加载中，以及单人启动内置服务器时临时出现的主菜单。 */
   private static boolean transitional(Object screen) {
      if (screen == null || screen == joinOrigin) {
         return true;
      } else if (screen instanceof MainMenu) {
  // 内置服务器启动期间主菜单会临时当当前界面（标志位要等服务器起来才置上，所以按时间算）；
  // 一分钟还没进去多半是启动失败了，放开
         return System.currentTimeMillis() - joinStart < 60000L;
      }

      String n = screen.getClass().getName();
      return n.endsWith(".ConnectScreen") || n.endsWith(".DisconnectedScreen") || n.endsWith(".LevelLoadingScreen") || n.endsWith(".ProgressScreen")
         || n.endsWith(".GenericMessageScreen") || n.endsWith(".ReceivingLevelScreen");
   }

   private static String viewOf(Object screen) {
      if (joining) {
         if (transitional(screen)) {
  // 加载 / 连接中：镜头到单人或多人列表的机位，加载界面排在那条轨道上
            return joinView;
         }

  // 回到了可以操作的界面（取消连接、连接失败后返回……）：解除，照常换机位；列表重新展开一次
         joining = false;
         joinOrigin = null;
         listEpoch++;
      }

      if (screen instanceof AssetDownloadScreen) {
         return "download";
      }

      if (screen == null || screen instanceof MainMenu) {
         return "main";
      }

  // EdMoonlight 1.21: the camera positions of the 1.8 screens, on the 1.21 classes
      String n = screen.getClass().getName();
      if (n.endsWith(".SelectWorldScreen")) {
         return "single";
      } else if (n.endsWith(".CreateWorldScreen") || n.endsWith(".EditWorldScreen") || n.endsWith(".EditGameRulesScreen") || n.endsWith(".ExperimentsScreen")
         || n.endsWith(".PresetFlatWorldScreen") || n.endsWith(".CreateFlatWorldScreen") || n.endsWith(".CreateBuffetWorldScreen")) {
         return "singleForm";
      } else if (n.endsWith(".JoinMultiplayerScreen") || n.endsWith(".ConnectScreen") || n.endsWith(".DisconnectedScreen")) {
  // connecting / disconnected (also kicked in game): same camera as the server list, the info sits on that orbit
         return "multi";
      } else if (n.endsWith(".ManageServerScreen") || n.endsWith(".DirectJoinServerScreen")) {
         return "multiForm";
      } else if (n.equals("wtf.moonlight.gui.main.alt.GuiAccountManager")) {
         return "alt";
      } else if (n.startsWith("wtf.moonlight.gui.main.alt") || n.equals("wtf.moonlight.auth.ui.LoginScreen") || n.equals("wtf.moonlight.auth.ui.AccountScreen")) {
  // website sign-in uses the alt login form's camera (moon top left, form on its orbit)
         return "altForm";
      } else if (screen instanceof net.minecraft.client.gui.screens.options.OptionsScreen
         || screen instanceof net.minecraft.client.gui.screens.options.OptionsSubScreen) {
  // settings home and the orbit sub pages (video, sound, key binds, language...): one camera, entering a sub
  // page does not move it, only the orbit unfolds again
         return "settings";
      } else if (n.contains("Options") || n.contains("Controls") || n.contains("Language") || n.contains("PackSelection") || n.contains("Telemetry")
         || n.contains("Credits") || n.contains("Shader") || n.contains("Customization") || n.contains("Video") || n.contains("Sound")) {
         return "options";
      }

      return currentView != null ? currentView : "main";
   }

   private static Pose poseOf(String view) {
      Pose p = switch (view) {
         case "single" -> SINGLE;
         case "singleForm" -> SINGLE_FORM;
         case "multi" -> MULTI;
         case "multiForm" -> MULTI_FORM;
         case "options" -> OPTIONS;
         case "settings" -> SETTINGS;
         case "language" -> LANGUAGE;
         case "alt" -> ALT;
         case "altForm" -> ALT_FORM;
         case "download" -> DOWNLOAD;
         default -> mainPose;
      };
      return p.light != null ? p : new Pose(p.x, p.y, p.r, sunDir, sunPhase, p.panX, p.panY);
   }

  /** 主菜单在点下按钮时调用：子界面的月亮保持这个光照方向（方位 / 相位，度）。 */
   public static void setSun(float dir, float phase) {
      sunDir = dir;
      sunPhase = phase;
   }

  /** 机位到位的程度（0 = 刚开始转场，1 = 已到位）。 */
   public static float settle() {
      if (from == null) {
         return 1.0F;
      }

      return easeInOutCubic(Math.min(1.0F, (System.nanoTime() - transitionStart) / (float)transitionNs));
   }

  /**
  * 启动画面的最后一个机位（屏幕比例 / 视空间光照），由 {@link #handoff} 交给主菜单：
  * 主菜单第一帧时镜头从这里飞到主菜单机位，计时从那一帧开始（避免视频初始化的卡顿吃掉转场）。
  */
   private static Pose handoff;
   private static long transitionNs = TRANSITION_NS;

  /** 启动画面结束时调用：主菜单的月亮从启动画面最后一帧的月亮出发。 */
   public static void handoff(float width, float height, float cx, float cy, float radius, float dir, float phase, float panX, float panY, long durationNs) {
      handoff = new Pose(cx / width, cy / height, radius / height, dir, phase, panX, panY);
      transitionNs = durationNs;
   }

  /** 当前转场是不是从某个子界面飞回主菜单（启动画面的衔接不算，它有自己的入场） */
   private static boolean returning;

  /**
  * 检测界面切换并开始转场。drawScene 每帧调用；主菜单在排布菜单项之前也先调用一次，
  * 这样回到主菜单的第一帧就能知道月亮还在飞回来的路上（{@link #returnProgress}）。
  */
   public static String syncView() {
      long now = System.nanoTime();
      String view = viewOf(Minecraft.getInstance().gui.screen());
      if (handoff != null) {
  // 启动画面 → 第一个界面：镜头接着启动画面的最后一帧走
         from = handoff;
         current = handoff;
         handoff = null;
         currentView = view;
         transitionStart = now;
         returning = false;
      } else if (!view.equals(currentView)) {
  // 从当前插值到的位置出发，转场中途再切换也连续
         from = currentView == null ? null : current;
         returning = currentView != null && "main".equals(view);
         currentView = view;
         transitionStart = now;
         transitionNs = TRANSITION_NS;
      }

      return view;
   }

  /**
  * 某个机位上月亮到位后的位置和半径（GUI 坐标：x, y, r）。子界面把条目排在月亮的轨道上时，
  * 按到位后的位置排，而不是按转场途中的位置——条目要等月亮到位才出现。
  */
   public static float[] moonAt(String view, float width, float height) {
      Pose p = poseOf(view);
      return new float[]{p.x * width, p.y * height, p.r * height};
   }

  /**
  * 月亮此刻（本帧插值后）是否已经离开这些条目：每个条目是一段从 (x0, y) 到 (x1, y) 的横线（点 + 文字），
  * 月亮圆盘与每一段的距离都大于 margin 才算离开。还没画过场景时为 true。
  * 条目在月亮飞来的路上就可以开始展开，只要月亮不会从它们中间穿过去。
  */
   public static boolean moonClearOf(float[] x0, float[] y, float[] x1, int n, float width, float height, float margin) {
      Pose c = current;
      if (c == null) {
         return true;
      }

      float mx = c.x * width;
      float my = c.y * height;
      float mr = c.r * height;
      for (int i = 0; i < n; i++) {
         float px = Math.max(x0[i], Math.min(x1[i], mx));
         if (Math.hypot(px - mx, y[i] - my) < mr + margin) {
            return false;
         }
      }

      return true;
   }

  /** 镜头飞到当前机位的进度（0 → 1，已缓动）；任何转场都算，包括子界面之间。 */
   public static float arrival() {
      return from != null ? settle() : 1.0F;
   }

  /** 从子界面飞回主菜单的进度（0 → 1，已缓动）；不在这种转场里时为 1。 */
   public static float returnProgress() {
      return returning && from != null ? settle() : 1.0F;
   }

  /** 世界外界面的背景：夜空 + 流星 + 当前机位下的月亮。每帧只画一次（列表和界面都会调用）。 */
   public static void drawScene(float width, float height) {
      String view = syncView();
      Pose target = poseOf(view);
      float p = settle();
      if (from == null || p >= 1.0F) {
         from = p >= 1.0F ? null : from;
         current = target;
      } else {
         current = lerp(from, target, p);
      }

  // 同一帧里背景和列表可能各调用一次：两次之间没有画别的东西，重画一遍无害
      drawPose(width, height, current, "main".equals(view));
   }

  /**
  * 启动画面：同一片夜空和同一轮月亮，只是机位由启动画面自己给出。
  * reveal < 1 时整幅画面上盖一层纯天色（无星、无月晕），开场时星空和月亮从窗口的底色里浮现。
  */
   public static void drawSplash(float width, float height, float cx, float cy, float radius, float dir, float phase, float panX, float panY, float reveal) {
      drawPose(width, height, new Pose(cx / width, cy / height, radius / height, dir, phase, panX, panY), true);
      if (reveal < 1.0F) {
         fillSky(width, height, 1.0F - reveal);
      }
   }

  /**
  * 只有天色渐变（menu_sky.frag 去掉星星、银河和月晕后的底色）。启动画面开场的遮罩、启动前的窗口底色都用它，
  * 所以从窗口出现到主菜单，背景的颜色从头到尾不变。
  */
   public static void fillSky(float width, float height, float alpha) {
      int strips = 24;
      for (int i = 0; i < strips; i++) {
         float v0 = i / (float)strips;
         float v1 = (i + 1) / (float)strips;
         Draw2D.gradientVertical(0.0F, v0 * height, width, (v1 - v0) * height, skyColor(v0, alpha), skyColor(v1, alpha));
      }
   }

   private static int skyColor(float v, float alpha) {
      float horizon = (float)Math.pow(v, 3.0);
      return new Color(
         Math.min(1.0F, 0.039F + 0.036F * v + 0.05F * horizon), Math.min(1.0F, 0.047F + 0.051F * v + 0.035F * horizon),
         Math.min(1.0F, 0.11F + 0.09F * v + 0.08F * horizon), Math.max(0.0F, Math.min(1.0F, alpha))
      ).getRGB();
   }

   private static void drawPose(float width, float height, Pose c, boolean logoFallback) {
      float cx = c.x * width;
      float cy = c.y * height;
      float r = c.r * height;
      float litFraction = (1.0F + c.light[2]) / 2.0F;
      draw(width, height, cx, cy, r, litFraction, c.light, c.panX, c.panY);
      boolean christmas = MenuChristmas.active();
      boolean moonDrawn = drawMoon(cx, cy, r, c.light, 0.07F, MOON, 1.0F, true, skyAt(Math.max(0.0F, Math.min(1.0F, cy / height)), litFraction));
      if (christmas) {
         if (moonDrawn) {
            MenuChristmas.drawHat(cx, cy, r);
         }
         MenuChristmas.drawSnow(width, height, time(), 1.0F);
      }
      if (!moonDrawn) {
  // 着色器不可用：主菜单直接画 logo，其他界面不画月亮
         if (logoFallback) {
            float size = r * 2.0F / 0.9188F;
            RenderUtil.drawImage(
               Client.id("texture/logo/edmoonlightlogo_256.png"),
               cx - 0.5006F * size,
               cy - 0.4863F * size,
               (int)size,
               (int)size
            );
         }
      }

  // The procedural cloud pass produced visible rectangular noise blocks on the Vulkan backend.
  // The sky, stars, moon halo and meteors already provide the depth this scene needs.
   }

  /** 月亮前面的一层薄云（menu_cloud.frag），铺满屏幕。 */
   private static void drawClouds(float moonX, float moonY, float moonR, float litFraction, float[] light, float panX, float panY) {
      Minecraft mc = Minecraft.getInstance();
      ScaledResolution sr = new ScaledResolution(mc);
      float scale = (float)mc.getWindow().getGuiScale();
      int fbH = mc.getWindow().getHeight();
  // EdMoonlight: uniforms → customQuad params, order as in shaders/core/menu_cloud.fsh
      Draw2D.customQuad(MoonPipelines.MENU_CLOUD, net.minecraft.client.gui.render.TextureSetup.noTexture(), 0.0F, 0.0F, sr.getScaledWidth(), sr.getScaledHeight(), 0.0F, 0.0F, 1.0F, 1.0F, -1, new float[]{
         mc.getWindow().getWidth(), fbH, time() % 20000.0F, scale,
         panX * scale, -panY * scale, moonX * scale, fbH - moonY * scale,
         Math.max(0.001F, moonR * scale), litFraction, light[0], light[1], light[2]
      });
   }

   private static Pose lerp(Pose a, Pose b, float t) {
  // 光照按角度插值（不取模）：方位都在 [-42°, 147°] 里，回到静止相位时方位只增不减，亮面永远顺时针从月亮下方转回去
      float dir = a.dir + (b.dir - a.dir) * t;
      float phase = a.phase + (b.phase - a.phase) * t;

  // 半径按对数插值：从小月亮俯冲到巨大的月球时，放大是匀速的而不是最后一下猛涨
      float r = (float)Math.exp(Math.log(a.r) + (Math.log(b.r) - Math.log(a.r)) * t);
      return new Pose(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, r, dir, phase, a.panX + (b.panX - a.panX) * t, a.panY + (b.panY - a.panY) * t);
   }

  /**
  * 光照方向：dir 为光在屏幕平面上的方位（度，0 = 右，正值向下），phase 为相位角（0 = 满月，180 = 新月）。
  * 返回视空间向量，y 向上（与 gl_FragCoord 一致）。
  */
   public static float[] lightVector(float dir, float phase) {
      double d = Math.toRadians(dir);
      double p = Math.toRadians(phase);
      return new float[]{(float)(Math.sin(p) * Math.cos(d)), (float)(-Math.sin(p) * Math.sin(d)), (float)Math.cos(p)};
   }

  /**
  * 球体着色（menu_moon.frag）：中心与半径为 GUI 坐标，光照向量为视空间（y 向上）。
  * moon = true 时画带月面的不透明月亮（暗面 = base 天色 + earth 比例的地照，挡住星星）；
  * 否则画半透明光照圆点（earth 为暗面不透明度）。返回着色器是否可用。
  */
   public static boolean drawMoon(float x, float y, float radius, float[] l, float earth, Color tint, float alpha, boolean moon, float[] base) {
      Minecraft mc = Minecraft.getInstance();
      float scale = (float)mc.getWindow().getGuiScale();
      float[] b = base != null ? base : new float[3];
  // 只画屏幕内的部分：巨大的月球大半在屏幕外
      float pad = 2.0F;
      ScaledResolution sr = new ScaledResolution(mc);
      float x0 = Math.max(0.0F, x - radius - pad);
      float y0 = Math.max(0.0F, y - radius - pad);
      float x1 = Math.min(sr.getScaledWidth(), x + radius + pad);
      float y1 = Math.min(sr.getScaledHeight(), y + radius + pad);
      if (x1 > x0 && y1 > y0) {
  // tint/alpha go through the vertex colour; the rest in the order of shaders/core/menu_moon.fsh
         int color = new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), (int)(255.0F * Math.max(0.0F, Math.min(1.0F, alpha)))).getRGB();
         Draw2D.customQuad(MoonPipelines.MENU_MOON, net.minecraft.client.gui.render.TextureSetup.noTexture(), x0, y0, x1 - x0, y1 - y0, 0.0F, 0.0F, 1.0F, 1.0F, color, new float[]{
            x * scale, mc.getWindow().getHeight() - y * scale, radius * scale, earth,
  // 月亮边缘 1.6 个物理像素抗锯齿；小点保持 1 像素，不然会糊
            moon ? 1.6F : 1.0F, moon ? 1.0F : 0.0F, moon ? 1.0F : 0.0F, time(),
            l[0], l[1], l[2], b[0], b[1], b[2]
         });
      }

      return true;
   }

  /** 不在世界里时，界面背景换成夜空（游戏内的暂停菜单等保持原版）。 */
   public static boolean active() {
      return Minecraft.getInstance().level == null;
   }

  /** 夜空 + 流星；在 (moonX, moonY) 周围画月晕，强度随亮面比例 litFraction 变化；pan 为镜头视差平移（GUI 像素）。 */
   private static void draw(float width, float height, float moonX, float moonY, float moonR, float litFraction, float[] light, float panX, float panY) {
      Minecraft mc = Minecraft.getInstance();
      float time = time();
      float scale = (float)mc.getWindow().getGuiScale();
      int fbH = mc.getWindow().getHeight();
  // 星空极慢地漂移（GUI 像素 / 秒），取模避免浮点精度随时间变差
      float dx = (time * 1.6F) % 100000.0F;
      float dy = (time * 0.5F) % 100000.0F;
      Draw2D.customQuad(MoonPipelines.MENU_SKY, net.minecraft.client.gui.render.TextureSetup.noTexture(), 0.0F, 0.0F, width, height, 0.0F, 0.0F, 1.0F, 1.0F, -1, new float[]{
         mc.getWindow().getWidth(), fbH, time, scale,
         dx * scale, dy * scale, panX * scale, -panY * scale,
         moonX * scale, fbH - moonY * scale, Math.max(0.001F, moonR * scale), litFraction,
         light[0], light[1], light[2]
      });

      drawMeteor(width, height, time);
   }

  /** 与 menu_sky.frag 相同的天色公式（v：0 = 屏幕顶部），用作月亮暗面的底色；月晕取月边上的满值。 */
   public static float[] skyAt(float v, float litFraction) {
      float horizon = (float)Math.pow(v, 3.0);
      float glow = (0.25F + 0.75F * litFraction) * 0.075F;
      return new float[]{
         0.039F + (0.075F - 0.039F) * v + 0.05F * horizon + 0.62F * glow,
         0.047F + (0.098F - 0.047F) * v + 0.035F * horizon + 0.68F * glow,
         0.11F + (0.20F - 0.11F) * v + 0.08F * horizon + 0.9F * glow
      };
   }

  /**
  * 流星：从屏幕外的右上方斜着划过整个屏幕，到左下方的屏幕外消失。匀速，头部亮、尾巴渐隐。
  * 同时可以有好几颗：每 0.5–1.8 秒来一颗，三成的时候紧跟着再来一两颗；
  * 方向大致相同（像同一场流星雨，方向随时间缓慢漂移），远近不同的流星粗细、亮度、速度各不一样。
  */
   private static void drawMeteor(float width, float height, float time) {
      ThreadLocalRandom rnd = ThreadLocalRandom.current();
      boolean shower = time < meteorShowerUntil;
      if (time >= meteorAt) {
         int burst = shower ? 3 : (rnd.nextFloat() < 0.3F ? 2 + rnd.nextInt(2) : 1);
         for (int k = 0; k < burst; k++) {
            spawnMeteor(width, height, time + k * (0.08F + 0.25F * rnd.nextFloat()), time, rnd);
         }

         meteorAt = time + (shower ? 0.2F : 0.5F + 1.3F * rnd.nextFloat());
      }

      boolean any = false;
      for (Meteor m : meteors) {
         if (m != null && time >= m.start) {
            any = true;
            break;
         }
      }

      if (!any) {
         return;
      }

      for (int i = 0; i < meteors.length; i++) {
         Meteor m = meteors[i];
         if (m == null || time < m.start) {
            continue;
         }

         float p = (time - m.start) / m.len;
         if (p >= 1.0F) {
            meteors[i] = null;
            continue;
         }

  // 头和尾沿路线的位置（像素）；起点终点都在屏幕外，屏幕内看到的是完整的一段横穿
         float head = m.dist * p;
         float tail = Math.max(0.0F, head - m.tail);
         float fade = m.alpha * Math.min(1.0F, Math.min(p / 0.06F, (1.0F - p) / 0.06F));
  // EdMoonlight: 1.8 用加色混合；这里用普通混合的渐变线，尾端透明
         Draw2D.line(m.x + m.dx * tail, m.y + m.dy * tail, m.x + m.dx * head, m.y + m.dy * head, m.width,
            new Color(0.85F, 0.9F, 1.0F, 0.0F).getRGB(), new Color(1.0F, 1.0F, 1.0F, Math.max(0.0F, Math.min(1.0F, fade))).getRGB());
      }
   }

  /** 放出一颗流星（start 可以稍晚于 now：同一批里的后几颗）；池满了就不放。 */
   private static void spawnMeteor(float width, float height, float start, float now, ThreadLocalRandom rnd) {
      int slot = -1;
      int limit = now < meteorShowerUntil ? meteors.length : MAX_METEORS;
      for (int i = 0; i < limit; i++) {
         if (meteors[i] == null) {
            slot = i;
            break;
         }
      }

      if (slot < 0) {
         return;
      }

  // 方向：向左下，与水平夹约 15°–35°；整场流星雨的方向随时间缓慢摆动，每颗再各自偏一点
      double radiant = 155.0 + 8.0 * Math.sin(now * 0.05);
      double a = Math.toRadians(radiant + (rnd.nextDouble() - 0.5) * 12.0);
      float ux = (float)Math.cos(a);
      float uy = (float)Math.sin(a);
  // 路线经过屏幕上半部的某一点，向两头延伸到屏幕外（四边各留 margin）
      float px = width * (0.2F + 0.8F * rnd.nextFloat());
      float py = height * (0.02F + 0.5F * rnd.nextFloat());
      float margin = Math.max(width, height) * 0.25F;
      float tIn = -Float.MAX_VALUE;
      float tOut = Float.MAX_VALUE;
      float[][] slabs = {{px, ux, -margin, width + margin}, {py, uy, -margin, height + margin}};
      for (float[] sl : slabs) {
         if (Math.abs(sl[1]) > 1.0E-5F) {
            float t0 = (sl[2] - sl[0]) / sl[1];
            float t1 = (sl[3] - sl[0]) / sl[1];
            tIn = Math.max(tIn, Math.min(t0, t1));
            tOut = Math.min(tOut, Math.max(t0, t1));
         }
      }

      Meteor m = new Meteor();
  // 远近：近的粗、亮、快、尾巴长，远的细、淡、慢
      float near = rnd.nextFloat();
      m.start = start;
      m.x = px + ux * tIn;
      m.y = py + uy * tIn;
      m.dx = ux;
      m.dy = uy;
      m.dist = tOut - tIn;
      m.len = m.dist / (width / (1.6F - 0.6F * near));
      m.tail = width * (0.1F + 0.14F * near);
      m.alpha = 0.35F + 0.5F * near;
      m.width = 0.9F + 0.8F * near;
      meteors[slot] = m;
   }
}
