// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.ALCapabilities;
import org.lwjgl.openal.EXTThreadLocalContext;
import org.lwjgl.system.MemoryUtil;

/**
 * 独立的 OpenAL 设备 + 只绑定在音频线程上的 context（ALC_EXT_thread_local_context）：
 * 不碰 MC 声音系统的进程级 context，所以游戏音量和音乐音量互不影响。没有这个扩展就返回 false，让上层回退 JavaSound。
 */
final class OpenAlOutput implements AudioOutput {
   private final int[] buffers = new int[BUFFER_COUNT];
   private final ArrayDeque<Integer> freeBuffers = new ArrayDeque<>();
   private long device;
   private long context;
   private int source;
   private ShortBuffer scratch;

   @Override
   public boolean open() {
      try {
         try {
            ALC.getFunctionProvider();
         } catch (IllegalStateException e) {
            ALC.create();
         }

         this.device = ALC10.alcOpenDevice((ByteBuffer)null);
         if (this.device == 0L) {
            return false;
         }

         ALCCapabilities alcCaps = ALC.createCapabilities(this.device);
         if (!alcCaps.ALC_EXT_thread_local_context) {
            this.close();
            return false;
         }

         this.context = ALC10.alcCreateContext(this.device, (IntBuffer)null);
         if (this.context == 0L || !EXTThreadLocalContext.alcSetThreadContext(this.context)) {
            this.close();
            return false;
         }

         // createCapabilities 可能改写进程级能力表：记下 MC 的那份，建完立刻还原，只把新的设成本线程的
         ALCapabilities previous = null;
         try {
            previous = AL.getCapabilities();
         } catch (IllegalStateException ignored) {
         }

         AL.setCurrentThread(AL.createCapabilities(alcCaps));
         if (previous != null) {
            AL.setCurrentProcess(previous);
         }

         this.source = AL10.alGenSources();
         AL10.alGenBuffers(this.buffers);
         for (int buffer : this.buffers) {
            this.freeBuffers.push(buffer);
         }

         this.scratch = MemoryUtil.memAllocShort(BUFFER_FRAMES * CHANNELS);
         if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            this.close();
            return false;
         }

         return true;
      } catch (Throwable t) {
         this.close();
         return false;
      }
   }

   @Override
   public int reclaim() {
      int processed = AL10.alGetSourcei(this.source, AL10.AL_BUFFERS_PROCESSED);
      for (int i = 0; i < processed; i++) {
         this.freeBuffers.push(AL10.alSourceUnqueueBuffers(this.source));
      }

      return processed;
   }

   @Override
   public int free() {
      return this.freeBuffers.size();
   }

   @Override
   public void submit(short[] pcm, int frames) {
      this.scratch.clear();
      this.scratch.put(pcm, 0, frames * CHANNELS).flip();
      int buffer = this.freeBuffers.pop();
      AL10.alBufferData(buffer, AL10.AL_FORMAT_STEREO16, this.scratch, SAMPLE_RATE);
      AL10.alSourceQueueBuffers(this.source, buffer);
   }

   @Override
   public void play() {
      AL10.alSourcePlay(this.source);
   }

   @Override
   public void pause() {
      AL10.alSourcePause(this.source);
   }

   @Override
   public boolean idle() {
      return AL10.alGetSourcei(this.source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING;
   }

   @Override
   public void clear() {
      AL10.alSourceStop(this.source);
      AL10.alSourcei(this.source, AL10.AL_BUFFER, 0);
      this.freeBuffers.clear();
      for (int buffer : this.buffers) {
         this.freeBuffers.push(buffer);
      }
   }

   @Override
   public void setVolume(float volume) {
      AL10.alSourcef(this.source, AL10.AL_GAIN, Math.max(0.0F, Math.min(1.0F, volume)));
   }

   @Override
   public void close() {
      try {
         if (this.source != 0) {
            AL10.alSourceStop(this.source);
            AL10.alSourcei(this.source, AL10.AL_BUFFER, 0);
            AL10.alDeleteSources(this.source);
            this.source = 0;
         }

         if (this.buffers[0] != 0) {
            AL10.alDeleteBuffers(this.buffers);
            Arrays.fill(this.buffers, 0);
         }
      } catch (Throwable ignored) {
      }

      if (this.context != 0L) {
         EXTThreadLocalContext.alcSetThreadContext(0L);
         ALC10.alcDestroyContext(this.context);
         this.context = 0L;
      }

      if (this.device != 0L) {
         ALC10.alcCloseDevice(this.device);
         this.device = 0L;
      }

      if (this.scratch != null) {
         MemoryUtil.memFree(this.scratch);
         this.scratch = null;
      }

      this.freeBuffers.clear();
   }
}
