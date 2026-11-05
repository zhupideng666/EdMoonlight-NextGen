// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



import wtf.moonlight.music.core.api.model.Quality;
import wtf.moonlight.music.core.api.model.Song;
import wtf.moonlight.music.core.api.model.StreamUrl;

/**
 * 不可变的播放快照：渲染线程每帧从 PlayerController.snapshot() 拿一份，无锁读取。
 * trackSerial 每次切歌 +1，界面据此判断"换歌了"（同一首歌重播也算）。
 */
public record PlaybackState(
   Song song,
   Status status,
   long positionMs,
   long durationMs,
   float volume,
   PlayerController.Mode mode,
   Quality quality,
   StreamUrl.Source source,
   boolean loggedIn,
   String error,
   int queueIndex,
   int queueSize,
   long trackSerial
) {
   public enum Status {
      IDLE,
      LOADING,
      PLAYING,
      PAUSED,
      ERROR
   }

   public boolean hasTrack() {
      return this.song != null && this.status != Status.IDLE;
   }

   public float progress() {
      return this.durationMs <= 0L ? 0.0F : Math.max(0.0F, Math.min(1.0F, (float)this.positionMs / this.durationMs));
   }
}
