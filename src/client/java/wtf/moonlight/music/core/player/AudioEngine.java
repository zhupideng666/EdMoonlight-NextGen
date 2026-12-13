// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



import java.nio.ShortBuffer;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.Frame;
import wtf.moonlight.music.core.api.JdkHttpTransport;

/**
 * 独立音频线程：FFmpegFrameGrabber 解码（网络拉流也在这个线程）→ 重采样为 44.1k 立体声 S16 → 4×250ms buffer 轮转送进输出设备。
 * 主线程与渲染线程只通过命令队列和 positionMs() 与它交互，永远不会被网络或解码阻塞。
 */
public final class AudioEngine implements Engine, Runnable {
   private static final Logger LOGGER = LogManager.getLogger("MoonlightMusic");
   private static final int MAX_RECONNECTS = 2;
   private static final Listener NO_LISTENER = new Listener() {
      @Override
      public void onStarted(long token, long durationMs) {
      }

      @Override
      public void onEnded(long token) {
      }

      @Override
      public void onError(long token, Throwable error) {
      }
   };

   private enum Simple {
      PAUSE,
      RESUME,
      STOP,
      SHUTDOWN
   }

   private record Load(long token, String url, long startMs) {
   }

   private record Seek(long ms) {
   }

   private record Volume(float value) {
   }

   private final BlockingQueue<Object> commands = new LinkedBlockingQueue<>();
   private final PlaybackClock clock = new PlaybackClock(AudioOutput.SAMPLE_RATE, System::nanoTime);
   private final Spectrum spectrum = new Spectrum();
   private final Supplier<AudioOutput> outputFactory;
   private volatile Listener listener = NO_LISTENER;
   private Thread thread;

  // ---- 以下字段只在音频线程访问
   private final short[] chunk = new short[AudioOutput.BUFFER_FRAMES * AudioOutput.CHANNELS];
   private AudioOutput out;
   private Throwable ffmpegError;
   private boolean ffmpegReady;
   private FFmpegFrameGrabber grabber;
   private long token;
   private String url;
  /** 当前曲目已打开、还没播完/停止。 */
   private boolean loaded;
   private boolean playing;
   private boolean eof;
   private Throwable failure;
   private float volume = 1.0F;
   private int reconnects;
   private short[] pending = new short[0];
   private int pendingOffset;
   private int pendingFrames;
   private long pendingStartUs;
   private long decodedEndUs;
   private long chunkStartUs;

   public AudioEngine() {
      this(AudioEngine::openDefaultOutput);
   }

   public AudioEngine(Supplier<AudioOutput> outputFactory) {
      this.outputFactory = outputFactory;
   }

   static AudioOutput openDefaultOutput() {
      AudioOutput openAl = new OpenAlOutput();
      if (openAl.open()) {
         LOGGER.info("Music output: OpenAL (separate device, thread-local context)");
         return openAl;
      }

      AudioOutput javaSound = new JavaSoundOutput();
      if (javaSound.open()) {
         LOGGER.info("Music output: JavaSound fallback");
         return javaSound;
      }

      LOGGER.error("Music output: no audio device available");
      return null;
   }

   public synchronized void start() {
      if (this.thread != null) {
         return;
      }

      this.thread = new Thread(this, "Moonlight-Audio");
      this.thread.setDaemon(true);
      this.thread.start();
   }

   @Override
   public void load(long token, String url, long startMs) {
      this.commands.add(new Load(token, url, startMs));
   }

   @Override
   public void pause() {
      this.commands.add(Simple.PAUSE);
   }

   @Override
   public void resume() {
      this.commands.add(Simple.RESUME);
   }

   @Override
   public void seek(long ms) {
      this.commands.add(new Seek(Math.max(0L, ms)));
   }

   @Override
   public void setVolume(float volume) {
      this.commands.add(new Volume(Math.max(0.0F, Math.min(1.0F, volume))));
   }

   @Override
   public void stop() {
      this.commands.add(Simple.STOP);
   }

   @Override
   public long positionMs() {
      return this.clock.positionMs();
   }

   @Override
   public Spectrum spectrum() {
      return this.spectrum;
   }

   @Override
   public void setListener(Listener listener) {
      this.listener = listener == null ? NO_LISTENER : listener;
   }

   @Override
   public void shutdown() {
      this.commands.add(Simple.SHUTDOWN);
      Thread t = this.thread;
      if (t != null) {
         try {
            t.join(2000L);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }
      }
   }

   @Override
   public void run() {
      this.out = this.outputFactory.get();
      if (this.out != null) {
         this.out.setVolume(this.volume);
      }

      try {
         while (true) {
            Object command = this.active() ? this.commands.poll(5L, TimeUnit.MILLISECONDS) : this.commands.take();
            if (command == Simple.SHUTDOWN) {
               break;
            }

            try {
               if (command != null) {
                  this.handle(command);
               }

               if (this.active()) {
                  this.pump();
               }
            } catch (RuntimeException e) {
               LOGGER.error("Music audio thread error", e);
               this.closeGrabber();
               this.loaded = false;
               this.playing = false;
               this.listener.onError(this.token, e);
            }
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      } finally {
         this.closeGrabber();
         if (this.out != null) {
            this.out.close();
         }
      }
   }

   private boolean active() {
      return this.loaded && this.playing;
   }

   private void handle(Object command) {
      if (command instanceof Load load) {
         this.doLoad(load);
      } else if (command instanceof Seek seek) {
         this.doSeek(seek.ms());
      } else if (command instanceof Volume v) {
         this.volume = v.value();
         if (this.out != null) {
            this.out.setVolume(this.volume);
         }
      } else if (command == Simple.PAUSE) {
         if (this.loaded) {
            this.playing = false;
            this.out.pause();
            this.clock.setPlaying(false);
         }
      } else if (command == Simple.RESUME) {
         if (this.loaded) {
            this.playing = true;
         }
      } else if (command == Simple.STOP) {
         this.closeGrabber();
         if (this.out != null) {
            this.out.clear();
         }

         this.clock.reset(0L);
         this.spectrum.clear();
         this.loaded = false;
         this.playing = false;
      }
   }

   private void doLoad(Load load) {
      this.closeGrabber();
      this.loaded = false;
      this.playing = false;
      this.token = load.token();
      this.url = load.url();
      this.reconnects = 0;
      this.failure = null;
      this.clock.reset(load.startMs());
      this.spectrum.reset();
      if (this.out == null) {
         this.listener.onError(this.token, new IllegalStateException("没有可用的音频输出设备"));
         return;
      }

      this.loadFFmpeg();
      if (this.ffmpegError != null) {
         this.listener.onError(this.token, new IllegalStateException("FFmpeg 不可用", this.ffmpegError));
         return;
      }

      this.out.clear();
      try {
         this.openGrabber(load.startMs());
         this.loaded = true;
         this.playing = true;
         this.listener.onStarted(this.token, Math.max(0L, this.grabber.getLengthInTime() / 1000L));
      } catch (Exception e) {
         this.closeGrabber();
         this.listener.onError(this.token, e);
      }
   }

  /** FFmpeg 本地库按平台按需下载（第一次放歌时，约 20-25 MB），必须在碰 avutil / FFmpegFrameGrabber 之前。 */
   private void loadFFmpeg() {
  // 下载失败（断网等）下一首再试；本地库本身加载不了才永久禁用
      if (this.ffmpegReady || this.ffmpegError != null && !(this.ffmpegError instanceof java.io.IOException)) {
         return;
      }

      this.ffmpegError = null;
      try {
         FFmpegNatives.ensure();
         avutil.av_log_set_level(avutil.AV_LOG_QUIET);
         this.ffmpegReady = true;
      } catch (Throwable t) {
         this.ffmpegError = t;
         LOGGER.error("FFmpeg natives failed to load; music playback disabled", t);
      }
   }

   private void openGrabber(long startMs) throws Exception {
      FFmpegFrameGrabber g = new FFmpegFrameGrabber(this.url);
      if (this.url.startsWith("http")) {
         g.setOption("user_agent", JdkHttpTransport.UA);
         g.setOption("headers", "Referer: https://music.163.com/\r\n");
         g.setOption("reconnect", "1");
         g.setOption("reconnect_streamed", "1");
         g.setOption("reconnect_delay_max", "4");
         g.setOption("rw_timeout", "15000000");
      }

      g.setSampleFormat(avutil.AV_SAMPLE_FMT_S16);
      g.setSampleRate(AudioOutput.SAMPLE_RATE);
      g.setAudioChannels(AudioOutput.CHANNELS);
      try {
         g.start();
         if (startMs > 0L) {
            g.setTimestamp(startMs * 1000L);
         }
      } catch (Exception e) {
         try {
            g.release();
         } catch (Exception ignored) {
         }

         throw e;
      }

      this.grabber = g;
      this.eof = false;
      this.pendingFrames = 0;
      this.decodedEndUs = startMs * 1000L;
   }

   private void doSeek(long ms) {
      if (!this.loaded || this.grabber == null) {
         return;
      }

      this.out.clear();
      this.clock.reset(ms);
      this.spectrum.clear();
      this.pendingFrames = 0;
      this.eof = false;
      this.failure = null;
      try {
         this.grabber.setTimestamp(ms * 1000L);
         this.decodedEndUs = ms * 1000L;
      } catch (Exception e) {
         this.closeGrabber();
         this.loaded = false;
         this.playing = false;
         this.listener.onError(this.token, e);
      }
   }

   private void pump() {
      int finished = this.out.reclaim();
      for (int i = 0; i < finished; i++) {
         this.clock.bufferFinished();
      }

      while (this.out.free() > 0 && !this.eof) {
         int frames = this.fill();
         if (frames <= 0) {
            break;
         }

         this.out.submit(this.chunk, frames);
         this.spectrum.analyze(this.chunk, frames, this.chunkStartUs);
         this.clock.queued(this.chunkStartUs, frames);
      }

      if (this.clock.queuedCount() > 0) {
         if (this.out.idle()) {
  // 刚开始或断供停住：设备真正出声前时钟不走
            this.clock.setPlaying(false);
            this.out.play();
         }

         this.clock.setPlaying(true);
      } else if (this.eof) {
         this.loaded = false;
         this.playing = false;
         this.clock.setPlaying(false);
         this.closeGrabber();
         if (this.failure != null) {
            this.listener.onError(this.token, this.failure);
         } else {
            this.listener.onEnded(this.token);
         }
      }
   }

  /** 攒满一个 buffer（或到流尾），返回帧数；chunkStartUs 为第一帧的解码时间戳。 */
   private int fill() {
      int filled = 0;
      long startUs = -1L;
      while (filled < AudioOutput.BUFFER_FRAMES) {
         if (this.pendingFrames == 0 && !this.decodeNext()) {
            break;
         }

         if (startUs < 0L) {
            startUs = this.pendingStartUs + (long)(this.pendingOffset / AudioOutput.CHANNELS) * 1_000_000L / AudioOutput.SAMPLE_RATE;
         }

         int take = Math.min(AudioOutput.BUFFER_FRAMES - filled, this.pendingFrames);
         System.arraycopy(this.pending, this.pendingOffset, this.chunk, filled * AudioOutput.CHANNELS, take * AudioOutput.CHANNELS);
         this.pendingOffset += take * AudioOutput.CHANNELS;
         this.pendingFrames -= take;
         filled += take;
      }

      this.chunkStartUs = startUs;
      return filled;
   }

  /** 解一帧到 pending；流结束或彻底失败时置 eof 返回 false。 */
   private boolean decodeNext() {
      while (true) {
         if (this.grabber == null) {
            this.eof = true;
            return false;
         }

         Frame frame;
         try {
            frame = this.grabber.grabSamples();
         } catch (Exception e) {
            if (this.reconnect()) {
               continue;
            }

            this.failure = e;
            this.eof = true;
            return false;
         }

         if (frame == null) {
            this.eof = true;
            return false;
         }

         if (frame.samples == null || frame.samples.length == 0 || !(frame.samples[0] instanceof ShortBuffer buffer)) {
            continue;
         }

         int count = buffer.remaining();
         if (count < AudioOutput.CHANNELS) {
            continue;
         }

         if (this.pending.length < count) {
            this.pending = new short[count];
         }

         buffer.get(this.pending, 0, count);
         this.pendingOffset = 0;
         this.pendingFrames = count / AudioOutput.CHANNELS;
         this.pendingStartUs = frame.timestamp;
         this.decodedEndUs = frame.timestamp + (long)this.pendingFrames * 1_000_000L / AudioOutput.SAMPLE_RATE;
         return true;
      }
   }

  /** 拉流断开：从已解码的位置重新打开，最多 2 次。 */
   private boolean reconnect() {
      if (this.reconnects >= MAX_RECONNECTS || this.url == null || !this.url.startsWith("http")) {
         return false;
      }

      this.reconnects++;
      long resumeMs = this.decodedEndUs / 1000L;
      LOGGER.warn("Music stream interrupted, reconnecting at {} ms ({}/{})", resumeMs, this.reconnects, MAX_RECONNECTS);
      this.closeGrabber();
      try {
         this.openGrabber(resumeMs);
         return true;
      } catch (Exception e) {
         return false;
      }
   }

   private void closeGrabber() {
      if (this.grabber != null) {
         try {
            this.grabber.stop();
            this.grabber.release();
         } catch (Exception e) {
            LOGGER.debug("Failed to close grabber", e);
         }

         this.grabber = null;
      }
   }
}
