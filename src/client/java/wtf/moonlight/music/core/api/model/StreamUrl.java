// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api.model;



public record StreamUrl(long songId, String url, Quality quality, Source source) {
   public enum Source {
  /** song/enhance/player/url 返回的地址。 */
      OFFICIAL,
  /** song/media/outer/url 外链兜底（免 cookie，仅免费歌）。 */
      OUTER
   }
}
