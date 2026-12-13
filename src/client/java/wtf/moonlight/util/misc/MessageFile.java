package wtf.moonlight.util.misc;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import wtf.moonlight.Client;
import wtf.moonlight.util.StringUtil;

/**
 * KillSay / Spammer / AutoPlay 共用的消息列表文件：每行 "序号.消息"，# 或 // 开头是注释。
 * 消息里的 &lt;random&gt; 换成 5 个随机字母数字。
 */
public final class MessageFile {
   private static final Pattern ENTRY_PATTERN = Pattern.compile("^(\\d+)\\.\\s*(.*)$");
   private static final Pattern RANDOM_PATTERN = Pattern.compile("<random>", Pattern.CASE_INSENSITIVE);
   private static final String RANDOM_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

   private MessageFile() {
   }

  /** 读取 file 的全部条目放进 into（先清空）。tag 是日志前缀里的模块名。 */
   public static void read(File file, String tag, TreeMap<Integer, String> into) {
      into.clear();
      String name = file.getName();
      try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
         String line;
         int lineNumber = 0;

         while ((line = reader.readLine()) != null) {
            lineNumber++;
            String trimmed = line.trim();
            if (trimmed.isEmpty() || isComment(trimmed)) {
               continue;
            }

            Matcher matcher = ENTRY_PATTERN.matcher(trimmed);
            if (!matcher.matches()) {
               Client.LOGGER.warn("[{}] Ignoring invalid line {} in {}: {}", tag, lineNumber, name, trimmed);
               continue;
            }

            int index;
            try {
               index = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException exception) {
               Client.LOGGER.warn("[{}] Ignoring line {} with an invalid index in {}: {}", tag, lineNumber, name, trimmed);
               continue;
            }

            if (index <= 0) {
               Client.LOGGER.warn("[{}] Ignoring line {} with a non-positive index in {}: {}", tag, lineNumber, name, trimmed);
               continue;
            }

            if (into.put(index, matcher.group(2)) != null) {
               Client.LOGGER.warn("[{}] Duplicate index {} in {}; using the last occurrence (line {}).", tag, index, name, lineNumber);
            }
         }
      } catch (IOException exception) {
         Client.LOGGER.error("[{}] Failed to read {}", tag, name, exception);
      }
   }

  /**
  * 按序号排序写回 file，保留原文件的注释头（没有就用 defaultHeader）。
  * 成功时把写入的条目放进 into（先清空），调用方随后记下 file.lastModified()；失败返回 false，into 不变。
  */
   public static boolean write(File file, String tag, List<String> defaultHeader, Map<Integer, String> entries, TreeMap<Integer, String> into) {
      String name = file.getName();
      List<String> lines = new ArrayList<>();

      try {
         if (file.exists()) {
            for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
               if (isComment(line.trim())) {
                  lines.add(line);
               }
            }
         }
      } catch (IOException exception) {
         Client.LOGGER.warn("[{}] Failed to read the {} header; writing a fresh one", tag, name, exception);
         lines.clear();
      }

      if (lines.isEmpty()) {
         lines.addAll(defaultHeader);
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
         File directory = file.getParentFile();
         if (directory != null && !directory.exists()) {
            directory.mkdirs();
         }

         Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
      } catch (IOException exception) {
         Client.LOGGER.error("[{}] Failed to write {}", tag, name, exception);
         return false;
      }

      into.clear();
      into.putAll(sorted);
      return true;
   }

  /** 换行和 § 当聊天发出去会被踢，去掉。 */
   public static String sanitize(String text) {
      if (text == null) {
         return "";
      }

      return text.replace('\r', ' ').replace('\n', ' ').replace("§", "").trim();
   }

  /** 每个 &lt;random&gt; 换成一段新的随机串。 */
   public static String replaceRandom(String text) {
      Matcher matcher = RANDOM_PATTERN.matcher(text);
      StringBuffer buffer = new StringBuffer();
      while (matcher.find()) {
         matcher.appendReplacement(buffer, Matcher.quoteReplacement(randomToken()));
      }

      matcher.appendTail(buffer);
      return buffer.toString();
   }

  /** 5 个随机字母数字。 */
   public static String randomToken() {
      return StringUtil.randomString(RANDOM_CHARS, 5);
   }

   private static boolean isComment(String trimmed) {
      return trimmed.startsWith("#") || trimmed.startsWith("//");
   }
}
