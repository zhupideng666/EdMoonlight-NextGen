package wtf.moonlight.module.impl.display;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import java.awt.Color;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** 网易云正在播放的歌词（双行紧凑条：当前句逐字高亮 + 翻译或下一句），由 LyricsWidget 绘制。 */
@ModuleInfo(
   name = "Lyrics",
   category = Categor.Display
)
public class LyricsHud extends Module {
   public final ListValue background = new ListValue("Background", new String[]{"Blur", "Dark", "None"}, "Blur", this);
   public final SliderValue width = new SliderValue("Width", 200.0F, 140.0F, 360.0F, 10.0F, this);
   public final BoolValue cover = new BoolValue("Cover", true, this);
   public final BoolValue progress = new BoolValue("Progress", true, this);
   public final BoolValue translation = new BoolValue("Translation", true, this);
   public final BoolValue karaoke = new BoolValue("Word Highlight", true, this);
   public final BoolValue accentFill = new BoolValue("Accent Fill", false, this, this.karaoke::get);
  /** 卡片背景里随音乐跳动的频谱条。 */
   public final BoolValue visualizer = new BoolValue("Visualizer", true, this);
   public final SliderValue vizOpacity = new SliderValue("Visualizer Opacity", 0.3F, 0.1F, 0.8F, 0.05F, this, this.visualizer::get);
  /** 开：频谱铺满屏幕下半部分（画在其它 HUD 下面），卡片里不再画；关：频谱在卡片背景里。 */
   public final BoolValue fullscreenViz = new BoolValue("Fullscreen Visualizer", false, this, this.visualizer::get);
  /** 开：频谱颜色在「平缓色」和「激昂色」之间随激昂度变化；关：固定用 Visualizer Color。 */
   public final BoolValue arousalColor = new BoolValue("Arousal Color", true, this, this.visualizer::get);
   public final ColorValue calmColor = new ColorValue("Calm Color", new Color(0x4FC3F7), this,
      () -> this.visualizer.get() && this.arousalColor.get());
   public final ColorValue intenseColor = new ColorValue("Intense Color", new Color(0xFF4D6A), this,
      () -> this.visualizer.get() && this.arousalColor.get());
   public final ColorValue vizColor = new ColorValue("Visualizer Color", new Color(0xFFFFFF), this,
      () -> this.visualizer.get() && !this.arousalColor.get());
}
