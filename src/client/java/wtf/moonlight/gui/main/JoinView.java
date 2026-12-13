// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main;



import java.awt.Color;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.gui.font.Fonts;
import static wtf.moonlight.util.render.animations.Ease.easeOutCubic;
import static wtf.moonlight.util.render.ColorUtil.mixRgb;
import static wtf.moonlight.util.render.ColorUtil.withAlpha;

/**
 * 进入世界 / 服务器的加载界面（单人加载世界、连接中、下载地形、断开连接），与单人 / 多人列表是同一条轨道：
 * 镜头停在列表的机位，列表收成轨道正中的一颗点，旁边是当前步骤，下面一行淡字是细节；
 * 有进度时轨道细线从上端起用主题色填亮到当前进度，线头一颗亮点；没有进度时一小段光沿轨道循环流动。
 * 左上角是世界名 / 服务器名，下面一行淡字写"单人游戏" / 服务器地址。出错时点变红，不再流动。
 * <p>
 * 状态是全局的：加载画面（LoadingScreenRenderer）、连接中、下载地形、断开连接、单人启动时临时出现的主菜单
 * 都画同一个 JoinView，所以界面切换时布局不动，只有文字换掉。
 */
public final class JoinView {
   private static String title = "";
   private static String subtitle = "";
   private static String status = "";
   private static String detail = "";
   private static List<String> extra;
  /** 0..100，-1 为没有进度 */
   private static int progress = -1;
   private static float shown;
   private static boolean error;
  /** 布局展开的开始时间：0 = 等月亮到位 */
   private static long revealStart;
   private static long titleStart;
   private static long lastFrame;
  /**
  * 两行布局（下面有细节 / 百分比）一旦出现，这次进入过程里就一直保持；主行的位置平滑过渡。
  * 以前每帧按"有没有第二行"决定主行在 cy 还是 cy-5.5：加载世界时"准备出生点"阶段才有百分比，
  * 前后都没有，主行就上下跳两次，看起来整个界面抖了一下。
  */
   private static boolean twoLineSticky;
   private static float lineOffset;
   private static boolean lineOffsetInit;
  /** 内置服务器报告的进度（准备出生点 0..100），-1 为没有；加载画面自己没有进度时用它 */
   public static int serverProgress = -1;
  /*
  * 进度样式：填亮部分是带柔光的渐变光带（主题色两侧取色），一道高光沿着它流动，线头是白色亮核 + 光晕；
  * 中间那颗点是白色细环，不和光带同色。下载界面另外在轨道上标出各文件的分界（segments）。
  */
  /** 各文件在总进度里的分界（0..1，不含两端），画成轨道上的小刻度 */
   public static float[] segments;

   private JoinView() {
   }

  /** 开始进入：标题（世界名 / 服务器名）和副标题。 */
   public static void begin(String newTitle, String newSubtitle) {
      title = newTitle == null ? "" : newTitle;
      subtitle = newSubtitle == null ? "" : newSubtitle;
      status = "";
      detail = "";
      extra = null;
      progress = -1;
      shown = 0.0F;
      error = false;
      revealStart = 0L;
      titleStart = System.currentTimeMillis();
      twoLineSticky = false;
      lineOffsetInit = false;
      segments = null;
      MenuStyle.preload(title, subtitle);
   }

  /** 更新当前步骤；status 为空时保留上一步的文字。progress 为 0..100，-1 为没有进度。 */
   public static void status(String newStatus, String newDetail, int newProgress) {
      if (newStatus != null && !newStatus.isEmpty()) {
         status = newStatus;
      }

      detail = newDetail == null ? "" : newDetail;
      if (newProgress >= 0 && newProgress + 10 < progress) {
  // 进度回退了（下一个阶段）：从头开始，不倒着走
         shown = newProgress;
      }

      progress = newProgress;
      error = false;
   }

  /** 断开连接 / 连接失败：标题是原因，status / 其余几行是详细信息。 */
   public static void error(String reason, String newStatus, List<String> lines) {
      if (!error || !reason.equals(title)) {
  // 第一次出错：标题换成原因；进入过程中的服务器名挪到副标题
         if (!MenuSky.joining() || title.isEmpty()) {
            subtitle = "";
         } else if (!reason.equals(title)) {
            subtitle = title;
         }

         title = reason;
         titleStart = System.currentTimeMillis();
         if (!MenuSky.joining()) {
            revealStart = 0L;
         }
      }

      status = newStatus == null ? "" : newStatus;
      detail = "";
      extra = lines;
      progress = -1;
      error = true;
      MenuStyle.preload(title, subtitle, status);
   }

  /** 不在进入过程中的加载（退出存档等）：不显示上一次的标题。 */
   public static void idle() {
      if (!MenuSky.joining() && !error && !title.isEmpty()) {
         title = "";
         subtitle = "";
      }
   }

   public static void draw(float width, float height) {
      long nowNs = System.nanoTime();
      float dt = lastFrame == 0L ? 0.016F : Math.min(0.1F, (nowNs - lastFrame) / 1.0E9F);
      lastFrame = nowNs;
      MenuSky.drawScene(width, height);
      long now = System.currentTimeMillis();
      String view = MenuSky.targetView();
      float[] moon = MenuSky.moonAt(view, width, height);
  // 与 OrbitList 相同的列：文字在左侧一列的竖直中点，月亮在右侧
      float cy = (44.0F + height - 40.0F) / 2.0F;
      float tx = MenuStyle.columnX(width);
      float maxW = Math.max(200.0F, Math.min(340.0F, moon[0] - moon[2] - 22.0F - tx));
      boolean fromList = MenuSky.joinFromList() && MenuSky.joining();
  // 从列表进来：列已经在屏幕上，月亮也不动，第一帧就接着画
      if (revealStart == 0L && (fromList || MenuSky.arrival() >= 0.55F
         && MenuSky.moonClearOf(new float[]{tx - 14.0F}, new float[]{cy}, new float[]{tx + maxW}, 1, width, height, 10.0F))) {
         revealStart = now;
      }

      float s = revealStart == 0L ? 0.0F : Math.min(1.0F, (now - revealStart) / 500.0F);
      if (fromList && s <= 0.0F) {
         s = 1.0E-3F;
      }
      int target = progress >= 0 ? progress : (MenuSky.joining() ? serverProgress : -1);
      if (target >= 0 && progress < 0) {
         progress = target;
      }

  // 进度平滑地追上去
      if (progress >= 0) {
         shown += (progress - shown) * (1.0F - (float)Math.exp(-6.0F * dt));
      }

  // 左上角：标题 + 副标题，进入时淡入
      float ta = Math.min(1.0F, (now - titleStart) / 250.0F);
      GlStateManager.disableAlpha();
      if (!title.isEmpty()) {
         MenuStyle.text(title, tx, 30.0F, 20.0F, true, 0.92F * ta);
      }

      if (!subtitle.isEmpty()) {
         MenuStyle.text(subtitle, tx, 46.0F, 11.0F, false, 0.45F * ta);
      }

      GlStateManager.enableAlpha();
      if (s <= 0.0F) {
         return;
      }

      Color accent = error ? new Color(235, 95, 95) : MenuStyle.accent();
  // 进度：状态文字上方一条水平细线（以前画在月亮旁的轨道上）
      float grow = fromList ? 1.0F : easeOutCubic(s);
      float barW = Math.min(maxW, 240.0F);
      float by = cy - 22.0F;
      wtf.moonlight.util.render.engine.Draw2D.rect(tx, by - 0.25F, barW * grow, 0.5F, withAlpha(Color.WHITE.getRGB(), 0.12F * grow));
      if (!error && grow > 0.0F) {
         if (progress >= 0) {
            linearProgress(tx, by, barW, Math.max(0.0F, Math.min(1.0F, shown / 100.0F)) * grow, now, grow);
            if (shown >= 99.0F) {
               linearComet(tx, by, barW, now, Color.WHITE, 0.5F * grow);
            }
         } else {
            linearComet(tx, by, barW, now, richColors()[1], 0.85F * grow);
         }
      }
  // 行首的主题色短线（同列表的悬停行）
      wtf.moonlight.util.render.engine.Draw2D.rect(tx - 14.0F * grow, cy + lineOffset - 0.5F, 9.0F * grow, 1.0F, withAlpha(accent.getRGB(), 0.9F * grow));
  // 文字：最后从点旁边滑出来
      float la = MenuStyle.unfoldLabel(s);
      if (la > 0.0F) {
         float x = tx - 10.0F * (1.0F - (1.0F - (1.0F - la) * (1.0F - la) * (1.0F - la)));
         boolean twoLines = !detail.isEmpty() || progress >= 0 || (extra != null && !extra.isEmpty());
         if (twoLines && MenuSky.joining()) {
            twoLineSticky = true;
         }

         float targetOffset = twoLines || twoLineSticky && MenuSky.joining() ? -5.5F : 0.0F;
         if (!lineOffsetInit) {
            lineOffset = targetOffset;
            lineOffsetInit = true;
         } else {
            lineOffset += (targetOffset - lineOffset) * (1.0F - (float)Math.exp(-10.0F * dt));
         }

         float y0 = cy + lineOffset;
         GlStateManager.disableAlpha();
         MenuStyle.text(MenuStyle.trim(status, 16.0F, true, maxW), x, y0, 16.0F, true, 0.95F * la);
         String d = detail;
         if (progress >= 0) {
            int p = Math.round(shown);
            d = d.isEmpty() ? p + "%" : d + "  ·  " + p + "%";
         }

         float y = cy + 7.5F;
         if (!d.isEmpty()) {
            MenuStyle.text(MenuStyle.trim(d, 11.0F, false, maxW), x, y, 11.0F, false, 0.45F * la);
            y += 13.0F;
         }

         if (extra != null) {
            for (int i = 0; i < Math.min(4, extra.size()); i++) {
               MenuStyle.text(MenuStyle.trim(extra.get(i), 11.0F, false, maxW), x, y, 11.0F, false, 0.45F * la);
               y += 13.0F;
            }
         }

         GlStateManager.enableAlpha();
      }

      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  /**
  * 一段固定长度的流光，头部从轨道上端之外进来、尾部完全流出下端之后才循环：
  * 以前头尾都夹在端点上，流到底时整段挤成一小截停在下端（取消按钮旁边），看起来像卡住了。
  */
   private static void comet(float cx, float cy, float r, float full, long now, Color c, float alpha) {
      float len = 0.64F * full;
      float t = (now % 1700L) / 1700.0F;
      float head = -full + (2.0F * full + len) * t;
      float tail = head - len;
      float a0 = Math.max(-full, tail);
      float a1 = Math.min(full, head);
      if (a1 - a0 <= 1.0E-4F || alpha <= 0.0F) {
         return;
      }

      float step = 1.5F / Math.max(1.0F, r);
      float edge = 0.12F;
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GL11.glLineWidth(1.5F);
      GL11.glBegin(GL11.GL_LINE_STRIP);
      float r0 = c.getRed() / 255.0F;
      float g0 = c.getGreen() / 255.0F;
      float b0 = c.getBlue() / 255.0F;
      for (float a = a0; ; a += step) {
         float at = Math.min(a, a1);
  // 亮度按在整段流光里的位置算（尾 0 → 头 1），与端点无关；轨道两端再随轨道细线一起渐隐
         float k = (at - tail) / len;
         float e = Math.min(1.0F, Math.min(at + full, full - at) / edge);
         GL11.glColor4f(r0, g0, b0, alpha * k * k * e);
         GL11.glVertex2f(cx + (float)Math.cos(at) * r, cy + (float)Math.sin(at) * r);
         if (at >= a1) {
            break;
         }
      }

      GL11.glEnd();
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
      GL11.glLineWidth(1.0F);
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  /** 水平进度：主题色渐变光带 + 文件分界刻度 + 线头亮核。fill 为 0..1。 */
   private static void linearProgress(float x, float y, float w, float fill, long now, float alpha) {
      Color[] c = richColors();
      float fw = w * fill;
      if (fw > 0.5F) {
         wtf.moonlight.util.render.engine.Draw2D.gradientHorizontal(x, y - 2.0F, fw, 4.0F, withAlpha(c[0].getRGB(), 0.0F), withAlpha(c[1].getRGB(), 0.12F * alpha));
         wtf.moonlight.util.render.engine.Draw2D.gradientHorizontal(x, y - 0.75F, fw, 1.5F, withAlpha(c[0].getRGB(), 0.5F * alpha), withAlpha(c[1].getRGB(), 0.95F * alpha));
      }
      if (segments != null) {
         for (float f : segments) {
            boolean passed = f <= fill;
            dot(x + w * f, y, passed ? 1.0F : 0.8F, passed ? Color.WHITE : new Color(170, 175, 195), (passed ? 0.85F : 0.45F) * alpha);
         }
      }
      float pulse = 0.85F + 0.15F * (float)Math.sin(now / 180.0);
      dot(x + fw, y, 4.0F * pulse, c[1], 0.12F * alpha);
      dot(x + fw, y, 1.4F, Color.WHITE, 0.98F * alpha);
   }

  /** 一小段流光沿进度线从左到右循环（没有进度时，或填满后还在等）。 */
   private static void linearComet(float x, float y, float w, long now, Color c, float alpha) {
      float len = w * 0.32F;
      float t = (now % 1700L) / 1700.0F;
      float head = -len + (w + len) * t;
      float a0 = Math.max(0.0F, head - len);
      float a1 = Math.min(w, head);
      if (a1 - a0 <= 0.5F || alpha <= 0.0F) {
         return;
      }
      float k0 = (a0 - (head - len)) / len;
      wtf.moonlight.util.render.engine.Draw2D.gradientHorizontal(x + a0, y - 0.75F, a1 - a0, 1.5F, withAlpha(c.getRGB(), alpha * k0 * k0), withAlpha(c.getRGB(), alpha));
   }

  /** 光带两端的颜色：主题色色相左右各偏 28°，饱和度 / 亮度抬高；主题色接近灰白时用月光蓝紫。 */
   private static Color[] richColors() {
      Color a = MenuStyle.accent();
      float[] hsb = Color.RGBtoHSB(a.getRed(), a.getGreen(), a.getBlue(), null);
      float hue = hsb[1] < 0.18F ? 0.62F : hsb[0];
      float sat = Math.max(0.5F, Math.min(0.85F, hsb[1]));
      return new Color[]{
         Color.getHSBColor(hue - 28.0F / 360.0F, sat, 0.95F),
         Color.getHSBColor(hue + 28.0F / 360.0F, sat * 0.75F, 1.0F)
      };
   }

  /** 下载进度：分界刻度、柔光、渐变光带、流动高光、线头亮核。fill 为 0..1。 */
   private static void richProgress(float cx, float cy, float r, float full, float fill, long now, float alpha) {
      Color[] c = richColors();
      float a0 = -full;
      float end = -full + 2.0F * full * fill;
      if (end - a0 > 1.0E-4F) {
  // 高光在已填部分里从头到线头循环流动
         float span = end - a0;
         float shimmer = a0 + span * ((now % 1800L) / 1800.0F);
         float shimmerW = Math.max(0.05F, Math.min(0.25F, span * 0.35F));
  // 外层柔光（宽、淡、边缘透明），内层光带（窄、实）
         ribbon(cx, cy, r, a0, end, 2.6F, c, 0.16F * alpha, 0.0F, shimmer, shimmerW, true);
         ribbon(cx, cy, r, a0, end, 0.5F, c, 0.95F * alpha, 0.45F, shimmer, shimmerW, false);
      }

  // 文件分界：轨道上的小刻度，已经走过的提亮（画在光带上面）
      if (segments != null) {
         for (float f : segments) {
            float at = -full + 2.0F * full * f;
            boolean passed = f <= fill;
            float x = cx + (float)Math.cos(at) * r;
            float y = cy + (float)Math.sin(at) * r;
            dot(x, y, passed ? 1.0F : 0.8F, passed ? Color.WHITE : new Color(170, 175, 195), (passed ? 0.85F : 0.45F) * alpha);
         }
      }

  // 线头：渐变终点色的光晕 + 白色亮核
      float hx = cx + (float)Math.cos(end) * r;
      float hy = cy + (float)Math.sin(end) * r;
      float pulse = 0.85F + 0.15F * (float)Math.sin(now / 180.0);
      dot(hx, hy, 5.0F * pulse, c[1], 0.1F * alpha);
      dot(hx, hy, 2.8F, c[1], 0.3F * alpha);
      dot(hx, hy, 1.4F, Color.WHITE, 0.98F * alpha);
   }

  /**
  * 沿轨道的一条光带（三角形带，不依赖线宽）：颜色沿弧从 c[0] 渐变到 c[1]，尾端渐隐；
  * soft 为真时两侧边缘透明（柔光），否则是实心带。shimmer 处叠一段提亮（white 为提亮到白色的程度）。
  */
   private static void ribbon(float cx, float cy, float r, float a0, float a1, float halfW, Color[] c, float alpha, float white,
      float shimmer, float shimmerW, boolean soft) {
      float step = 1.5F / Math.max(1.0F, r);
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
  // soft：两条带（内边 -> 中线、中线 -> 外边），中线不透明、边缘透明
      int passes = soft ? 2 : 1;
      for (int pass = 0; pass < passes; pass++) {
         GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
         for (float a = a0; ; a += step) {
            float at = Math.min(a, a1);
            float t = (at - a0) / Math.max(1.0E-4F, a1 - a0);
            float d = Math.abs(at - shimmer) / shimmerW;
            float glint = d < 1.0F ? 1.0F - d * d : 0.0F;
            Color col = mixRgb(mixRgb(c[0], c[1], t), Color.WHITE, white * glint);
  // 尾端渐隐
            float k = Math.min(1.0F, t / 0.15F) * (0.8F + 0.2F * glint);
            float cr = col.getRed() / 255.0F;
            float cg = col.getGreen() / 255.0F;
            float cb = col.getBlue() / 255.0F;
            float cos = (float)Math.cos(at);
            float sin = (float)Math.sin(at);
            float inner = soft && pass == 1 ? r : r - halfW;
            float outer = soft && pass == 0 ? r : r + halfW;
            float ia = soft && pass == 0 ? 0.0F : alpha * k;
            float oa = soft && pass == 1 ? 0.0F : alpha * k;
            GL11.glColor4f(cr, cg, cb, ia);
            GL11.glVertex2f(cx + cos * inner, cy + sin * inner);
            GL11.glColor4f(cr, cg, cb, oa);
            GL11.glVertex2f(cx + cos * outer, cy + sin * outer);
            if (at >= a1) {
               break;
            }
         }

         GL11.glEnd();
      }

      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

  /** 一段水平细线（x0 → x1），右端渐隐。 */
   private static void tick(float x0, float x1, float y, float halfW, Color c, float alpha) {
      if (x1 - x0 <= 0.1F || alpha <= 0.0F) {
         return;
      }

      float r = c.getRed() / 255.0F;
      float g = c.getGreen() / 255.0F;
      float b = c.getBlue() / 255.0F;
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
      GL11.glColor4f(r, g, b, alpha);
      GL11.glVertex2f(x0, y - halfW);
      GL11.glColor4f(r, g, b, alpha);
      GL11.glVertex2f(x0, y + halfW);
      GL11.glColor4f(r, g, b, 0.0F);
      GL11.glVertex2f(x1, y - halfW);
      GL11.glColor4f(r, g, b, 0.0F);
      GL11.glVertex2f(x1, y + halfW);
      GL11.glEnd();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.enableTexture2D();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static void dot(float x, float y, float r, Color c, float a) {
      MenuStyle.dot(x, y, r, c, a);
      GlStateManager.enableTexture2D();
   }
}
