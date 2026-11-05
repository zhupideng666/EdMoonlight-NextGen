// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.world.entity.player.Player;

import com.cubk.EventTarget;
import java.awt.Desktop;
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
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;

import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MessageListValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.Workers;

@ModuleInfo(
   name = "KillSay",
   category = Categor.Misc
)
public class KillSay extends Module {
   private static final String[] SOUTHSIDE_MESSAGES = new String[]{
      "<Name> 一破，卧龙出山！你已被southside客户端击毙。",
      "<Name> 双连，一战成名！你已被southside客户端击毙。",
      "<Name> 三连，举世皆惊！你已被southside客户端击毙。",
      "<Name> 四连，天下无敌！你已被southside客户端击毙。",
      "<Name> 五连，诛天灭地！你已被southside客户端击毙。",
      "<Name> 六连，诛天灭地！你已被southside客户端击毙。",
      "<Name> 七连，诛天灭地！你已被southside客户端击毙。"
   };
   private static final String[] EDMOONLIGHT_MESSAGES = new String[]{
      "吾乃暗夜的终点。<Name>，你的名字已被 EdMoonlight 从生死簿上划去。",
      "血月当空，万物皆寂。<Name>，跪下吧——EdMoonlight 的刀刃，从不向凡人留情。",
      "来自深渊的审判已经降临。<Name>，EdMoonlight 宣判：你有罪，且无权上诉。",
      "王座之下，尽是枯骨。<Name>，你不过是 EdMoonlight 王座前最新的一块垫脚石。",
      "世界终焉之时，唯有月光不灭。<Name>，EdMoonlight 已斩断你的因果，滚入轮回吧。"
   };
   private static final List<String> DEFAULT_HEADER = Arrays.asList(
      "# KillSay custom messages",
      "# Format: <index>.<text>   e.g. 1.Hello <Name>",
      "# <index> = kill streak; a message is used from its streak until the next index.",
      "# Lines starting with # or // are comments and are ignored.",
      "# Placeholders: <Name> = killed player name, <Random> = random 5-char string",
      "# Edit in game with .killsay edit"
   );
   private static final String RANDOM_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
   private static final Pattern ENTRY_PATTERN = Pattern.compile("^(\\d+)\\.\\s*(.*)$");
   private static final Pattern NAME_PATTERN = Pattern.compile("<name>", Pattern.CASE_INSENSITIVE);
   private static final Pattern RANDOM_PATTERN = Pattern.compile("<random>", Pattern.CASE_INSENSITIVE);
   public final ListValue mode = new ListValue("Mode", new String[]{"Southside", "EdMoonlight", "Custom"}, "Southside", this);
   // ClickGUI 里的消息列表编辑器：直接读写 killsay.txt，不进模块配置
   public final MessageListValue messages = new MessageListValue(
      "Messages", this, () -> this.mode.is("Custom"), this::listEntries, this::saveCustomMessages,
      (text, name) -> sanitize(this.applyPlaceholders(text, name)), SOUTHSIDE_MESSAGES
   );
   private Player currentTarget;
   private int killStreak;
   private final TreeMap<Integer, String> customMessages = new TreeMap<>();
   private long customFileLastModified = -1L;

   public KillSay() {
      this.ensureKillSayFile();
   }

   @EventTarget
   private void onUpdate(UpdateEvent event) {
      if (this.currentTarget != null && this.currentTarget.isRemoved() && !mc.player.isRemoved() && !mc.player.isSpectator()) {
         if (Math.hypot(this.currentTarget.getX() - mc.player.getX(), this.currentTarget.getZ() - mc.player.getZ()) < 32.0) {
            this.killStreak++;
            this.announce(this.currentTarget.getName().getString());
         }

         this.currentTarget = null;
      }
   }

   @EventTarget
   private void onWorld(WorldEvent event) {
      this.currentTarget = null;
      this.killStreak = 0;
   }

   @EventTarget
   private void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING && event.getPacket() instanceof ClientboundRespawnPacket) {
         this.currentTarget = null;
         this.killStreak = 0;
      }
   }

   @EventTarget
   private void onAttack(AttackEvent event) {
      if (event.getTargetEntity() instanceof Player) {
         this.currentTarget = (Player)event.getTargetEntity();
      }
   }

   private void announce(String name) {
      String message;
      if (this.mode.is("Custom")) {
         this.loadCustomMessages();
         Map.Entry<Integer, String> entry = this.customMessages.floorEntry(this.killStreak);
         if (entry == null) {
            Client.LOGGER.debug("[KillSay] No custom message available for streak {}, skipping.", this.killStreak);
            return;
         }

         message = entry.getValue();
      } else {
         String[] preset = this.presetMessages();
         message = preset[Math.min(this.killStreak, preset.length) - 1];
      }

      String text = sanitize(this.applyPlaceholders(message, name));
      if (!text.isEmpty()) {
         mc.player.connection.sendChat(text);
      }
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

   public File getKillSayFile() {
      return new File(Client.INSTANCE.getKillSayDir(), "killsay.txt");
   }

   public void ensureKillSayFile() {
      try {
         File dir = Client.INSTANCE.getKillSayDir();
         if (!dir.exists() && !dir.mkdirs()) {
            Client.LOGGER.warn("[KillSay] Failed to create killsay directory at {}", dir.getAbsolutePath());
         }

         File file = this.getKillSayFile();
         if (!file.exists()) {
            List<String> lines = new ArrayList<>(DEFAULT_HEADER);
            lines.addAll(
               Arrays.asList(
                  "1.<Name> 您已被EdMoonlight客户端击毙。",
                  "2.<Name> 您已被EdMoonlight客户端击毙。",
                  "3.<Random> 您已被EdMoonlight客户端击毙。"
               )
            );
            Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
            Client.LOGGER.info("[KillSay] Created default killsay.txt at {}", file.getAbsolutePath());
         }
      } catch (IOException var3) {
         Client.LOGGER.error("[KillSay] Failed to create killsay.txt", var3);
      }
   }

   public void reloadCustomMessages() {
      this.customFileLastModified = -1L;
      this.loadCustomMessages();
   }

   private void loadCustomMessages() {
      File file = this.getKillSayFile();
      if (!file.exists()) {
         this.ensureKillSayFile();
         if (!file.exists()) {
            this.customMessages.clear();
            return;
         }
      }

      long lastModified = file.lastModified();
      if (lastModified == this.customFileLastModified) {
         return;
      }

      this.customFileLastModified = lastModified;
      this.customMessages.clear();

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
               Client.LOGGER.warn("[KillSay] Ignoring invalid line {} in killsay.txt: {}", lineNumber, trimmed);
               continue;
            }

            int index;
            try {
               index = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException var10) {
               Client.LOGGER.warn("[KillSay] Ignoring line {} with invalid index in killsay.txt: {}", lineNumber, trimmed);
               continue;
            }

            if (index <= 0) {
               Client.LOGGER.warn("[KillSay] Ignoring line {} with non-positive index in killsay.txt: {}", lineNumber, trimmed);
               continue;
            }

            if (this.customMessages.put(index, matcher.group(2)) != null) {
               Client.LOGGER.warn("[KillSay] Duplicate index {} in killsay.txt; using the last occurrence (line {}).", index, lineNumber);
            }
         }
      } catch (IOException var11) {
         Client.LOGGER.error("[KillSay] Failed to read killsay.txt", var11);
      }
   }

   /**
    * Writes the given entries to killsay.txt (sorted by index), keeping the comment header of the existing file.
    * The in-memory list is updated right away so a save within the same file timestamp second is not missed.
    */
   public boolean saveCustomMessages(Map<Integer, String> entries) {
      File file = this.getKillSayFile();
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
         Client.LOGGER.warn("[KillSay] Failed to read killsay.txt header, writing a fresh one", var7);
         lines.clear();
      }

      if (lines.isEmpty()) {
         lines.addAll(DEFAULT_HEADER);
      }

      TreeMap<Integer, String> sorted = new TreeMap<>();

      for (Map.Entry<Integer, String> entry : entries.entrySet()) {
         String text = sanitize(entry.getValue());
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
         Client.LOGGER.error("[KillSay] Failed to write killsay.txt", var6);
         return false;
      }

      this.customMessages.clear();
      this.customMessages.putAll(sorted);
      this.customFileLastModified = file.lastModified();
      return true;
   }

   /** Line breaks and the section sign would get the player kicked when sent as chat. */
   public static String sanitize(String text) {
      if (text == null) {
         return "";
      }

      return text.replace('\r', ' ').replace('\n', ' ').replace("§", "").trim();
   }

   /** The message that would be sent for the given streak with the current mode, or null when nothing would be sent. */
   public String previewMessage(int streak, String name) {
      String message;
      if (this.mode.is("Custom")) {
         this.loadCustomMessages();
         Map.Entry<Integer, String> entry = this.customMessages.floorEntry(streak);
         if (entry == null) {
            return null;
         }

         message = entry.getValue();
      } else {
         String[] preset = this.presetMessages();
         message = preset[Math.max(1, Math.min(streak, preset.length)) - 1];
      }

      return this.applyPlaceholders(message, name);
   }

   public String previewText(String text, String name) {
      return this.applyPlaceholders(text, name);
   }

   /** Custom 列表的副本（按文件修改时间决定要不要重读） */
   private TreeMap<Integer, String> listEntries() {
      this.loadCustomMessages();
      return new TreeMap<>(this.customMessages);
   }

   /**
    * 打开 ClickGUI 并选中 KillSay（右栏显示它的设置与消息列表）。
    * 经 Workers 线程再排回主线程，保证在发出命令的聊天框关闭之后才打开。
    */
   public void openEditor() {
      Workers.Default.execute(() -> mc.execute(() -> {
         if (!this.mode.is("Custom")) {
            DebugUtil.sendMessage("Select Mode > Custom in KillSay to edit the message list.");
         }

         Client.INSTANCE.getDropdownGUI().reveal(this);
         mc.gui.setScreen(Client.INSTANCE.getDropdownGUI());
      }));
   }

   public boolean openFolder() {
      File directory = Client.INSTANCE.getKillSayDir();
      if (!directory.exists() && !directory.mkdirs()) {
         DebugUtil.sendMessage("Failed to create killsay folder: " + directory.getAbsolutePath());
         return false;
      }

      // EdMoonlight 1.21: AWT is headless (no java.awt.Desktop)
      net.minecraft.util.Util.getPlatform().openFile(directory);
      return true;
   }

   public boolean saveConfig() {
      return Client.INSTANCE.getConfigManager().saveConfig(Client.INSTANCE.getConfigManager().getSetting());
   }

   public int getKillStreak() {
      return this.killStreak;
   }

   public TreeMap<Integer, String> getCustomMessages() {
      return this.customMessages;
   }

   /** 内置模式的消息（第 n 条用于第 n 连杀，超过条数后一直用最后一条）；Custom 模式不用它 */
   public String[] presetMessages() {
      return this.mode.is("EdMoonlight") ? EDMOONLIGHT_MESSAGES : SOUTHSIDE_MESSAGES;
   }

   public static String[] getSouthsideMessages() {
      return SOUTHSIDE_MESSAGES;
   }
}
