// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.music.core.api.model.Album;
import wtf.moonlight.music.core.api.model.Artist;
import wtf.moonlight.music.core.api.model.Playlist;
import wtf.moonlight.music.core.api.model.Song;

/** 网易云 JSON → model。新接口用 ar/al/dt，老接口用 artists/album/duration，两种都认。 */
final class NeteaseJson {
   private NeteaseJson() {
   }

   static Song song(JsonObject o) {
      List<Artist> artists = new ArrayList<>();
      JsonArray ar = arr(o, "ar");
      if (ar == null) {
         ar = arr(o, "artists");
      }

      if (ar != null) {
         for (JsonElement e : ar) {
            if (e.isJsonObject()) {
               artists.add(new Artist(num(e.getAsJsonObject(), "id"), str(e.getAsJsonObject(), "name")));
            }
         }
      }

      JsonObject al = obj(o, "al");
      if (al == null) {
         al = obj(o, "album");
      }

      Album album = al == null ? new Album(0L, "", "") : new Album(num(al, "id"), str(al, "name"), str(al, "picUrl"));
      long duration = o.has("dt") ? num(o, "dt") : num(o, "duration");
      return new Song(num(o, "id"), str(o, "name"), List.copyOf(artists), album, duration, (int)num(o, "fee"));
   }

   static List<Song> songs(JsonArray array) {
      List<Song> out = new ArrayList<>();
      if (array != null) {
         for (JsonElement e : array) {
            if (e.isJsonObject()) {
               out.add(song(e.getAsJsonObject()));
            }
         }
      }

      return out;
   }

   static Playlist playlist(JsonObject o, List<Song> tracks) {
      JsonObject creator = obj(o, "creator");
      long creatorId = creator != null ? num(creator, "userId") : num(o, "userId");
      return new Playlist(num(o, "id"), str(o, "name"), str(o, "coverImgUrl"), creatorId, (int)num(o, "trackCount"), List.copyOf(tracks));
   }

   static String str(JsonObject o, String key) {
      JsonElement e = o == null ? null : o.get(key);
      return e == null || e.isJsonNull() || !e.isJsonPrimitive() ? "" : e.getAsString();
   }

   static long num(JsonObject o, String key) {
      JsonElement e = o == null ? null : o.get(key);
      if (e == null || e.isJsonNull() || !e.isJsonPrimitive()) {
         return 0L;
      }

      try {
         return e.getAsLong();
      } catch (NumberFormatException ex) {
         return 0L;
      }
   }

   static JsonObject obj(JsonObject o, String key) {
      JsonElement e = o == null ? null : o.get(key);
      return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
   }

   static JsonArray arr(JsonObject o, String key) {
      JsonElement e = o == null ? null : o.get(key);
      return e != null && e.isJsonArray() ? e.getAsJsonArray() : null;
   }
}
