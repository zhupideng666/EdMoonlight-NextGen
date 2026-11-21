package wtf.moonlight.music.core.lyric;

import java.util.List;

/**
 * 解析好的歌词，按开始时间升序。lines 为空表示没有可滚动的歌词（纯音乐或接口没给）。
 * 时间都是毫秒，相对歌曲开头。
 */
public record Lyrics(List<Line> lines) {
   public static final Lyrics EMPTY = new Lyrics(List.of());

   /**
    * @param end   本行结束时间：逐字歌词取最后一个字的结束，逐行歌词取下一行开始（最后一行为 Long.MAX_VALUE）
    * @param words 逐字时间；逐行歌词为空列表
    * @param translation 翻译，没有为空串
    */
   public record Line(long start, long end, String text, String translation, List<Word> words) {
      public boolean timedWords() {
         return !this.words.isEmpty();
      }
   }

   public record Word(long start, long duration, String text) {
   }

   public boolean isEmpty() {
      return this.lines.isEmpty();
   }

   /** 开始时间不晚于 positionMs 的最后一行；还没到第一行时为 -1。 */
   public int indexAt(long positionMs) {
      int lo = 0;
      int hi = this.lines.size() - 1;
      int found = -1;
      while (lo <= hi) {
         int mid = (lo + hi) >>> 1;
         if (this.lines.get(mid).start() <= positionMs) {
            found = mid;
            lo = mid + 1;
         } else {
            hi = mid - 1;
         }
      }

      return found;
   }
}
