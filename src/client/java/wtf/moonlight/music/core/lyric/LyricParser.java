package wtf.moonlight.music.core.lyric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import wtf.moonlight.music.core.api.model.Lyric;

/**
 * 网易云歌词解析。
 * <ul>
 *   <li>LRC：{@code [mm:ss.xx]文本}，一行可以有多个时间标签；{@code [offset:+/-ms]} 整体偏移；{@code [ar:..]} 之类的元数据跳过。</li>
 *   <li>YRC（逐字）：{@code [行开始,行时长](字开始,字时长,0)字(…)字}，时间都是绝对毫秒。</li>
 *   <li>两种格式里以 {@code {} 开头的 JSON 行是作词作曲之类的署名，跳过。</li>
 * </ul>
 * 有 YRC 用 YRC，否则用 LRC；翻译（LRC 格式）按开始时间就近合并到对应行。
 */
public final class LyricParser {
   private static final Pattern LRC_TAG = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
   private static final Pattern OFFSET = Pattern.compile("\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
   private static final Pattern YRC_LINE = Pattern.compile("^\\[(\\d+),(\\d+)](.*)$");
   private static final Pattern YRC_WORD = Pattern.compile("\\((\\d+),(\\d+),\\d+\\)([^(]*)");
   /** 翻译和原文的开始时间最多差这么多还算同一行（YRC 和 LRC 的时间轴会差几百毫秒）。 */
   private static final long TRANSLATION_TOLERANCE_MS = 1000L;

   private LyricParser() {
   }

   public static Lyrics parse(Lyric raw) {
      if (raw == null) {
         return Lyrics.EMPTY;
      }

      List<Lyrics.Line> lines = parseYrc(raw.yrc());
      if (lines.isEmpty()) {
         lines = parseLrc(raw.lrc());
      }

      if (lines.isEmpty()) {
         return Lyrics.EMPTY;
      }

      List<Lyrics.Line> translation = parseLrc(raw.tlyric());
      if (!translation.isEmpty()) {
         lines = mergeTranslation(lines, translation);
      }

      return new Lyrics(List.copyOf(lines));
   }

   static List<Lyrics.Line> parseLrc(String text) {
      List<long[]> starts = new ArrayList<>();
      List<String> texts = new ArrayList<>();
      if (text == null || text.isBlank()) {
         return List.of();
      }

      long offset = 0L;
      Matcher om = OFFSET.matcher(text);
      if (om.find()) {
         offset = Long.parseLong(om.group(1));
      }

      for (String rawLine : text.split("\\r?\\n")) {
         String line = rawLine.trim();
         if (line.isEmpty() || line.startsWith("{")) {
            continue;
         }

         Matcher m = LRC_TAG.matcher(line);
         List<Long> tags = new ArrayList<>();
         int end = 0;
         while (m.find() && m.start() == end) {
            tags.add(lrcTime(m) - offset);
            end = m.end();
         }

         if (tags.isEmpty()) {
            continue;
         }

         String body = line.substring(end).trim();
         for (long t : tags) {
            starts.add(new long[]{Math.max(0L, t), starts.size()});
            texts.add(body);
         }
      }

      starts.sort(Comparator.comparingLong((long[] a) -> a[0]).thenComparingLong(a -> a[1]));
      List<Lyrics.Line> out = new ArrayList<>();
      for (int i = 0; i < starts.size(); i++) {
         String body = texts.get((int)starts.get(i)[1]);
         // 空行只是上一行的结束标记
         if (body.isEmpty()) {
            continue;
         }

         long start = starts.get(i)[0];
         long next = i + 1 < starts.size() ? starts.get(i + 1)[0] : Long.MAX_VALUE;
         out.add(new Lyrics.Line(start, next, body, "", List.of()));
      }

      return out;
   }

   private static long lrcTime(Matcher m) {
      long min = Long.parseLong(m.group(1));
      long sec = Long.parseLong(m.group(2));
      String frac = m.group(3);
      long ms = 0L;
      if (frac != null) {
         // .5 = 500ms，.05 = 50ms，.005 = 5ms
         ms = Long.parseLong(frac);
         for (int i = frac.length(); i < 3; i++) {
            ms *= 10L;
         }
      }

      return (min * 60L + sec) * 1000L + ms;
   }

   static List<Lyrics.Line> parseYrc(String text) {
      if (text == null || text.isBlank()) {
         return List.of();
      }

      List<Lyrics.Line> out = new ArrayList<>();
      for (String rawLine : text.split("\\r?\\n")) {
         Matcher lm = YRC_LINE.matcher(rawLine.trim());
         if (!lm.matches()) {
            continue;
         }

         long start = Long.parseLong(lm.group(1));
         long duration = Long.parseLong(lm.group(2));
         List<Lyrics.Word> words = new ArrayList<>();
         StringBuilder body = new StringBuilder();
         Matcher wm = YRC_WORD.matcher(lm.group(3));
         while (wm.find()) {
            String w = wm.group(3);
            if (w.isEmpty()) {
               continue;
            }

            words.add(new Lyrics.Word(Long.parseLong(wm.group(1)), Long.parseLong(wm.group(2)), w));
            body.append(w);
         }

         String joined = body.toString().trim();
         if (joined.isEmpty()) {
            continue;
         }

         long end = start + duration;
         if (!words.isEmpty()) {
            Lyrics.Word last = words.get(words.size() - 1);
            end = Math.max(end, last.start() + last.duration());
         }

         out.add(new Lyrics.Line(start, end, joined, "", List.copyOf(words)));
      }

      out.sort(Comparator.comparingLong(Lyrics.Line::start));
      return out;
   }

   private static List<Lyrics.Line> mergeTranslation(List<Lyrics.Line> lines, List<Lyrics.Line> translation) {
      List<Lyrics.Line> out = new ArrayList<>(lines.size());
      int j = 0;
      for (Lyrics.Line line : lines) {
         // 两边都按时间排好序：指针只往前走，找开始时间最近的一行
         while (j + 1 < translation.size()
            && Math.abs(translation.get(j + 1).start() - line.start()) <= Math.abs(translation.get(j).start() - line.start())) {
            j++;
         }

         Lyrics.Line t = translation.get(j);
         String text = Math.abs(t.start() - line.start()) <= TRANSLATION_TOLERANCE_MS ? t.text() : "";
         // 有的歌翻译行写成 "//" 占位
         if (text.equals("//") || text.equals(line.text())) {
            text = "";
         }

         out.add(new Lyrics.Line(line.start(), line.end(), line.text(), text, line.words()));
      }

      return out;
   }
}
