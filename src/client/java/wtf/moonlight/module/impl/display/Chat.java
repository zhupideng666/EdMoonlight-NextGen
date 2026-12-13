package wtf.moonlight.module.impl.display;

import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.util.List;
import java.util.Map;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Display -> Chat，风格对齐 Minecraft-Smooth-Scrolling：
 *
 * <ul>
 *  <li>聊天内容不再逐条淡入淡出，而是放在一个高度可缓动的“遮罩”里：</li>
 *  <li>打开聊天栏时遮罩向上展开，历史消息像卷轴一样被平滑露出来；</li>
 *  <li>关闭时遮罩收缩，旧消息从顶部被平滑裁掉，而不是先淡字再淡框；</li>
 *  <li>新消息到时间消失时同样由遮罩裁掉，文字和背景永远同进同退；</li>
 *  <li>滚轮滚动使用浮点位置缓动，和遮罩共用同一套 scissor 裁剪；</li>
 *  <li>背景保持原版每行黑底，不再有渐变 / 闪光 / 滑入等额外装饰。</li>
 * </ul>
 *
 * 原版 1.8 的聊天栏底边是固定的，所以这里用“遮罩高度”模拟 Smooth-Scrolling 的
 * smoothMaskHeight + smoothChatBottom：底边不动，上边界缓动。
 */
@ModuleInfo(
   name = "Chat",
   category = Categor.Display
)
public class Chat extends Module {
  /** 与原版一致的聊天行高。 */
   private static final int LINE_HEIGHT = 9;
  /** 原版消息完全消失的 tick 数；遮罩按这个数量收缩。 */
   private static final int FADE_TICKS = 200;
  /** 聊天栏底边离屏幕底部的距离：1.21 ChatComponent 把最后一行放在 guiHeight - 40。 */
   private static final int CHAT_SCREEN_OFFSET = 40;

  /** 滚轮滚动的缓动强度，0 = 关闭平滑，100 = 几乎不跟随。 */
   public final SliderValue smoothness = new SliderValue("Smoothness", 50.0F, 0.0F, 100.0F, 1.0F, this);
  /** 打开 / 关闭 / 新消息时遮罩高度变化的缓动强度。 */
   public final SliderValue openingSmoothness = new SliderValue("Opening Smoothness", 50.0F, 0.0F, 100.0F, 1.0F, this);
   public final ListValue background = new ListValue("Background", new String[]{"Default", "None"}, "Default", this);
   public final BoolValue textShadow = new BoolValue("Text Shadow", true, this);

  /**
  *  风格的逐字渐变：每个字符按自己在一行里的位置取色，默认是**静态**的主题蓝渐变，
  * 不流动、不换色；需要动起来再打开 {@link #gradientFlow}。
  */
   public final BoolValue gradient = new BoolValue("Gradient", true, this);
  /**
  * Tag（默认）：只给行首的 [EdMoonlight] / [IRC] / [JS] 标签上柔和的蓝紫渐变，方括号压暗，
  * 正文保持接近白色，整行好读；其余模式是旧的整行逐字渐变。
  * 名字从 "Gradient Mode" 改成 "Gradient Style"，旧配置里存的 Fade 不会再覆盖新的默认值。
  */
   public final ListValue gradientMode = new ListValue(
      "Gradient Style", new String[]{"Tag", "Fade", "Theme", "Rainbow", "Shade"}, "Tag", this, () -> this.gradient.get()
   );
   public final ColorValue tagFirst = new ColorValue(
      "Tag Color", new Color(126, 166, 255), this, () -> this.gradient.get() && this.gradientMode.is("Tag")
   );
   public final ColorValue tagSecond = new ColorValue(
      "Tag Color 2", new Color(186, 146, 255), this, () -> this.gradient.get() && this.gradientMode.is("Tag")
   );
  /** 只给一部分消息上渐变：客户端自己的消息 / 服务器聊天 / 全部 / 只有客户端 IRC 行。 */
   public final ListValue gradientScope = new ListValue(
      "Gradient Scope Mode", new String[]{"Client", "Server", "All", "IRC Only"}, "Client", this, () -> this.gradient.get()
   );
  /** 渐变动起来（默认关：固定样式，不闪不流动）。 */
   public final BoolValue gradientFlow = new BoolValue("Gradient Flow", false, this, () -> this.gradient.get() && !this.gradientMode.is("Tag"));
  /** 流动速度，只有开了 Gradient Flow 才有意义。 */
   public final SliderValue gradientSpeed = new SliderValue(
      "Gradient Speed", 2.0F, 0.5F, 10.0F, 0.5F, this, () -> this.gradient.get() && this.gradientFlow.get()
   );
  /** 一个完整渐变周期多少字符：越小色带越密。 */
   public final SliderValue gradientSpread = new SliderValue("Gradient Spread", 1.0F, 0.25F, 4.0F, 0.05F, this, () -> this.gradient.get() && !this.gradientMode.is("Tag"));
  /** 起始色：纯白，行首就是原版白字。 */
   public final ColorValue gradientFirst = new ColorValue(
      "Gradient Color", new Color(255, 255, 255), this, () -> this.gradient.get() && (this.gradientMode.is("Fade") || this.gradientMode.is("Shade"))
   );
  /** 收尾色：明亮的紫蓝（#6F7DFF），同色系拉满对比，够显眼但不发青、不压暗。 */
   public final ColorValue gradientSecond = new ColorValue(
      "Gradient Color 2", new Color(111, 125, 255), this, () -> this.gradient.get() && this.gradientMode.is("Fade")
   );
  /**
  * 只给白色 / 灰色文字上渐变：插件给的红字、加粗金名、IRC 上线/下线的绿色 "+" 和红色 "-" 保持原色。
  * 关掉才会把整行（包括报错和称号前缀）一起虹化。
  */
   public final BoolValue keepColors = new BoolValue("Keep Colors", true, this, () -> this.gradient.get());

  /** 平滑后的滚动位置，单位是“行”；-1 表示还没初始化。 */
   private float visualScroll = -1.0F;
  /** 平滑后的遮罩高度，单位是“行”；-1 表示还没初始化。 */
   private float maskLines = -1.0F;
   private long lastFrameMs;

  /** 渐变每多少毫秒重新取色一次；逐帧重建会给字体准备阶段制造几千个 Style，50ms 肉眼已经连贯。 */
   private static final long GRADIENT_STEP_MS = 50L;
  /** 行的 FormattedCharSequence -> 上次生成的渐变序列；定期清理，避免聊天记录滚动后无限增长。 */
   private final Map<FormattedCharSequence, GradientLine> gradientCache = new java.util.IdentityHashMap<>();

   private static final class GradientLine {
      final FormattedCharSequence text;
      final long step;
      final String mode;
      final float speed;
      final float spread;
      final int first;
      final int second;

      GradientLine(FormattedCharSequence text, long step, String mode, float speed, float spread, int first, int second) {
         this.text = text;
         this.step = step;
         this.mode = mode;
         this.speed = speed;
         this.spread = spread;
         this.first = first;
         this.second = second;
      }

      boolean matches(long step, String mode, float speed, float spread, int first, int second) {
         return this.step == step && this.speed == speed && this.spread == spread
            && this.first == first && this.second == second && this.mode.equals(mode);
      }
   }

   public Chat() {
  // 默认开启；不需要时在 Display 分类里关掉即可完全恢复原版聊天栏。
      this.setEnabled(true);
   }

   @Override
   public void onEnable() {
      this.resetAnimation();
   }

   @Override
   public void onDisable() {
      this.resetAnimation();
   }

   private void resetAnimation() {
      this.visualScroll = -1.0F;
      this.maskLines = -1.0F;
      this.lastFrameMs = 0L;
      this.gradientCache.clear();
   }

  /** 供 ChatComponent 的鼠标命中计算使用：读取当前视觉滚动位置，不会推进动画。 */
   public float getVisualScroll(int scrollPos) {
      return this.visualScroll >= 0.0F ? this.visualScroll : (float)scrollPos;
   }

  /**
  * 聊天行的渐变入口（{@code ChatComponent$1.accept}，即原版聊天行的 LineConsumer）：
  * 按 {@code Gradient Scope Mode} 决定这一行要不要染。模块关掉、Gradient 关掉、任何异常都原样返回，
  * 保证聊天不会因为渐变而画不出来。
  */
   public static GuiMessage.Line decorateLine(GuiMessage.Line line) {
      if (line == null) {
         return null;
      }
      try {
         Chat module = Client.INSTANCE.getModuleManager() == null ? null
            : Client.INSTANCE.getModuleManager().getModule(Chat.class);
         if (module == null || !module.isEnabled() || !module.gradient.get() || !module.scopeAllows(line)) {
            return line;
         }
         FormattedCharSequence text = module.gradientSequence(line.content());
         return text == line.content() ? line : new GuiMessage.Line(line.parent(), text, line.endOfEntry());
      } catch (RuntimeException e) {
         Client.LOGGER.warn("[Chat] gradient text failed: {}", e.toString());
         return line;
      }
   }

  /**
  * 这一行在不在渐变范围里：默认只染客户端自己的消息（IRC、命令输出、客户端提示），
  * 服务器的普通聊天（玩家发言 / 系统公告）保持原版白字。
  */
   private boolean scopeAllows(GuiMessage.Line line) {
      String scope = this.gradientScope.getValue();
      if ("All".equals(scope)) {
         return true;
      }
      if ("IRC Only".equals(scope)) {
         return isIrcLine(line.content());
      }
      boolean client = line.parent().source() == GuiMessageSource.SYSTEM_CLIENT;
      return "Client".equals(scope) == client;
   }

  /** 不开范围过滤时给别处用的版本（{@code drawChat} 的旧路径）。 */
   public static FormattedCharSequence decorate(FormattedCharSequence line) {
      if (line == null) {
         return null;
      }
      try {
         Chat module = Client.INSTANCE.getModuleManager() == null ? null
            : Client.INSTANCE.getModuleManager().getModule(Chat.class);
         return module == null || !module.isEnabled() || !module.gradient.get() ? line : module.gradientSequence(line);
      } catch (RuntimeException e) {
         Client.LOGGER.warn("[Chat] gradient text failed: {}", e.toString());
         return line;
      }
   }

  /**
  * 逐字渐变：把一行拆成“每个字符一个颜色”的序列。粗体、斜体、下划线、悬浮事件、自定义字体都沿用原样式，
  * 只替换 RGB；透明度仍由原版聊天行传入的 alpha 决定，所以开着聊天栏滚动 / 淡出时渐变字一起淡。
  *
  * <p>默认是**静态**渐变：每一行从 {@code Gradient Color} 过渡到 {@code Gradient Color 2}，
  * 样式固定、不闪不流动；只有开了 {@code Gradient Flow} 才按时间滑动。
  * 取色只和字符在一行里的相对位置有关，所以短行也是完整的一条渐变，不会出现半截色带。
  */
   private FormattedCharSequence gradientSequence(FormattedCharSequence line) {
  // 默认静态：step 固定为 0，取色只和字符位置有关，缓存一次就长期有效；
  // 只有开了 Flow 才按时间片重新取色。
      final boolean flow = this.gradientFlow.get();
      long step = flow ? System.currentTimeMillis() / GRADIENT_STEP_MS : 0L;
      final String mode = this.gradientMode.getValue();
      final float speed = this.gradientSpeed.getValue();
      final float spread = this.gradientSpread.getValue();
      final boolean tag = "Tag".equals(mode);
      final int first = (tag ? this.tagFirst : this.gradientFirst).getValue().getRGB() & 0xFFFFFF;
      final int second = (tag ? this.tagSecond : this.gradientSecond).getValue().getRGB() & 0xFFFFFF;
      GradientLine cached = this.gradientCache.get(line);
      if (cached != null && cached.matches(step, mode, speed, spread, first, second)) {
         return cached.text;
      }

  // 同一行的所有字符共用同一个时间点，否则一行里会出现前后不一致的色相。
  // 时间必须先在整数域里取模再转 float：直接 (float)step 会丢精度，整行/整屏变成同一个色相。
      final float time = flow ? (float)(step % 2000L) * (GRADIENT_STEP_MS / 1000.0F) : 0.0F;
      final LineShape shape = LineShape.of(line);
  // 位置用自己数的字符序号：FormattedCharSequence 的 index 在每个子 Component 里会从 0 重新开始，
  // 拼接出来的行（前缀 + 正文）用它取色会在中间跳回起始色。每次遍历重新计数。
      FormattedCharSequence text = sink -> {
         int[] ordinal = {0};
         return line.accept((index, style, codepoint) -> {
            int at = ordinal[0]++;
            int rgb = tag
               ? this.tagRgb(style, at, shape, first, second)
               : this.gradientRgb(style, at, shape.length, mode, speed, spread, first, second, time);
            return sink.accept(index, style.withColor(rgb), codepoint);
         });
      };
  // 聊天记录会不停换行对象：缓存只留最近的一屏多一点，超出直接丢掉重建
      if (this.gradientCache.size() > 256) {
         this.gradientCache.clear();
      }
      this.gradientCache.put(line, new GradientLine(text, step, mode, speed, spread, first, second));
      return text;
   }

  /** 正文白字压到的颜色：略带冷调的灰白，比纯白柔和，和蓝紫标签同一色温。 */
   private static final int BODY_WHITE = 0xE6E9F2;
  /** 标签方括号：低调的蓝灰，让标签名字成为重点。 */
   private static final int TAG_BRACKET = 0x6E7490;

  /** 一行的字符数和行首标签的位置（"[" 在第 0 个字符、"]" 在 tagEnd）。 */
   private static final class LineShape {
      final int length;
  /** "]" 的字符序号；没有行首标签时为 -1（例如被换行折下来的第二行）。 */
      final int tagEnd;
  /** 标签原本是不是客户端品牌色（白/灰/紫/青/蓝）；IRC 的红色错误、黄色提醒标签保持原色。 */
      final boolean tagRecolor;

      private LineShape(int length, int tagEnd, boolean tagRecolor) {
         this.length = length;
         this.tagEnd = tagEnd;
         this.tagRecolor = tagRecolor;
      }

      static LineShape of(FormattedCharSequence line) {
         int[] count = {0};
         int[] tagEnd = {-1};
         boolean[] open = {false};
         int[] tagColor = {-1};
         line.accept((index, style, codepoint) -> {
            int at = count[0]++;
            if (at == 0) {
               open[0] = codepoint == '[';
            } else if (open[0] && tagEnd[0] < 0 && at <= 24) {
               if (codepoint == ']') {
                  tagEnd[0] = at;
               } else if (tagColor[0] < 0) {
                  tagColor[0] = style.getColor() == null ? 0xFFFFFF : style.getColor().getValue() & 0xFFFFFF;
               }
            }
            return true;
         });
         int end = open[0] && tagEnd[0] > 1 ? tagEnd[0] : -1;
         return new LineShape(count[0], end, end > 0 && isBrandColor(tagColor[0]));
      }
   }

  /** 客户端给标签用过的颜色：§d / §5 紫、§b / §3 青、§9 / §1 蓝，以及白和灰。 */
   private static boolean isBrandColor(int rgb) {
      return switch (rgb) {
         case 0xFF55FF, 0xAA00AA, 0x55FFFF, 0x00AAAA, 0x5555FF, 0x0000AA -> true;
         default -> !isSemantic(rgb);
      };
   }

  /** Tag 模式：标签名字蓝→紫渐变、方括号蓝灰，正文白字换成柔和灰白，其他颜色原样。 */
   private int tagRgb(net.minecraft.network.chat.Style style, int at, LineShape shape, int first, int second) {
      int raw = style.getColor() == null ? 0xFFFFFF : style.getColor().getValue() & 0xFFFFFF;
      if (shape.tagEnd > 0 && at <= shape.tagEnd) {
         if (!shape.tagRecolor) {
            return raw;
         }
         if (at == 0 || at == shape.tagEnd) {
            return TAG_BRACKET;
         }
         float t = shape.tagEnd <= 2 ? 0.0F : (float)(at - 1) / (float)(shape.tagEnd - 2);
         return mix(first, second, t);
      }
      return raw == 0xFFFFFF ? BODY_WHITE : raw;
   }

  /** 是不是客户端自己打的 IRC 行（{@code IRC.print} 会给每行加 {@code [IRC]} 前缀）。 */
   private static boolean isIrcLine(FormattedCharSequence line) {
      StringBuilder head = new StringBuilder(8);
      line.accept((index, style, codepoint) -> {
         head.appendCodePoint(codepoint);
         return head.length() < 8;
      });
      return head.toString().startsWith("[IRC]");
   }

   private int gradientRgb(
      net.minecraft.network.chat.Style style, int index, int length, String mode, float speed, float spread,
      int first, int second, float time
   ) {
  // 字符在这行里的相对位置 0..1；spread 决定一行里走几个渐变来回
      float pos = length <= 1 ? 0.0F : (float)index / (float)(length - 1);
      float phase = pos * spread + time * speed * 0.06F;
  // spread 恰好是整数且在行尾时 phase % 1 会归零，最后一个字跳回起始色：行尾钉在 1
      float ramp = time == 0.0F && phase >= spread - 1.0E-4F ? 1.0F : phase % 1.0F;
      if (ramp < 0.0F) {
         ramp += 1.0F;
      }
  // 沿线一个平滑的 0 → 1 → 0 往复；time 为 0（默认静态）时就是一条固定色带
      float wave = 0.5F - 0.5F * Mth.cos(ramp * (float)Math.PI * 2.0F);
      int raw = style.getColor() == null ? 0xFFFFFF : style.getColor().getValue() & 0xFFFFFF;
  // 有明确色相的颜色（红字、金名、绿色 "+"）当成信息，不覆盖；白 / 灰才渐变
      if (this.keepColors.get() && !"Shade".equals(mode) && isSemantic(raw)) {
         return raw;
      }
      return switch (mode) {
         case "Theme" -> {
  // 跟随 Interface 主色：暗主色 → 主色提亮，即使主题是单色也看得出层次
            int main = mainColor(first);
            yield mix(shade(main, 0.78F), mix(main, 0xFFFFFF, 0.42F), ramp);
         }
         case "Rainbow" -> Color.HSBtoRGB(ramp, 0.55F, 1.0F) & 0xFFFFFF;
         case "Shade" -> shade(mix(raw, first, 0.15F), 0.82F + 0.18F * wave);
         default -> mix(first, second, ramp);
      };
   }

  /** Interface 的主色，没有主色（模块未初始化）时用渐变起始色兜底。 */
   private static int mainColor(int fallback) {
      Interface theme = Client.INSTANCE.getModuleManager() == null ? null
         : Client.INSTANCE.getModuleManager().getModule(Interface.class);
      return theme == null ? fallback : theme.getMainColor().getRGB() & 0xFFFFFF;
   }

  /** 这个颜色是不是“有含义”的：饱和度够高、又不是近黑，例如 §c 红字、§6 金名、IRC 的绿/红符号。 */
   private static boolean isSemantic(int rgb) {
      float[] hsb = Color.RGBtoHSB(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, null);
      return hsb[1] > 0.22F && hsb[2] > 0.25F;
   }

   private static int shade(int rgb, float level) {
      float f = Mth.clamp(level, 0.0F, 1.0F);
      int r = (int)((rgb >> 16 & 0xFF) * f);
      int g = (int)((rgb >> 8 & 0xFF) * f);
      int b = (int)((rgb & 0xFF) * f);
      return r << 16 | g << 8 | b;
   }

   private static int mix(int from, int to, float t) {
      float f = Mth.clamp(t, 0.0F, 1.0F);
      float g = 1.0F - f;
      int r = (int)((from >> 16 & 0xFF) * g + (to >> 16 & 0xFF) * f);
      int gr = (int)((from >> 8 & 0xFF) * g + (to >> 8 & 0xFF) * f);
      int b = (int)((from & 0xFF) * g + (to & 0xFF) * f);
      return r << 16 | gr << 8 | b;
   }

  /**
  * 聊天栏的完整绘制。ChatComponent 已经在外面检查过聊天可见性。
  */
   public void drawChat(ChatComponent gui, int updateCounter, boolean open) {
      try {
         this.drawChatInternal(gui, updateCounter, open);
      } catch (Exception exception) {
         Client.LOGGER.error("Chat animation render failed, disabling Chat module.", exception);
         this.setEnabled(false);
      }
   }

   private void drawChatInternal(ChatComponent gui, int updateCounter, boolean open) {
      long now = System.currentTimeMillis();
      float deltaTicks = this.lastFrameMs == 0L
         ? 1.0F
         : Mth.clamp((float)(now - this.lastFrameMs) / 50.0F, 0.05F, 5.0F);
      this.lastFrameMs = now;

      List<GuiMessage.Line> lines = gui.trimmedMessages;
      if (this.background.getIndex() < 0) {
  // 旧配置里可能是 Gradient；当前模式只有 Default / Fade / None，回退到原版黑底。
         this.background.setValue("Default");
      }

      if (lines.isEmpty()) {
         this.visualScroll = 0.0F;
         this.maskLines = 0.0F;
         return;
      }

      int lineCount = Math.max(1, gui.getLinesPerPage());
      float chatScale = Math.max(0.1F, (float)gui.getScale());
      int width = Mth.ceil((float)gui.getWidth() / chatScale);
      float opacity = this.mc.options.chatOpacity().get().floatValue() * 0.9F + 0.1F;
      float scrollSmoothness = this.smoothness.getValue() / 100.0F;
      float openingSmoothness = this.openingSmoothness.getValue() / 100.0F;

  // 滚动缓动：和 Smooth-Scrolling 一样用 pow(percent, deltaTicks)，按 tick 而不是帧计算。
      int maxScroll = Math.max(0, lines.size() - lineCount);
      int targetScroll = Mth.clamp(gui.chatScrollbarPos, 0, maxScroll);
      if (this.visualScroll < 0.0F || scrollSmoothness <= 0.001F) {
         this.visualScroll = (float)targetScroll;
      } else {
         this.visualScroll = (float)targetScroll
            + (this.visualScroll - (float)targetScroll) * (float)Math.pow(scrollSmoothness, (double)deltaTicks);
         if (Math.abs(this.visualScroll - (float)targetScroll) * (float)LINE_HEIGHT < 0.1F) {
            this.visualScroll = (float)targetScroll;
         }
      }

      this.visualScroll = Mth.clamp(this.visualScroll, 0.0F, (float)maxScroll);

  // 遮罩目标高度：
  // 打开时显示所有能放下的行；关闭时只保留仍在 200 tick 内的消息，旧消息从顶部裁掉。
      int targetMask;
      if (open) {
         targetMask = Math.min(lines.size(), lineCount);
      } else {
         int recent = 0;
         int limit = Math.min(lines.size(), lineCount);

         for (int index = 0; index < limit; index++) {
            if (updateCounter - lines.get(index).addedTime() < FADE_TICKS) {
               recent++;
            }
         }

         targetMask = recent;
      }

      if (this.maskLines < 0.0F || openingSmoothness <= 0.001F) {
         this.maskLines = (float)targetMask;
      } else {
         this.maskLines = (float)targetMask
            + (this.maskLines - (float)targetMask) * (float)Math.pow(openingSmoothness, (double)deltaTicks);
         if (Math.abs(this.maskLines - (float)targetMask) * (float)LINE_HEIGHT < 0.1F) {
            this.maskLines = (float)targetMask;
         }
      }

      this.maskLines = Mth.clamp(this.maskLines, 0.0F, (float)lines.size());
      if (this.maskLines <= 0.001F) {
         return;
      }

      int baseIndex = Mth.floor(this.visualScroll);
      float fraction = this.visualScroll - (float)baseIndex;
  // 关闭时 lineCount 会立刻缩回未聚焦高度，但遮罩还在从 20 行收缩到 5 行；
  // 必须按 maskLines 多画上面的行，否则关闭瞬间历史行会直接消失。
      int rows = Math.max(lineCount, Mth.ceil(this.maskLines));
      if (fraction > 0.002F) {
         rows++;
      }

      rows = Math.min(rows, lines.size() - baseIndex);
      int alpha = (int)(255.0F * opacity);
      int backgroundAlpha = (alpha / 2) << 24;
      int textColor = 16777215 | (alpha << 24);
      boolean scissored = false;
      GlStateManager.pushMatrix();

      try {
  // EdMoonlight: 1.8 在 GuiIngame 里已经平移到 (0, height - 48)；1.21 这里是屏幕坐标
         GlStateManager.translate(2.0F, (float)(new ScaledResolution(this.mc).getScaledHeight() - CHAT_SCREEN_OFFSET), 0.0F);
         GlStateManager.scale(chatScale, chatScale, 1.0F);

  // 遮罩高度是浮点：顶层不足一行的部分会被 scissor 平滑裁掉，文字和黑底一起裁。
         ScaledResolution resolution = new ScaledResolution(this.mc);
         int maskHeight = Math.max(1, Math.round(this.maskLines * (float)LINE_HEIGHT * chatScale));
         int chatBottom = resolution.getScaledHeight() - CHAT_SCREEN_OFFSET;
         RenderUtil.startGlScissor(0, chatBottom - maskHeight, resolution.getScaledWidth(), maskHeight);
         scissored = true;

         for (int row = 0; row < rows; row++) {
            int index = baseIndex + row;
            if (index < 0 || index >= lines.size()) {
               continue;
            }

            GuiMessage.Line line = lines.get(index);
            float y = (float)(-row * LINE_HEIGHT) + fraction * (float)LINE_HEIGHT;
            if (!this.background.is("None")) {
               Gui.drawRect(0.0F, y - (float)LINE_HEIGHT, (float)(width + 4), y, backgroundAlpha);
            }

  // EdMoonlight: 1.21 行内容是 FormattedCharSequence，直接交给原版字体保留颜色和样式；
  // 开了 Gradient 就换成逐字取色的版本，粗体/斜体/下划线原样保留
            FormattedCharSequence content = decorate(line.content());
            net.minecraft.client.gui.GuiGraphicsExtractor g = wtf.moonlight.util.render.engine.RenderContext.graphics();
            g.pose().pushMatrix();
            g.pose().translate(0.0F, y - 8.0F);
            g.text(this.mc.font, content, 0, 0, textColor, this.textShadow.get());
            g.pose().popMatrix();
         }

         RenderUtil.stopGlScissor();
         scissored = false;

  // 平滑滚动条，位置使用 visualScroll；颜色保持原版灰/深灰，不加主题色。
  // 只在遮罩完全展开后显示，避免聊天栏展开到一半时出现一根满高度的滚动条。
         if (open && lines.size() > lineCount && this.maskLines >= (float)lineCount - 0.05F) {
            float track = (float)lineCount * (float)LINE_HEIGHT;
            float thumb = Math.max(8.0F, track * (float)lineCount / (float)lines.size());
            float range = (float)Math.max(1, lines.size() - lineCount);
            float position = Mth.clamp(this.visualScroll / range, 0.0F, 1.0F);
            float top = -thumb - position * (track - thumb);
            int scrollAlpha = position > 0.0F ? 170 : 96;
            Gui.drawRect(-3.0F, top, -1.0F, top + thumb, (scrollAlpha << 24) | (position > 0.0F ? 13382451 : 3355562));
            Gui.drawRect(-1.0F, top, 0.0F, top + thumb, (scrollAlpha << 24) | 13421772);
         }
      } finally {
         if (scissored) {
            RenderUtil.stopGlScissor();
         }

         GlStateManager.popMatrix();
      }
   }
}
