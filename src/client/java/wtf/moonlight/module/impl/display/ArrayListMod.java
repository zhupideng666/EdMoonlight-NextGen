package wtf.moonlight.module.impl.display;

import wtf.moonlight.util.render.ScaledResolution;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.Translate;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;

@ModuleInfo(
   name = "Arraylist",
   category = Categor.Display
)
public class ArrayListMod extends Module {
   public final ListValue renderMod = new ListValue("Styles", new String[]{"Grouped", "Flow", "Normal", "Hot Key", "Xylitol", "Onyx", "Naven", "Southside", "Flux", "Remix"}, "Grouped", this);
   public final ListValue fontMode = new ListValue(
      "Fonts Mode", new String[]{"Minecraft", "Bold", "SFUI", "Medium", "Tahoma", "Regular", "Semi Bold"}, "Semi Bold", this, () -> !this.ownFont()
   );
   public final SliderValue fontSize = new SliderValue("Font Size", 15.0F, 10.0F, 25.0F, this, () -> !this.ownFont() && !this.fontMode.is("Minecraft"));
   public final BoolValue importantModules = new BoolValue("Important", false, this);
   public final ListValue iconStyle = new ListValue("Icon Style", new String[]{"Categor", "Toggle"}, "Categor", this, () -> this.renderMod.is("Hot Key"));
   public final ListValue bgColor = new ListValue("Back Ground C", new String[]{"Dark", "Synced"}, "Dark", this, () -> this.renderMod.is("Hot Key"));
   public final BoolValue hotkeysDisplay = new BoolValue("HotKeys Display", false, this, () -> this.renderMod.is("Hot Key"));
   public SliderValue count = new SliderValue("Array Count", 1.4F, 1.4F, 2.5F, 0.1F, this, () -> this.renderMod.is("Hot Key"));
   public SliderValue radius = new SliderValue("Radius", 3.0F, 0.0F, 6.0F, 0.1F, this, () -> this.renderMod.is("Hot Key"));
   public final SliderValue positionOffset = new SliderValue("Position", 0.0F, 0.0F, 50.0F, this, () -> !this.renderMod.is("Hot Key") && !this.ownFont());
   public final SliderValue textHeight = new SliderValue("Text Height", 4.0F, 0.0F, 10.0F, this, () -> !this.renderMod.is("Hot Key") && !this.ownFont());
   public final ListValue animation = new ListValue(
      "Animation", new String[]{"Scale In", "Move In", "Slide In"}, "Scale In", this, () -> this.renderMod.is("Normal")
   );
   public final ListValue tags = new ListValue("Suffix", new String[]{"None", "Simple", "Bracket", "Dash"}, "Simple", this);
   public final ListValue rectangleValue = new ListValue("Rectangle", new String[]{"None", "Top", "Side"}, "Top", this, () -> this.renderMod.is("Normal"));
   public final BoolValue backgroundValue = new BoolValue("Back Ground", true, this, () -> !this.renderMod.is("Hot Key"));
   public final SliderValue bgAlpha = new SliderValue(
      "Back Ground Alpha", 100.0F, 1.0F, 255.0F, this, () -> !this.cards() && !this.ownFont() && (this.backgroundValue.get() || this.renderMod.is("Normal") || this.bgColor.is("Dark"))
   );

   // ---- Grouped / Flow 样式设置 ----
   public final SliderValue glassAlpha = new SliderValue("Glass Alpha", 150.0F, 40.0F, 255.0F, 5.0F, this, this::cards);
   public final SliderValue cardRadius = new SliderValue("Corner Radius", 6.0F, 0.0F, 10.0F, 0.5F, this, this::cards);
   public final BoolValue categoryDots = new BoolValue("Category Dots", true, this, this::cards);
   public final ListValue dotColor = new ListValue("Dot Color", new String[]{"Category", "Theme"}, "Category", this, () -> this.cards() && this.categoryDots.get());
   public final BoolValue groupHeaders = new BoolValue("Group Headers", true, this, () -> this.renderMod.is("Grouped"));
   public final BoolValue groupCount = new BoolValue("Group Count", true, this, () -> this.renderMod.is("Grouped") && this.groupHeaders.get());
   public final SliderValue groupGap = new SliderValue("Group Gap", 3.0F, 0.0F, 10.0F, 0.5F, this, () -> this.renderMod.is("Grouped"));
   public final SliderValue flowWidth = new SliderValue("Flow Width", 150.0F, 60.0F, 400.0F, 5.0F, this, () -> this.renderMod.is("Flow"));
   public final SliderValue chipGap = new SliderValue("Chip Gap", 3.0F, 0.0F, 8.0F, 0.5F, this, () -> this.renderMod.is("Flow"));
   private final ArrayListCards cardStyle = new ArrayListCards();

   // ---- Xylitol 样式设置（对应 Xylitol HUD 的 Arraylist-HLine / Height / Animation / Background Alpha）----
   public final BoolValue xylitolHLine = new BoolValue("HLine", true, this, this::xylitol);
   public final SliderValue xylitolHeight = new SliderValue("Item Height", 11.0F, 9.0F, 20.0F, 1.0F, this, this::xylitol);
   public final ListValue xylitolAnimation = new ListValue("Xylitol Animation", new String[]{"MoveIn", "ScaleIn"}, "ScaleIn", this, this::xylitol);
   public final SliderValue xylitolBgAlpha = new SliderValue(
      "Xylitol BG Alpha", 0.35F, 0.01F, 1.0F, 0.01F, this, () -> this.xylitol() && this.backgroundValue.get()
   );

   // ---- Onyx 样式设置（对应 OpenOnyx ArrayListModule 的 Style / Animation / Sort / Colors 等）----
   public final ListValue onyxStyle = new ListValue("Onyx Style", new String[]{"Accent Bar", "Pills", "Text"}, "Accent Bar", this, this::onyx);
   public final ListValue onyxAnimation = new ListValue("Onyx Animation", new String[]{"Slide + Fade", "Slide", "Fade", "Scale"}, "Slide + Fade", this, this::onyx);
   public final ListValue onyxSort = new ListValue("Onyx Sort", new String[]{"Longest", "Shortest", "Alphabetical"}, "Longest", this, this::onyx);
   public final ListValue onyxColors = new ListValue(
      "Onyx Colors", new String[]{"Accent", "Static", "Fade", "Gradient", "Rainbow", "Category"}, "Accent", this, this::onyx
   );
   public final ColorValue onyxColor = new ColorValue("Onyx Color", new Color(0x7B61FF), this, () -> this.onyx() && this.onyxColors.is("Static"));
   public final ColorValue onyxFirst = new ColorValue(
      "Onyx First Color", new Color(0x7B61FF), this, () -> this.onyx() && (this.onyxColors.is("Fade") || this.onyxColors.is("Gradient"))
   );
   public final ColorValue onyxSecond = new ColorValue(
      "Onyx Second Color", new Color(0x3FC1FF), this, () -> this.onyx() && (this.onyxColors.is("Fade") || this.onyxColors.is("Gradient"))
   );
   public final SliderValue onyxColorSpeed = new SliderValue(
      "Onyx Color Speed", 1.0F, 0.1F, 5.0F, 0.1F, this, () -> this.onyx() && (this.onyxColors.is("Fade") || this.onyxColors.is("Rainbow"))
   );
   public final SliderValue onyxColorSpread = new SliderValue(
      "Onyx Color Spread", 12.0F, 0.0F, 60.0F, 1.0F, this, () -> this.onyx() && (this.onyxColors.is("Fade") || this.onyxColors.is("Rainbow"))
   );
   public final BoolValue onyxLowercase = new BoolValue("Lowercase", false, this, this::onyx);
   public final BoolValue onyxOutline = new BoolValue("Pill Outline", false, this, () -> this.onyx() && this.onyxStyle.is("Pills"));
   public final BoolValue onyxShadow = new BoolValue("Text Shadow", true, this, () -> this.onyx() && this.onyxStyle.is("Text"));
   public final SliderValue onyxSpacing = new SliderValue("Row Spacing", 0.0F, 0.0F, 6.0F, 0.5F, this, this::onyx);
   public final SliderValue onyxSpeed = new SliderValue("Onyx Anim Speed", 1.0F, 0.25F, 3.0F, 0.05F, this, this::onyx);
   // ---- Naven 样式设置（对应 Naven ArrayListMod 的 Rainbow / Rainbow Speed / Rainbow Offset）----
   public final BoolValue navenRainbow = new BoolValue("Rainbow", true, this, this::naven);
   public final SliderValue navenRainbowSpeed = new SliderValue("Rainbow Speed", 10.0F, 1.0F, 20.0F, 0.1F, this, () -> this.naven() && this.navenRainbow.get());
   public final SliderValue navenRainbowOffset = new SliderValue("Rainbow Offset", 10.0F, 1.0F, 20.0F, 0.1F, this, () -> this.naven() && this.navenRainbow.get());

   // ---- Southside 样式设置（对应 Southside ArrayListHud 的 Color / Custom Color A/B / Custom Speed / Scale）----
   public final ListValue southsideColor = new ListValue(
      "Southside Color", new String[]{"Custom", "Rainbow", "LightRainbow", "Astolfo", "Weird", "Valentine"}, "Rainbow", this, this::southside
   );
   public final ColorValue southsideColorA = new ColorValue("Custom Color A", Color.WHITE, this, () -> this.southside() && this.southsideColor.is("Custom"));
   public final ColorValue southsideColorB = new ColorValue("Custom Color B", Color.WHITE, this, () -> this.southside() && this.southsideColor.is("Custom"));
   public final SliderValue southsideSpeed = new SliderValue("Custom Speed", 10.0F, 5.0F, 20.0F, 0.5F, this, this::southside);
   public final SliderValue southsideScale = new SliderValue("Southside Scale", 1.5F, 0.5F, 3.0F, 0.05F, this, this::southside);

   // ---- Flux 样式设置（对应 Flux-NG HUD 模块的 HUD Color Mode / HUD Color / Fade Speed / Suffix / Background / Line 等）----
   // 配色和 Smooth Font 也给 Flux 水印 / TabGUI / 坐标 / 药水用
   public final ListValue fluxColorMode = new ListValue("Flux Color Mode", new String[]{"Static", "Rainbow", "Fade", "Blend"}, "Static", this, this::fluxColors);
   public final ColorValue fluxColor = new ColorValue("Flux Color", FluxHud.DEFAULT_COLOR, this, this::fluxColors);
   public final ColorValue fluxSecondColor = new ColorValue("Flux Second Color", FluxHud.DEFAULT_COLOR, this, () -> this.fluxColors() && this.fluxColorMode.is("Blend"));
   public final SliderValue fluxFadeSpeed = new SliderValue(
      "Flux Fade Speed", 1.0F, 0.1F, 3.0F, 0.1F, this, () -> this.fluxColors() && (this.fluxColorMode.is("Fade") || this.fluxColorMode.is("Blend"))
   );
   public final BoolValue fluxSmoothFont = new BoolValue("Flux Smooth Font", true, this, this::fluxColors);
   public final SliderValue fluxGap = new SliderValue("Flux Gap", 1.0F, 0.0F, 5.0F, 1.0F, this, this::flux);
   public final ListValue fluxSuffix = new ListValue("Flux Suffix", new String[]{"None", "Space", "Dash", "Brackets", "Parenthesis"}, "Space", this, this::flux);
   public final ListValue fluxSuffixColor = new ListValue("Flux Suffix Color", new String[]{"White", "Grey"}, "Grey", this, this::flux);
   public final BoolValue fluxBlur = new BoolValue("Flux Blur", true, this, () -> this.flux() && this.backgroundValue.get());
   public final SliderValue fluxOpacity = new SliderValue("Flux Opacity", 130.0F, 1.0F, 255.0F, 1.0F, this, () -> this.flux() && this.backgroundValue.get());
   public final BoolValue fluxSideLine = new BoolValue("Flux Side Line", true, this, this::flux);
   public final BoolValue fluxTopLine = new BoolValue("Flux Top Line", false, this, this::flux);
   // Remix (NTE) ModuleList: RGB / Spacing
   public final BoolValue remixRgb = new BoolValue("Remix RGB", false, this, () -> this.renderMod.is("Remix"));
   public final wtf.moonlight.module.values.impl.SliderValue remixSpacing = new wtf.moonlight.module.values.impl.SliderValue("Remix Spacing", 0.0F, -2.0F, 10.0F, 0.5F, this, () -> this.renderMod.is("Remix"));

   public boolean flux() {
      return this.renderMod.is("Flux");
   }

   /** Flux 配色：Arraylist 选了 Flux，或者有 Flux 水印。 */
   private boolean fluxColors() {
      return this.flux() || wtf.moonlight.gui.hud.HudManager.get().anyWatermark("Flux") || wtf.moonlight.gui.hud.HudManager.get().anyWatermark("Flux Icon");
   }

   public boolean southside() {
      return this.renderMod.is("Southside");
   }

   public boolean onyx() {
      return this.renderMod.is("Onyx");
   }

   public boolean naven() {
      return this.renderMod.is("Naven");
   }

   /** 自带字体/布局的移植样式，Fonts Mode / Font Size / Position / Text Height 不适用。 */
   public boolean ownFont() {
      return this.xylitol() || this.onyx() || this.naven() || this.southside() || this.flux() || this.renderMod.is("Remix");
   }

   public boolean xylitol() {
      return this.renderMod.is("Xylitol");
   }

   public boolean cards() {
      return this.renderMod.is("Grouped") || this.renderMod.is("Flow");
   }

   public ArrayListMod() {
      this.setEnabled(true);
   }

   /** 上一帧列表的范围（原坐标系，HUD 编辑器用）。 */
   public float lastListWidth;
   public float lastListHeight;
   public float lastListTop;
   private float trackedWidth;

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      // JS 脚本样式（hud.style("arraylist", ...)）：屏幕坐标，ctx.offsetX / offsetY / scale 是 HUD 编辑器里的位置
      if (wtf.moonlight.script.HudStyles.draw("arraylist", wtf.moonlight.script.HudStyleData::arraylist)) {
         return;
      }

      ScaledResolution sr = new ScaledResolution(mc);
      this.transformed(sr, () -> this.moduleList(false, sr));
   }

   @EventTarget
   public void onShader(Shader2DEvent event) {
      if (this.backgroundValue.get() && !wtf.moonlight.script.HudStyles.active("arraylist")) {
         ScaledResolution sr = new ScaledResolution(mc);
         this.transformed(sr, () -> this.moduleList(true, sr));
      }
   }

   /** HUD 编辑器里可以拖动、缩放：以屏幕右上角为锚点套一层变换（Hot Key 样式是 Widget，自己有位置）。 */
   private void transformed(ScaledResolution sr, Runnable draw) {
      wtf.moonlight.gui.hud.HudTransform t = wtf.moonlight.gui.hud.HudManager.get().arraylist;
      t.begin(sr.getScaledWidth(), 0.0F, sr.getScaledWidth(), sr.getScaledHeight());
      try {
         draw.run();
      } finally {
         t.end();
      }
   }

   public void moduleList(boolean shadow, ScaledResolution sr) {
      if (this.cards()) {
         this.cardStyle.render(this, shadow, sr);
      } else if (this.xylitol()) {
         ArrayListXylitol.render(this, shadow, sr);
      } else if (this.onyx()) {
         ArrayListOnyx.render(this, shadow, sr);
      } else if (this.naven()) {
         ArrayListNaven.render(this, shadow, sr);
      } else if (this.southside()) {
         ArrayListSouthside.render(this, shadow, sr);
      } else if (this.renderMod.is("Remix")) {
         if (!shadow) {
            ArrayListRemix.render(this, sr);
         }
      } else if (this.flux()) {
         // Flux 的背景模糊在正常绘制里直接做（BlurBuffer.blurArea），不走遮罩阶段
         if (!shadow) {
            ArrayListFlux.render(this, sr);
         }
      } else if (!this.renderMod.is("Hot Key")) {
         int count = 1;
         float fontHeight = this.textHeight.getValue();
         float yValue = 1.0F + this.positionOffset.getValue();
         FontRenderer font = this.getFont();
         int screenWidth = sr.getScaledWidth();
         boolean customFontMode = !this.fontMode.is("Minecraft");
         ArrayList<Module> enabledMods = new ArrayList<>(Client.INSTANCE.getModuleManager().getModules());
         // 每个模块只量一次宽度再排序（原来比较器里每次比较都拼两次字符串、量两次宽度，约 700 次/遍、每帧 3 遍）
         it.unimi.dsi.fastutil.objects.Reference2FloatOpenHashMap<Module> widths = new it.unimi.dsi.fastutil.objects.Reference2FloatOpenHashMap<>(enabledMods.size());
         for (Module m : enabledMods) {
            String text = m.getName() + m.getTag();
            widths.put(m, customFontMode ? font.getStringWidth(text) : mc.font.width(text));
         }

         Comparator<Module> sort = (m1, m2) -> Float.compare(widths.getFloat(m2), widths.getFloat(m1));
         if (this.animation.is("Slide In")) {
            enabledMods.sort(sort);

            for (Module module : enabledMods) {
               if (!module.isHidden() && (!this.importantModules.get() || module.getCategory() != Categor.Visual && module.getCategory() != Categor.Display)) {
                  Translate translate = module.getTranslate();
                  float moduleWidth = customFontMode
                     ? this.getFont().getStringWidth(module.getName() + module.getTag())
                     : mc.font.width(module.getName() + module.getTag());
                  if (module.isEnabled() && !module.isHidden()) {
                     translate.translate(screenWidth - moduleWidth - 1.0F - this.positionOffset.getValue(), yValue);
                     yValue += (customFontMode ? this.getFont().getHeight() : mc.font.lineHeight) + fontHeight;
                     this.trackedWidth = Math.max(this.trackedWidth, moduleWidth);
                  } else {
                     translate.animate(screenWidth - 1 + this.positionOffset.getValue(), -25.0);
                  }

                  if (!(translate.getX() >= screenWidth)) {
                     float leftSide = (float)(translate.getX() - 2.0);
                     float bottom = (customFontMode ? font.getHeight() : mc.font.lineHeight) + fontHeight;
                     float textYOffset = (bottom - (customFontMode ? font.getHeight() - 5.0F : mc.font.lineHeight)) / 2.0F;
                     if (this.backgroundValue.get()) {
                        if (!shadow) {
                           RenderUtil.drawRect(
                              leftSide, (float)translate.getY(), moduleWidth + 3.0F, bottom, new Color(21, 21, 21, this.bgAlpha.getValue().intValue()).getRGB()
                           );
                        } else {
                           RenderUtil.drawRect(leftSide, (float)translate.getY(), moduleWidth + 3.0F, bottom, Color.BLACK.getRGB());
                        }
                     }

                     if (!shadow) {
                        String bottomx = this.rectangleValue.getValue();
                        switch (bottomx) {
                           case "Top":
                              if (count == 1) {
                                 Gui.drawRect2(translate.getX() - 2.0, translate.getY(), moduleWidth + 3.0F, 1.0, this.getModule(Interface.class).color(count));
                              }
                              break;
                           case "Side":
                              Gui.drawRect2(
                                 translate.getX() + moduleWidth + 0.1, translate.getY() + 0.2, 1.0, bottom, this.getModule(Interface.class).color(count)
                              );
                        }
                     } else {
                        String var32 = this.rectangleValue.getValue();
                        switch (var32) {
                           case "Top":
                              if (count == 1) {
                                 Gui.drawRect2(translate.getX() - 2.0, translate.getY(), moduleWidth + 3.0F, 1.0, Color.BLACK.getRGB());
                              }
                              break;
                           case "Side":
                              Gui.drawRect2(translate.getX() + moduleWidth + 0.1, translate.getY(), 1.0, bottom, Color.BLACK.getRGB());
                        }
                     }

                     if (!shadow && customFontMode) {
                        float xOffset = -1.0F;
                        String var37 = this.fontMode.getValue();
                        switch (var37) {
                           case "Medium":
                           case "Semi Bold":
                              xOffset = -0.8F;
                           default:
                              font.drawStringWithShadow(
                                 module.getName() + module.getTag(),
                                 (float)translate.getX() + xOffset,
                                 (float)translate.getY() + textYOffset,
                                 this.getModule(Interface.class).color(count)
                              );
                        }
                     } else if (!shadow) {
                        RenderUtil.drawVanillaShadow(mc.font, 
                              module.getName() + module.getTag(),
                              (float)translate.getX() - 0.7F,
                              (float)translate.getY() + textYOffset,
                              this.getModule(Interface.class).color(count)
                           );
                     }

                     count--;
                  }
               }
            }
         }

         if (!this.animation.is("Slide In")) {
            enabledMods.sort(sort);

            for (Module modulex : enabledMods) {
               if (!modulex.isHidden() && (!this.importantModules.get() || modulex.getCategory() != Categor.Visual && modulex.getCategory() != Categor.Display)
                  )
                {
                  Animation moduleAnimation = modulex.getAnimation();
                  moduleAnimation.setDirection(modulex.isEnabled() ? Direction.FORWARDS : Direction.BACKWARDS);
                  if (modulex.isEnabled() || !moduleAnimation.finished(Direction.BACKWARDS)) {
                     float moduleWidthx = customFontMode
                        ? font.getStringWidth(modulex.getName() + modulex.getTag())
                        : mc.font.width(modulex.getName() + modulex.getTag());
                     float xValue = screenWidth - moduleWidthx - 1.0F - this.positionOffset.getValue();
                     float alphaAnimation = 1.0F;
                     float bottomx = (customFontMode ? font.getHeight() : mc.font.lineHeight) + fontHeight;
                     String var30 = this.animation.getValue();
                     switch (var30) {
                        case "Move In":
                           xValue += (float)Math.abs((moduleAnimation.getOutput() - 1.0) * (2.0 + moduleWidthx));
                           break;
                        case "Scale In":
                           // 以整行中心为缩放原点（原先固定用原版字体高度，自定义字体下会往上偏）
                           RenderUtil.scaleStart(xValue + moduleWidthx / 2.0F, yValue + bottomx / 2.0F, (float)moduleAnimation.getOutput());
                           alphaAnimation = (float)moduleAnimation.getOutput();
                     }

                     float leftSidex = xValue - 2.0F;
                     float textYOffsetx = (bottomx - (customFontMode ? font.getHeight() - 4.0F : mc.font.lineHeight)) / 2.0F;
                     int textcolor = ColorUtil.swapAlpha(this.getModule(Interface.class).color(count), alphaAnimation * 255.0F);
                     if (this.backgroundValue.get()) {
                        // 背景跟文字一起淡入淡出，避免缩放动画时出现一块不透明的黑底
                        if (!shadow) {
                           RenderUtil.drawRect(
                              leftSidex - 1.0F,
                              yValue,
                              moduleWidthx + 3.0F,
                              bottomx,
                              new Color(21, 21, 21, (int)(this.bgAlpha.getValue() * alphaAnimation)).getRGB()
                           );
                        } else {
                           RenderUtil.drawRect(
                              leftSidex - 1.0F, yValue, moduleWidthx + 3.0F, bottomx, new Color(0, 0, 0, (int)(255.0F * alphaAnimation)).getRGB()
                           );
                        }
                     }

                     if (!shadow) {
                        String xOffset = this.rectangleValue.getValue();
                        switch (xOffset) {
                           case "Top":
                              if (count == 1) {
                                 Gui.drawRect2(xValue - 3.0F, yValue, moduleWidthx + 3.0F, 1.0, textcolor);
                              }
                              break;
                           case "Side":
                              Gui.drawRect2(xValue + moduleWidthx + 0.2, yValue, 1.0, bottomx, textcolor);
                        }
                     } else {
                        String var40 = this.rectangleValue.getValue();
                        switch (var40) {
                           case "Top":
                              if (count == 1) {
                                 Gui.drawRect2(xValue - 3.0F, yValue, moduleWidthx + 3.0F, 1.0, Color.BLACK.getRGB());
                              }
                              break;
                           case "Side":
                              Gui.drawRect2(xValue + moduleWidthx + 0.2, yValue, 1.0, bottomx, Color.BLACK.getRGB());
                        }
                     }

                     // 字体渲染器把 alpha=0 当作不透明，透明度很低时跳过文字，否则收起最后一帧会闪一下
                     boolean drawText = !shadow && alphaAnimation >= 0.05F;
                     if (drawText && customFontMode) {
                        float xOffset = -2.0F;
                        String var43 = this.fontMode.getValue();
                        switch (var43) {
                           case "Medium":
                           case "Semi Bold":
                              xOffset = -2.1F;
                           default:
                              font.drawStringWithShadow(modulex.getName() + modulex.getTag(), xValue + xOffset, yValue + textYOffsetx, textcolor);
                        }
                     } else if (drawText) {
                        RenderUtil.drawVanillaShadow(mc.font, modulex.getName() + modulex.getTag(), xValue - 0.8F, yValue + textYOffsetx, textcolor);
                     }

                     if (this.animation.is("Scale In")) {
                        RenderUtil.scaleEnd();
                     }

                     this.trackedWidth = Math.max(this.trackedWidth, moduleWidthx);
                     yValue += (float)(moduleAnimation.getOutput() * ((customFontMode ? font.getHeight() : mc.font.lineHeight) + fontHeight));
                     count -= 2;
                  }
               }
            }
         }
         // HUD 编辑器用的列表范围
         this.lastListTop = 1.0F + this.positionOffset.getValue();
         this.lastListHeight = yValue - this.lastListTop;
         this.lastListWidth = this.trackedWidth + 3.0F;
         this.trackedWidth = 0.0F;
      }
   }

   public FontRenderer getFont() {
      String var1 = this.fontMode.getValue();

      return switch (var1) {
         case "Bold" -> Fonts.interBold.get(this.fontSize.getValue());
         case "SFUI" -> Fonts.sfui.get(this.fontSize.getValue());
         case "Medium" -> Fonts.interMedium.get(this.fontSize.getValue());
         case "Tahoma" -> Fonts.Tahoma.get(this.fontSize.getValue());
         case "Regular" -> Fonts.interRegular.get(this.fontSize.getValue());
         default -> Fonts.interSemiBold.get(this.fontSize.getValue());
      };
   }
}
