// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api.model;



import java.util.List;

public record Playlist(long id, String name, String coverUrl, long creatorId, int trackCount, List<Song> tracks) {
}
