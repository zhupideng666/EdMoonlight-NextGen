// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import wtf.moonlight.music.core.api.model.Account;
import wtf.moonlight.music.core.api.model.Lyric;
import wtf.moonlight.music.core.api.model.Playlist;
import wtf.moonlight.music.core.api.model.QrKey;
import wtf.moonlight.music.core.api.model.QrStatus;
import wtf.moonlight.music.core.api.model.Quality;
import wtf.moonlight.music.core.api.model.SearchResult;
import wtf.moonlight.music.core.api.model.Song;
import wtf.moonlight.music.core.api.model.StreamUrl;

/** 所有方法异步；失败以 ApiException 异常完成。 */
public interface NeteaseApi {
   CompletableFuture<QrKey> qrKey();

  /** 800 过期 / 801 待扫 / 802 待确认 / 803 成功（cookie 由传输层写入 CookieJar）。 */
   CompletableFuture<QrStatus> qrCheck(String key);

  /** 未登录或登录失效返回 Account.ANONYMOUS。 */
   CompletableFuture<Account> account();

  /** 返回本次 Set-Cookie 的变化（可能为空）；不写 CookieJar，由 LoginManager 先落盘再替换。 */
   CompletableFuture<Map<String, String>> refreshToken();

   CompletableFuture<SearchResult> search(String keyword, int offset, int limit);

   CompletableFuture<List<Playlist>> userPlaylists(long uid);

   CompletableFuture<Playlist> playlistDetail(long id);

   CompletableFuture<List<Playlist>> topLists();

   CompletableFuture<List<Song>> dailySongs();

   CompletableFuture<Set<Long>> likedIds(long uid);

   CompletableFuture<Void> like(long id, boolean liked);

   CompletableFuture<StreamUrl> songUrl(long id, Quality wanted);

   CompletableFuture<Lyric> lyric(long id);

  /** 最近一次搜索的失败链（每级的原因）；最近一次成功则为 null。 */
   String lastSearchError();
}
