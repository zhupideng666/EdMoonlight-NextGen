package wtf.moonlight.command.impl;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.module.impl.misc.KillSay;
import wtf.moonlight.util.DebugUtil;

public class KillSayCommand extends Command {
   private static final int MAX_LISTED_CUSTOM_ENTRIES = 10;

   private static final List<String> SUB_COMMANDS = Arrays.asList(
      "edit", "mode", "list", "add", "set", "insert", "remove", "move", "swap", "renumber", "preview", "openfolder"
   );

   @Override
   public String getUsage() {
      return "killsay <edit/mode/list/add/set/insert/remove/move/swap/renumber/preview/openfolder>";
   }

   @Override
   public String[] getAliases() {
      return new String[]{"killsay"};
   }

   @Override
   public List<String> getCompletions(String[] args) {
      // 只补全子命令和模式名：消息文本和序号不能参与前缀展开，否则 "2" 会被展开成 "12"
      if (args.length == 1) {
         return SUB_COMMANDS;
      }

      if (args.length == 2 && args[0].equalsIgnoreCase("mode")) {
         KillSay killSay = this.getKillSay();
         if (killSay != null) {
            return Arrays.asList(killSay.mode.getModes());
         }
      }

      return Collections.emptyList();
   }

   @Override
   public void execute(String[] args) {
      if (args.length < 2 || args[1].equalsIgnoreCase("edit")) {
         this.getKillSay().openEditor();
         return;
      }

      String subCommand = args[1].toLowerCase(java.util.Locale.ROOT);
      switch (subCommand) {
         case "mode" -> this.handleMode(args);
         case "openfolder" -> this.handleOpenFolder();
         case "list" -> this.handleList();
         case "add" -> this.handleAdd(args);
         case "set" -> this.handleSet(args);
         case "insert" -> this.handleInsert(args);
         case "remove" -> this.handleRemove(args);
         case "move" -> this.handleMove(args);
         case "swap" -> this.handleSwap(args);
         case "renumber" -> this.handleRenumber();
         case "preview" -> this.handlePreview(args);
         default -> this.sendHelp();
      }
   }

   private void sendHelp() {
      DebugUtil.sendMessage("Usage: ." + this.getUsage());
      DebugUtil.sendMessage(".killsay edit - open KillSay in the ClickGUI (same as .killsay)");
      DebugUtil.sendMessage(".killsay add <text> | set <n> <text> | insert <n> <text>");
      DebugUtil.sendMessage(".killsay remove <n> | move <from> <to> | swap <a> <b> | renumber");
      DebugUtil.sendMessage(".killsay preview [streak] [name]");
   }

   // ───────────── 布局调整（只改 Custom 列表，即 killsay.txt） ─────────────

   private TreeMap<Integer, String> entries() {
      KillSay killSay = this.getKillSay();
      killSay.reloadCustomMessages();
      return new TreeMap<>(killSay.getCustomMessages());
   }

   private void commit(TreeMap<Integer, String> entries, String message) {
      KillSay killSay = this.getKillSay();
      if (!killSay.saveCustomMessages(entries)) {
         DebugUtil.sendMessage("Failed to write killsay.txt.");
         return;
      }

      DebugUtil.sendMessage(message + (killSay.mode.is("Custom") ? "" : " (Mode is " + killSay.mode.getValue() + "; use .killsay mode Custom to use it.)"));
   }

   private static Integer parseIndex(String raw) {
      try {
         int value = Integer.parseInt(raw);
         return value > 0 ? value : null;
      } catch (NumberFormatException var2) {
         return null;
      }
   }

   private static String joinFrom(String[] args, int start) {
      return KillSay.sanitize(String.join(" ", Arrays.copyOfRange(args, start, args.length)));
   }

   private void handleAdd(String[] args) {
      String text = args.length > 2 ? joinFrom(args, 2) : "";
      if (text.isEmpty()) {
         DebugUtil.sendMessage("Usage: .killsay add <text>");
         return;
      }

      TreeMap<Integer, String> entries = this.entries();
      int index = entries.isEmpty() ? 1 : entries.lastKey() + 1;
      entries.put(index, text);
      this.commit(entries, "Added " + index + ". " + text);
   }

   private void handleSet(String[] args) {
      Integer index = args.length > 3 ? parseIndex(args[2]) : null;
      String text = args.length > 3 ? joinFrom(args, 3) : "";
      if (index == null || text.isEmpty()) {
         DebugUtil.sendMessage("Usage: .killsay set <index> <text>");
         return;
      }

      TreeMap<Integer, String> entries = this.entries();
      entries.put(index, text);
      this.commit(entries, "Set " + index + ". " + text);
   }

   /** 在 index 处插入，原来 >= index 的条目序号整体 +1 */
   private void handleInsert(String[] args) {
      Integer index = args.length > 3 ? parseIndex(args[2]) : null;
      String text = args.length > 3 ? joinFrom(args, 3) : "";
      if (index == null || text.isEmpty()) {
         DebugUtil.sendMessage("Usage: .killsay insert <index> <text>");
         return;
      }

      TreeMap<Integer, String> shifted = new TreeMap<>();

      for (Map.Entry<Integer, String> entry : this.entries().entrySet()) {
         shifted.put(entry.getKey() >= index ? entry.getKey() + 1 : entry.getKey(), entry.getValue());
      }

      shifted.put(index, text);
      this.commit(shifted, "Inserted " + index + ". " + text);
   }

   private void handleRemove(String[] args) {
      Integer index = args.length > 2 ? parseIndex(args[2]) : null;
      TreeMap<Integer, String> entries = this.entries();
      if (index == null || !entries.containsKey(index)) {
         DebugUtil.sendMessage("Usage: .killsay remove <index> (existing: " + entries.keySet() + ")");
         return;
      }

      String removed = entries.remove(index);
      this.commit(entries, "Removed " + index + ". " + removed);
   }

   /**
    * 把一条移到另一个位置。目标序号已存在时按列表顺序挪动（序号集合不变，中间的条目顺移）；
    * 目标序号空着时直接改成那个序号。
    */
   private void handleMove(String[] args) {
      Integer from = args.length > 3 ? parseIndex(args[2]) : null;
      Integer to = args.length > 3 ? parseIndex(args[3]) : null;
      TreeMap<Integer, String> entries = this.entries();
      if (from == null || to == null || !entries.containsKey(from)) {
         DebugUtil.sendMessage("Usage: .killsay move <from> <to> (existing: " + entries.keySet() + ")");
         return;
      }

      if (from.equals(to)) {
         DebugUtil.sendMessage("Nothing to move.");
         return;
      }

      if (!entries.containsKey(to)) {
         entries.put(to, entries.remove(from));
         this.commit(entries, "Moved " + from + " -> " + to + ".");
         return;
      }

      List<Integer> keys = new ArrayList<>(entries.keySet());
      List<String> values = new ArrayList<>(entries.values());
      String moving = values.remove(keys.indexOf(from));
      values.add(keys.indexOf(to), moving);
      TreeMap<Integer, String> reordered = new TreeMap<>();

      for (int i = 0; i < keys.size(); i++) {
         reordered.put(keys.get(i), values.get(i));
      }

      this.commit(reordered, "Moved " + from + " -> " + to + ".");
   }

   private void handleSwap(String[] args) {
      Integer a = args.length > 3 ? parseIndex(args[2]) : null;
      Integer b = args.length > 3 ? parseIndex(args[3]) : null;
      TreeMap<Integer, String> entries = this.entries();
      if (a == null || b == null || !entries.containsKey(a) || !entries.containsKey(b)) {
         DebugUtil.sendMessage("Usage: .killsay swap <a> <b> (existing: " + entries.keySet() + ")");
         return;
      }

      String ta = entries.get(a);
      entries.put(a, entries.get(b));
      entries.put(b, ta);
      this.commit(entries, "Swapped " + a + " <-> " + b + ".");
   }

   private void handleRenumber() {
      TreeMap<Integer, String> renumbered = new TreeMap<>();
      int i = 1;

      for (String value : this.entries().values()) {
         renumbered.put(i++, value);
      }

      this.commit(renumbered, "Renumbered " + renumbered.size() + " entries to 1.." + renumbered.size() + ".");
   }

   private void handlePreview(String[] args) {
      KillSay killSay = this.getKillSay();
      Integer streak = args.length > 2 ? parseIndex(args[2]) : Integer.valueOf(Math.max(1, killSay.getKillStreak() + 1));
      if (streak == null) {
         DebugUtil.sendMessage("Usage: .killsay preview [streak] [name]");
         return;
      }

      String name = args.length > 3 ? args[3] : "Steve";
      String message = killSay.previewMessage(streak, name);
      DebugUtil.sendMessage(message == null ? "Streak " + streak + ": nothing would be sent." : "Streak " + streak + ": " + message);
   }

   private void handleMode(String[] args) {
      if (args.length < 3) {
         DebugUtil.sendMessage("Usage: .killsay mode <Southside|EdMoonlight|Custom>");
         return;
      }

      KillSay killSay = this.getKillSay();
      String matchedMode = null;

      for (String mode : killSay.mode.getModes()) {
         if (mode.equalsIgnoreCase(args[2])) {
            matchedMode = mode;
            break;
         }
      }

      if (matchedMode == null) {
         DebugUtil.sendMessage("Usage: .killsay mode <Southside|EdMoonlight|Custom>");
         return;
      }

      killSay.mode.setValue(matchedMode);
      if (matchedMode.equals("Custom")) {
         killSay.ensureKillSayFile();
         killSay.reloadCustomMessages();
      }

      if (Client.INSTANCE.getConfigManager().saveConfig(Client.INSTANCE.getConfigManager().getSetting())) {
         DebugUtil.sendMessage("KillSay mode set to " + matchedMode + ".");
      } else {
         DebugUtil.sendMessage("KillSay mode set to " + matchedMode + ", but failed to save the config.");
      }
   }

   private void handleOpenFolder() {
      if (this.getKillSay().openFolder()) {
         DebugUtil.sendMessage("Opened killsay folder.");
      }
   }

   private void handleList() {
      KillSay killSay = this.getKillSay();
      DebugUtil.sendMessage("Mode: " + killSay.mode.getValue());

      if (killSay.mode.is("Custom")) {
         killSay.reloadCustomMessages();
         File file = killSay.getKillSayFile();
         DebugUtil.sendMessage("Custom file: " + file.getAbsolutePath() + " (" + killSay.getCustomMessages().size() + " entries)");
         int shown = 0;

         for (Map.Entry<Integer, String> entry : killSay.getCustomMessages().entrySet()) {
            if (shown >= MAX_LISTED_CUSTOM_ENTRIES) {
               DebugUtil.sendMessage("... and " + (killSay.getCustomMessages().size() - MAX_LISTED_CUSTOM_ENTRIES) + " more");
               break;
            }

            DebugUtil.sendMessage(entry.getKey() + ". " + entry.getValue());
            shown++;
         }
      } else {
         DebugUtil.sendMessage(killSay.mode.getValue() + " messages:");
         String[] presetMessages = killSay.presetMessages();

         for (int i = 0; i < presetMessages.length; i++) {
            DebugUtil.sendMessage((i + 1) + ". " + presetMessages[i]);
         }
      }

      DebugUtil.sendMessage("Current streak: " + killSay.getKillStreak());
   }

   private KillSay getKillSay() {
      return Client.INSTANCE.getModuleManager().getModule(KillSay.class);
   }
}
