package wtf.moonlight.command.impl;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import wtf.moonlight.util.misc.MessageFile;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.module.impl.misc.KillSay;

public class KillSayCommand extends Command {
   private static final int MAX_LISTED_CUSTOM_ENTRIES = 10;

   private static final List<String> SUB_COMMANDS = Arrays.asList(
      "edit", "mode", "list", "add", "set", "insert", "remove", "move", "swap", "renumber", "preview", "openfolder"
   );

   @Override
   public String getUsage() {
      return "killsay <edit|mode|list|add|set|insert|remove|move|swap|renumber|preview|openfolder>";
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
      this.usage();
      this.info("§f.killsay edit §8— §7在 ClickGUI 中打开编辑器（同 .killsay）");
      this.info("§f.killsay add <文本> §8| §fset <序号> <文本> §8| §finsert <序号> <文本>");
      this.info("§f.killsay remove <序号> §8| §fmove <原序号> <新序号> §8| §fswap <序号A> <序号B> §8| §frenumber");
      this.info("§f.killsay preview [连杀数] [玩家名]");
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
         this.error("写入 killsay.txt 失败。");
         return;
      }

      this.success(message + "。" + (killSay.mode.is("Custom") ? "" : "当前模式为 " + killSay.mode.getValue()
         + "，输入 .killsay mode Custom 后才会使用自定义文本。"));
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
      return MessageFile.sanitize(String.join(" ", Arrays.copyOfRange(args, start, args.length)));
   }

   private void handleAdd(String[] args) {
      String text = args.length > 2 ? joinFrom(args, 2) : "";
      if (text.isEmpty()) {
         this.usage("killsay add <文本>");
         return;
      }

      TreeMap<Integer, String> entries = this.entries();
      int index = entries.isEmpty() ? 1 : entries.lastKey() + 1;
      entries.put(index, text);
      this.commit(entries, "已添加第 " + index + " 条：" + text);
   }

   private void handleSet(String[] args) {
      Integer index = args.length > 3 ? parseIndex(args[2]) : null;
      String text = args.length > 3 ? joinFrom(args, 3) : "";
      if (index == null || text.isEmpty()) {
         this.usage("killsay set <序号> <文本>");
         return;
      }

      TreeMap<Integer, String> entries = this.entries();
      entries.put(index, text);
      this.commit(entries, "已设置第 " + index + " 条：" + text);
   }

  /** 在 index 处插入，原来 >= index 的条目序号整体 +1 */
   private void handleInsert(String[] args) {
      Integer index = args.length > 3 ? parseIndex(args[2]) : null;
      String text = args.length > 3 ? joinFrom(args, 3) : "";
      if (index == null || text.isEmpty()) {
         this.usage("killsay insert <序号> <文本>");
         return;
      }

      TreeMap<Integer, String> shifted = new TreeMap<>();

      for (Map.Entry<Integer, String> entry : this.entries().entrySet()) {
         shifted.put(entry.getKey() >= index ? entry.getKey() + 1 : entry.getKey(), entry.getValue());
      }

      shifted.put(index, text);
      this.commit(shifted, "已在第 " + index + " 条插入：" + text);
   }

   private void handleRemove(String[] args) {
      Integer index = args.length > 2 ? parseIndex(args[2]) : null;
      TreeMap<Integer, String> entries = this.entries();
      if (index == null || !entries.containsKey(index)) {
         this.error("序号无效，现有序号：" + entries.keySet() + "。");
         this.usage("killsay remove <序号>");
         return;
      }

      String removed = entries.remove(index);
      this.commit(entries, "已删除第 " + index + " 条：" + removed);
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
         this.error("原序号或目标序号无效，现有序号：" + entries.keySet() + "。");
         this.usage("killsay move <原序号> <新序号>");
         return;
      }

      if (from.equals(to)) {
         this.info("原序号与目标序号相同，无需移动。");
         return;
      }

      if (!entries.containsKey(to)) {
         entries.put(to, entries.remove(from));
         this.commit(entries, "已将第 " + from + " 条移到第 " + to + " 条");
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

      this.commit(reordered, "已将第 " + from + " 条移到第 " + to + " 条");
   }

   private void handleSwap(String[] args) {
      Integer a = args.length > 3 ? parseIndex(args[2]) : null;
      Integer b = args.length > 3 ? parseIndex(args[3]) : null;
      TreeMap<Integer, String> entries = this.entries();
      if (a == null || b == null || !entries.containsKey(a) || !entries.containsKey(b)) {
         this.error("序号无效，现有序号：" + entries.keySet() + "。");
         this.usage("killsay swap <序号A> <序号B>");
         return;
      }

      String ta = entries.get(a);
      entries.put(a, entries.get(b));
      entries.put(b, ta);
      this.commit(entries, "已交换第 " + a + " 条与第 " + b + " 条");
   }

   private void handleRenumber() {
      TreeMap<Integer, String> renumbered = new TreeMap<>();
      int i = 1;

      for (String value : this.entries().values()) {
         renumbered.put(i++, value);
      }

      this.commit(renumbered, "已将 " + renumbered.size() + " 条文本重新编号为 1–" + renumbered.size());
   }

   private void handlePreview(String[] args) {
      KillSay killSay = this.getKillSay();
      Integer streak = args.length > 2 ? parseIndex(args[2]) : Integer.valueOf(Math.max(1, killSay.getKillStreak() + 1));
      if (streak == null) {
         this.usage("killsay preview [连杀数] [玩家名]");
         return;
      }

      String name = args.length > 3 ? args[3] : "Steve";
      String message = killSay.previewMessage(streak, name);
      if (message == null) {
         this.info("连杀数 " + streak + " 没有可发送的文本。");
      } else {
         this.info("预览（连杀数 " + streak + "）：§f" + message);
      }
   }

   private void handleMode(String[] args) {
      if (args.length < 3) {
         this.usage("killsay mode <Edge|EdMoonlight|Custom>");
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
         this.error("未知模式：" + args[2] + "。");
         this.usage("killsay mode <Edge|EdMoonlight|Custom>");
         return;
      }

      killSay.mode.setValue(matchedMode);
      if (matchedMode.equals("Custom")) {
         killSay.ensureKillSayFile();
         killSay.reloadCustomMessages();
      }

      if (Client.INSTANCE.getConfigManager().saveConfig(Client.INSTANCE.getConfigManager().getSetting())) {
         this.success("KillSay 模式已设为 " + matchedMode + "。");
      } else {
         this.error("KillSay 模式已设为 " + matchedMode + "，但保存配置失败。");
      }
   }

   private void handleOpenFolder() {
      if (this.getKillSay().openFolder()) {
         this.success("已打开 KillSay 文件夹。");
      } else {
         this.error("无法打开 KillSay 文件夹。");
      }
   }

   private void handleList() {
      KillSay killSay = this.getKillSay();
      this.info("当前模式：§f" + killSay.mode.getValue());

      if (killSay.mode.is("Custom")) {
         killSay.reloadCustomMessages();
         File file = killSay.getKillSayFile();
         this.info("自定义文件：§f" + file.getAbsolutePath() + " §7（共 " + killSay.getCustomMessages().size() + " 条）");
         int shown = 0;

         for (Map.Entry<Integer, String> entry : killSay.getCustomMessages().entrySet()) {
            if (shown >= MAX_LISTED_CUSTOM_ENTRIES) {
               this.info("……另有 " + (killSay.getCustomMessages().size() - MAX_LISTED_CUSTOM_ENTRIES) + " 条未显示。");
               break;
            }

            this.info("§f" + entry.getKey() + ". §7" + entry.getValue());
            shown++;
         }
      } else {
         this.info(killSay.mode.getValue() + " 预设文本：");
         String[] presetMessages = killSay.presetMessages();

         for (int i = 0; i < presetMessages.length; i++) {
            this.info("§f" + (i + 1) + ". §7" + presetMessages[i]);
         }
      }

      this.info("当前连杀数：§f" + killSay.getKillStreak());
   }

   private KillSay getKillSay() {
      return Client.INSTANCE.getModuleManager().getModule(KillSay.class);
   }
}
