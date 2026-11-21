package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** 网易云正在播放的歌词（逐字高亮 + 平滑滚动），由 LyricsWidget 绘制。 */
@ModuleInfo(
   name = "Lyrics",
   category = Categor.Display
)
public class LyricsHud extends Module {
   public final ListValue background = new ListValue("Background", new String[]{"Blur", "Dark", "None"}, "Blur", this);
   public final ListValue align = new ListValue("Align", new String[]{"Center", "Left"}, "Center", this);
   public final SliderValue lines = new SliderValue("Lines", 3.0F, 1.0F, 5.0F, 2.0F, this);
   public final SliderValue width = new SliderValue("Width", 260.0F, 180.0F, 420.0F, 10.0F, this);
   public final BoolValue songInfo = new BoolValue("Song Info", true, this);
   public final BoolValue progress = new BoolValue("Progress", true, this);
   public final BoolValue translation = new BoolValue("Translation", true, this);
   public final BoolValue karaoke = new BoolValue("Word Highlight", true, this);
   public final BoolValue accentFill = new BoolValue("Accent Fill", false, this, this.karaoke::get);
}
