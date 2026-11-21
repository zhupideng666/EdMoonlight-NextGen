// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;
import wtf.moonlight.music.core.api.model.Account;
import wtf.moonlight.music.core.api.model.Lyric;
import wtf.moonlight.music.core.api.model.Playlist;
import wtf.moonlight.music.core.api.model.QrKey;
import wtf.moonlight.music.core.api.model.QrStatus;
import wtf.moonlight.music.core.api.model.Quality;
import wtf.moonlight.music.core.api.model.SearchResult;
import wtf.moonlight.music.core.api.model.Song;
import wtf.moonlight.music.core.api.model.StreamUrl;

/**
 * 直连网易云。内容接口先走明文 GET（/api/...），被拦（HTTP 非 2xx、code != 200）或结构缺字段时降级到 weapi 加密版，
 * 只降级一次；登录二维码链路只走 weapi。
 */
public final class DirectNeteaseApi implements NeteaseApi {
   static final String BASE = "https://music.163.com";
   /** PC 客户端的明文接口域名（扫码登录用）。 */
   static final String PC_BASE = "https://interface.music.163.com";
   private static final Gson GSON = new Gson();
   private final HttpTransport http;
   private volatile Runnable onUnauthorized = () -> {
   };
   private volatile String lastSearchError;

   public DirectNeteaseApi(HttpTransport http) {
      this.http = http;
   }

   /** 任何接口返回 code 301 时回调（LoginManager 用它触发续期）。 */
   public void setUnauthorizedListener(Runnable listener) {
      this.onUnauthorized = listener;
   }

   // ---------------------------------------------------------------- 降级链

   /** 降级链上的一级：名字用于错误描述。 */
   private record Attempt<T>(String name, Supplier<CompletableFuture<T>> run) {
   }

   private <T> CompletableFuture<T> chain(List<String> errors, List<Attempt<T>> attempts) {
      return this.runFrom(errors, attempts, 0);
   }

   private <T> CompletableFuture<T> runFrom(List<String> errors, List<Attempt<T>> attempts, int index) {
      Attempt<T> attempt = attempts.get(index);
      CompletableFuture<T> future;
      try {
         future = attempt.run().get();
      } catch (RuntimeException e) {
         future = CompletableFuture.failedFuture(e);
      }

      return future.exceptionallyCompose(error -> {
         Throwable cause = ApiException.unwrap(error);
         errors.add(attempt.name() + ": " + cause.getMessage());
         if (index + 1 < attempts.size()) {
            return this.runFrom(errors, attempts, index + 1);
         }

         ApiException.Kind kind = cause instanceof ApiException api ? api.kind() : ApiException.Kind.NETWORK;
         return CompletableFuture.failedFuture(new ApiException(kind, String.join("; ", errors), cause));
      });
   }

   private <T> Attempt<T> plain(String name, String pathAndQuery, Function<JsonObject, T> extract) {
      return new Attempt<>(name, () -> this.http.send(HttpCall.get(BASE + pathAndQuery)).thenApply(r -> extract.apply(this.parse(r, true))));
   }

   private <T> Attempt<T> weapi(String name, String path, Map<String, Object> params, Function<JsonObject, T> extract) {
      return new Attempt<>(name, () -> this.http.send(this.weapiCall(path, params)).thenApply(r -> extract.apply(this.parse(r, true))));
   }

   private HttpCall weapiCall(String path, Map<String, Object> params) {
      String csrf = this.http.cookies().get("__csrf");
      csrf = csrf == null ? "" : csrf;
      Map<String, Object> body = new LinkedHashMap<>(params);
      body.put("csrf_token", csrf);
      return HttpCall.post(BASE + "/weapi" + path + "?csrf_token=" + csrf, NeteaseCrypto.weapi(GSON.toJson(body)));
   }

   /** requireOk=false 时不检查 code（二维码状态 800–803 不是 200）。 */
   private JsonObject parse(HttpResult result, boolean requireOk) {
      if (result.status() < 200 || result.status() >= 300) {
         throw new ApiException(ApiException.Kind.BLOCKED, "HTTP " + result.status());
      }

      JsonObject json;
      try {
         JsonElement element = new JsonParser().parse(result.body());
         if (!element.isJsonObject()) {
            throw new ApiException(ApiException.Kind.MALFORMED, "not a json object");
         }

         json = element.getAsJsonObject();
      } catch (JsonParseException | IllegalStateException e) {
         throw new ApiException(ApiException.Kind.MALFORMED, "bad json");
      }

      long code = NeteaseJson.num(json, "code");
      if (code == 301L) {
         this.onUnauthorized.run();
         throw new ApiException(ApiException.Kind.UNAUTHORIZED, "code 301");
      }

      if (requireOk && code != 200L) {
         throw new ApiException(ApiException.Kind.BLOCKED, "code " + code);
      }

      return json;
   }

   private static <T> T require(T value, String what) {
      if (value == null) {
         throw new ApiException(ApiException.Kind.MALFORMED, "missing " + what);
      }

      return value;
   }

   static String enc(String s) {
      return URLEncoder.encode(s, StandardCharsets.UTF_8);
   }

   // ---------------------------------------------------------------- 登录（weapi）

   @Override
   public CompletableFuture<QrKey> qrKey() {
      // PC 客户端扫码（type=3）：网页扫码（type=1）在手机确认后会被风控以 8821 拒绝
      return this.http.send(HttpCall.post(PC_BASE + "/api/login/qrcode/unikey", Map.of("type", "3")).asPcClient()).thenApply(r -> {
         String key = NeteaseJson.str(this.parse(r, true), "unikey");
         if (key.isEmpty()) {
            throw new ApiException(ApiException.Kind.MALFORMED, "missing unikey");
         }

         return new QrKey(key, BASE + "/login?codekey=" + key);
      });
   }

   @Override
   public CompletableFuture<QrStatus> qrCheck(String key) {
      return this.http.send(HttpCall.post(PC_BASE + "/api/login/qrcode/client/login", Map.of("key", key, "type", "3")).asPcClient()).thenApply(r -> {
         JsonObject json = this.parse(r, false);
         return new QrStatus((int)NeteaseJson.num(json, "code"), NeteaseJson.str(json, "message"));
      });
   }

   @Override
   public CompletableFuture<Account> account() {
      return this.http.send(this.weapiCall("/w/nuser/account/get", Map.of())).thenApply(r -> {
         JsonObject json;
         try {
            json = this.parse(r, true);
         } catch (ApiException e) {
            if (e.kind() == ApiException.Kind.UNAUTHORIZED) {
               return Account.ANONYMOUS;
            }

            throw e;
         }

         JsonObject profile = NeteaseJson.obj(json, "profile");
         if (profile == null) {
            return Account.ANONYMOUS;
         }

         return new Account(
            NeteaseJson.num(profile, "userId"), NeteaseJson.str(profile, "nickname"), NeteaseJson.str(profile, "avatarUrl"), (int)NeteaseJson.num(profile, "vipType")
         );
      });
   }

   @Override
   public CompletableFuture<Map<String, String>> refreshToken() {
      return this.http.send(this.weapiCall("/login/token/refresh", Map.of()).noStore()).thenApply(r -> {
         this.parse(r, true);
         return CookieJar.parseSetCookies(r.headers("set-cookie"));
      });
   }

   // ---------------------------------------------------------------- 内容

   @Override
   public CompletableFuture<List<Playlist>> userPlaylists(long uid) {
      Function<JsonObject, List<Playlist>> extract = json -> {
         List<Playlist> out = new ArrayList<>();
         for (JsonElement e : require(NeteaseJson.arr(json, "playlist"), "playlist")) {
            out.add(NeteaseJson.playlist(e.getAsJsonObject(), List.of()));
         }

         return out;
      };
      return this.chain(new ArrayList<>(), List.of(
         this.plain("user/playlist GET", "/api/user/playlist?uid=" + uid + "&limit=1000&offset=0", extract),
         this.weapi("user/playlist weapi", "/user/playlist", Map.of("uid", uid, "limit", 1000, "offset", 0), extract)
      ));
   }

   @Override
   public CompletableFuture<Playlist> playlistDetail(long id) {
      Function<JsonObject, Playlist> extract = json -> {
         JsonObject p = require(NeteaseJson.obj(json, "playlist"), "playlist");
         return NeteaseJson.playlist(p, NeteaseJson.songs(NeteaseJson.arr(p, "tracks")));
      };
      return this.chain(new ArrayList<>(), List.of(
         this.plain("playlist/detail GET", "/api/v6/playlist/detail?id=" + id + "&n=1000", extract),
         this.weapi("playlist/detail weapi", "/v6/playlist/detail", Map.of("id", id, "n", 1000), extract)
      ));
   }

   @Override
   public CompletableFuture<List<Playlist>> topLists() {
      Function<JsonObject, List<Playlist>> extract = json -> {
         List<Playlist> out = new ArrayList<>();
         for (JsonElement e : require(NeteaseJson.arr(json, "list"), "list")) {
            out.add(NeteaseJson.playlist(e.getAsJsonObject(), List.of()));
         }

         return out;
      };
      return this.chain(new ArrayList<>(), List.of(
         this.plain("toplist GET", "/api/toplist", extract),
         this.weapi("toplist weapi", "/toplist", Map.of(), extract)
      ));
   }

   @Override
   public CompletableFuture<List<Song>> dailySongs() {
      return this.chain(new ArrayList<>(), List.of(
         this.weapi("recommend/songs weapi", "/v3/discovery/recommend/songs", Map.of(),
            json -> NeteaseJson.songs(require(NeteaseJson.arr(require(NeteaseJson.obj(json, "data"), "data"), "dailySongs"), "dailySongs")))
      ));
   }

   @Override
   public CompletableFuture<Set<Long>> likedIds(long uid) {
      Function<JsonObject, Set<Long>> extract = json -> {
         Set<Long> out = new LinkedHashSet<>();
         for (JsonElement e : require(NeteaseJson.arr(json, "ids"), "ids")) {
            out.add(e.getAsLong());
         }

         return out;
      };
      return this.chain(new ArrayList<>(), List.of(
         this.plain("song/like/get GET", "/api/song/like/get?uid=" + uid, extract),
         this.weapi("song/like/get weapi", "/song/like/get", Map.of("uid", uid), extract)
      ));
   }

   @Override
   public CompletableFuture<Void> like(long id, boolean liked) {
      return this.chain(new ArrayList<>(), List.of(
         this.weapi("radio/like weapi", "/radio/like", Map.of("alg", "itembased", "trackId", id, "like", liked, "time", "3"), json -> (Void)null)
      ));
   }

   @Override
   public CompletableFuture<Lyric> lyric(long id) {
      Function<JsonObject, Lyric> extract = json -> new Lyric(
         NeteaseJson.str(NeteaseJson.obj(json, "lrc"), "lyric"), NeteaseJson.str(NeteaseJson.obj(json, "yrc"), "lyric"),
         NeteaseJson.str(NeteaseJson.obj(json, "tlyric"), "lyric")
      );
      return this.chain(new ArrayList<>(), List.of(
         this.plain("song/lyric GET", "/api/song/lyric/v1?id=" + id + "&lv=-1&yv=-1&tv=-1", extract),
         this.weapi("song/lyric weapi", "/song/lyric", Map.of("id", id, "lv", -1, "yv", -1, "tv", -1), extract)
      ));
   }

   // ---------------------------------------------------------------- 播放地址

   static final String OUTER_URL = BASE + "/song/media/outer/url?id=%d.mp3";

   @Override
   public CompletableFuture<StreamUrl> songUrl(long id, Quality wanted) {
      Function<JsonObject, StreamUrl> extract = json -> {
         JsonArray data = require(NeteaseJson.arr(json, "data"), "data");
         if (data.size() == 0 || !data.get(0).isJsonObject()) {
            throw new ApiException(ApiException.Kind.UNAVAILABLE, "empty data");
         }

         JsonObject item = data.get(0).getAsJsonObject();
         String url = NeteaseJson.str(item, "url");
         if (url.isEmpty() || NeteaseJson.num(item, "code") != 200L) {
            throw new ApiException(ApiException.Kind.UNAVAILABLE, "no url (code " + NeteaseJson.num(item, "code") + ")");
         }

         return new StreamUrl(id, url, Quality.fromLevel(NeteaseJson.str(item, "level"), (int)NeteaseJson.num(item, "br")), StreamUrl.Source.OFFICIAL);
      };
      return this.chain(new ArrayList<>(), List.of(
         this.plain("player/url GET", "/api/song/enhance/player/url?ids=" + enc("[" + id + "]") + "&br=" + wanted.br, extract),
         this.weapi("player/url weapi", "/song/enhance/player/url", Map.of("ids", "[" + id + "]", "br", wanted.br), extract),
         new Attempt<StreamUrl>("outer", () -> this.outer(id))
      ));
   }

   /** 免登录外链：免费歌 302 到 CDN，付费/下架 302 到 /404。不带 cookie，自己看跳转。 */
   private CompletableFuture<StreamUrl> outer(long id) {
      String url = String.format(OUTER_URL, id);
      return this.http.send(HttpCall.get(url).noCookies().noRedirects()).thenApply(r -> {
         if (r.status() >= 300 && r.status() < 400) {
            String location = r.header("location").orElse("");
            if (location.isEmpty() || location.contains("/404")) {
               throw new ApiException(ApiException.Kind.UNAVAILABLE, "outer link unavailable");
            }

            return new StreamUrl(id, location, Quality.STANDARD, StreamUrl.Source.OUTER);
         }

         if (r.status() == 200) {
            return new StreamUrl(id, url, Quality.STANDARD, StreamUrl.Source.OUTER);
         }

         throw new ApiException(ApiException.Kind.UNAVAILABLE, "outer link HTTP " + r.status());
      });
   }

   // ---------------------------------------------------------------- 搜索

   @Override
   public CompletableFuture<SearchResult> search(String keyword, int offset, int limit) {
      String query = "s=" + enc(keyword) + "&type=1&offset=" + offset + "&limit=" + limit;
      Function<JsonObject, SearchResult> extract = json -> {
         JsonObject result = require(NeteaseJson.obj(json, "result"), "result");
         return new SearchResult(NeteaseJson.songs(NeteaseJson.arr(result, "songs")), (int)NeteaseJson.num(result, "songCount"));
      };
      List<String> errors = new ArrayList<>();
      return this.chain(errors, List.of(
         this.plain("cloudsearch GET", "/api/cloudsearch/pc?" + query, extract),
         this.weapi("weapi cloudsearch", "/cloudsearch/get/web", Map.of("s", keyword, "type", 1, "offset", offset, "limit", limit), extract),
         new Attempt<SearchResult>("legacy search", () -> this.legacySearch(query))
      )).whenComplete((result, error) -> this.lastSearchError = error == null ? null : String.join("; ", errors));
   }

   /** 老搜索接口没有封面和时长：拿 id 列表再查 song/detail 补全；补全失败就用缺字段的结果。 */
   private CompletableFuture<SearchResult> legacySearch(String query) {
      return this.http.send(HttpCall.get(BASE + "/api/search/get/web?" + query)).thenCompose(r -> {
         JsonObject result = require(NeteaseJson.obj(this.parse(r, true), "result"), "result");
         List<Song> songs = NeteaseJson.songs(NeteaseJson.arr(result, "songs"));
         int total = (int)NeteaseJson.num(result, "songCount");
         if (songs.isEmpty()) {
            return CompletableFuture.completedFuture(new SearchResult(songs, total));
         }

         StringBuilder ids = new StringBuilder("[");
         for (int i = 0; i < songs.size(); i++) {
            ids.append(i == 0 ? "" : ",").append(songs.get(i).id());
         }

         ids.append(']');
         return this.http.send(HttpCall.get(BASE + "/api/song/detail?ids=" + enc(ids.toString()))).handle((detail, error) -> {
            if (error != null) {
               return new SearchResult(songs, total);
            }

            try {
               Map<Long, Song> byId = new LinkedHashMap<>();
               for (Song s : NeteaseJson.songs(NeteaseJson.arr(this.parse(detail, true), "songs"))) {
                  byId.put(s.id(), s);
               }

               List<Song> merged = new ArrayList<>();
               for (Song s : songs) {
                  merged.add(byId.getOrDefault(s.id(), s));
               }

               return new SearchResult(merged, total);
            } catch (ApiException e) {
               return new SearchResult(songs, total);
            }
         });
      });
   }

   @Override
   public String lastSearchError() {
      return this.lastSearchError;
   }
}
