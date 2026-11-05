// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import com.cubk.EventTarget;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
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
   private static final String RANDOM_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
   private static final Pattern ENTRY_PATTERN = Pattern.compile("^(\\d+)\\.\\s*(.*)$");
   private static final Pattern NAME_PATTERN = Pattern.compile("<name>", Pattern.CASE_INSENSITIVE);
   private static final Pattern RANDOM_PATTERN = Pattern.compile("<random>", Pattern.CASE_INSENSITIVE);

   public final SliderValue delay = new SliderValue("Delay (ms)", 5000.0F, (float)MIN_DELAY_MS, 60000.0F, 100.0F, this);
   public final MessageListValue messages = new MessageListValue(
      "Messages", this, () -> true, this::listEntries, this::saveMessages,
      (text, name) -> KillSay.sanitize(this.applyPlaceholders(text, name)), DEFAULT_MESSAGES
   );
   public final BoolValue autoReply = new BoolValue("Auto Reply", false, this);
   public final SliderValue replyCooldown = new SliderValue("Reply Cooldown (ms)", 10000.0F, (float)MIN_REPLY_COOLDOWN_MS, 120000.0F, 500.0F, this, () -> this.autoReply.get());
   public final BoolValue debug = new BoolValue("Debug", false, this);

   private final TreeMap<Integer, String> messageList = new TreeMap<>();
   private long fileLastModified = -1L;
   /** 循环进度：下一条要发的消息在排序后列表里的位置 */
   private int position;
   private long nextSendAt;
   private long lastReplyAt;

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
      text = KillSay.sanitize(text);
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
      if (!this.autoReply.get() || event.getState() != PacketEvent.State.INCOMING || !(event.getPacket() instanceof ClientboundSystemChatPacket chat)) {
         return;
      }

      String raw = ChatFormatting.stripFormatting(chat.content().getString());
      if (raw == null || raw.isEmpty()) {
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

   private void debug(String message) {
      if (this.debug.get()) {
         DebugUtil.sendMessage("[Spammer] " + message);
      }

      Client.LOGGER.debug("[Spammer] {}", message);
   }

   private String applyPlaceholders(String text, String name) {
      String replaced = NAME_PATTERN.matcher(text).replaceAll(Matcher.quoteReplacement(name));
      Matcher matcher = RANDOM_PATTERN.matcher(replaced);
      StringBuffer buffer = new StringBuffer();

      while (matcher.find()) {
         matcher.appendReplacement(buffer, Matcher.quoteReplacement(randomString()));
      }

      matcher.appendTail(buffer);
      return buffer.toString();
   }

   private static String randomString() {
      StringBuilder builder = new StringBuilder(5);

      for (int i = 0; i < 5; i++) {
         builder.append(RANDOM_CHARS.charAt(ThreadLocalRandom.current().nextInt(RANDOM_CHARS.length())));
      }

      return builder.toString();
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
      this.messageList.clear();

      try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
         String line;
         int lineNumber = 0;

         while ((line = reader.readLine()) != null) {
            lineNumber++;
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("//")) {
               continue;
            }

            Matcher matcher = ENTRY_PATTERN.matcher(trimmed);
            if (!matcher.matches()) {
               Client.LOGGER.warn("[Spammer] Ignoring invalid line {} in spammer.txt: {}", lineNumber, trimmed);
               continue;
            }

            int index;
            try {
               index = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException var10) {
               Client.LOGGER.warn("[Spammer] Ignoring line {} with invalid index in spammer.txt: {}", lineNumber, trimmed);
               continue;
            }

            if (index <= 0) {
               Client.LOGGER.warn("[Spammer] Ignoring line {} with non-positive index in spammer.txt: {}", lineNumber, trimmed);
               continue;
            }

            if (this.messageList.put(index, matcher.group(2)) != null) {
               Client.LOGGER.warn("[Spammer] Duplicate index {} in spammer.txt; using the last occurrence (line {}).", index, lineNumber);
            }
         }
      } catch (IOException var11) {
         Client.LOGGER.error("[Spammer] Failed to read spammer.txt", var11);
      }
   }

   /**
    * Writes the given entries to spammer.txt (sorted by index), keeping the comment header of the existing file.
    * The in-memory list is updated right away so a save within the same file timestamp second is not missed.
    */
   public boolean saveMessages(Map<Integer, String> entries) {
      File file = this.getSpammerFile();
      List<String> lines = new ArrayList<>();

      try {
         if (file.exists()) {
            for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
               String trimmed = line.trim();
               if (trimmed.startsWith("#") || trimmed.startsWith("//")) {
                  lines.add(line);
               }
            }
         }
      } catch (IOException var7) {
         Client.LOGGER.warn("[Spammer] Failed to read spammer.txt header, writing a fresh one", var7);
         lines.clear();
      }

      if (lines.isEmpty()) {
         lines.addAll(DEFAULT_HEADER);
      }

      TreeMap<Integer, String> sorted = new TreeMap<>();

      for (Map.Entry<Integer, String> entry : entries.entrySet()) {
         String text = KillSay.sanitize(entry.getValue());
         if (entry.getKey() != null && entry.getKey() > 0 && !text.isEmpty()) {
            sorted.put(entry.getKey(), text);
         }
      }

      for (Map.Entry<Integer, String> entry : sorted.entrySet()) {
         lines.add(entry.getKey() + "." + entry.getValue());
      }

      try {
         File dir = file.getParentFile();
         if (dir != null && !dir.exists()) {
            dir.mkdirs();
         }

         Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
      } catch (IOException var6) {
         Client.LOGGER.error("[Spammer] Failed to write spammer.txt", var6);
         return false;
      }

      this.messageList.clear();
      this.messageList.putAll(sorted);
      this.fileLastModified = file.lastModified();
      return true;
   }

   /** 列表副本（按文件修改时间决定要不要重读），供 ClickGUI 的列表编辑器用 */
   private TreeMap<Integer, String> listEntries() {
      this.loadMessages();
      return new TreeMap<>(this.messageList);
   }
}
