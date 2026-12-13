// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



/** 输出设备。除 open 外的方法都只在音频线程调用；PCM 为 44.1kHz 立体声 S16 交错。 */
interface AudioOutput {
   int SAMPLE_RATE = 44100;
   int CHANNELS = 2;
  /** 每个 buffer 250ms。 */
   int BUFFER_FRAMES = 11025;
   int BUFFER_COUNT = 4;

   boolean open();

  /** 回收已播完的 buffer，返回自上次调用以来播完的个数。 */
   int reclaim();

  /** 当前还能提交几个 buffer。 */
   int free();

   void submit(short[] pcm, int frames);

   void play();

   void pause();

  /** 设备当前没有在出声（还没开始，或数据断供后停住）。 */
   boolean idle();

  /** 停止并丢弃所有已排队数据。 */
   void clear();

   void setVolume(float volume);

   void close();
}
