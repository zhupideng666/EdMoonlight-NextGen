// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.player;



import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import wtf.moonlight.music.core.api.model.Song;

/** 播放队列。只在 PlayerController 的锁内访问。 */
final class PlayQueue {
   private final List<Song> songs = new ArrayList<>();
   private final Random random;
   private int index = -1;

   PlayQueue(Random random) {
      this.random = random;
   }

   void set(List<Song> list, int start) {
      this.songs.clear();
      this.songs.addAll(list);
      this.index = this.songs.isEmpty() ? -1 : Math.max(0, Math.min(start, this.songs.size() - 1));
   }

   Song current() {
      return this.index < 0 ? null : this.songs.get(this.index);
   }

   int index() {
      return this.index;
   }

   int size() {
      return this.songs.size();
   }

   boolean isEmpty() {
      return this.songs.isEmpty();
   }

   void select(int i) {
      this.index = i;
   }

  /**
  * 下一首的下标；-1 表示没有下一首。
  * auto=true 是一首播完后的自动续播：单曲循环重播本首，顺序模式到队尾就停；手动切歌时顺序模式会绕回队首。
  */
   int next(PlayerController.Mode mode, boolean auto) {
      int n = this.songs.size();
      if (n == 0) {
         return -1;
      }

      return switch (mode) {
         case REPEAT_ONE -> auto ? this.index : (this.index + 1) % n;
         case SHUFFLE -> n == 1 ? 0 : this.randomOther(n);
         case SEQUENTIAL -> this.index + 1 < n ? this.index + 1 : auto ? -1 : 0;
      };
   }

   int previous(PlayerController.Mode mode) {
      int n = this.songs.size();
      if (n == 0) {
         return -1;
      }

      return mode == PlayerController.Mode.SHUFFLE && n > 1 ? this.randomOther(n) : (this.index - 1 + n) % n;
   }

   private int randomOther(int n) {
      int pick = this.random.nextInt(n - 1);
      return pick >= this.index ? pick + 1 : pick;
   }
}
