// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api.model;



/** 原始歌词文本：lrc 为逐行，yrc 为逐字，tlyric 为翻译（LRC 格式）；都可能为空串。解析见 {@link wtf.moonlight.music.core.lyric.LyricParser}。 */
public record Lyric(String lrc, String yrc, String tlyric) {
}
