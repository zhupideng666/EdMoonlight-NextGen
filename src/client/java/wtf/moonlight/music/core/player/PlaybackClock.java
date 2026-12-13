// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



import java.util.ArrayDeque;
import java.util.function.LongSupplier;

/**
 * 播放位置。权威时钟是解码帧的 frame.timestamp：每个送进输出设备的 buffer 记下首帧时间戳，
 * 当前位置 = 正在播放的 buffer 的首帧时间戳 + 它开始播放以来的时长（不超过该 buffer 本身的长度）。
 * 样本数只用来算 buffer 时长做插值；不读 AL_SAMPLE_OFFSET，streaming source 在部分驱动上返回值不可靠。
 */
public final class PlaybackClock {
   private record LevelChunk(long startUs, int frames) {
   }

   private final int sampleRate;
   private final LongSupplier nanoTime;
   private final ArrayDeque<LevelChunk> chunks = new ArrayDeque<>();
   private boolean playing;
   private long headStartNs;
   private long headElapsedNs;
   private long lastEndMs;

   public PlaybackClock(int sampleRate, LongSupplier nanoTime) {
      this.sampleRate = sampleRate;
      this.nanoTime = nanoTime;
   }

   public synchronized void reset(long positionMs) {
      this.chunks.clear();
      this.playing = false;
      this.headElapsedNs = 0L;
      this.lastEndMs = positionMs;
   }

   public synchronized void queued(long startTimestampUs, int frames) {
      if (this.chunks.isEmpty()) {
         this.headElapsedNs = 0L;
         this.headStartNs = this.nanoTime.getAsLong();
      }

      this.chunks.add(new LevelChunk(startTimestampUs, frames));
   }

   public synchronized void bufferFinished() {
      LevelChunk head = this.chunks.poll();
      if (head == null) {
         return;
      }

  // 设备报告播完总有几毫秒延迟：超出的部分算到下一个 buffer 上
      long overshoot = Math.max(0L, this.elapsedNs() - this.durationNs(head));
      this.lastEndMs = head.startUs() / 1000L + head.frames() * 1000L / this.sampleRate;
      LevelChunk next = this.chunks.peek();
      this.headElapsedNs = next == null ? 0L : Math.min(overshoot, this.durationNs(next));
      this.headStartNs = this.nanoTime.getAsLong();
   }

   public synchronized void setPlaying(boolean value) {
      if (value == this.playing) {
         return;
      }

      if (value) {
         this.headStartNs = this.nanoTime.getAsLong();
      } else {
         this.headElapsedNs = this.elapsedNs();
      }

      this.playing = value;
   }

   public synchronized long positionMs() {
      LevelChunk head = this.chunks.peek();
      if (head == null) {
         return this.lastEndMs;
      }

      return head.startUs() / 1000L + Math.min(this.elapsedNs(), this.durationNs(head)) / 1_000_000L;
   }

   public synchronized int queuedCount() {
      return this.chunks.size();
   }

   private long elapsedNs() {
      return this.headElapsedNs + (this.playing ? this.nanoTime.getAsLong() - this.headStartNs : 0L);
   }

   private long durationNs(LevelChunk chunk) {
      return chunk.frames() * 1_000_000_000L / this.sampleRate;
   }
}
