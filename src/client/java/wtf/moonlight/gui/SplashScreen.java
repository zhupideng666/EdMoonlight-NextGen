// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui;

import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.GlStateManager;
// EdMoonlight-PORT: 1.8 import net.minecraft.client.shader.Framebuffer
import wtf.moonlight.util.render.legacy.GL11;
// EdMoonlight-PORT: 1.8 import org.lwjglx.opengl.Display
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.main.MainMenu;
import wtf.moonlight.gui.main.MenuSky;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 启动画面：主菜单那片夜空里的第一个镜头。窗口一出现就是夜空的底色（{@link #fillWindow}），
 * 星空从底色里浮现；镜头贴着一轮新月（只有地照）缓缓拉远，月亮转过一个完整的月相周期
 * （新月 → 盈 → 满月 → 亏），最后停在主菜单静止时的月牙相位上；月亮向左让位，客户端名从月亮背后滑出。
 * 之后不切画面：主菜单直接接着这一帧，月亮飞到主菜单的位置，客户端名缩小落到页脚，
 * 菜单项沿轨道依次亮起（{@link #intro}、{@link #drawHandoffName}）。
 * 月亮、星空、云都是 MenuSky 画的，与所有世界外界面是同一个场景。
 * <pre>
 *    0 ─  900  遮罩褪去：星空和地照里的暗月浮现
 *    0 ─ 2700  镜头拉远（月亮半径对数插值），星空带一点视差
 *  200 ─ 1300  盈：亮面从右上长到满月
 * 1300 ─ 1550  满月
 * 1550 ─ 2700  亏：交界线继续扫过，停在主菜单的静止相位
 * 2700 ─ 3400  月亮左移，客户端名从月亮右缘后滑出
 * 3400 ─ 3900  停顿；之后由主菜单接着播放 1400ms 的衔接
 * </pre>
 * 进度是装饰性的：调用前客户端已经初始化完毕。
 */
public class SplashScreen implements InstanceAccess {
   private static final long TOTAL_MS = 3900L;
   /** 启动画面 → 主菜单的衔接时长 */
   public static final long HANDOFF_MS = 1400L;
   /** 横排标志里月亮的半径（GUI 像素）和月亮与文字的间距 */
   private static final float LOCK_R = 25.0F;
   private static final float START_ZOOM = 6.0F;
   private static final float GAP = 11.0F;
   private static final float NAME_SIZE = 26.0F;
   /** 页脚客户端名（与 MainMenu.drawFooter 一致） */
   private static final float FOOTER_SIZE = 14.0F;
   private static final float FOOTER_X = 12.0F;
   /** 镜头拉远时星空的视差平移（GUI 像素），拉远结束归零 */
   private static final float PAN_X = -90.0F;
   private static final float PAN_Y = 50.0F;
   /** 衔接：启动画面最后一帧客户端名的位置（屏幕比例，cap 中线），开始时间在主菜单第一次绘制时才确定 */
   private static boolean handoffPending;
   private static long handoffStart;
   private static float nameX;
   private static float nameY;

   /**
    * 1.8 painted the night-sky base colour straight into the window before resources loaded.
    * EdMoonlight 1.21: the loading overlay draws during the reload instead; nothing to do here.
    */
   public static void fillWindow() {
   }

   /**
    * 1.8 ran its own render loop inside startGame. 1.21 has no such point, so the splash plays as an
    * {@link net.minecraft.client.gui.screens.Overlay} over the title screen once the first resource load finished.
    */
   public static void drawScreen() {
      // 先把菜单用到的字体都生成好（第一次要两三百毫秒），免得卡在之后的动画中间
      wtf.moonlight.gui.main.MenuStyle.preload();
      mc.gui.setOverlay(new Overlay());
   }

   private static final class Overlay extends net.minecraft.client.gui.screens.Overlay {
      private long start;

      @Override
      public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
         if (this.start == 0L) {
            this.start = System.currentTimeMillis();
         }

         long elapsed = Math.min(TOTAL_MS, System.currentTimeMillis() - this.start);
         // 每帧重新取分辨率：播放期间改窗口大小也不会错位
         ScaledResolution sr = new ScaledResolution(mc);
         net.minecraft.client.gui.GuiGraphicsExtractor previous = wtf.moonlight.util.render.engine.RenderContext.push(graphics);
         try {
            wtf.moonlight.util.render.engine.Draw2D.resetFrame();
            drawFrame(sr.getScaledWidth(), sr.getScaledHeight(), elapsed, sr.getScaleFactor());
         } finally {
            wtf.moonlight.util.render.engine.RenderContext.pop(previous);
         }

         if (elapsed >= TOTAL_MS) {
            mc.gui.setOverlay(null);
            handoffPending = true;
            handoffStart = 0L;
         }
      }

      /** 和 1.8 一样，播放期间不响应输入 */
      @Override
      public boolean isPausing() {
         return true;
      }
   }

   private static void drawFrame(float width, float height, long t, int scaleFactor) {
      FontRenderer font = Fonts.interSemiBold.get(NAME_SIZE);
      String name = clientName();
      float nameWidth = font.getStringWidth(name);
      // 横排标志整体居中；月亮从屏幕正中滑到标志左侧
      float lock = sineInOut(clamp01((t - 2700L) / 700.0F));
      float cx = width / 2.0F - (nameWidth + GAP) / 2.0F * lock;
      float cy = height / 2.0F;
      // 镜头拉远：半径按对数插值，近处时月亮比屏幕还大，暗面的地照铺满画面
      float pull = sineInOut(clamp01(t / 2700.0F));
      float radius = LOCK_R * (float)Math.exp(Math.log(START_ZOOM) * (1.0F - pull));
      float phase = phase(t);
      float panX = PAN_X * (1.0F - pull);
      float panY = PAN_Y * (1.0F - pull);
      float reveal = ease(clamp01(t / 900.0F));
      MenuSky.drawSplash(width, height, cx, cy, radius, MainMenu.REST_DIR, phase, panX, panY, reveal);
      // 客户端名从月亮右缘的一条竖线后滑出：裁剪区左边界跟着月亮走
      float edge = cx + LOCK_R + GAP;
      drawName(font, name, edge, cy, -nameWidth * (1.0F - lock), lock, width, height, scaleFactor);
      if (t >= TOTAL_MS) {
         nameX = edge / width;
         nameY = cy / height;
         MenuSky.handoff(width, height, cx, cy, radius, MainMenu.REST_DIR, phase, panX, panY, HANDOFF_MS * 1_000_000L);
      }
   }

   /**
    * 月相角（度）：沿主菜单静止时的光照方位，-180 = 新月，0 = 满月，正值为亏；
    * 盈和亏的交界线朝同一方向扫过，最后停在主菜单的静止相位上，衔接时月亮不用再转。
    */
   private static float phase(long t) {
      if (t < 1300L) {
         return -180.0F + 180.0F * sineInOut(clamp01((t - 200L) / 1100.0F));
      } else if (t < 1550L) {
         return 0.0F;
      }

      return MainMenu.REST_PHASE * ease(clamp01((t - 1550L) / 1150.0F));
   }

   /**
    * 衔接进度（0 → 1）：启动画面播完后主菜单第一次绘制时开始计时；没有启动画面（或已播完）时为 1。
    * 主菜单用它让菜单项沿轨道依次亮起。
    */
   public static float intro() {
      if (!handoffPending) {
         return 1.0F;
      }

      long now = System.currentTimeMillis();
      if (handoffStart == 0L) {
         handoffStart = now;
      }

      float p = clamp01((now - handoffStart) / (float)HANDOFF_MS);
      if (p >= 1.0F) {
         handoffPending = false;
      }

      return p;
   }

   /**
    * 衔接期间由主菜单的页脚调用：启动画面里的客户端名从原位置缩小、落到页脚。
    * 返回页脚文字本身的不透明度系数——最后一小段两者交叉淡化，不同字号的字形不会跳。
    */
   public static float drawHandoffName(float width, float height, float footerY) {
      float p = intro();
      if (p >= 1.0F) {
         return 1.0F;
      }

      float e = easeInOut(p);
      float fx = nameX * width + (FOOTER_X - nameX * width) * e;
      float fy = nameY * height + (footerY - nameY * height) * e;
      float size = NAME_SIZE + (FOOTER_SIZE - NAME_SIZE) * e;
      float cross = clamp01((p - 0.82F) / 0.18F);
      // 页脚静止时客户端名是 0.7 / 0.45 的不透明度，飞行途中从 1 逐渐降到这个值
      float accentA = 1.0F + (0.7F - 1.0F) * e;
      float whiteA = 1.0F + (0.45F - 1.0F) * e;
      float alpha = 1.0F - cross;
      if (alpha * whiteA >= 0.05F) {
         FontRenderer font = Fonts.interSemiBold.get(NAME_SIZE);
         String name = clientName();
         int split = MainMenu.splitPoint(name);
         String head = name.substring(0, split);
         Color accent = accent();
         // 用大字号缩放绘制：每帧换字号会不停生成新的字体缓存
         float s = size / NAME_SIZE;
         GlStateManager.pushMatrix();
         GlStateManager.translate(fx, fy, 0.0F);
         GlStateManager.scale(s, s, 1.0F);
         float y = textOffset(NAME_SIZE);
         font.drawString(head, 0.0F, y, withAlpha(accent, accentA * alpha).getRGB());
         font.drawString(name.substring(split), font.getStringWidth(head), y, withAlpha(Color.WHITE, whiteA * alpha).getRGB());
         GlStateManager.popMatrix();
      }

      return cross;
   }

   private static String clientName() {
      Interface ui = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      String text = ui.clientName.getValue();
      return text == null || text.isEmpty() ? Client.INSTANCE.getClientName() : text;
   }

   private static Color accent() {
      return new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(0) | 0xFF000000, true);
   }

   /**
    * 客户端名：以 edge 为左边界裁剪，文字从这条线后面平移出来（slide 为相对 edge 的 x 偏移，≤0）。
    * 配色与主菜单一致（Ed 主题色，其余白色），cap 高度在 cy 上垂直居中。
    */
   private static void drawName(FontRenderer font, String text, float edge, float cy, float slide, float alpha, float width, float height, int scaleFactor) {
      // 字体渲染器把 alpha=0 当不透明，太淡时不画
      if (alpha < 0.05F) {
         return;
      }

      int split = MainMenu.splitPoint(text);
      String head = text.substring(0, split);
      String tail = text.substring(split);
      float x = edge + slide;
      float y = cy + textOffset(NAME_SIZE);
      // 裁剪坐标是帧缓冲像素，原点在左下
      int clipX = Math.max(0, (int)Math.floor(edge * scaleFactor));
      GL11.glEnable(GL11.GL_SCISSOR_TEST);
      GL11.glScissor(clipX, 0, Math.max(0, (int)Math.ceil(width * scaleFactor) - clipX), (int)Math.ceil(height * scaleFactor));
      font.drawString(head, x, y, withAlpha(accent(), alpha).getRGB());
      font.drawString(tail, x + font.getStringWidth(head), y, withAlpha(Color.WHITE, alpha).getRGB());
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
   }

   private static Color withAlpha(Color c, float a) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int)(255.0F * clamp01(a)));
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private static float ease(float t) {
      float u = 1.0F - t;
      return 1.0F - u * u * u;
   }

   private static float easeInOut(float t) {
      return t < 0.5F ? 4.0F * t * t * t : 1.0F - (float)Math.pow(-2.0F * t + 2.0F, 3.0) / 2.0F;
   }

   private static float sineInOut(float t) {
      return (float)(-(Math.cos(Math.PI * t) - 1.0) / 2.0);
   }

   /** 让 cap 高度在给定中线上垂直居中时 drawString 需要的 y 偏移（Inter 实测度量，见 NameTags）。 */
   public static float textOffset(float size) {
      float capTop = -3.01F + 0.131F * size;
      float baseline = -3.02F + 0.507F * size;
      return -(baseline - capTop) / 2.0F - capTop;
   }
}
