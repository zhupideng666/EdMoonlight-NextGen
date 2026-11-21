// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import net.minecraft.client.Minecraft;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;

import java.awt.Color;
import java.io.IOException;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
// EdMoonlight-PORT: 1.8 import org.lwjgl.opengl.GL20
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.gui.SplashScreen;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.main.alt.GuiAccountManager;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 主菜单：夜空里的一轮月亮。菜单项排在月亮右侧的一段轨道上，
 * 月亮是一个真正被照亮的球体——悬停哪一项，光就从哪一项的方向照过来，月相随之变化；
 * 没有悬停时停在 logo 的月牙相位（光从左下来）。启动画面播完不切画面：这里接着它的最后一帧，
 * 月亮从横排标志里飞到这里，客户端名落到页脚，轨道细线扫开、菜单项依次亮起（SplashScreen.intro）。
 * 选 Exit 时光转到月亮背面，只剩一线残月。
 * 背景是着色器画的夜空（深蓝渐变、淡银河、三层冷暖不一的星星缓慢闪烁和漂移），偶尔划过一颗流星；
 * 月亮带月面（月海、环形山、临边昏暗，随天平动轻摆），周围的月晕和星星的明暗跟着亮面大小变化。
 * 着色器在 assets/minecraft/moonlight/shader/menu_*.frag。不用背景视频、粒子、模糊面板或按钮框。
 */
public class MainMenu extends LegacyScreen {
   private static final String[] LABELS = {"Singleplayer", "Multiplayer", "Alt Manager", "Settings", "Exit"};
   private static final float LABEL_SIZE = 17.0F;
   /** 菜单项在轨道上的角度范围（度，0 = 正右，正值向下） */
   private static final float ARC_SPAN = 84.0F;
   /** 静止相位：光从左下来（与 logo 月牙同向）；球体在 ~100° 时交界线几乎是直线，取 120° 才读得出月牙 */
   public static final float REST_DIR = 147.0F;
   public static final float REST_PHASE = 120.0F;
   /** 悬停相位：盈凸月；Exit 是残月 */
   private static final float HOVER_PHASE = 48.0F;
   private static final float EXIT_PHASE = 152.0F;
   private final float[] hover = new float[LABELS.length];
   /**
    * 当前光照（方位 / 相位，度），每帧向目标插值。按角度而不是按向量插值：菜单项在 [-42°, 42°]，静止方位是 147°，
    * 所以回正时方位只会增大——不管从哪一项回来，亮面都是顺时针从月亮下方转回左下，和从子界面回来的转场同向。
    */
   private float lightDir = REST_DIR;
   private float lightPhase = REST_PHASE;
   private long lastFrame;
   /** 键盘选中项；鼠标一动就交还给鼠标 */
   private int keySelected = -1;
   private int lastMouseX = Integer.MIN_VALUE;
   private int lastMouseY = Integer.MIN_VALUE;
   private int hovered = -1;
   // 本帧布局，点击时复用
   private final float[] itemX = new float[LABELS.length];
   private final float[] itemY = new float[LABELS.length];
   private final float[] itemW = new float[LABELS.length];
   private float itemH;
   /** 每一项文字出现的程度（展开期间 < 1，未出现的项不响应悬停和点击）；dotReveal 为它的点 */
   private final float[] reveal = new float[LABELS.length];
   private final float[] dotReveal = new float[LABELS.length];
   /** 本帧的展开进度（画轨道细线用） */
   private float unfold = 1.0F;
   /** 回到主菜单时，月亮飞到这个进度（已缓动）后菜单项才开始扫开：此时月亮已离开轨道所在的区域 */
   private static final float RETURN_GATE = 0.55F;
   private static final long RETURN_SWEEP_NS = 600_000_000L;
   /** 回程扫开的开始时间：-1 = 不在回程里，0 = 等月亮到位，其余为开始扫开的时刻 */
   private long returnSweepStart = -1L;

   @Override
   public void initGui() {
      this.lastFrame = 0L;
      // 空闲时预加载单人 / 多人界面的字形、世界列表、服务器列表与图标（点进去时不再集中做、卡一下）
      MenuPrewarm.begin();
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      // 单人进入世界时，内置服务器启动期间主菜单会临时当几帧当前界面：只画停住的夜空，不画菜单项，不然菜单项会闪一下
      MenuSky.syncView();
      if (MenuSky.joining()) {
         JoinView.draw(this.width, this.height);
         return;
      }

      long now = System.nanoTime();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1.0E9F);
      this.lastFrame = now;
      MenuPrewarm.tick();
      if (mouseX != this.lastMouseX || mouseY != this.lastMouseY) {
         this.lastMouseX = mouseX;
         this.lastMouseY = mouseY;
         this.keySelected = -1;
      }

      FontRenderer font = Fonts.interMedium.get(LABEL_SIZE);
      float radius = Math.max(36.0F, Math.min(64.0F, this.height * 0.19F));
      float orbit = radius + 34.0F;
      float labelGap = 12.0F;
      float maxLabel = 0.0F;
      for (String label : LABELS) {
         maxLabel = Math.max(maxLabel, font.getStringWidth(label));
      }

      // 整个构图（月亮左缘到最宽标签右缘）水平居中
      float rightExtent = orbit + labelGap + maxLabel;
      float cx = this.width / 2.0F - (rightExtent - radius) / 2.0F;
      float cy = this.height / 2.0F;
      this.itemH = Math.max(18.0F, orbit * (float)Math.toRadians(ARC_SPAN / (LABELS.length - 1)));
      // 启动衔接：中间那颗点先扩大，再沿轨道向两端连出线和点，最后出现文字（MenuStyle.unfold*）。进度是线性的，各段自己缓动
      float sweep = clamp01((SplashScreen.intro() - 0.25F) / 0.75F);
      // 从子界面回来：月亮飞回来的路上菜单项先不出现（否则月亮会从它们中间穿过去），
      // 月亮基本到位后再同样展开一次
      MenuSky.syncView();
      float back0 = MenuSky.returnProgress();
      if (back0 < 0.5F) {
         this.returnSweepStart = 0L;
      }

      if (this.returnSweepStart == 0L && back0 >= RETURN_GATE) {
         // 月亮飞过一半、并且已经离开菜单项（点到文字末尾）所在的区域，就开始展开，不必等它完全落定
         float[] x0 = new float[LABELS.length];
         float[] y0 = new float[LABELS.length];
         float[] x1 = new float[LABELS.length];
         for (int i = 0; i < LABELS.length; i++) {
            double a = Math.toRadians(angle(i));
            x0[i] = cx + (float)Math.cos(a) * orbit - 4.0F;
            y0[i] = cy + (float)Math.sin(a) * orbit;
            x1[i] = x0[i] + 4.0F + labelGap + font.getStringWidth(LABELS[i]) + 6.0F;
         }

         if (MenuSky.moonClearOf(x0, y0, x1, LABELS.length, this.width, this.height, 10.0F)) {
            this.returnSweepStart = now;
         }
      }

      if (this.returnSweepStart >= 0L) {
         float back = this.returnSweepStart == 0L ? 0.0F : clamp01((now - this.returnSweepStart) / (float)RETURN_SWEEP_NS);
         sweep = Math.min(sweep, back);
      }
      int mouseHover = -1;
      float front = MenuStyle.unfoldFront(sweep);
      this.unfold = sweep;
      for (int i = 0; i < LABELS.length; i++) {
         // 中间那一项（angle = 0）是展开的起点；dotReveal 存的是点的大小倍数
         float dist = Math.abs(angle(i)) / (ARC_SPAN / 2.0F + 10.0F);
         this.dotReveal[i] = i == LABELS.length / 2 ? MenuStyle.unfoldCenterScale(sweep) : MenuStyle.unfoldPop(MenuStyle.unfoldReach(front, dist));
         this.reveal[i] = MenuStyle.unfoldLabel(sweep);
         double a = Math.toRadians(angle(i));
         float dx = cx + (float)Math.cos(a) * orbit;
         float dy = cy + (float)Math.sin(a) * orbit;
         this.itemX[i] = dx;
         this.itemY[i] = dy;
         this.itemW[i] = labelGap + font.getStringWidth(LABELS[i]) + 6.0F;
         if (this.reveal[i] > 0.6F && mouseX >= dx - 8.0F && mouseX <= dx + this.itemW[i] && mouseY >= dy - this.itemH / 2.0F && mouseY < dy + this.itemH / 2.0F) {
            mouseHover = i;
         }
      }

      this.hovered = this.keySelected >= 0 ? this.keySelected : mouseHover;
      // 光转向悬停项；指数逼近，帧率无关
      float targetDir = this.hovered >= 0 ? angle(this.hovered) : REST_DIR;
      float targetPhase = this.hovered >= 0 ? phaseOf(this.hovered) : REST_PHASE;
      float k = dt == 0.0F ? 1.0F : 1.0F - (float)Math.exp(-7.0F * dt);
      this.lightDir += (targetDir - this.lightDir) * k;
      this.lightPhase += (targetPhase - this.lightPhase) * k;

      float hk = 1.0F - (float)Math.exp(-14.0F * dt);
      for (int i = 0; i < LABELS.length; i++) {
         float goal = i == this.hovered ? 1.0F : 0.0F;
         this.hover[i] += (goal - this.hover[i]) * (dt == 0.0F ? 1.0F : hk);
      }

      Color accent = new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(0) | 0xFF000000, true);
      // 月亮和星空由 MenuSky 统一画：从子界面回来时镜头从那个机位飞回这里
      MenuSky.setMainPose(this.width, this.height, cx, cy, radius, this.lightDir, this.lightPhase);
      MenuSky.drawScene(this.width, this.height);
      drawOrbit(cx, cy, orbit, this.unfold);
      for (int i = 0; i < LABELS.length; i++) {
         float h = this.hover[i];
         float show = this.reveal[i];
         float dot = this.dotReveal[i];
         if (dot <= 0.0F) {
            continue;
         }

         // 轨道上的点：悬停时变大并染成主题色，同样用球体着色器画（自带抗锯齿）；展开时按 dotReveal 缩放
         Color dotColor = mix(new Color(150, 150, 160), accent, h);
         MenuSky.drawMoon(
            this.itemX[i], this.itemY[i], (1.6F + 1.4F * h) * dot, new float[]{0.0F, 0.0F, 1.0F}, 1.0F, dotColor, (0.55F + 0.45F * h) * Math.min(1.0F, dot), false, null
         );
         float a = (0.68F + 0.32F * h) * show;
         // 字体渲染器把 alpha=0 当不透明，太淡（不到 1%）时不画；
         // 关掉 alpha 测试（默认丢弃 < 10% 的像素），淡入从 0 开始，不会从 10% 跳出来
         if (a >= 0.01F) {
            // 文字从点的位置向外滑出来
            float tx = this.itemX[i] + labelGap + 3.0F * h - 10.0F * (1.0F - ease(show));
            float ty = this.itemY[i] + SplashScreen.textOffset(LABEL_SIZE);
            GlStateManager.disableAlpha();
            font.drawString(LABELS[i], tx, ty, withAlpha(Color.WHITE, a).getRGB());
            GlStateManager.enableAlpha();
         }
      }

      drawFooter();
      super.drawScreen(mouseX, mouseY, partialTicks);
   }

   private static float angle(int i) {
      return -ARC_SPAN / 2.0F + ARC_SPAN * i / (LABELS.length - 1);
   }

   private static float phaseOf(int i) {
      return i == LABELS.length - 1 ? EXIT_PHASE : HOVER_PHASE;
   }

   /** 月亮后面一段很淡的轨道细线，比菜单项两端略长；展开期间从中间那颗点向两端延伸出来。 */
   private void drawOrbit(float cx, float cy, float orbit, float sweep) {
      float grow = MenuStyle.unfoldFront(sweep);
      if (grow <= 0.0F) {
         return;
      }

      float full = (float)Math.toRadians(ARC_SPAN / 2.0F + 10.0F);
      MenuStyle.drawOrbitArc(cx, cy, orbit, -full, full, -full * grow, full * grow, 1.0F);
   }

   private void drawFooter() {
      drawFooter(this.width, this.height, true);
   }

   /** 页脚：左下角客户端名（启动衔接时由启动画面的名字落下来），右下角用户名。启动下载界面也画它（不画用户名）。 */
   public static void drawFooter(float width, float height, boolean showUser) {
      // 启动衔接：启动画面的客户端名缩小落到这里，最后和页脚文字交叉淡化
      float show = SplashScreen.drawHandoffName(width, height, height - 14.0F);
      float userShow = ease(clamp01((SplashScreen.intro() - 0.6F) / 0.4F));
      FontRenderer font = Fonts.interSemiBold.get(14.0F);
      String name = clientName();
      int split = splitPoint(name);
      Color accent = new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(0) | 0xFF000000, true);
      float y = height - 14.0F + SplashScreen.textOffset(14.0F);
      // 字体渲染器把 alpha=0 当不透明，太淡时不画
      if (0.45F * show >= 0.05F) {
         font.drawString(name.substring(0, split), 12.0F, y, withAlpha(accent, 0.7F * show).getRGB());
         font.drawString(name.substring(split), 12.0F + font.getStringWidth(name.substring(0, split)), y, withAlpha(Color.WHITE, 0.45F * show).getRGB());
      }

      if (showUser && 0.3F * userShow >= 0.05F) {
         FontRenderer small = Fonts.interMedium.get(14.0F);
         String user = Minecraft.getInstance().getUser().getName();
         small.drawString(user, width - 12.0F - small.getStringWidth(user), y, withAlpha(Color.WHITE, 0.3F * userShow).getRGB());
      }
   }

   private void activate(int i) {
      // 月亮此刻朝着这个按钮亮（悬停光照可能还在转动途中，直接取目标方向），进入界面后保持
      MenuSky.setSun(angle(i), phaseOf(i));
      Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
      switch (i) {
         case 0 -> Minecraft.getInstance().gui.setScreen(new SelectWorldScreen(this));
         case 1 -> Minecraft.getInstance().gui.setScreen(new JoinMultiplayerScreen(this));
         case 2 -> Minecraft.getInstance().gui.setScreen(new GuiAccountManager(this));
         case 3 -> Minecraft.getInstance().gui.setScreen(new OptionsScreen(this, Minecraft.getInstance().options, false));
         case 4 -> Minecraft.getInstance().stop();
      }
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) throws IOException {
      // 上下键沿轨道移动选中项，回车确认
      if (keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_DOWN) {
         int from = this.hovered >= 0 ? this.hovered : (keyCode == Keyboard.KEY_UP ? LABELS.length : -1);
         this.keySelected = Math.floorMod(from + (keyCode == Keyboard.KEY_UP ? -1 : 1), LABELS.length);
      } else if ((keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) && this.hovered >= 0 && this.reveal[this.hovered] > 0.6F) {
         this.activate(this.hovered);
      } else {
         super.keyTyped(typedChar, keyCode);
      }
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
      if (mouseButton == 0) {
         for (int i = 0; i < LABELS.length; i++) {
            if (this.reveal[i] > 0.6F
               && mouseX >= this.itemX[i] - 8.0F
               && mouseX <= this.itemX[i] + this.itemW[i]
               && mouseY >= this.itemY[i] - this.itemH / 2.0F
               && mouseY < this.itemY[i] + this.itemH / 2.0F) {
               this.activate(i);
               return;
            }
         }
      }

      super.mouseClicked(mouseX, mouseY, mouseButton);
   }

   private static String clientName() {
      String text = Client.INSTANCE.getModuleManager().getModule(Interface.class).clientName.getValue();
      return text == null || text.isEmpty() ? Client.INSTANCE.getClientName() : text;
   }

   private static Color mix(Color a, Color b, float t) {
      return new Color(
         (int)(a.getRed() + (b.getRed() - a.getRed()) * t), (int)(a.getGreen() + (b.getGreen() - a.getGreen()) * t), (int)(a.getBlue() + (b.getBlue() - a.getBlue()) * t)
      );
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private static float ease(float t) {
      float u = 1.0F - t;
      return 1.0F - u * u * u;
   }

   private static Color withAlpha(Color c, float a) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int)(255.0F * Math.max(0.0F, Math.min(1.0F, a))));
   }

   /** 上色部分的长度：驼峰名在第二个大写字母处断开（EdMoonlight → Ed|Moonlight），否则沿用前 4 个字符。 */
   public static int splitPoint(String text) {
      for (int i = 1; i < text.length(); i++) {
         if (Character.isUpperCase(text.charAt(i))) {
            return i;
         }
      }

      return Math.min(4, text.length());
   }

   public static void renderColoredText(FontRenderer font, String text, float x, float y, int textColor, int defaultColor) {
      if (text != null && !text.isEmpty()) {
         int splitPoint = splitPoint(text);
         String colorPart = text.substring(0, splitPoint);
         String whitePart = text.substring(splitPoint);
         font.drawStringWithShadow(colorPart, x, y, textColor);
         font.drawStringWithShadow(whitePart, x + font.getStringWidth(colorPart), y, defaultColor);
      }
   }
}
