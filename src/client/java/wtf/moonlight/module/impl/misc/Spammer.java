// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import com.cubk.EventTarget;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MessageListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.misc.MessageFile;

/**
 * 循环刷屏 + 自动回复客户端名。消息列表存在 EdMoonlight/spammer/spammer.txt（与 KillSay 同格式），
 * ClickGUI 里用 MessageListValue 编辑；间隔受最低阈值限制，换世界/断线时暂停一轮，回复有全局冷却并跳过自己发的消息。
 */
@ModuleInfo(
   name = "Spammer",
   category = Categor.Misc
)
public class Spammer extends Module {
  /** 低于这个间隔容易被服务器踢出，Slider 最小值与代码里的硬下限都用它 */
   private static final long MIN_DELAY_MS = 1000L;
   private static final long MIN_REPLY_COOLDOWN_MS = 3000L;
  /** 1.8.9 服务端对超长聊天直接踢人 */
   private static final int CHAT_LIMIT = 100;
   private static final String[] DEFAULT_MESSAGES = new String[]{
      "EdMoonlight on top! <Random>",
      "EdMoonlight - 最流畅的 PvP 体验 <Random>",
      "Get EdMoonlight, get good. <Random>"
   };
   private static final List<String> DEFAULT_HEADER = Arrays.asList(
      "# Spammer messages",
      "# Format: <index>.<text>   e.g. 1.Hello",
      "# Messages are sent in index order, looping back to the first after the last.",
      "# Lines starting with # or // are comments and are ignored.",
      "# Placeholders: <Random> = random 5-char string (helps bypass duplicate-message kicks), <Name> = your own name",
      "# Edit in game via the Spammer settings in the ClickGUI"
   );
  /** 常见的“你用的什么客户端”问法；全部小写、按包含匹配 */
   private static final String[] QUESTION_KEYWORDS = new String[]{
      "what client", "which client", "what's your client", "whats your client", "wut client",
      "what hack", "which hack", "what cheat", "which cheat", "what are you using", "what do you use",
      "client?", "hacks?",
      "什么客户端", "啥客户端", "哪个客户端", "什么端", "啥端", "客户端叫什么", "用的什么客户端", "用的什么端"
   };
   private static final String REPLY_TEXT = "EdMoonlight";
   private static final Pattern NAME_PATTERN = Pattern.compile("<name>", Pattern.CASE_INSENSITIVE);
  /**
   * “vote &lt;我的ID&gt; disabler spammer” 这类点名关停的语义词表（全英文，与界面语言无关）。
   * 判定只看词根前缀 + 是否出现自己的 ID，所以顺序、大小写、标点怎么变都能命中：
   * "vote YG disabler spammer" / "YG spammer disable vote" / "!vote yg spammer" /
   * "please vote to disable YG's spammer" / "vote yg off spammer" 都算。
   */
   private static final String[] VOTE_PREFIXES = new String[]{"vote", "poll", "ballot"};
   private static final String[] DISABLE_PREFIXES = new String[]{"disabl", "turnoff", "shutoff", "remov", "ban", "block", "stop", "kill"};
   private static final String[] SPAMMER_PREFIXES = new String[]{"spam", "flood", "advert"};
   /** 小于这个长度的名字只做整词比对，避免叫 "a" 之类的人被随便一句话命中 */
   private static final int MIN_LOOSE_NAME_LENGTH = 3;
   /** 触发后同一会话内的去抖（模块已经关了，这里只挡 netty 线程上的连发） */
   private static final long VOTE_TRIGGER_DEBOUNCE_MS = 1000L;

   public final SliderValue delay = new SliderValue("Delay (ms)", 5000.0F, (float)MIN_DELAY_MS, 60000.0F, 100.0F, this);
   public final MessageListValue messages = new MessageListValue(
      "Messages", this, () -> true, this::listEntries, this::saveMessages,
      (text, name) -> MessageFile.sanitize(this.applyPlaceholders(text, name)), DEFAULT_MESSAGES
   );
   public final BoolValue autoReply = new BoolValue("Auto Reply", false, this);
   public final SliderValue replyCooldown = new SliderValue("Reply Cooldown (ms)", 10000.0F, (float)MIN_REPLY_COOLDOWN_MS, 120000.0F, 500.0F, this, () -> this.autoReply.get());
  /** 有人在聊天里投票关掉我的 spammer 时，自动把本模块关掉，并且不自己再开回来 */
   public final BoolValue autoDisableOnVote = new BoolValue("Auto Disable on Vote", true, this);

   private final TreeMap<Integer, String> messageList = new TreeMap<>();
   private long fileLastModified = -1L;
  /** 循环进度：下一条要发的消息在排序后列表里的位置 */
   private int position;
   private long nextSendAt;
   private long lastReplyAt;
   private long lastVoteDisableAt;

   public Spammer() {
      this.migrateLegacyFile();
      this.ensureSpammerFile();
   }

   @Override
   public void onEnable() {
      this.reloadMessages();
      this.position = 0;
  // 进游戏前就开着（配置自动开启）时没有玩家，第一条推迟到下一个间隔
      this.nextSendAt = mc.player == null ? System.currentTimeMillis() + this.delayMs() : 0L;
      super.onEnable();
   }

   @EventTarget
   private void onUpdate(UpdateEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      long now = System.currentTimeMillis();
      if (now < this.nextSendAt) {
         return;
      }

      this.loadMessages();
      if (this.messageList.isEmpty()) {
         this.nextSendAt = now + this.delayMs();
         this.debug("No messages in spammer.txt, waiting.");
         return;
      }

      List<String> ordered = new ArrayList<>(this.messageList.values());
      if (this.position >= ordered.size()) {
         this.position = 0;
      }

      String text = this.applyPlaceholders(ordered.get(this.position), mc.player.getName().getString());
      text = MessageFile.sanitize(text);
      if (text.isEmpty()) {
         this.nextSendAt = now + this.delayMs();
         this.position++;
         return;
      }

      if (text.length() > CHAT_LIMIT) {
         Client.LOGGER.warn("[Spammer] Skipping message {} ({} chars > {}): shorten it to avoid a kick.", this.position + 1, text.length(), CHAT_LIMIT);
         this.debug("Skipped message " + (this.position + 1) + ": longer than " + CHAT_LIMIT + " chars.");
         this.nextSendAt = now + this.delayMs();
         this.position++;
         return;
      }

      mc.player.connection.sendChat(text);
      this.debug("Sent " + (this.position + 1) + "/" + ordered.size() + ": " + text);
      this.position++;
      this.nextSendAt = now + this.delayMs();
   }

  /** 换世界/断线重连：从头开始循环并等满一个间隔，避免连接不稳定时堆积发送 */
   @EventTarget
   private void onWorld(WorldEvent event) {
      this.position = 0;
      this.nextSendAt = System.currentTimeMillis() + this.delayMs();
      this.debug("World changed, cycle paused for one interval.");
   }

   @EventTarget
   private void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING) {
         return;
      }

      String formatted = chatText(event.getPacket());
      String raw = formatted == null ? null : ChatFormatting.stripFormatting(formatted);
      if (raw == null || raw.isEmpty()) {
         return;
      }

  // 有人投票点名关掉我的 spammer：先把自己关掉，后面的自动回复不再执行
      if (this.autoDisableOnVote.get() && this.isVoteDisableAgainstSelf(raw)) {
         this.disableByVote(raw);
         return;
      }

      if (!this.autoReply.get()) {
         return;
      }

  // 自己发的消息（服务器回显里带自己的名字）不触发，防止自我回复/死循环
      if (mc.player != null && raw.contains(mc.player.getName().getString())) {
         return;
      }

      String lower = raw.toLowerCase(java.util.Locale.ROOT);
      boolean matches = false;
      for (String keyword : QUESTION_KEYWORDS) {
         if (lower.contains(keyword)) {
            matches = true;
            break;
         }
      }

      if (!matches) {
         return;
      }

      long now = System.currentTimeMillis();
      long remaining = this.lastReplyAt + this.replyCooldownMs() - now;
      if (remaining > 0L) {
         this.debug("Reply suppressed (cooldown " + remaining / 1000L + "s left): " + raw);
         return;
      }

      if (mc.player == null) {
         return;
      }

      mc.player.connection.sendChat(REPLY_TEXT);
      this.lastReplyAt = now;
      this.debug("Auto-replied \"" + REPLY_TEXT + "\" to: " + raw);
   }

   private long delayMs() {
      return Math.max(MIN_DELAY_MS, this.delay.getValue().longValue());
   }

   private long replyCooldownMs() {
      return Math.max(MIN_REPLY_COOLDOWN_MS, this.replyCooldown.getValue().longValue());
   }

  /**
   * 取出这条包里的聊天正文；不是聊天包就返回 null。
   * 现代服务端玩家发言走 PlayerChat / DisguisedChat，老服务端（及转译层）走 SystemChat，三种都要看，
   * 否则 1.21 服务端上的投票消息根本到不了这里。自己发的回显直接丢掉。
   */
   private static String chatText(Packet<?> packet) {
      if (packet instanceof ClientboundSystemChatPacket chat) {
         return chat.content().getString();
      }

      if (packet instanceof ClientboundPlayerChatPacket chat) {
         if (mc.player != null && chat.sender() != null && chat.sender().equals(mc.player.getUUID())) {
            return null;
         }
         return chat.unsignedContent() != null ? chat.unsignedContent().getString() : chat.body().content();
      }

      if (packet instanceof ClientboundDisguisedChatPacket chat) {
         return chat.message().getString();
      }

      return null;
   }

  /**
   * 语义判断：同一条聊天里出现“我的 ID”+“spammer”+“投票/关停”任一侧关键词即命中。
   * 逐字匹配 "vote xxx disabler spammer" 太脆，改名、加叹号命令前缀、换成 "disable his spammer" 就漏，
   * 所以这里拆词只看词根前缀，顺序无所谓。
   */
   private boolean isVoteDisableAgainstSelf(String raw) {
      if (mc.player == null) {
         return false;
      }

      String lower = raw.toLowerCase(Locale.ROOT);
      String self = compact(mc.player.getName().getString().toLowerCase(Locale.ROOT));
      if (self.isEmpty()) {
         return false;
      }

  // 名字可能带下划线/数字（YG_YT），先用压缩后的整串兜一次，再按词比对
      boolean nameHit = self.length() >= MIN_LOOSE_NAME_LENGTH && compact(lower).contains(self);
      boolean voteHit = false;
      boolean disableHit = false;
      boolean spammerHit = false;

      for (String token : lower.split("[^a-z0-9_]+")) {
         String plain = compact(token);
         if (plain.isEmpty()) {
            continue;
         }

         if (plain.equals(self)) {
            nameHit = true;
         }
         if (hasPrefix(plain, VOTE_PREFIXES)) {
            voteHit = true;
         }
         if (hasPrefix(plain, DISABLE_PREFIXES) || plain.equals("off")) {
            disableHit = true;
         }
         if (hasPrefix(plain, SPAMMER_PREFIXES)) {
            spammerHit = true;
         }
      }

  // spammer 是自己的模块名，必须出现；否则 "vote YG kill" 这种普通聊天也会误判
      if (!nameHit || !spammerHit) {
         return false;
      }

  // 投票和关停只要沾一边：这句话的意思就是“把他那个 spammer 关掉”
      return voteHit || disableHit;
   }

   private static boolean hasPrefix(String token, String[] prefixes) {
      for (String prefix : prefixes) {
         if (token.startsWith(prefix)) {
            return true;
         }
      }

      return false;
   }

   /** 只留 a-z0-9；名字里的下划线、格式符、全角/空格差异都被抹平 */
   private static String compact(String text) {
      StringBuilder builder = new StringBuilder(text.length());

      for (int i = 0; i < text.length(); i++) {
         char c = text.charAt(i);
         if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
            builder.append(c);
         }
      }

      return builder.toString();
   }

  /**
   * 命中投票关停：关掉模块并把 State=false 立刻写进当前配置，重进游戏/换世界都不会自己开回来；
   * 只有玩家自己在 ClickGUI 或按键上重新打开才会继续刷屏。
   */
   private void disableByVote(String raw) {
      long now = System.currentTimeMillis();
      if (now - this.lastVoteDisableAt < VOTE_TRIGGER_DEBOUNCE_MS) {
         return;
      }
      this.lastVoteDisableAt = now;

      this.debug("Vote to disable detected, turning Spammer off: " + raw);
      mc.execute(() -> {
         if (!this.isEnabled()) {
            return;
         }

         this.setEnabled(false);
         String shown = raw.length() > 80 ? raw.substring(0, 80) + "..." : raw;
         DebugUtil.sendMessage(ChatFormatting.RED + "[Spammer] Vote to disable detected (" + ChatFormatting.GRAY
            + shown + ChatFormatting.RED + ") - Spammer turned off. Re-enable it yourself when you want to spam again.");

         if (!Client.INSTANCE.getConfigManager().saveConfig(Client.INSTANCE.getConfigManager().getSetting())) {
            Client.LOGGER.warn("[Spammer] Failed to persist the vote-disable state.");
         }
      });
   }

   private void debug(String message) {
      if (wtf.moonlight.module.impl.misc.Debug.on(wtf.moonlight.module.impl.misc.Debug.Channel.SPAMMER)) {
         DebugUtil.sendMessage("[Spammer] " + message);
      }

      Client.LOGGER.debug("[Spammer] {}", message);
   }

   private String applyPlaceholders(String text, String name) {
      String replaced = NAME_PATTERN.matcher(text).replaceAll(Matcher.quoteReplacement(name));
      return MessageFile.replaceRandom(replaced);
   }

   public File getSpammerFile() {
      return new File(Client.INSTANCE.getSpammerDir(), "spammer.txt");
   }

  /** 旧版把 spammer.txt 直接放在 EdMoonlight 根目录；升级后自动挪进 spammer 子目录。 */
   private void migrateLegacyFile() {
      File legacy = new File(Client.INSTANCE.getMainDir(), "spammer.txt");
      File target = this.getSpammerFile();
      if (!legacy.exists() || target.exists()) {
         return;
      }

      try {
         File directory = target.getParentFile();
         if (directory != null && !directory.exists() && !directory.mkdirs()) {
            Client.LOGGER.warn("[Spammer] Failed to create spammer directory at {}", directory.getAbsolutePath());
            return;
         }

         Files.move(legacy.toPath(), target.toPath());
         Client.LOGGER.info("[Spammer] Migrated spammer.txt to {}", target.getAbsolutePath());
      } catch (IOException exception) {
         Client.LOGGER.error("[Spammer] Failed to migrate legacy spammer.txt", exception);
      }
   }

   public void ensureSpammerFile() {
      File file = this.getSpammerFile();
      if (file.exists()) {
         return;
      }

      try {
         File dir = file.getParentFile();
         if (dir != null && !dir.exists() && !dir.mkdirs()) {
            Client.LOGGER.warn("[Spammer] Failed to create data directory at {}", dir.getAbsolutePath());
         }

         List<String> lines = new ArrayList<>(DEFAULT_HEADER);
         for (int i = 0; i < DEFAULT_MESSAGES.length; i++) {
            lines.add((i + 1) + "." + DEFAULT_MESSAGES[i]);
         }

         Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
         Client.LOGGER.info("[Spammer] Created default spammer.txt at {}", file.getAbsolutePath());
      } catch (IOException var5) {
         Client.LOGGER.error("[Spammer] Failed to create spammer.txt", var5);
      }
   }

   public void reloadMessages() {
      this.fileLastModified = -1L;
      this.loadMessages();
   }

   private void loadMessages() {
      File file = this.getSpammerFile();
      if (!file.exists()) {
         this.ensureSpammerFile();
         if (!file.exists()) {
            this.messageList.clear();
            return;
         }
      }

      long lastModified = file.lastModified();
      if (lastModified == this.fileLastModified) {
         return;
      }

      this.fileLastModified = lastModified;
      MessageFile.read(file, "Spammer", this.messageList);
   }

  /**
  * Writes the given entries to spammer.txt (sorted by index), keeping the comment header of the existing file.
  * The in-memory list is updated right away so a save within the same file timestamp second is not missed.
  */
   public boolean saveMessages(Map<Integer, String> entries) {
      File file = this.getSpammerFile();
      if (!MessageFile.write(file, "Spammer", DEFAULT_HEADER, entries, this.messageList)) {
         return false;
      }

      this.fileLastModified = file.lastModified();
      return true;
   }

  /** 列表副本（按文件修改时间决定要不要重读），供 ClickGUI 的列表编辑器用 */
   private TreeMap<Integer, String> listEntries() {
      this.loadMessages();
      return new TreeMap<>(this.messageList);
   }
}
