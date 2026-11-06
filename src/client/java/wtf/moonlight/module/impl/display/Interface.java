package wtf.moonlight.module.impl.display;

import java.awt.Color;
import wtf.moonlight.gui.click.neverlose.NeverLose;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.util.render.ColorUtil;

@ModuleInfo(
   name = "Interface",
   category = Categor.Display
)
public class Interface extends Module {
   public final StringValue clientName = new StringValue("Client Name", "EdMoonlight", this);
   public ListValue soundMode =new ListValue("Sound Mode", new String[]{"None", "Default", "Sigma", "Augustus"}, "Default", this);
   public final ListValue colorMode = new ListValue("Color Mode", new String[]{"Custom", "Fade", "Rainbow", "Astolfo", "Dynamic", "NeverLose"}, "Dynamic", this);
   public final SliderValue speedValue = new SliderValue("Speed", 2.0F, 1.0F, 10.0F, 0.5F, this, () -> !this.colorMode.is("Custom"));
   public final ColorValue mainColor = new ColorValue("Main Color", new Color(128, 128, 255), this, () -> !this.colorMode.is("NeverLose"));
   private final ColorValue secondColor = new ColorValue("Second Color", new Color(128, 255, 255), this, () -> this.colorMode.is("Fade"));
   public final SliderValue astolfoOffsetValue = new SliderValue("Offset", 5.0F, 0.0F, 20.0F, this, () -> this.colorMode.is("Astolfo"));
   public final SliderValue astolfoIndexValue = new SliderValue("Index", 107.0F, 0.0F, 200.0F, this, () -> this.colorMode.is("Astolfo"));
   public final ListValue bgColor = new ListValue("Background Color, Mode", new String[]{"None", "Custom", "Dark", "Synced", "NeverLose"}, "NeverLose", this);
   private final ColorValue bgCustomColor = new ColorValue(
      "Background Custom Color", new Color(32, 32, 64), this, () -> this.bgColor.canDisplay() && this.bgColor.is("Custom")
   );
   private final SliderValue bgAlpha = new SliderValue("Background Alpha", 100.0F, 1.0F, 255.0F, 1.0F, this);
   public final BoolValue chatCombine = new BoolValue("Chat Combine", true, this);
   public final BoolValue cape = new BoolValue("Cape", true, this);
   public final ListValue capeMode = new ListValue("Cape Mode", new String[]{"Default", "Sexy", "Sexy 2"}, "Default", this);
   public final BoolValue wavey = new BoolValue("Wavey Cape", true, this);
   public final BoolValue enchanted = new BoolValue("Enchanted", true, this, () -> this.cape.get() && !this.wavey.get());

   public Color getMainColor() {
      return this.mainColor.getValue();
   }

   public Color getSecondColor() {
      return this.secondColor.getValue();
   }

   public int bgColor() {
      return this.bgColor(0);
   }

   public int bgColor(int counter) {
      return this.bgColor(counter, this.bgAlpha.getValue().intValue());
   }

   public int bgColor(int counter, int alpha) {
      int colors = this.getMainColor().getRGB();
      String var4 = this.bgColor.getValue();

      return switch (var4) {
         case "None" -> new Color(0, 0, 0, 0).getRGB();
         case "Custom" -> ColorUtil.swapAlpha(this.bgCustomColor.getValue().getRGB(), alpha);
         case "Dark" -> new Color(21, 21, 21, alpha).getRGB();
         case "Synced" -> ColorUtil.swapAlpha(this.color(counter), alpha);
         case "NeverLose" -> ColorUtil.swapAlpha(NeverLose.bgColor.getRGB(), alpha);
         default -> colors;
      };
   }

   public int color() {
      return this.color(0);
   }

   public int color(int counter) {
      return this.color(counter, this.mainColor.getAlpha());
   }

   public int color(int counter, float opacity) {
      long ms = this.speedValue.getValue().longValue() * 1000L;
      float progress = (float)(System.currentTimeMillis() % ms) / (float)ms;
      int color = this.getMainColor().getRGB();
      String var7 = this.colorMode.getValue();

      return switch (var7) {
         case "Custom" -> ColorUtil.applyOpacity(this.getMainColor().getRGB(), opacity);
         case "Fade" -> ColorUtil.fadeBetween(
            this.getMainColor().getRGB(), this.getSecondColor().getRGB(), (float)((System.currentTimeMillis() + counter * 100L) % ms) / ((float)ms / 2.0F)
         );
         case "Rainbow" -> ColorUtil.swapAlpha(ColorUtil.getRainbow(counter), opacity);
         case "Astolfo" -> ColorUtil.applyOpacity(
            new Color(
                  ColorUtil.astolfoRainbow(
                     (int)(counter + progress * 100.0F), this.astolfoOffsetValue.getValue().intValue(), this.astolfoIndexValue.getValue().intValue()
                  )
               )
               .getRGB(),
            opacity
         );
         case "Dynamic" -> ColorUtil.fadeBetween(
            this.mainColor.getValue().getRGB(),
            ColorUtil.darker(this.getMainColor().getRGB(), 0.3F),
            (float)((System.currentTimeMillis() + ms + counter * 100L) % ms) / ((float)ms / 2.0F)
         );
         case "NeverLose" -> ColorUtil.swapAlpha(NeverLose.iconRGB, opacity);
         default -> color;
      };
   }
}
