// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.util.StringUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import com.cubk.EventTarget;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
// EdMoonlight-PORT: 1.8 import net.minecraft.scoreboard.Score
// EdMoonlight-PORT: 1.8 import net.minecraft.util.ChatComponentTranslation
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.misc.Debug;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.impl.player.InvManager;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MessageListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.ScreenshotUtil;
import wtf.moonlight.util.ServerUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.Workers;
import wtf.moonlight.util.misc.Multithreading;
import wtf.moonlight.util.misc.MessageFile;

/**
 * 对局结束后自动处理：检测胜利消息 → 延迟截图（可切第三人称）→ 可选地在聊天栏发消息。
 *
 * <p>胜利检测只走现有网络事件：聊天 / 动作栏（ClientboundSystemChatPacket）、标题 / 副标题（ClientboundSetTitleTextPacket），
 * 另外可选地每秒扫一次侧边栏。全部失败也只会记日志，不会抛到主循环。</p>
 *
 * <p>截图在客户端线程读取 framebuffer（GL 读回不能异步），翻转、裁剪、PNG 编码和磁盘写入都丢给
 * {@link Workers#IO}。第三人称在截图后立刻恢复，另外还有 tick 看门狗和模块关闭时的兜底恢复。</p>
 *
 * <p>聊天消息沿用 Spammer / KillSay 的 EdMoonlight/autoplay/autoplay.txt（序号.文本）格式和
 * MessageListValue 编辑器，支持 &lt;Name&gt; / &lt;Random&gt; / &lt;Wins&gt; / &lt;Time&gt; 占位符、
 * 轮询、间隔、随机抖动和每局条数上限。</p>
 */
@ModuleInfo(
   name = "AutoPlay",
   category = Categor.Misc
)
public class AutoPlay extends Module {
   private static final long MIN_CHAT_INTERVAL_MS = 1000L;
   private static final int CHAT_LIMIT = 100;
   private static final long MESSAGE_EXPIRE_MS = 15000L;
   private static final String DEFAULT_MESSAGES_FILE_NAME = "autoplay.txt";
  // 强胜利短语：必须出现在句首附近、整句不含失败/统计词才算胜利，不再用 "winner"/"恭喜" 这种到处都能命中的词
   private static final String DEFAULT_VICTORY_WORDS = "you won, you win, you have won, you are the winner, victory, 1st place, winner, 胜利, 获胜, 你赢了, 你胜利了, 夺冠, 恭喜获胜";
   private static final String DEFAULT_RESET_WORDS = "starting in, game start, new game, next round, 新的一局, 游戏开始, 准备开始";
  // 命中任意一条直接否决：胜点/胜率/胜场统计、被击败、下一局预告等都不是本局胜利
   private static final String DEFAULT_DEFEAT_WORDS =
      "defeat, you lost, you lose, loser, better luck, try again, victory points, victory condition, win rate, wins:, "
      + "失败, 输了, 败北, 被淘汰, 被击败, 胜利点数, 胜利条件, 胜率, 胜场";
  /** 自己的名字/“你”必须出现在胜利关键词附近这么多字符以内，才认为胜利消息指向自己。 */
   private static final int SELF_WINDOW_CHARS = 24;
   private static final String[] SELF_MARKERS = new String[]{"你", "您", "you"};
  /** 同一局里同一条胜利文本在这段时间内只算一次（防止服务器重复广播把胜场刷高）。 */
   private static final long SAME_TEXT_REARM_MS = 120000L;
   private static final String[] DEFAULT_MESSAGES = new String[]{
      "gg",
      "Good game!",
      "<Random> gg"
   };
   private static final List<String> DEFAULT_HEADER = Arrays.asList(
      "# AutoPlay victory messages",
      "# Format: <index>.<text>   e.g. 1.gg",
      "# Messages are sent in index order, looping back to the first after the last.",
      "# Lines starting with # or // are comments and are ignored.",
      "# Placeholders: <Name> = your name, <Random> = random 5-char string, <Wins> = session wins, <Time> = HH:mm:ss",
      "# Edit in game via the AutoPlay settings in the ClickGUI"
   );
   private static final Pattern NAME_PATTERN = Pattern.compile("<name>", Pattern.CASE_INSENSITIVE);
   private static final Pattern WINS_PATTERN = Pattern.compile("<wins>", Pattern.CASE_INSENSITIVE);
   private static final Pattern TIME_PATTERN = Pattern.compile("<time>", Pattern.CASE_INSENSITIVE);
   private static final Pattern INVALID_FILE_CHARS = Pattern.compile("[\\\\/:*?\"<>|\\p{Cntrl}]");
   private static final Pattern INVALID_NAME_CHARS = Pattern.compile("[\\\\/:*?\"<>|\\p{Cntrl}]");
   private static final Pattern KEYWORD_SEPARATOR = Pattern.compile("[,;|，\\n]");
   private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
   private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH.mm.ss");
   private static final DateTimeFormatter CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   private final BoolValue autoPlay = new BoolValue("AutoPlay", true, this);
   private final BoolValue respawnProperty = new BoolValue("On Respawn", true, this);
  // ---- 胜利动画（仿 CS2 胜利横幅，见 VictoryBanner） ----
   private final BoolValue victoryAnimation = new BoolValue("Victory Animation", true, this);
  // ---- 原有 AutoPlay / AutoGG ----
   private final BoolValue autoGG = new BoolValue("AutoGG", true, this);
  // ---- 自动消息 ----
   private final BoolValue autoMessage = new BoolValue("Auto Message", false, this);
  // ClickGUI 里的消息列表编辑器：数据不进模块配置，直接读写 autoplay.txt
   private final MessageListValue messages = new MessageListValue(
      "Messages", this, this.autoMessage::get, this::listMessageEntries, this::saveMessages,
      (text, name) -> MessageFile.sanitize(this.applyPlaceholders(text, name)), DEFAULT_MESSAGES
   );

  // ---- Capture ----
   private final LabelValue groupCapture = this.group("Capture");
  // ---- 截图 ----
   private final BoolValue screenshot = new BoolValue("Screenshot", true, this);
   private final ListValue captureMode = new ListValue(
      "Capture Mode", new String[]{"Fullscreen", "Region"}, "Fullscreen", this, this.screenshot::get
   );
   private final SliderValue regionX = new SliderValue(
      "Region X (%)", 0.0F, 0.0F, 100.0F, 1.0F, this,
      () -> this.screenshot.get() && this.captureMode.is("Region")
   );
   private final SliderValue regionY = new SliderValue(
      "Region Y (%)", 0.0F, 0.0F, 100.0F, 1.0F, this,
      () -> this.screenshot.get() && this.captureMode.is("Region")
   );
   private final SliderValue regionWidth = new SliderValue(
      "Region Width (%)", 100.0F, 1.0F, 100.0F, 1.0F, this,
      () -> this.screenshot.get() && this.captureMode.is("Region")
   );
   private final SliderValue regionHeight = new SliderValue(
      "Region Height (%)", 100.0F, 1.0F, 100.0F, 1.0F, this,
      () -> this.screenshot.get() && this.captureMode.is("Region")
   );
  // ---- 第三人称 ----
   private final BoolValue thirdPerson = new BoolValue("Third Person", false, this, this.screenshot::get);

  // ---- 以下为固定参数：用 (Module)null / 双参构造声明，不进 module.getValues()，ClickGUI 不显示 ----
   private final StringValue autoGGMessage = new StringValue("AutoGG Message", "gg", (Module)null);
   private final SliderValue autoPlayDelay = new SliderValue("Delay", 3.5F, 1.0F, 10.0F, 0.5F, (Module)null);

  // ---- 胜利检测：Strict Detect 暴露给 ClickGUI，其余为固定参数 ----
  /** 严格匹配：关键词必须出现在句首附近、整句不能含失败/统计词、聊天里还要指向自己。关掉退回旧的全字符串包含。 */
   private final BoolValue strictDetect = new BoolValue("Strict Detect", true, this);
   private final BoolValue victoryDetect = new BoolValue("Victory Detect", true);
   private final BoolValue detectChat = new BoolValue("Detect Chat", true);
   private final BoolValue detectPlayerChat = new BoolValue("Player Chat", false);
   private final BoolValue onlyOwnWin = new BoolValue("Only Own Win", true);
   private final BoolValue detectTitle = new BoolValue("Detect Title", true);
   private final BoolValue detectSidebar = new BoolValue("Detect Sidebar", false);
   private final StringValue victoryWords = new StringValue("Victory Words", DEFAULT_VICTORY_WORDS, (Module)null);
   private final StringValue resetWords = new StringValue("Reset Words", DEFAULT_RESET_WORDS, (Module)null);
   private final StringValue defeatWords = new StringValue("Defeat Words", DEFAULT_DEFEAT_WORDS, (Module)null);
   private final SliderValue duplicateWindow = new SliderValue(
      "Duplicate Window (s)", 60.0F, 5.0F, 300.0F, 5.0F, (Module)null
   );

   private final SliderValue shotDelay = new SliderValue(
      "Shot Delay (ms)", 1500.0F, 0.0F, 10000.0F, 100.0F, (Module)null
   );
  // 保存目录/文件名模板固定为 EdMoonlight/autoplay 和 victory-{timestamp}
   private final StringValue saveFolder = new StringValue("Save Folder", "autoplay", (Module)null);
   private final StringValue fileName = new StringValue("File Name", "victory-{timestamp}", (Module)null);

   private final ListValue thirdPersonView = new ListValue("View", new String[]{"Back", "Front"}, "Back", (Module)null);
   private final SliderValue viewSwitchDelay = new SliderValue(
      "Switch Delay (ms)", 300.0F, 0.0F, 2000.0F, 50.0F, (Module)null
   );

   private final SliderValue messageDelay = new SliderValue(
      "Message Delay (ms)", 1200.0F, 0.0F, 15000.0F, 100.0F, (Module)null
   );
   private final SliderValue maxMessages = new SliderValue("Max Per Round", 1.0F, 1.0F, 5.0F, 1.0F, (Module)null);
   private final SliderValue messageInterval = new SliderValue(
      "Message Interval (ms)", 2500.0F, 1000.0F, 15000.0F, 100.0F, (Module)null
   );
   private final SliderValue messageJitter = new SliderValue("Jitter (ms)", 500.0F, 0.0F, 3000.0F, 50.0F, (Module)null);
   private final SliderValue roundCooldown = new SliderValue(
      "Round Cooldown (s)", 5.0F, 0.0F, 60.0F, 1.0F, (Module)null
   );

   private List<Module> disableOnRespawn;
   private final TimerUtil respawnTimer = new TimerUtil();

  // ---- 消息文件 ----
   private final TreeMap<Integer, String> messageList = new TreeMap<>();
   private long messageFileLastModified = -1L;
   private int messageCursor;

  // ---- 本局状态（都在客户端线程读写） ----
   private int wins;
   private boolean victoryHandled;
   private long lastVictoryAt;
  /** 上一次判定胜利的规范化文本：同一局里同样的广播再来一次不算新的一胜。 */
   private String lastVictoryText = "";
  /** 世界/回合版本号：网络线程排进主线程的旧胜利信号不能在新回合里触发。 */
   private final AtomicInteger roundEpoch = new AtomicInteger();
   private final AtomicInteger sequenceId = new AtomicInteger();
   private volatile boolean sequenceActive;
   private Stage stage = Stage.IDLE;
  /** 消息延迟的定时器还没回来：此时队列为空也不能判定本局已经结束。 */
   private boolean messageDelayPending;
   private final Deque<PendingMessage> pendingMessages = new ArrayDeque<>();
   private long lastMessageAt;
   private long lastRoundMessageAt;
   private boolean roundMessageSent;

  // ---- 第三人称恢复 ----
   private boolean thirdPersonApplied;
   private int thirdPersonPrevious;
   private long thirdPersonRestoreAt;

  // ---- 侧边栏扫描 ----
   private int sidebarTicker;
   private String lastSidebarVictoryText;
  /** 上一次扫描看到的胜利行：连续两次扫描都在才确认，避免抄家/换图时的瞬时文本。 */
   private String pendingSidebarVictoryText;

  // ---- 关键词缓存（网络线程也会读） ----
   private volatile String victoryKeywordSource;
   private volatile List<String> victoryKeywordCache = List.of();
   private volatile String resetKeywordSource;
   private volatile List<String> resetKeywordCache = List.of();
   private volatile String defeatKeywordSource;
   private volatile List<String> defeatKeywordCache = List.of();

   public AutoPlay() {
      this.ensureMessageFile();
   }

   @Override
   public void onEnable() {
      if (this.disableOnRespawn == null) {
         this.disableOnRespawn = Arrays.asList(
            Client.INSTANCE.getModuleManager().getModule(KillAura.class),
            Client.INSTANCE.getModuleManager().getModule(InvManager.class),
            Client.INSTANCE.getModuleManager().getModule(ChestStealer.class)
         );
      }

      this.cancelSequence("module enabled");
      this.roundEpoch.incrementAndGet();
      this.victoryHandled = false;
      this.lastVictoryAt = 0L;
      this.lastVictoryText = "";
      this.sidebarTicker = 0;
      this.lastSidebarVictoryText = null;
      this.pendingSidebarVictoryText = null;
      this.loadMessages();
      super.onEnable();
   }

   @Override
   public void onDisable() {
      this.cancelSequence("module disabled");
      this.roundEpoch.incrementAndGet();
      this.restoreThirdPerson();
      this.victoryHandled = false;
      this.lastVictoryAt = 0L;
      this.lastVictoryText = "";
      this.pendingSidebarVictoryText = null;
      VictoryBanner.INSTANCE.stop();
      super.onDisable();
   }

   @EventTarget
   private void onWorld(WorldEvent event) {
      this.runOnClient(() -> {
         this.beginNewRound("world change");
         this.sidebarTicker = 0;
         VictoryBanner.INSTANCE.stop();
      });
   }

   @EventTarget
   private void onTick(TickEvent event) {
  // 第三视角看门狗：即使定时任务/截图回调没有回来，也不会一直卡在第三人称
      if (this.thirdPersonApplied && System.currentTimeMillis() > this.thirdPersonRestoreAt) {
         Client.LOGGER.warn("[AutoPlay] Third-person restore watchdog fired; restoring the original view.");
         this.restoreThirdPerson();
      }

      if (mc.player == null || mc.level == null) {
         if (this.sequenceActive) {
            this.cancelSequence("world is not loaded");
         }

         return;
      }

      if (++this.sidebarTicker >= 20) {
         this.sidebarTicker = 0;
         this.checkSidebar();
      }

      this.processPendingMessages();
   }

   @EventTarget
   private void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING) {
         return;
      }

      Packet<?> packet = event.getPacket();

      if (packet instanceof ClientboundRespawnPacket) {
  // 新一局/复活：清掉上一局的胜利锁和还在等待的截图
         this.runOnClient(() -> {
            if (this.isEnabled()) {
               this.beginNewRound("respawn");
            }
         });
      } else if (packet instanceof ClientboundSystemChatPacket chat) {
         this.handleChatPacket(chat);
      } else if (packet instanceof ClientboundSetTitleTextPacket title) {
         this.handleTitlePacket(title.text(), false);
      } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket subtitle) {
  // EdMoonlight: 1.21 把标题和副标题拆成了两个包
         this.handleTitlePacket(subtitle.text(), true);
      }

      this.handleLegacyPacket(event, packet);
   }

   private void handleChatPacket(ClientboundSystemChatPacket chat) {
      if (!this.victoryDetect.get() || !this.detectChat.get()) {
         return;
      }

  // type 0 里的原版玩家聊天/表情默认跳过，避免别人打一句 "victory" 就触发；
  // 插件用 type 0 发的系统消息仍会检测。type 1/2 是系统消息/动作栏。
  // EdMoonlight: 1.21 系统消息只有 overlay 标志（动作栏 = 1.8 type 2）；玩家聊天走另一个包
      byte type = (byte)(chat.overlay() ? 2 : 1);
      Component component = chat.content();
      if (type == 0 && !this.detectPlayerChat.get() && isPlayerChatComponent(component)) {
         return;
      }

      String text = cleanText(component);
      if (text.isEmpty()) {
         return;
      }

      if (this.isVictoryText(text, type == 2 ? Source.ACTIONBAR : Source.CHAT)) {
  // 聊天里经常也会广播“XXX 取得了本场胜利”；默认只认提到自己名字/“你”的消息，
  // 避免别人赢一局就在自己这边触发截图。动作栏是只发给自己的，不做该过滤。
         if (type != 2 && this.onlyOwnWin.get() && !this.isOwnVictoryText(text)) {
            this.debug("Ignored a victory line that does not point at me: " + shorten(text));
            return;
         }

         this.signalVictory(type == 2 ? "actionbar" : "chat", text);
      } else if (this.isResetText(text)) {
         this.runOnClient(() -> this.beginNewRound("chat marker"));
      }
   }

   private void handleTitlePacket(Component message, boolean subtitle) {
      if (!this.victoryDetect.get() || !this.detectTitle.get()) {
         return;
      }

      String text = cleanText(message);
      if (text.isEmpty()) {
         return;
      }

      if (this.isVictoryText(text, subtitle ? Source.SUBTITLE : Source.TITLE)) {
         this.signalVictory(subtitle ? "subtitle" : "title", text);
      } else if (this.isResetText(text)) {
  // 标题出现“游戏开始”时，如果上一局的截图还没落盘，直接取消，避免截到新一局
         this.runOnClient(() -> this.beginNewRound("title marker"));
      }
   }

   private void checkSidebar() {
      if (!this.victoryDetect.get() || !this.detectSidebar.get() || this.sequenceActive) {
         return;
      }

      try {
         Scoreboard scoreboard = mc.level.getScoreboard();
         if (scoreboard == null) {
            return;
         }

         Objective objective = scoreboard.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
         if (objective == null) {
            return;
         }

         for (net.minecraft.world.scores.PlayerScoreEntry score : scoreboard.listPlayerScores(objective)) {
            String name = score.owner();
            if (name == null) {
               continue;
            }

            PlayerTeam team = scoreboard.getPlayersTeam(name);
            String text = team == null ? name : team.getPlayerPrefix().getString() + name + team.getPlayerSuffix().getString();
            text = ChatFormatting.stripFormatting(text);
            if (text != null && this.isVictoryText(text, Source.SIDEBAR)) {
  // 侧边栏不会像标题那样消失：同一条胜利行要连续两次扫描（间隔 1 秒）都在才确认，
  // 确认过的那条在本局里不会再触发，换局时清空
               if (text.equals(this.lastSidebarVictoryText)) {
                  return;
               }

               if (text.equals(this.pendingSidebarVictoryText)) {
                  this.pendingSidebarVictoryText = null;
                  this.lastSidebarVictoryText = text;
                  Client.LOGGER.info("[AutoPlay] Sidebar victory line confirmed on the second scan: {}", shorten(text));
                  this.handleVictory("sidebar", text);
               } else {
                  this.pendingSidebarVictoryText = text;
               }

               return;
            }
         }

  // 这一轮扫描没看到胜利行：把还没确认的候选清掉，避免它和下一局的行拼成一次误判
         this.pendingSidebarVictoryText = null;
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Sidebar victory scan failed", throwable);
      }
   }

   private void signalVictory(String source, String text) {
      if (!this.isEnabled()) {
         return;
      }

      int epoch = this.roundEpoch.get();
      Level world = mc.level;
      this.runOnClient(() -> {
         if (epoch == this.roundEpoch.get() && mc.level == world) {
            this.handleVictory(source, text);
         }
      });
   }

   private void handleVictory(String source, String text) {
      try {
         if (!this.isEnabled() || !this.victoryDetect.get() || mc.player == null || mc.level == null) {
            return;
         }

         long now = System.currentTimeMillis();
         String fingerprint = normalize(text);
         if (this.victoryHandled) {
            long since = now - this.lastVictoryAt;
  // 本局已经算过一胜：同一条广播文本在 SAME_TEXT_REARM_MS 内不再算，换个来源也不算
            if (fingerprint.equals(this.lastVictoryText) && since < SAME_TEXT_REARM_MS) {
               this.debug("Duplicate victory text ignored (source=" + source + ", " + since + "ms into the round).");
               return;
            }

            if (since < this.duplicateWindowMs()) {
               this.debug("Duplicate victory ignored (source=" + source + ", " + since + "ms into the lock).");
               return;
            }
         }

         if (this.sequenceActive) {
            this.debug("A victory sequence is already running; ignored another trigger from " + source + ".");
            return;
         }

         if (this.victoryHandled) {
            Client.LOGGER.info("[AutoPlay] Victory lock expired after {} ms; accepting a new victory.", now - this.lastVictoryAt);
         }

         this.victoryHandled = true;
         this.lastVictoryAt = now;
         this.lastVictoryText = fingerprint;
         this.wins++;
         this.playVictoryAnimation();

         String preview = shorten(text);
         Client.LOGGER.info("[AutoPlay] Victory detected via {} (win #{}): {}", source, this.wins, preview);
         this.debug("Victory detected via " + source + ": " + preview);

         int token = this.sequenceId.incrementAndGet();
         this.sequenceActive = true;

         boolean takeScreenshot = this.screenshot.get();
         boolean switchedView = false;
         if (takeScreenshot && this.thirdPerson.get()) {
            switchedView = this.applyThirdPerson();
         }

         if (takeScreenshot) {
            this.stage = Stage.WAITING_CAPTURE;
            long delay = this.shotDelayMs() + (switchedView ? this.viewSwitchDelayMs() : 0L);
            Client.LOGGER.info("[AutoPlay] Screenshot scheduled in {} ms (third person switched: {}).", delay, switchedView);
            if (!this.scheduleOnClient(token, delay, () -> this.captureForSequence(token))) {
               this.restoreThirdPerson();
               this.stage = Stage.WAITING_MESSAGES;
               if (this.autoMessage.get()) {
                  this.enqueueVictoryMessages(token);
               } else {
                  this.finishSequence(token);
               }
            }
         } else {
            this.stage = Stage.WAITING_MESSAGES;
            this.scheduleMessages(token, this.messageDelayMs());
         }
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Victory handling failed", throwable);
         this.cancelSequence("victory handling failed");
      }
   }

  /** 与截图/发消息完全独立：只记一个开始时间，由 VictoryBanner 在 HUD 层自己画。 */
   private void playVictoryAnimation() {
      if (!this.victoryAnimation.get()) {
         return;
      }

      try {
         VictoryBanner.INSTANCE.play(this.playerName(), this.wins);
      } catch (Throwable throwable) {
         Client.LOGGER.warn("[AutoPlay] Victory animation failed to start", throwable);
      }
   }

   public int getWins() {
      return this.wins;
   }

  /** HUD 编辑器里「Victory Animation」元素的显示状态 = 胜利动画开关。 */
   public boolean isVictoryAnimationEnabled() {
      return this.victoryAnimation.get();
   }

   public void setVictoryAnimationEnabled(boolean on) {
      this.victoryAnimation.set(on);
   }

   private void captureForSequence(int token) {
      if (!this.isSequenceValid(token) || this.stage != Stage.WAITING_CAPTURE) {
         return;
      }

      if (!this.screenshot.get()) {
         this.restoreThirdPerson();
         this.stage = Stage.WAITING_MESSAGES;
         this.scheduleMessages(token, 0L);
         return;
      }

      ScreenshotUtil.Raw raw = null;
      try {
         raw = ScreenshotUtil.capture();
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Failed to read the framebuffer for a victory screenshot", throwable);
      } finally {
  // 截图像素已经拿到（或读取失败），立刻把视角恢复，避免停留在第三人称
         this.restoreThirdPerson();
      }

      if (raw != null) {
         File folder = this.resolveScreenshotFolder();
         String name = this.buildScreenshotFileName();
         if (folder == null || name == null) {
            this.debug("Screenshot skipped: invalid save folder or file name.");
         } else {
            boolean region = this.captureMode.is("Region");
            float x = region ? this.regionX.getValue() : 0.0F;
            float y = region ? this.regionY.getValue() : 0.0F;
            float width = region ? this.regionWidth.getValue() : 100.0F;
            float height = region ? this.regionHeight.getValue() : 100.0F;

            ScreenshotUtil.Raw captured = raw;
            try {
               Workers.IO.execute(() -> this.writeScreenshot(captured, folder, name, x, y, width, height));
            } catch (Throwable throwable) {
               Client.LOGGER.error("[AutoPlay] Failed to queue screenshot writer", throwable);
            }
         }
      } else {
         this.notify(NotificationType.WARNING, "AutoPlay", "Screenshot failed");
      }

      if (!this.isSequenceValid(token)) {
         return;
      }

      this.stage = Stage.WAITING_MESSAGES;
      this.scheduleMessages(token, this.messageDelayMs());
   }

   private void scheduleMessages(int token, long delayMs) {
      if (!this.autoMessage.get()) {
         this.finishSequence(token);
         return;
      }

      this.messageDelayPending = true;
      if (!this.scheduleOnClient(token, delayMs, () -> this.enqueueVictoryMessages(token))) {
         this.messageDelayPending = false;
         this.finishSequence(token);
      }
   }

   private void enqueueVictoryMessages(int token) {
      if (!this.isSequenceValid(token)) {
         return;
      }

      this.messageDelayPending = false;
      if (this.stage != Stage.WAITING_MESSAGES) {
         return;
      }

      if (!this.autoMessage.get()) {
         this.finishSequence(token);
         return;
      }

      this.loadMessages();
      List<String> ordered = new ArrayList<>(this.messageList.values());
      if (ordered.isEmpty()) {
         Client.LOGGER.warn("[AutoPlay] Auto Message is enabled but {} has no messages.", this.getMessageFile().getAbsolutePath());
         this.debug("No auto messages configured.");
         this.finishSequence(token);
         return;
      }

      int count = Math.max(1, Math.min(this.maxMessages.getValue().intValue(), ordered.size()));
      long now = System.currentTimeMillis();
      long firstDueAt = now;
      long cooldown = this.roundCooldownMs();
      if (cooldown > 0L && this.lastRoundMessageAt > 0L) {
         firstDueAt = Math.max(firstDueAt, this.lastRoundMessageAt + cooldown);
      }

      long dueAt = firstDueAt;
      int added = 0;

      for (int i = 0; i < count; i++) {
         String template = ordered.get(this.messageCursor % ordered.size());
         this.messageCursor = (this.messageCursor + 1) % ordered.size();

         String text = MessageFile.sanitize(this.applyPlaceholders(template, this.playerName()));
         if (text.isEmpty()) {
            Client.LOGGER.warn("[AutoPlay] Skipping an empty auto message from {}.", this.getMessageFile().getAbsolutePath());
            continue;
         }

         if (text.length() > CHAT_LIMIT) {
            Client.LOGGER.warn(
               "[AutoPlay] Skipping an auto message with {} chars (limit {}): {}",
               text.length(), CHAT_LIMIT, shorten(text)
            );
            continue;
         }

         if (added > 0) {
            dueAt += this.messageIntervalMs();
            long jitter = this.messageJitterMs();
            if (jitter > 0L) {
               dueAt += ThreadLocalRandom.current().nextLong(jitter + 1L);
            }
         }

         this.pendingMessages.add(new PendingMessage(token, text, dueAt, dueAt + MESSAGE_EXPIRE_MS));
         added++;
      }

      if (added == 0) {
         this.debug("No valid auto messages to send.");
         this.finishSequence(token);
         return;
      }

      this.roundMessageSent = false;
      this.debug("Queued " + added + " auto message(s); first in " + Math.max(0L, firstDueAt - now) + "ms.");
   }

   private void processPendingMessages() {
      if (!this.autoMessage.get() && this.stage == Stage.WAITING_MESSAGES) {
         this.finishSequence(this.sequenceId.get());
         return;
      }

      if (this.pendingMessages.isEmpty()) {
         if (this.stage == Stage.WAITING_MESSAGES && !this.messageDelayPending) {
            this.finishSequence(this.sequenceId.get());
         }

         return;
      }

      if (!this.autoMessage.get()) {
         this.pendingMessages.clear();
         this.finishSequence(this.sequenceId.get());
         return;
      }

      long now = System.currentTimeMillis();

      while (!this.pendingMessages.isEmpty()) {
         PendingMessage message = this.pendingMessages.peek();
         if (message.token() != this.sequenceId.get()) {
            this.pendingMessages.clear();
            return;
         }

         if (now < message.dueAt()) {
            return;
         }

         if (now > message.expiresAt()) {
            this.pendingMessages.poll();
            Client.LOGGER.warn("[AutoPlay] Dropped an auto message after waiting too long: {}", shorten(message.text()));
            this.debug("Auto message expired: " + shorten(message.text()));
            continue;
         }

  // 聊天框开着时不抢输入；等用户关掉，超时后丢弃
         if (mc.gui.screen() instanceof ChatScreen) {
            return;
         }

         if (mc.player == null || mc.level == null || mc.player.isRemoved() || mc.player.getHealth() <= 0.0F) {
            this.pendingMessages.clear();
            this.debug("Auto messages cancelled: player/world is no longer valid.");
            this.finishSequence(this.sequenceId.get());
            return;
         }

         if (this.lastMessageAt > 0L && now - this.lastMessageAt < MIN_CHAT_INTERVAL_MS) {
            return;
         }

         try {
            mc.player.connection.sendChat(message.text());
            this.lastMessageAt = now;
            if (!this.roundMessageSent) {
               this.lastRoundMessageAt = now;
               this.roundMessageSent = true;
            }

            this.pendingMessages.poll();
            Client.LOGGER.info("[AutoPlay] Sent auto message: {}", message.text());
            this.debug("Sent auto message: " + message.text());
         } catch (Throwable throwable) {
            this.pendingMessages.poll();
            Client.LOGGER.error("[AutoPlay] Failed to send auto message: {}", shorten(message.text()), throwable);
            this.debug("Auto message failed: " + shorten(message.text()));
         }
      }

      if (this.pendingMessages.isEmpty() && this.stage == Stage.WAITING_MESSAGES) {
         this.finishSequence(this.sequenceId.get());
      }
   }

   private boolean scheduleOnClient(int token, long delayMs, Runnable action) {
      return this.schedule(() -> this.runOnClient(() -> {
         if (!this.isSequenceValid(token)) {
            return;
         }

         try {
            action.run();
         } catch (Throwable throwable) {
            Client.LOGGER.error("[AutoPlay] Delayed victory task failed", throwable);
            this.cancelSequence("delayed task failed");
         }
      }), delayMs);
   }

   private boolean schedule(Runnable task, long delayMs) {
      try {
         Multithreading.schedule(task, Math.max(0L, delayMs), TimeUnit.MILLISECONDS);
         return true;
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Failed to schedule a delayed task", throwable);
         return false;
      }
   }

   private void runOnClient(Runnable action) {
      try {
         if (mc.isSameThread()) {
            action.run();
         } else {
            mc.execute(action);
         }
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Failed to run a client-thread task", throwable);
      }
   }

   private boolean isSequenceValid(int token) {
      return token == this.sequenceId.get() && this.sequenceActive && this.isEnabled();
   }

   private void finishSequence(int token) {
      if (token != this.sequenceId.get()) {
         return;
      }

      this.stage = Stage.IDLE;
      this.sequenceActive = false;
      this.messageDelayPending = false;
      this.pendingMessages.clear();
      this.roundMessageSent = false;
      this.restoreThirdPerson();
      this.debug("Victory sequence finished.");
   }

   private void cancelSequence(String reason) {
      boolean wasActive = this.sequenceActive;
      this.sequenceId.incrementAndGet();
      this.sequenceActive = false;
      this.stage = Stage.IDLE;
      this.messageDelayPending = false;
      this.pendingMessages.clear();
      this.roundMessageSent = false;
      this.restoreThirdPerson();

      if (wasActive) {
         Client.LOGGER.info("[AutoPlay] Victory sequence cancelled: {}", reason);
      }
   }

   private void beginNewRound(String reason) {
  // 新一局开始后，上一局还没执行的截图/消息都不应该再落到新对局里
      this.cancelSequence("new round (" + reason + ")");
      this.resetRound(reason);
   }

   private void resetRound(String reason) {
      if (this.victoryHandled) {
         Client.LOGGER.info("[AutoPlay] Round reset ({}); victory lock cleared.", reason);
      }

      this.roundEpoch.incrementAndGet();
      this.victoryHandled = false;
      this.lastVictoryAt = 0L;
      this.lastVictoryText = "";
      this.lastSidebarVictoryText = null;
      this.pendingSidebarVictoryText = null;
   }

   private boolean applyThirdPerson() {
      try {
         int target = this.thirdPersonView.is("Front") ? 2 : 1;
         int previous = mc.options.getCameraType().ordinal();
         if (previous == target) {
            return false;
         }

         this.thirdPersonPrevious = previous;
         this.thirdPersonApplied = true;
         this.thirdPersonRestoreAt = System.currentTimeMillis()
            + this.shotDelayMs()
            + this.viewSwitchDelayMs()
            + 10000L;
         mc.options.setCameraType(net.minecraft.client.CameraType.values()[target]);
         Client.LOGGER.info("[AutoPlay] Switched to third person ({}) for the screenshot; previous view was {}.", target, previous);
         return true;
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Failed to switch to third person", throwable);
         this.thirdPersonApplied = false;
         return false;
      }
   }

   private void restoreThirdPerson() {
      if (!this.thirdPersonApplied) {
         return;
      }

      int previous = this.thirdPersonPrevious;
      this.thirdPersonApplied = false;
      this.thirdPersonPrevious = -1;

      try {
         if (mc.options != null) {
            mc.options.setCameraType(net.minecraft.client.CameraType.values()[previous]);
            Client.LOGGER.info("[AutoPlay] Restored the previous view ({}).", previous);
         }
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Failed to restore the previous view", throwable);
      }
   }

   private void writeScreenshot(
      ScreenshotUtil.Raw raw, File folder, String name, float x, float y, float width, float height
   ) {
      File target = new File(folder, name);

      try {
         BufferedImage image = raw.toImage(x, y, width, height);
         if (!folder.exists() && !folder.mkdirs()) {
            throw new IOException("Could not create screenshot folder: " + folder.getAbsolutePath());
         }

         File file = uniqueScreenshotFile(folder, name);
         File temporary = new File(folder, file.getName() + ".tmp");

         try {
            if (!ImageIO.write(image, "png", temporary)) {
               throw new IOException("No PNG writer is available");
            }

            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
         } finally {
            if (temporary.exists() && !temporary.delete()) {
               Client.LOGGER.warn("[AutoPlay] Could not delete the temporary screenshot file {}", temporary.getAbsolutePath());
            }
         }

         Client.LOGGER.info(
            "[AutoPlay] Screenshot saved: {} ({}x{}, {} bytes)",
            file.getAbsolutePath(), image.getWidth(), image.getHeight(), file.length()
         );
         this.runOnClient(() -> {
            this.debug("Screenshot saved: " + file.getName());
            this.notify(NotificationType.INFO, "AutoPlay", "Screenshot: " + file.getName());
         });
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Failed to save screenshot to {}", target.getAbsolutePath(), throwable);
         this.runOnClient(() -> {
            this.debug("Screenshot failed: " + throwable.getMessage());
            this.notify(NotificationType.WARNING, "AutoPlay", "Screenshot failed");
         });
      }
   }

   private File resolveScreenshotFolder() {
      try {
         String configured = this.saveFolder.getValue();
         if (configured == null || configured.trim().isEmpty()) {
            configured = "autoplay";
         }

         String expanded = this.replaceFilePlaceholders(configured.trim());
  // 旧版的默认值（相对 .minecraft）迁移到新的 EdMoonlight/autoplay
         if ("screenshots/autoplay".equalsIgnoreCase(expanded)
            || "screenshots\\autoplay".equalsIgnoreCase(expanded)) {
            expanded = "autoplay";
         }

         File folder = new File(expanded);
         if (!folder.isAbsolute()) {
            folder = new File(Client.INSTANCE.getMainDir(), expanded);
         }

         return folder;
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Invalid screenshot folder", throwable);
         return null;
      }
   }

   private String buildScreenshotFileName() {
      try {
         String template = this.fileName.getValue();
         if (template == null || template.trim().isEmpty()) {
            template = "victory-{timestamp}";
         }

         String name = sanitizeFileName(this.replaceFilePlaceholders(template.trim()));
         if (name.isEmpty()) {
            name = "victory";
         }

         if (!name.toLowerCase(Locale.ROOT).endsWith(".png")) {
            name = name + ".png";
         }

         if (name.length() > 120) {
            name = name.substring(0, 116) + ".png";
         }

         return name;
      } catch (Throwable throwable) {
         Client.LOGGER.error("[AutoPlay] Invalid screenshot file name", throwable);
         return "victory-" + System.currentTimeMillis() + ".png";
      }
   }

   private String replaceFilePlaceholders(String template) {
      LocalDateTime now = LocalDateTime.now();
      String player = safeNamePart(this.playerName());
      String server = safeNamePart(this.currentServerName());
      String random = MessageFile.randomToken();
      String result = template;

      result = result.replace("{date}", DATE_FORMAT.format(now));
      result = result.replace("{time}", TIME_FORMAT.format(now));
      result = result.replace("{timestamp}", DATE_FORMAT.format(now) + "_" + TIME_FORMAT.format(now));
      result = result.replace("{player}", player);
      result = result.replace("{server}", server);
      result = result.replace("{wins}", Integer.toString(this.wins));
      result = result.replace("{random}", random);
      return result;
   }

   private String currentServerName() {
      try {
         if (mc.hasSingleplayerServer()) {
            return "singleplayer";
         }

         if (mc.getCurrentServer() != null && mc.getCurrentServer().ip != null) {
            return mc.getCurrentServer().ip;
         }
      } catch (Throwable ignored) {
      }

      return "unknown";
   }

   private String playerName() {
      return mc.player == null ? "player" : mc.player.getName().getString();
   }

   private static String safeNamePart(String text) {
      if (text == null) {
         return "unknown";
      }

      String cleaned = INVALID_NAME_CHARS.matcher(text).replaceAll("_").replace(' ', '_').trim();
      return cleaned.isEmpty() ? "unknown" : cleaned;
   }

   private static String sanitizeFileName(String text) {
      if (text == null) {
         return "";
      }

      String cleaned = INVALID_FILE_CHARS.matcher(text).replaceAll("_").trim();
      while (cleaned.endsWith(".") || cleaned.endsWith(" ")) {
         cleaned = cleaned.substring(0, cleaned.length() - 1);
      }

      return cleaned;
   }

   private static File uniqueScreenshotFile(File folder, String name) {
      File file = new File(folder, name);
      if (!file.exists()) {
         return file;
      }

      String base = name.toLowerCase(Locale.ROOT).endsWith(".png")
         ? name.substring(0, name.length() - 4)
         : name;

      for (int i = 1; i < 1000; i++) {
         File candidate = new File(folder, base + "_" + i + ".png");
         if (!candidate.exists()) {
            return candidate;
         }
      }

      return new File(folder, base + "_" + System.currentTimeMillis() + ".png");
   }

   private long shotDelayMs() {
      return Math.max(0L, this.shotDelay.getValue().longValue());
   }

   private long viewSwitchDelayMs() {
      return Math.max(0L, this.viewSwitchDelay.getValue().longValue());
   }

   private long duplicateWindowMs() {
      return Math.max(5000L, (long)(this.duplicateWindow.getValue() * 1000.0F));
   }

   private long messageDelayMs() {
      return Math.max(0L, this.messageDelay.getValue().longValue());
   }

   private long messageIntervalMs() {
      return Math.max(MIN_CHAT_INTERVAL_MS, this.messageInterval.getValue().longValue());
   }

   private long messageJitterMs() {
      return Math.max(0L, this.messageJitter.getValue().longValue());
   }

   private long roundCooldownMs() {
      return Math.max(0L, (long)(this.roundCooldown.getValue() * 1000.0F));
   }

  /**
  * 聊天广播里的胜利消息是否指向自己：自己的 ID、“你/您”、英文的 you 必须出现在胜利关键词附近
  * （{@link #SELF_WINDOW_CHARS} 个字符以内），而不是整句里随便出现一个“你”就算。
  */
   private boolean isOwnVictoryText(String text) {
      String normalized = normalize(text);
      if (normalized.isEmpty()) {
         return false;
      }

      int keywordIndex = this.victoryKeywordIndex(normalized);
      if (keywordIndex < 0) {
         return false;
      }

      int bestDistance = Integer.MAX_VALUE;
      if (mc.player != null) {
         String ownName = mc.player.getName().getString();
         if (ownName != null && ownName.length() >= 3) {
            bestDistance = nearestDistance(normalized, ownName.toLowerCase(Locale.ROOT), keywordIndex);
         }
      }

      for (String marker : SELF_MARKERS) {
         bestDistance = Math.min(bestDistance, nearestDistance(normalized, marker, keywordIndex));
      }

      return bestDistance <= SELF_WINDOW_CHARS;
   }

   private static int nearestDistance(String haystack, String needle, int keywordIndex) {
      int best = Integer.MAX_VALUE;
      int index = haystack.indexOf(needle);
      while (index >= 0) {
         best = Math.min(best, Math.abs(index - keywordIndex));
         index = haystack.indexOf(needle, index + 1);
      }

      return best;
   }

  /**
  * 按信号源判定胜利文本。严格模式要求：
  * 1) 整句不超过该信号源的长度上限（标题/副标题 40 字符，动作栏 64，聊天 160，侧边栏 48）；
  * 2) 不含失败/统计类词（{@link #DEFAULT_DEFEAT_WORDS}）；
  * 3) 胜利关键词必须出现在句首附近（标题 8、动作栏 24、侧边栏 4、聊天 48 字符以内）；
  * 4) 英文关键词按单词边界匹配，防止 "winner" 命中 "winners"、"victory" 命中 "victorious"。
  */
   private boolean isVictoryText(String text, Source source) {
      String normalized = normalize(text);
      if (normalized.isEmpty()) {
         return false;
      }

      if (!this.strictDetect.get()) {
         return this.victoryKeywordIndex(normalized) >= 0;
      }

      if (normalized.length() > source.maxLength) {
         return this.rejectVictoryCandidate(source, text, "too long: " + normalized.length() + " chars");
      }

      if (this.containsAny(normalized, this.defeatKeywordList())) {
         return this.rejectVictoryCandidate(source, text, "defeat/stat wording");
      }

      int index = this.victoryKeywordIndex(normalized);
      if (index < 0) {
         return false;
      }

      if (index > source.maxKeywordOffset) {
         return this.rejectVictoryCandidate(source, text, "keyword buried at " + index);
      }

      return true;
   }

   private boolean rejectVictoryCandidate(Source source, String text, String reason) {
  // 侧边栏每秒都会扫一次，被否决的行不进调试输出，避免刷屏
      if (source != Source.SIDEBAR) {
         this.debug("Rejected a " + source.label + " victory candidate (" + reason + "): " + shorten(text));
      }

      return false;
   }

   private boolean isResetText(String text) {
      String normalized = normalize(text);
      if (normalized.isEmpty()) {
         return false;
      }

      return this.containsAny(normalized, this.resetKeywordList());
   }

  /** 返回最早出现的胜利关键词下标；ASCII 关键词按单词边界匹配，中文按子串匹配。 */
   private int victoryKeywordIndex(String normalized) {
      int best = -1;
      for (String keyword : this.victoryKeywordList()) {
         if (keyword.isEmpty()) {
            continue;
         }

         int index = indexOfKeyword(normalized, keyword);
         if (index >= 0 && (best < 0 || index < best)) {
            best = index;
         }
      }

      return best;
   }

   private boolean containsAny(String normalized, List<String> keywords) {
      for (String keyword : keywords) {
         if (!keyword.isEmpty() && indexOfKeyword(normalized, keyword) >= 0) {
            return true;
         }
      }

      return false;
   }

   private static int indexOfKeyword(String haystack, String keyword) {
      if (haystack == null || keyword == null || keyword.isEmpty()) {
         return -1;
      }

      if (!isAscii(keyword)) {
         return haystack.indexOf(keyword);
      }

      int from = 0;
      while (from <= haystack.length() - keyword.length()) {
         int index = haystack.indexOf(keyword, from);
         if (index < 0) {
            return -1;
         }

         boolean leftOk = index == 0 || !isWordChar(haystack.charAt(index - 1));
         int end = index + keyword.length();
         boolean rightOk = end >= haystack.length() || !isWordChar(haystack.charAt(end));
         if (leftOk && rightOk) {
            return index;
         }

         from = index + 1;
      }

      return -1;
   }

   private static boolean isAscii(String text) {
      for (int i = 0; i < text.length(); i++) {
         if (text.charAt(i) >= 128) {
            return false;
         }
      }

      return true;
   }

   private static boolean isWordChar(char c) {
      return c == '_' || Character.isLetterOrDigit(c);
   }

  /** 去颜色码、去零宽字符、合并连续空白并转小写；所有匹配都在这份规范化文本上做。 */
   private static String normalize(String text) {
      if (text == null || text.isEmpty()) {
         return "";
      }

      String stripped = ChatFormatting.stripFormatting(text);
      if (stripped == null) {
         stripped = text;
      }

      StringBuilder builder = new StringBuilder(stripped.length());
      boolean pendingSpace = false;
      for (int i = 0; i < stripped.length(); i++) {
         char c = stripped.charAt(i);
         if (c < ' ' || c == '\u00a0' || c == '\u200b' || Character.isWhitespace(c)) {
            pendingSpace = builder.length() > 0;
            continue;
         }

         if (pendingSpace) {
            builder.append(' ');
            pendingSpace = false;
         }

         builder.append(Character.toLowerCase(c));
      }

      return builder.toString();
   }

   private List<String> victoryKeywordList() {
      String source = this.victoryWords.getValue();
      if (source == null) {
         source = "";
      }

      if (!source.equals(this.victoryKeywordSource)) {
         this.victoryKeywordCache = parseKeywords(source, DEFAULT_VICTORY_WORDS);
         this.victoryKeywordSource = source;
      }

      return this.victoryKeywordCache;
   }

   private List<String> resetKeywordList() {
      String source = this.resetWords.getValue();
      if (source == null) {
         source = "";
      }

      if (!source.equals(this.resetKeywordSource)) {
         this.resetKeywordCache = parseKeywords(source, DEFAULT_RESET_WORDS);
         this.resetKeywordSource = source;
      }

      return this.resetKeywordCache;
   }

   private List<String> defeatKeywordList() {
      String source = this.defeatWords.getValue();
      if (source == null) {
         source = "";
      }

      if (!source.equals(this.defeatKeywordSource)) {
         this.defeatKeywordCache = parseKeywords(source, DEFAULT_DEFEAT_WORDS);
         this.defeatKeywordSource = source;
      }

      return this.defeatKeywordCache;
   }

   private static List<String> parseKeywords(String source, String defaults) {
      List<String> result = new ArrayList<>();
      if (source != null) {
         for (String part : KEYWORD_SEPARATOR.split(source)) {
            String keyword = part.trim().toLowerCase(Locale.ROOT);
            if (!keyword.isEmpty()) {
               result.add(keyword);
            }
         }
      }

      if (result.isEmpty()) {
         for (String part : KEYWORD_SEPARATOR.split(defaults)) {
            String keyword = part.trim().toLowerCase(Locale.ROOT);
            if (!keyword.isEmpty()) {
               result.add(keyword);
            }
         }
      }

      return List.copyOf(result);
   }

   private String applyPlaceholders(String text, String name) {
      if (text == null) {
         return "";
      }

      String safeName = name == null ? "" : name;
      String replaced = NAME_PATTERN.matcher(text).replaceAll(Matcher.quoteReplacement(safeName));
      replaced = WINS_PATTERN.matcher(replaced).replaceAll(Matcher.quoteReplacement(Integer.toString(this.wins)));
      replaced = TIME_PATTERN.matcher(replaced).replaceAll(Matcher.quoteReplacement(CLOCK_FORMAT.format(LocalDateTime.now())));

      return MessageFile.replaceRandom(replaced);
   }

   private static String findRunCommand(Component component, String prefix) {
      if (component.getStyle().getClickEvent() instanceof net.minecraft.network.chat.ClickEvent.RunCommand run && run.command().startsWith(prefix)) {
         return run.command();
      }
      for (Component sibling : component.getSiblings()) {
         String found = findRunCommand(sibling, prefix);
         if (found != null) {
            return found;
         }
      }
      return null;
   }

   private static boolean isPlayerChatComponent(Component component) {
      if (!(component.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translation)) {
         return false;
      }

      String key = translation.getKey();
      return "chat.type.text".equals(key) || "chat.type.team.text".equals(key) || "chat.type.emote".equals(key);
   }

   private static String cleanText(Component component) {
      if (component == null) {
         return "";
      }

      String text = component.getString();
      if (text == null) {
         return "";
      }

      String cleaned = ChatFormatting.stripFormatting(text);
      return cleaned == null ? "" : cleaned.replace('\r', ' ').replace('\n', ' ').trim();
   }

   private static String shorten(String text) {
      if (text == null) {
         return "";
      }

      return text.length() <= 120 ? text : text.substring(0, 117) + "...";
   }

   private void notify(NotificationType type, String title, String description) {
      this.runOnClient(() -> {
         if (this.isEnabled()) {
            NotificationManager.post(type, title, description);
         }
      });
   }

   private void debug(String message) {
      Client.LOGGER.debug("[AutoPlay] {}", message);
      if (!Debug.on(Debug.Channel.AUTO_PLAY) || !this.isEnabled()) {
         return;
      }

      String line = "[AutoPlay] " + message;
      this.runOnClient(() -> DebugUtil.sendMessage(line));
   }

  // ---- EdMoonlight/autoplay/autoplay.txt（与 Spammer / KillSay 相同的格式和读写方式） ----

   public File getMessageFile() {
      return new File(Client.INSTANCE.getAutoPlayDir(), DEFAULT_MESSAGES_FILE_NAME);
   }

   public void ensureMessageFile() {
      File file = this.getMessageFile();
      if (file.exists()) {
         return;
      }

      try {
  // 之前版本把 autoplay.txt 直接放在 EdMoonlight 根目录，升级时自动挪进 autoplay 子目录
         File legacy = new File(Client.INSTANCE.getMainDir(), DEFAULT_MESSAGES_FILE_NAME);
         if (legacy.exists()) {
            File directory = file.getParentFile();
            if (directory != null && !directory.exists() && !directory.mkdirs()) {
               Client.LOGGER.warn("[AutoPlay] Failed to create autoplay directory at {}", directory.getAbsolutePath());
            } else {
               Files.move(legacy.toPath(), file.toPath());
               Client.LOGGER.info("[AutoPlay] Migrated autoplay.txt to {}", file.getAbsolutePath());
               return;
            }
         }

         File directory = file.getParentFile();
         if (directory != null && !directory.exists() && !directory.mkdirs()) {
            Client.LOGGER.warn("[AutoPlay] Failed to create the message data directory at {}", directory.getAbsolutePath());
         }

         List<String> lines = new ArrayList<>(DEFAULT_HEADER);
         for (int i = 0; i < DEFAULT_MESSAGES.length; i++) {
            lines.add((i + 1) + "." + DEFAULT_MESSAGES[i]);
         }

         Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
         Client.LOGGER.info("[AutoPlay] Created default autoplay.txt at {}", file.getAbsolutePath());
      } catch (IOException exception) {
         Client.LOGGER.error("[AutoPlay] Failed to create autoplay.txt", exception);
      }
   }

   public void reloadMessages() {
      this.messageFileLastModified = -1L;
      this.loadMessages();
   }

   private void loadMessages() {
      File file = this.getMessageFile();
      if (!file.exists()) {
         this.ensureMessageFile();
         if (!file.exists()) {
            this.messageList.clear();
            return;
         }
      }

      long lastModified = file.lastModified();
      if (lastModified == this.messageFileLastModified) {
         return;
      }

      this.messageFileLastModified = lastModified;
      MessageFile.read(file, "AutoPlay", this.messageList);
   }

  /**
  * 把编辑后的列表写回 autoplay.txt（按序号排序，保留注释头）。
  * 同时更新内存列表，避免同一秒内修改后因文件时间戳没变而读不到。
  */
   private boolean saveMessages(Map<Integer, String> entries) {
      File file = this.getMessageFile();
      if (!MessageFile.write(file, "AutoPlay", DEFAULT_HEADER, entries, this.messageList)) {
         return false;
      }

      this.messageFileLastModified = file.lastModified();
      return true;
   }

   private TreeMap<Integer, String> listMessageEntries() {
      this.loadMessages();
      return new TreeMap<>(this.messageList);
   }

  // ---- 原有 AutoGG / 自动重开逻辑 ----

   private void handleLegacyPacket(PacketEvent event, Packet<?> packet) {
      if (mc.level == null || ServerUtil.isHypixelLobby()) {
         return;
      }

      if (!event.isCancelled() && packet instanceof ClientboundSystemChatPacket chat) {
         String message = chat.content().getString();
         if (message == null) {
            return;
         }

         String strippedMessage = ChatFormatting.stripFormatting(message);
  // EdMoonlight: 1.8 在 toString() 里找 ClickEvent{action=RUN_COMMAND, value='/play ...'}；1.21 直接遍历组件找点击命令
         String playCommand = findRunCommand(chat.content(), "/play ");
         if (playCommand != null) {
            if (this.autoGG.get() && !strippedMessage.startsWith("You died!")) {
               DebugUtil.send("/ac " + this.autoGGMessage.getValue());
            }

            if (this.autoPlay.get()) {
               this.sendToGame(playCommand);
            }
         }
      }

      if (this.respawnProperty.get() && packet instanceof ClientboundRespawnPacket && this.respawnTimer.hasTimeElapsed(50L)) {
         ChestStealer.getOpenedChest().clear();
         boolean messageSent = false;

         if (this.disableOnRespawn != null) {
            for (Module module : this.disableOnRespawn) {
               if (module != null && module.isEnabled()) {
                  module.toggle();
                  if (!messageSent) {
                     messageSent = true;
                  }
               }
            }
         }

         if (messageSent) {
            NotificationManager.post(NotificationType.INFO, "Respawn Detected!", "Disabled movement modules/aura.", 3.5F);
         }

         this.respawnTimer.reset();
      }
   }

   private void sendToGame(String mode) {
      float delay = this.autoPlayDelay.getValue();
      String delayText = delay > 0.0F ? String.format("in %.1f s", delay) : "immediately";
      NotificationManager.post(NotificationType.INFO, "Playing Again!", "Playing again " + delayText + ".", delay);
      Multithreading.schedule(() -> DebugUtil.send(mode), (long)delay, TimeUnit.SECONDS);
   }

  /**
  * 胜利信号源及其判定门槛。标题/副标题是服务器单独发给自己的，门槛最紧；
  * 聊天最容易被别人打字误伤，所以还额外要求自己的名字/“你”出现在关键词附近。
  */
   private enum Source {
      CHAT("chat", 160, 48),
      ACTIONBAR("actionbar", 64, 24),
      TITLE("title", 40, 8),
      SUBTITLE("subtitle", 40, 8),
      SIDEBAR("sidebar", 48, 4);

      private final String label;
      private final int maxLength;
      private final int maxKeywordOffset;

      Source(String label, int maxLength, int maxKeywordOffset) {
         this.label = label;
         this.maxLength = maxLength;
         this.maxKeywordOffset = maxKeywordOffset;
      }
   }

   private enum Stage {
      IDLE,
      WAITING_CAPTURE,
      WAITING_MESSAGES
   }

   private record PendingMessage(int token, String text, long dueAt, long expiresAt) {
   }
}
