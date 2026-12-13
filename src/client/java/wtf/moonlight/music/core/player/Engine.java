// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



/** 播放引擎。所有命令异步执行；Listener 回调发生在音频线程。token 用来丢弃过期回调。 */
public interface Engine {
   void load(long token, String url, long startMs);

   void pause();

   void resume();

   void seek(long ms);

   void setVolume(float volume);

   void stop();

   long positionMs();

  /** 正在出声的那段音频的频谱电平；不支持时为 null。 */
   default Spectrum spectrum() {
      return null;
   }

   void setListener(Listener listener);

   void shutdown();

   interface Listener {
      void onStarted(long token, long durationMs);

      void onEnded(long token);

      void onError(long token, Throwable error);
   }
}
