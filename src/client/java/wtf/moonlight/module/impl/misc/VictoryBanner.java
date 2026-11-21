// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;
import wtf.moonlight.util.render.RenderUtil;

import net.minecraft.client.player.AbstractClientPlayer;
import wtf.moonlight.util.render.ScaledResolution;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.OpenGlHelper;
import wtf.moonlight.util.render.legacy.TextureUtil;
// EdMoonlight-PORT: 1.8 import net.minecraft.entity.player.EnumPlayerModelParts
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * 仿 CS2 回合胜利横幅（hudwinpanel）：结果条横向展开 + 白闪、标题慢慢推近、双箭头滑入，
 * 下方 MVP 条展开显示头像/名字/胜场，约 5s 后上移淡出。
 * 尺寸以 1080p 为基准按屏幕高度缩放；时间轴取自 Valve 的 hudwinpanel.css。
 * 纯渲染组件：自己监听 Render2DEvent（AutoPlay 关着 .victory 也能预览），空闲时什么都不做。
 * 几何全部在 {@link #layout} 里算（不碰 GL），绘制只按结果画。
 */
public final class VictoryBanner implements InstanceAccess {
   public static final VictoryBanner INSTANCE = new VictoryBanner();

   // ---- 布局（1080p 基准像素） ----
   static final float TOP_Y = 190.0F;
   static final float BAR_W = 400.0F;
   static final float BAR_H = 80.0F;
   static final float GAP = 14.0F;
   static final float MVP_W = 640.0F;
   static final float MVP_H = 86.0F;
   static final float BORDER = 4.0F;
   /** 标题最终宽度；起始 TITLE_ZOOM 倍时也不碰到两侧箭头。 */
   static final float TITLE_W = 230.0F;
   static final float TITLE_ZOOM = 1.25F;
   static final float AVATAR = 58.0F;
   /** MVP 条两端渐隐占比（CS2 mvp_banner_fade-both-right-left 遮罩）。 */
   static final float STRIP_EDGE = 0.22F;

   // ---- 时间轴（秒） ----
   static final float BAR_OPEN = 0.25F;
   static final float FLASH_DELAY = 0.25F;
   static final float FLASH_FADE = 0.2F;
   static final float ARROW_DELAY = 0.5F;
   static final float ARROW_SLIDE = 0.25F;
   static final float MVP_DELAY = 0.25F;
   static final float MVP_OPEN = 0.25F;
   static final float MVP_FLASH_DELAY = 0.5F;
   static final float TITLE_SETTLE = 4.4F;
   static final float OUT_START = 4.4F;
   static final float OUT_TIME = 0.5F;
   static final float DURATION = OUT_START + OUT_TIME;

   // ---- 配色（CS2 T 方金色） ----
   static final int GOLD = 0xEABE54;
   static final int NAME = 0xFFD978;
   static final int BAR_TOP = 0x4A3510;
   static final float BAR_TOP_A = 0.88F;
   static final int BAR_BOTTOM = 0x1E1506;
   static final float BAR_BOTTOM_A = 0.92F;
   /** 结果条中间的横向金色柔光。 */
   static final float BAR_GLOW_A = 0.22F;
   static final int MVP_BG = 0x2A1E08;
   static final float MVP_BG_A = 0.86F;

   private static final String TITLE = "VICTORY";
   private static final int MAX_FONT_SIZE = 30;

   private boolean registered;
   private long startAt;
   private String name = "";
   private int wins;
   private boolean errorLogged;

   // 标题贴图缓存（按像素宽度；分辨率变了才重烘）
   private int titleTexture = -1;
   private int titleKey = -1;
   private float titleTextW;
   private int titleImgW;
   private int titleImgH;
   private boolean titleFailed;

   private VictoryBanner() {
   }

   public void play(String name, int wins) {
      if (!this.registered) {
         Client.INSTANCE.getEventManager().register(this);
         this.registered = true;
      }

      this.name = name == null ? "" : name;
      this.wins = Math.max(1, wins);
      this.errorLogged = false;
      this.prewarm();
      this.startAt = System.currentTimeMillis();
   }

   /** 第一帧之前把标题贴图和字号建好，避免动画开头卡一下；失败无所谓，渲染时会再试/降级。 */
   private void prewarm() {
      try {
         this.ensureTitle();
         float unit = new ScaledResolution(mc).getScaledHeight() / 1080.0F;
         fontFor(Fonts.interBold, 28.0F * unit).preload(this.name);
         fontFor(Fonts.interBold, 15.0F * unit).preload("MVP");
         fontFor(Fonts.interSemiBold, 13.0F * unit).preload("WIN #0123456789");
      } catch (Throwable ignored) {
      }
   }

   public void stop() {
      this.startAt = 0L;
   }

   public boolean isPlaying() {
      return this.startAt > 0L;
   }

   private float elapsed() {
      return (System.currentTimeMillis() - this.startAt) / 1000.0F;
   }

   @EventTarget
   private void onRender2D(Render2DEvent event) {
      if (this.startAt <= 0L || mc.player == null || mc.level == null) {
         return;
      }

      float t = this.elapsed();
      if (t >= DURATION) {
         this.stop();
         return;
      }

      GlStateManager.pushMatrix();
      try {
         this.render(event.scaledResolution(), t);
      } catch (Throwable throwable) {
         this.fail(throwable);
      } finally {
         GlStateManager.popMatrix();
         this.restoreState();
      }
   }

   /** PostProcessing 开了 Blur 时，在条底下垫一层毛玻璃（CS2 的 world-blur）。 */
   @EventTarget
   private void onShader2D(Shader2DEvent event) {
      if (this.startAt <= 0L || event.getShaderType() != Shader2DEvent.ShaderType.BLUR || mc.player == null) {
         return;
      }

      try {
         ScaledResolution sr = new ScaledResolution(mc);
         Layout l = layout(sr.getScaledWidth(), sr.getScaledHeight(), this.elapsed(), 0.0F);
         // 模板遮罩没有半透明，退场过半就撤掉，避免条淡出后还留一块毛玻璃
         if (l.fade < 0.5F) {
            return;
         }

         this.beginShapes();
         if (l.barW > 0.5F) {
            fillRect(l.barX, l.top, l.barW, l.barH, 0xFFFFFF, 1.0F);
         }

         if (l.mvpW > 0.5F) {
            float e = l.mvpW * STRIP_EDGE;
            fillRect(l.mvpX + e, l.mvpTop, l.mvpW - e * 2.0F, l.mvpH, 0xFFFFFF, 1.0F);
         }

         this.endShapes();
      } catch (Throwable throwable) {
         this.fail(throwable);
      }
   }

   private void fail(Throwable throwable) {
      this.stop();
      if (!this.errorLogged) {
         this.errorLogged = true;
         Client.LOGGER.warn("[AutoPlay] Victory animation render failed", throwable);
      }
   }

   // ==== 布局 ====

   /** 某一时刻所有部件的位置/尺寸/透明度（GUI 坐标）。纯计算，预览工具也用它。 */
   static final class Layout {
      float unit;
      float cx;
      float fade;
      float top;
      // 结果条
      float open;
      float barX;
      float barW;
      float barH;
      float border;
      float hair;
      float barFlash;
      // 标题
      float titleW;
      float titleCy;
      // 箭头
      float slide;
      float chevSize;
      float chevLeftX;
      float chevRightX;
      int chevColor;
      // MVP 条
      float mvpX;
      float mvpTop;
      float mvpW;
      float mvpH;
      float mvpFlash;
      float content;
      float frame;
      float avatar;
      float avX;
      float avY;
      float tx;
      float tagY;
      float tagW;
      float tagH;
      float tagPad;
      float tagPx;
      float nameY;
      float namePx;
      float winY;
      float winPx;
   }

   /** textW = 名字/标签/胜场三行里最宽的一行（GUI 单位）；只影响 MVP 内容的水平居中。 */
   static Layout layout(float screenW, float screenH, float t, float textW) {
      Layout l = new Layout();
      float u = screenH / 1080.0F;
      l.unit = u;
      l.cx = screenW / 2.0F;
      float out = easeOut(clamp((t - OUT_START) / OUT_TIME));
      l.fade = 1.0F - out;
      l.top = (TOP_Y - 24.0F * out) * u;

      l.open = easeIn(clamp(t / BAR_OPEN));
      l.barW = BAR_W * u * l.open;
      l.barH = BAR_H * u;
      l.barX = l.cx - l.barW / 2.0F;
      l.border = Math.min(BORDER * u, l.barW / 2.0F);
      l.hair = Math.max(0.5F, u);
      l.barFlash = l.open * (1.0F - clamp((t - FLASH_DELAY) / FLASH_FADE));

      // 起始 TITLE_ZOOM 倍、整段时长里减速回到 1（CS2 是 1.5→1 的 5s ease-in，但那会顶到箭头）
      float zoom = TITLE_ZOOM - (TITLE_ZOOM - 1.0F) * easeOut(clamp(t / TITLE_SETTLE));
      l.titleW = TITLE_W * u * zoom;
      l.titleCy = l.top + l.barH / 2.0F;

      l.slide = easeIn(clamp((t - ARROW_DELAY) / ARROW_SLIDE));
      l.chevSize = 13.0F * u;
      float inset = 30.0F * u;
      float offset = 25.0F * u * (1.0F - l.slide);
      l.chevLeftX = l.barX + inset - offset;
      l.chevRightX = l.barX + l.barW - inset + offset;
      l.chevColor = lerpColor(0xFFFFFF, GOLD, l.slide);

      float mvpOpen = easeInOut(clamp((t - MVP_DELAY) / MVP_OPEN));
      l.mvpTop = l.top + l.barH + GAP * u;
      l.mvpW = MVP_W * u * mvpOpen;
      l.mvpH = MVP_H * u;
      l.mvpX = l.cx - l.mvpW / 2.0F;
      l.mvpFlash = mvpOpen * (1.0F - clamp((t - MVP_FLASH_DELAY) / FLASH_FADE));
      l.content = clamp((t - MVP_DELAY - MVP_OPEN) / 0.15F) * l.fade;

      l.frame = 2.0F * u;
      l.avatar = AVATAR * u;
      l.tagPx = 15.0F * u;
      l.tagH = 20.0F * u;
      l.tagPad = 6.0F * u;
      l.namePx = 28.0F * u;
      l.winPx = 13.0F * u;
      float pad = 14.0F * u;
      float blockH = l.tagH + 4.0F * u + l.namePx + 4.0F * u + l.winPx;
      float total = l.avatar + l.frame * 2.0F + pad + textW;
      float left = l.cx - total / 2.0F;
      float cy = l.mvpTop + l.mvpH / 2.0F;
      l.avX = left + l.frame;
      l.avY = cy - l.avatar / 2.0F;
      l.tx = left + l.avatar + l.frame * 2.0F + pad;
      l.tagY = cy - blockH / 2.0F;
      l.nameY = l.tagY + l.tagH + 4.0F * u;
      l.winY = l.nameY + l.namePx + 4.0F * u;
      return l;
   }

   /** 一侧的双箭头：返回若干四边形，每个 {x0,y0,x1,y1,x2,y2,x3,y3,alpha}。right=true 指向右（»）。 */
   static List<float[]> chevronQuads(float cx, float cy, float size, boolean right) {
      List<float[]> quads = new ArrayList<>();
      float dir = right ? 1.0F : -1.0F;
      float half = size / 2.0F;
      float depth = size * 0.42F;
      float thick = size * 0.2F;
      for (int i = 0; i < 2; i++) {
         // 外侧那个更亮：从标题往外依次 0.55 / 1.0
         float tip = cx + dir * (i * size * 0.5F);
         float back = tip - dir * depth;
         float alpha = i == 0 ? 0.55F : 1.0F;
         quads.add(new float[]{back, cy - half, back + dir * thick, cy - half, tip + dir * thick, cy, tip, cy, alpha});
         quads.add(new float[]{tip, cy, tip + dir * thick, cy, back + dir * thick, cy + half, back, cy + half, alpha});
      }

      return quads;
   }

   // ==== 绘制 ====

   private void render(ScaledResolution sr, float t) {
      float unit = sr.getScaledHeight() / 1080.0F;
      String name = this.name;
      String winsText = "WIN #" + this.wins;
      FontRenderer nameFont = fontFor(Fonts.interBold, 28.0F * unit);
      FontRenderer tagFont = fontFor(Fonts.interBold, 15.0F * unit);
      FontRenderer winFont = fontFor(Fonts.interSemiBold, 13.0F * unit);
      float nameScale = 28.0F * unit / nameFont.getHeight();
      float tagScale = 15.0F * unit / tagFont.getHeight();
      float winScale = 13.0F * unit / winFont.getHeight();
      float tagTextW = tagFont.getStringWidth("MVP") * tagScale;
      float tagW = tagTextW + 12.0F * unit;
      float textW = Math.max(Math.max(nameFont.getStringWidth(name) * nameScale, winFont.getStringWidth(winsText) * winScale), tagW);
      Layout l = layout(sr.getScaledWidth(), sr.getScaledHeight(), t, textW);

      this.beginShapes();
      if (l.barW > 0.5F) {
         this.drawBar(l);
      }

      if (l.mvpW > 0.5F) {
         fadedStrip(l.mvpX, l.mvpTop, l.mvpW, l.mvpH, MVP_BG, MVP_BG_A * l.fade);
         fadedStrip(l.mvpX, l.mvpTop, l.mvpW, l.hair, GOLD, 0.6F * l.fade);
         fadedStrip(l.mvpX, l.mvpTop + l.mvpH - l.hair, l.mvpW, l.hair, GOLD, 0.6F * l.fade);
      }

      this.endShapes();

      if (l.barW > 0.5F) {
         this.drawTitle(l);
         this.beginShapes();
         if (l.slide > 0.0F) {
            drawChevrons(l.chevLeftX, l.titleCy, l.chevSize, false, l.chevColor, l.slide * l.fade);
            drawChevrons(l.chevRightX, l.titleCy, l.chevSize, true, l.chevColor, l.slide * l.fade);
         }

         fillRect(l.barX, l.top, l.barW, l.barH, 0xFFFFFF, l.barFlash * l.fade);
         this.endShapes();
      }

      if (l.mvpW > 0.5F && l.content > 0.0F) {
         float a = l.content;
         int ab = alphaByte(a);
         this.beginShapes();
         fillRect(l.avX - l.frame, l.avY - l.frame, l.avatar + l.frame * 2.0F, l.avatar + l.frame * 2.0F, GOLD, a);
         fillRect(l.avX, l.avY, l.avatar, l.avatar, 0x1A1A1A, a);
         fillRect(l.tx, l.tagY, tagW, l.tagH, GOLD, a);
         this.endShapes();
         this.drawAvatar(l.avX, l.avY, l.avatar, a);
         if (ab >= 4) {
            float tagTextY = l.tagY + l.tagH / 2.0F + (capHeight(tagFont) / 2.0F - tagFont.baselineDrop()) * tagScale;
            float nameY = capTopY(nameFont, l.nameY, nameScale);
            drawScaled(tagFont, "MVP", l.tx + (tagW - tagTextW) / 2.0F, tagTextY, tagScale, ab << 24);
            drawScaled(nameFont, name, l.tx + unit, nameY + unit, nameScale, 0x140E04 | Math.min(ab, 0xC0) << 24);
            drawScaled(nameFont, name, l.tx, nameY, nameScale, NAME | ab << 24);
            drawScaled(winFont, winsText, l.tx, l.winY, winScale, 0xFFFFFF | alphaByte(a * 0.75F) << 24);
         }
      }

      if (l.mvpW > 0.5F && l.mvpFlash > 0.0F) {
         this.beginShapes();
         fadedStrip(l.mvpX, l.mvpTop, l.mvpW, l.mvpH, 0xFFFFFF, l.mvpFlash * l.fade);
         this.endShapes();
      }
   }

   /** 竖直渐变底 + 中间横向金色柔光 + 上下细线 + 两侧金边。 */
   private void drawBar(Layout l) {
      float x = l.barX;
      float y = l.top;
      float w = l.barW;
      float h = l.barH;
      GL11.glBegin(GL11.GL_QUADS);
      setColor(BAR_TOP, BAR_TOP_A * l.fade);
      GL11.glVertex2f(x, y);
      setColor(BAR_BOTTOM, BAR_BOTTOM_A * l.fade);
      GL11.glVertex2f(x, y + h);
      GL11.glVertex2f(x + w, y + h);
      setColor(BAR_TOP, BAR_TOP_A * l.fade);
      GL11.glVertex2f(x + w, y);
      GL11.glEnd();

      float[] xs = {x, x + w / 2.0F, x + w};
      float[] as = {0.0F, BAR_GLOW_A * l.fade, 0.0F};
      GL11.glBegin(GL11.GL_QUAD_STRIP);
      for (int i = 0; i < xs.length; i++) {
         setColor(GOLD, as[i]);
         GL11.glVertex2f(xs[i], y);
         GL11.glVertex2f(xs[i], y + h);
      }

      GL11.glEnd();
      fillRect(x, y, w, l.hair, GOLD, 0.55F * l.fade);
      fillRect(x, y + h - l.hair, w, l.hair, GOLD, 0.25F * l.fade);
      fillRect(x, y, l.border, h, GOLD, l.fade);
      fillRect(x + w - l.border, y, l.border, h, GOLD, l.fade);
   }

   private void drawTitle(Layout l) {
      float alpha = l.open * l.fade;
      if (alpha <= 0.01F) {
         return;
      }

      if (this.ensureTitle()) {
         float k = l.titleW / this.titleTextW;
         // 展开阶段跟着条一起横向压扁（CS2 是整个面板 scaleX）
         float w = this.titleImgW * k * l.open;
         float h = this.titleImgH * k;
         float x = l.cx - w / 2.0F;
         float y = l.titleCy - h / 2.0F;
         GlStateManager.enableTexture2D();
         GlStateManager.enableBlend();
         GlStateManager.disableAlpha();
         OpenGlHelper.glBlendFunc(770, 771, 1, 771);
         GlStateManager.bindTexture(this.titleTexture);
         GL11.glColor4f(1.0F, 1.0F, 1.0F, clamp(alpha));
         GL11.glBegin(GL11.GL_QUADS);
         GL11.glTexCoord2f(0.0F, 0.0F);
         GL11.glVertex2f(x, y);
         GL11.glTexCoord2f(0.0F, 1.0F);
         GL11.glVertex2f(x, y + h);
         GL11.glTexCoord2f(1.0F, 1.0F);
         GL11.glVertex2f(x + w, y + h);
         GL11.glTexCoord2f(1.0F, 0.0F);
         GL11.glVertex2f(x + w, y);
         GL11.glEnd();
         GlStateManager.resetColor();
         return;
      }

      // 降级：烘焙失败时用项目字体（小字号，只缩小）
      FontRenderer font = fontFor(Fonts.interBold, 30.0F);
      float natural = font.getStringWidth(TITLE);
      if (natural <= 0.0F) {
         return;
      }

      float k = l.titleW / natural;
      GlStateManager.pushMatrix();
      GlStateManager.translate(l.cx, l.titleCy, 0.0F);
      GlStateManager.scale(k * l.open, k, 1.0F);
      font.drawStringNoFormat(TITLE, -natural / 2.0F, -font.getHeight() / 2.0F, GOLD | alphaByte(alpha) << 24, false);
      GlStateManager.popMatrix();
   }

   /** 标题贴图按"起始最大尺寸"的真实像素宽度烘焙一次，之后只缩小（线性过滤）。失败后不再重试。 */
   private boolean ensureTitle() {
      if (this.titleFailed) {
         return false;
      }

      int key = Math.max(32, Math.round(TITLE_W * TITLE_ZOOM * mc.getWindow().getHeight() / 1080.0F));
      if (this.titleTexture != -1 && this.titleKey == key) {
         return true;
      }

      try {
         VictoryTitle.Baked baked = VictoryTitle.bake(TITLE, key);
         if (this.titleTexture == -1) {
            this.titleTexture = TextureUtil.glGenTextures();
         }

         TextureUtil.uploadTextureImageAllocate(this.titleTexture, baked.image, true, true);
         this.titleKey = key;
         this.titleTextW = baked.textWidth;
         this.titleImgW = baked.image.getWidth();
         this.titleImgH = baked.image.getHeight();
         return true;
      } catch (Throwable throwable) {
         this.titleFailed = true;
         Client.LOGGER.warn("[AutoPlay] Victory title bake failed; falling back to the HUD font", throwable);
         return false;
      }
   }

   /** 方形头像（脸 + 帽子层），最近邻采样保持像素清晰，外面套金框。 */
   private void drawAvatar(float x, float y, float size, float alpha) {
      if (!(mc.player instanceof AbstractClientPlayer player)) {
         return;
      }

      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.disableAlpha();
      OpenGlHelper.glBlendFunc(770, 771, 1, 771);
      RenderUtil.bindHeadTexture(player.getSkin().body().texturePath());
      GL11.glColor4f(1.0F, 1.0F, 1.0F, clamp(alpha));
      drawSkinRegion(x, y, size, 8.0F);
      if (player.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.HAT)) {
         drawSkinRegion(x, y, size, 40.0F);
      }

      GlStateManager.resetColor();
   }

   /** 皮肤贴图 64x64 上 (u, 8) 起的 8x8 区域；u=8 为脸，u=40 为帽子层。 */
   private static void drawSkinRegion(float x, float y, float size, float u) {
      float u0 = u / 64.0F;
      float u1 = (u + 8.0F) / 64.0F;
      float v0 = 8.0F / 64.0F;
      float v1 = 16.0F / 64.0F;
      GL11.glBegin(GL11.GL_QUADS);
      GL11.glTexCoord2f(u0, v0);
      GL11.glVertex2f(x, y);
      GL11.glTexCoord2f(u0, v1);
      GL11.glVertex2f(x, y + size);
      GL11.glTexCoord2f(u1, v1);
      GL11.glVertex2f(x + size, y + size);
      GL11.glTexCoord2f(u1, v0);
      GL11.glVertex2f(x + size, y);
      GL11.glEnd();
   }

   private static void drawChevrons(float cx, float cy, float size, boolean right, int rgb, float alpha) {
      GL11.glBegin(GL11.GL_QUADS);
      for (float[] q : chevronQuads(cx, cy, size, right)) {
         setColor(rgb, alpha * q[8]);
         for (int i = 0; i < 8; i += 2) {
            GL11.glVertex2f(q[i], q[i + 1]);
         }
      }

      GL11.glEnd();
   }

   // ==== GL 辅助 ====

   private void beginShapes() {
      GlStateManager.disableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.disableAlpha();
      GlStateManager.disableCull();
      OpenGlHelper.glBlendFunc(770, 771, 1, 0);
      GlStateManager.shadeModel(GL11.GL_SMOOTH);
   }

   private void endShapes() {
      GlStateManager.shadeModel(GL11.GL_FLAT);
      GlStateManager.enableTexture2D();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      // 上面直接调了 glColor，GlStateManager 的颜色缓存已失步，字体的 color() 可能被跳过
      GlStateManager.resetColor();
   }

   private void restoreState() {
      GlStateManager.shadeModel(GL11.GL_FLAT);
      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      OpenGlHelper.glBlendFunc(770, 771, 1, 0);
      GlStateManager.enableAlpha();
      GlStateManager.enableCull();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.resetColor();
   }

   private static void setColor(int rgb, float alpha) {
      GL11.glColor4f((rgb >> 16 & 0xFF) / 255.0F, (rgb >> 8 & 0xFF) / 255.0F, (rgb & 0xFF) / 255.0F, clamp(alpha));
   }

   private static void fillRect(float x, float y, float w, float h, int rgb, float alpha) {
      if (w <= 0.0F || h <= 0.0F || alpha <= 0.0F) {
         return;
      }

      setColor(rgb, alpha);
      GL11.glBegin(GL11.GL_QUADS);
      GL11.glVertex2f(x, y);
      GL11.glVertex2f(x, y + h);
      GL11.glVertex2f(x + w, y + h);
      GL11.glVertex2f(x + w, y);
      GL11.glEnd();
   }

   /** 中间实色、两端各 STRIP_EDGE 渐隐到透明的横条。 */
   private static void fadedStrip(float x, float y, float w, float h, int rgb, float alpha) {
      if (w <= 0.0F || alpha <= 0.0F) {
         return;
      }

      float edge = w * STRIP_EDGE;
      float[] xs = {x, x + edge, x + w - edge, x + w};
      float[] as = {0.0F, alpha, alpha, 0.0F};
      GL11.glBegin(GL11.GL_QUAD_STRIP);
      for (int i = 0; i < xs.length; i++) {
         setColor(rgb, as[i]);
         GL11.glVertex2f(xs[i], y);
         GL11.glVertex2f(xs[i], y + h);
      }

      GL11.glEnd();
   }

   /**
    * 选一个让 getHeight() 约等于 targetHeight 的字号（取偶数），这样绘制时缩放≈1。
    * FontRenderer 的字形格子上限 127px，字号太大会直接抛 "Font size to large!"：
    * 上限取项目里实际用过的 30，再大靠 glScale 放大；建字体失败时退回 18。
    */
   private static FontRenderer fontFor(Fonts family, float targetHeight) {
      FontRenderer reference = family.get(18.0F);
      float perSize = Math.max(0.1F, reference.getHeight() / 18.0F);
      int size = Math.round(targetHeight / perSize / 2.0F) * 2;
      size = Math.max(6, Math.min(MAX_FONT_SIZE, size));
      try {
         return family.get((float)size);
      } catch (RuntimeException exception) {
         return reference;
      }
   }

   private static float capHeight(FontRenderer font) {
      return font.getSize() * 0.5F * 0.727F;
   }

   private static float capTopY(FontRenderer font, float top, float scale) {
      return top + (capHeight(font) - font.baselineDrop()) * scale;
   }

   private static void drawScaled(FontRenderer font, String text, float x, float y, float scale, int argb) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y, 0.0F);
      GlStateManager.scale(scale, scale, 1.0F);
      font.drawStringNoFormat(text, 0.0F, 0.0F, argb, false);
      GlStateManager.popMatrix();
   }

   private static int alphaByte(float alpha) {
      return Math.round(clamp(alpha) * 255.0F);
   }

   static int lerpColor(int from, int to, float t) {
      int r = Math.round((from >> 16 & 0xFF) + ((to >> 16 & 0xFF) - (from >> 16 & 0xFF)) * t);
      int g = Math.round((from >> 8 & 0xFF) + ((to >> 8 & 0xFF) - (from >> 8 & 0xFF)) * t);
      int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
      return r << 16 | g << 8 | b;
   }

   static float clamp(float v) {
      return v < 0.0F ? 0.0F : Math.min(v, 1.0F);
   }

   /** CSS ease-in = cubic-bezier(0.42, 0, 1, 1)，二次曲线最接近。 */
   static float easeIn(float t) {
      return t * t;
   }

   static float easeOut(float t) {
      float u = 1.0F - t;
      return 1.0F - u * u * u;
   }

   static float easeInOut(float t) {
      return t < 0.5F ? 4.0F * t * t * t : 1.0F - (float)Math.pow(-2.0F * t + 2.0F, 3.0) / 2.0F;
   }
}
