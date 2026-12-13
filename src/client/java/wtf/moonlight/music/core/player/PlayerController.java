// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.music.core.api.ApiException;
import wtf.moonlight.music.core.api.NeteaseApi;
import wtf.moonlight.music.core.api.model.Quality;
import wtf.moonlight.music.core.api.model.Song;
import wtf.moonlight.music.core.api.model.StreamUrl;

/**
 * 播放调度：队列、模式、切歌、取地址、失败自动跳过。
 * 所有公开方法都可以在任意线程调用并立即返回；网络在 API 的执行器上跑，解码在音频线程上跑。
 */
public final class PlayerController implements Engine.Listener {
   public enum Mode {
      SEQUENTIAL,
      REPEAT_ONE,
      SHUFFLE
   }

  /** 连续这么多首拿不到地址或播放失败就停下，避免整张歌单刷接口。 */
   static final int MAX_CONSECUTIVE_FAILURES = 3;
  /** 播放超过这个时长后按"上一首"是回到本首开头。 */
   static final long RESTART_THRESHOLD_MS = 3000L;
   private static final Logger LOGGER = LogManager.getLogger("MoonlightMusic");
   private final NeteaseApi api;
   private final Engine engine;
   private final BooleanSupplier loggedIn;
   private final PlayQueue queue;
   private final List<Runnable> trackListeners = new CopyOnWriteArrayList<>();
   private volatile PlaybackState.Status status = PlaybackState.Status.IDLE;
   private volatile Song song;
   private volatile long durationMs;
   private volatile float volume = 0.6F;
   private volatile Mode mode = Mode.SEQUENTIAL;
   private volatile Quality wanted = Quality.EXHIGH;
   private volatile Quality quality;
   private volatile StreamUrl.Source source;
   private volatile String error;
   private volatile long trackSerial;
  /** 每次切歌 +1；引擎和取地址的过期回调按它丢弃。 */
   private long token;
   private int failures;

   public PlayerController(NeteaseApi api, Engine engine, BooleanSupplier loggedIn) {
      this(api, engine, loggedIn, new Random());
   }

   PlayerController(NeteaseApi api, Engine engine, BooleanSupplier loggedIn, Random random) {
      this.api = api;
      this.engine = engine;
      this.loggedIn = loggedIn;
      this.queue = new PlayQueue(random);
      engine.setListener(this);
      engine.setVolume(this.volume);
   }

  /** 切歌时回调（在调用线程或 API 执行器上），界面用它预取封面。 */
   public void addTrackListener(Runnable listener) {
      this.trackListeners.add(listener);
   }

   public PlaybackState snapshot() {
      PlaybackState.Status s = this.status;
      long position = s == PlaybackState.Status.PLAYING || s == PlaybackState.Status.PAUSED ? this.engine.positionMs() : 0L;
      int index;
      int size;
      synchronized (this) {
         index = this.queue.index();
         size = this.queue.size();
      }

      return new PlaybackState(
         this.song, s, position, this.durationMs, this.volume, this.mode, this.quality, this.source, this.loggedIn.getAsBoolean(), this.error, index, size, this.trackSerial
      );
   }

  // ---------------------------------------------------------------- 队列

   public synchronized void playQueue(List<Song> songs, int index) {
      this.queue.set(songs, index);
      this.failures = 0;
      if (this.queue.isEmpty()) {
         this.stop();
      } else {
         this.playCurrent();
      }
   }

   public synchronized void next() {
      this.failures = 0;
      this.advance(false);
   }

   public synchronized void prev() {
      if (this.queue.isEmpty()) {
         return;
      }

      this.failures = 0;
      if (this.status == PlaybackState.Status.PLAYING && this.engine.positionMs() > RESTART_THRESHOLD_MS) {
         this.engine.seek(0L);
         return;
      }

      this.queue.select(this.queue.previous(this.mode));
      this.playCurrent();
   }

   public synchronized void stop() {
      this.token++;
      this.engine.stop();
      this.status = PlaybackState.Status.IDLE;
      this.song = null;
      this.error = null;
      this.notifyTrack();
   }

  // ---------------------------------------------------------------- 控制

   public synchronized void toggle() {
      switch (this.status) {
         case PLAYING -> {
            this.engine.pause();
            this.status = PlaybackState.Status.PAUSED;
         }
         case PAUSED -> {
            this.engine.resume();
            this.status = PlaybackState.Status.PLAYING;
         }
         case ERROR -> {
            this.failures = 0;
            this.playCurrent();
         }
         default -> {
         }
      }
   }

   public void seek(long ms) {
      long clamped = Math.max(0L, this.durationMs > 0L ? Math.min(ms, this.durationMs) : ms);
      this.engine.seek(clamped);
   }

   public void setVolume(float v) {
      this.volume = Math.max(0.0F, Math.min(1.0F, v));
      this.engine.setVolume(this.volume);
   }

  /** 频谱电平（见 {@link Spectrum}）；引擎不支持时为 null。 */
   public Spectrum spectrum() {
      return this.engine.spectrum();
   }

   public float volume() {
      return this.volume;
   }

   public void setMode(Mode m) {
      this.mode = m;
   }

   public Mode mode() {
      return this.mode;
   }

  /** 下一首起生效。 */
   public void setQuality(Quality q) {
      this.wanted = q;
   }

   public Quality wantedQuality() {
      return this.wanted;
   }

  // ---------------------------------------------------------------- 内部

   private void advance(boolean auto) {
      int next = this.queue.next(this.mode, auto);
      if (next < 0) {
         this.token++;
         this.status = PlaybackState.Status.IDLE;
         this.song = null;
         this.notifyTrack();
         return;
      }

      this.queue.select(next);
      this.playCurrent();
   }

   private void playCurrent() {
      Song current = this.queue.current();
      if (current == null) {
         return;
      }

      long t = ++this.token;
      this.song = current;
      this.durationMs = current.durationMs();
      this.status = PlaybackState.Status.LOADING;
      this.error = null;
      this.quality = null;
      this.source = null;
      this.trackSerial++;
      this.engine.stop();
      this.notifyTrack();
      this.api.songUrl(current.id(), this.wanted).whenComplete((url, ex) -> this.onUrl(t, url, ex));
   }

   private synchronized void onUrl(long t, StreamUrl url, Throwable ex) {
      if (t != this.token) {
         return;
      }

      if (ex != null) {
         Throwable cause = ApiException.unwrap(ex);
         boolean unavailable = cause instanceof ApiException api && api.kind() == ApiException.Kind.UNAVAILABLE;
         this.fail(unavailable ? "该歌曲需要会员或已下架" : "获取播放地址失败：" + cause.getMessage());
         return;
      }

      this.quality = url.quality();
      this.source = url.source();
      this.engine.load(t, url.url(), 0L);
   }

   @Override
   public synchronized void onStarted(long t, long durationMs) {
      if (t != this.token) {
         return;
      }

      this.failures = 0;
  // 以解码器给出的时长为准，接口里的 dt 偶尔和实际文件差几百毫秒
      if (durationMs > 0L) {
         this.durationMs = durationMs;
      }

      this.status = PlaybackState.Status.PLAYING;
   }

   @Override
   public synchronized void onEnded(long t) {
      if (t != this.token) {
         return;
      }

      this.advance(true);
   }

   @Override
   public synchronized void onError(long t, Throwable error) {
      if (t != this.token) {
         return;
      }

      LOGGER.warn("Music playback failed", error);
      this.fail("播放失败：" + error.getMessage());
   }

  /** 当前曲目失败：记错误，连续失败不到上限就自动跳下一首。 */
   private void fail(String message) {
      this.error = message;
      this.status = PlaybackState.Status.ERROR;
      this.failures++;
      if (this.failures < MAX_CONSECUTIVE_FAILURES && this.queue.size() > 1) {
         String kept = message;
         this.advance(false);
  // 跳到的下一首在加载中，但保留上一首的失败原因给界面提示
         this.error = kept;
      }
   }

   private void notifyTrack() {
      for (Runnable listener : this.trackListeners) {
         try {
            listener.run();
         } catch (RuntimeException e) {
            LOGGER.warn("Track listener failed", e);
         }
      }
   }
}
