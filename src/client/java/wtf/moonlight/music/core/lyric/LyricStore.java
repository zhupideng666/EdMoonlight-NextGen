package wtf.moonlight.music.core.lyric;

import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.music.core.api.ApiException;
import wtf.moonlight.music.core.api.NeteaseApi;

/**
 * 当前歌曲的歌词。切歌时由 PlayerController 的曲目回调触发 {@link #request(long)}，网络在 API 执行器上跑；
 * 渲染线程每帧调 {@link #current(long)} 无锁读取。最近几首的结果留在内存里，来回切歌不重复请求。
 */
public final class LyricStore {
   public enum Status {
      NONE,
      LOADING,
      READY,
      FAILED
   }

   public record Entry(long songId, Status status, Lyrics lyrics) {
   }

   private static final Logger LOGGER = LogManager.getLogger("MoonlightMusic");
   private static final int CACHE_SIZE = 16;
   private static final Entry NONE = new Entry(0L, Status.NONE, Lyrics.EMPTY);
   private final NeteaseApi api;
   private final Map<Long, Lyrics> cache = new LinkedHashMap<>(CACHE_SIZE, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Long, Lyrics> eldest) {
         return this.size() > CACHE_SIZE;
      }
   };
   private volatile Entry entry = NONE;

   public LyricStore(NeteaseApi api) {
      this.api = api;
   }

   /** songId ≤ 0：没有歌在放。重复请求同一首无效果（失败过的会重试）。 */
   public void request(long songId) {
      if (songId <= 0L) {
         this.entry = NONE;
         return;
      }

      Entry e = this.entry;
      if (e.songId() == songId && e.status() != Status.FAILED) {
         return;
      }

      Lyrics cached;
      synchronized (this.cache) {
         cached = this.cache.get(songId);
      }

      if (cached != null) {
         this.entry = new Entry(songId, Status.READY, cached);
         return;
      }

      this.entry = new Entry(songId, Status.LOADING, Lyrics.EMPTY);
      this.api.lyric(songId).thenApply(LyricParser::parse).whenComplete((lyrics, ex) -> {
         if (ex != null) {
            LOGGER.warn("Failed to load lyrics for {}: {}", songId, ApiException.unwrap(ex).getMessage());
         } else {
            synchronized (this.cache) {
               this.cache.put(songId, lyrics);
            }
         }

         // 期间又切了歌就丢掉
         if (this.entry.songId() == songId) {
            this.entry = ex != null ? new Entry(songId, Status.FAILED, Lyrics.EMPTY) : new Entry(songId, Status.READY, lyrics);
         }
      });
   }

   /** songId 对应的歌词状态；和当前请求的不是同一首时返回 NONE。 */
   public Entry current(long songId) {
      Entry e = this.entry;
      return e.songId() == songId ? e : NONE;
   }
}
