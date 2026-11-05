// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api.model;



import java.util.List;
import java.util.stream.Collectors;

/** fee：0 免费，1 VIP，4 购买专辑，8 非会员可免费播放低音质。 */
public record Song(long id, String name, List<Artist> artists, Album album, long durationMs, int fee) {
   public String artistText() {
      return this.artists.stream().map(Artist::name).collect(Collectors.joining(" / "));
   }
}
