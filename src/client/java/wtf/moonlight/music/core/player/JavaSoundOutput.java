// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



import java.util.ArrayDeque;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

/** OpenAL 不可用时的兜底：SourceDataLine，音量在软件里缩放。用写入量与帧位置判断哪个 buffer 播完。 */
final class JavaSoundOutput implements AudioOutput {
   private final byte[] bytes = new byte[BUFFER_FRAMES * CHANNELS * 2];
  /** 每个已提交 buffer 的累计结束帧号。 */
   private final ArrayDeque<Long> ends = new ArrayDeque<>();
   private SourceDataLine line;
   private long written;
   private long base;
   private volatile float volume = 1.0F;

   @Override
   public boolean open() {
      try {
         AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, CHANNELS, true, false);
         this.line = AudioSystem.getSourceDataLine(format);
         this.line.open(format, this.bytes.length * BUFFER_COUNT);
         return true;
      } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
         return false;
      }
   }

   @Override
   public int reclaim() {
      long played = this.line.getLongFramePosition() - this.base;
      int finished = 0;
      while (!this.ends.isEmpty() && this.ends.peek() <= played) {
         this.ends.poll();
         finished++;
      }

      return finished;
   }

   @Override
   public int free() {
      return BUFFER_COUNT - this.ends.size();
   }

   @Override
   public void submit(short[] pcm, int frames) {
      float v = this.volume;
      int samples = frames * CHANNELS;
      for (int i = 0; i < samples; i++) {
         int s = Math.round(pcm[i] * v);
         this.bytes[i * 2] = (byte)s;
         this.bytes[i * 2 + 1] = (byte)(s >> 8);
      }

      this.line.write(this.bytes, 0, samples * 2);
      this.written += frames;
      this.ends.add(this.written);
   }

   @Override
   public void play() {
      this.line.start();
   }

   @Override
   public void pause() {
      this.line.stop();
   }

   @Override
   public boolean idle() {
      return !this.line.isRunning();
   }

   @Override
   public void clear() {
      this.line.stop();
      this.line.flush();
      this.base = this.line.getLongFramePosition();
      this.written = 0L;
      this.ends.clear();
   }

   @Override
   public void setVolume(float volume) {
      this.volume = Math.max(0.0F, Math.min(1.0F, volume));
   }

   @Override
   public void close() {
      if (this.line != null) {
         this.line.close();
      }
   }
}
