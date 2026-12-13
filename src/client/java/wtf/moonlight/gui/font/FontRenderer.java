package wtf.moonlight.gui.font;
import net.minecraft.network.chat.Component;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix3x2f;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.misc.NameHider;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.GradientUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * TTF font renderer (AWT rasterised glyph pages). 1.21 port: glyph pages are {@link DynamicTexture}s and
 * strings are submitted as one textured quad batch per glyph page through {@link Draw2D.QuadBatch}.
 * Layout, metrics and the public API are unchanged from the 1.8 client.
 */
public class FontRenderer {
   private static final int[] colorCode = new int[32];
   private final boolean antiAlias;
   private final byte[][] charwidth = new byte[256][];
   private final DynamicTexture[] textures = new DynamicTexture[256];
  /** 由 HUD 渲染在缩放元素期间置 true，结束后复位。 */
   public static boolean linearFilter;
  /** 调用方已自行按像素密度选了字号（DropdownFont）时置 true，跳过自动高清光栅。 */
   public static boolean selfRasterized;
   private final FontRenderContext context = new FontRenderContext(new AffineTransform(), true, true);
   private Font font = null;
   private Font fallbackFont = null;
   private float size = 0.0F;
   private int fontWidth = 0;
   private int fontHeight = 0;
  // 主字体自身的行高（不含 CJK 回退字体的膨胀），getHeight() 只应反映主字体
   private int primaryFontHeight = 0;
  // 纹理内共享基线相对主字体基线的下移量，绘制时要把主字体字形的 quad 往上抬回这个量
   private int baselineOffset = 0;
  // 字形格子上下各留的透明行，避免下伸部的最后一行抗锯齿像素落到下一行格子里
   private int cellPad = 0;
   private int textureWidth = 0;
   private int textureHeight = 0;
  // 纹理格子内（不含 cellPad）共享基线距格子顶部的距离 / 主字体 ascent
   private int cellBaseline = 0;
   private int primaryAscent = 0;
  /**
  * 按实际像素密度光栅化的高清副本（key = 光栅字号）。
  * 本体只在 1 GUI 单位 = 2 物理像素时纹素与像素 1:1；其它密度直接拉伸会发糊，
  * 这时改用 size × (像素密度 / 2) 的副本按 1:1 像素绘制。最多保留几份，旧的释放纹理。
  */
   private final LinkedHashMap<Float, FontRenderer> rasters = new LinkedHashMap<>(8, 0.75F, true);
   private final boolean isRaster;
   private long lastRasterCreate = 0L;
  /** 还没有副本的光栅字号 → {首次请求时间, 最近请求时间}；被持续请求（缩放停下）才生成。 */
   private final Map<Float, long[]> pendingRasters = new LinkedHashMap<>();
   private static final int MAX_RASTERS = 4;

   public final float drawCenteredString(String text, float x, float y, int color) {
      return this.drawString(text, x - this.getStringWidth(text) / 2.0F, y, color);
   }

   public final float drawCenteredString(String text, double x, double y, int color) {
      return this.drawString(text, (float)(x - this.getStringWidth(text) / 2.0), (float)y, color);
   }

   public final float drawCenteredStringNoFormat(String text, float x, float y, int color) {
      return this.drawStringNoFormat(text, x - this.getStringWidth(text) / 2.0F, y, color, false);
   }

   public final void drawCenteredStringWithShadow(String text, float x, float y, int color) {
      this.drawStringWithShadow(text, x - this.getStringWidth(text) / 2.0F, y, color);
   }

   public FontRenderer(Font font) {
      this(font, true, false);
   }

   public FontRenderer(Font font, boolean antiAlias) {
      this(font, antiAlias, false);
   }

   private FontRenderer(Font font, boolean antiAlias, boolean isRaster) {
      this.antiAlias = antiAlias;
      this.isRaster = isRaster;
      this.font = font;
      this.size = font.getSize2D();
      Rectangle2D maxBounds = font.getMaxCharBounds(this.context);
      this.primaryFontHeight = (int)Math.ceil(maxBounds.getHeight());
      this.fallbackFont = createCJKFallbackFont(this.size, font);
      Rectangle2D fallbackBounds = this.fallbackFont.getMaxCharBounds(this.context);
      this.initCells(maxBounds, fallbackBounds);
      this.initBaseline();
   }

  /** 直接从字体取 ascent，避免 FCL 的无屏幕 AWT 环境在 FontMetrics 中查询默认显示设备。 */
   private void initBaseline() {
      FontRenderContext baselineContext = new FontRenderContext(new AffineTransform(), this.antiAlias, true);
  // 与 AWT FontDesignMetrics.getAscent() 使用相同的取整，保持桌面端基线位置。
      this.primaryAscent = (int)(0.95F + this.font.getLineMetrics("Ag", baselineContext).getAscent());
      int fallbackAscent = (int)(0.95F + this.fallbackFont.getLineMetrics("Ag", baselineContext).getAscent());
      this.cellBaseline = Math.max(this.primaryAscent, fallbackAscent);
      this.baselineOffset = this.cellBaseline - this.primaryAscent;
   }

   private void initCells(Rectangle2D maxBounds, Rectangle2D fallbackBounds) {
      this.fontWidth = (int)Math.ceil(Math.max(maxBounds.getWidth(), Math.min(fallbackBounds.getWidth(), (double)(this.size * 1.2F))));
      this.cellPad = Math.max(1, Math.round(this.size / 12.0F));
      this.fontHeight = (int)Math.ceil(Math.max(maxBounds.getHeight(), Math.min(fallbackBounds.getHeight(), (double)(this.size * 1.6F)))) + this.cellPad * 2;
      if (this.fontWidth <= 127 && this.fontHeight <= 127) {
         this.textureWidth = this.resizeToOpenGLSupportResolution(this.fontWidth * 16);
         this.textureHeight = this.resizeToOpenGLSupportResolution(this.fontHeight * 16);
      } else {
         throw new IllegalArgumentException("Font size to large!");
      }
   }

   private static Font createCJKFallbackFont(float size, Font primary) {
      String primaryName = primary.getFontName().toLowerCase();
      boolean bold = primaryName.contains("bold") || primaryName.contains("900") || primaryName.contains("black") || primaryName.contains("semi");
  // 设备中文字体（雅黑 / PingFang / Noto CJK，都没有时用自带的 MiSans），粗细已在 cjkFallbackBase 里处理
      return FontSources.cjkFallbackBase(bold).deriveFont(size * 0.9F);
   }

  /** 字体被替换（下载完成）时释放这个渲染器和它的高清副本的字形纹理。 */
   void dispose() {
      for (FontRenderer raster : this.rasters.values()) {
         if (raster != this) {
            raster.releaseTextures();
         }
      }

      this.rasters.clear();
      this.releaseTextures();
   }

  /** NameHider 开启时替换名字。 */
   private static String fakeName(String text) {
      if (!Client.INSTANCE.isLoaded()) {
         return text;
      }
      NameHider nameHider = Client.INSTANCE.getModuleManager().getModule(NameHider.class);
      return nameHider != null && nameHider.isEnabled() ? nameHider.getFakeName(text) : text;
   }

   public final int getHeight() {
      return this.primaryFontHeight / 2;
   }

  /** drawString(.., y, ..) puts the main font's baseline at y + baselineDrop() in GUI units (1.8 FontRenderer.baselineDrop). */
   public final float baselineDrop() {
      return this.primaryAscent / 2.0F - 3.0F;
   }

  // ---- 字形批量绘制 ----
  // 一个字符串内同一字形页、同一过滤方式的字放进同一个 QuadBatch，换页时提交；drawString 结束时 endBatch。
   private static Draw2D.QuadBatch batch;
   private static DynamicTexture batchTexture;
   private static boolean batchLinear;

  /** 提交当前字形批次。 */
   private static void endBatch() {
      if (batch != null) {
         batch.submit();
         batch = null;
      }

      batchTexture = null;
   }

   private Draw2D.QuadBatch batchFor(int region, boolean linear) {
      DynamicTexture texture = this.getOrGenerateCharTexture(region);
      if (batch != null && texture == batchTexture && batchLinear == linear) {
         return batch;
      }

      endBatch();
      TextureSetup setup = TextureSetup.singleTexture(texture.getTextureView(),
         RenderSystem.getSamplerCache().getClampToEdge(linear ? FilterMode.LINEAR : FilterMode.NEAREST));
      batch = new Draw2D.QuadBatch(setup);
      batchTexture = texture;
      batchLinear = linear;
      return batch;
   }

  /** 在 drawString 的半单位坐标系里（1 局部单位 = 本体 1 纹素）画一个字，返回字宽。 */
   protected final int drawChar(char chr, float x, float y, int color) {
      int region = chr >> '\b';
      int id = chr & 255;
      int width = this.getOrGenerateCharWidthMap(region)[id];
  // 纹理内基线被 CJK 回退字体抬高过，这里把 quad 上移回去，保证主字体字形的位置与未加回退前一致
      float drawY = y - (float)this.baselineOffset - (float)this.cellPad;
      this.addGlyph(this.batchFor(region, linearFilter), id, width, x, drawY, width, this.fontHeight, color);
      return width;
   }

   private void addGlyph(Draw2D.QuadBatch quads, int id, int texWidth, float x, float y, float w, float h, int color) {
      int xTexCoord = (id & 15) * this.fontWidth;
      int yTexCoord = (id >> 4) * this.fontHeight;
      float u0 = (float)xTexCoord / this.textureWidth;
      float u1 = (float)(xTexCoord + texWidth) / this.textureWidth;
      float v0 = (float)yTexCoord / this.textureHeight;
      float v1 = (float)(yTexCoord + this.fontHeight) / this.textureHeight;
  // 半单位坐标 → GUI 坐标
      quads.add(x * 0.5F, y * 0.5F, (x + w) * 0.5F, (y + h) * 0.5F, u0, v0, u1, v1, color);
   }

  // ---- 高清光栅 ----
  // beginRaster 成功后的绘制参数：每基础单位多少像素、每光栅纹素多少像素、是否线性过滤、基线原点
   private static float rDensity;
   private static float rTexel;
   private static boolean rLinear;
   private static float rOriginX;
   private static float rOriginY;

  /**
  * 半单位坐标系（1 局部单位 = 本体 1 纹素）下，像素密度不是 1 纹素/像素时取按密度光栅化的副本。
  * 1.21 里密度直接由当前 pose 和 GUI 缩放算出（只处理无旋转、等比缩放）。返回 null 表示用本体。
  */
   private FontRenderer beginRaster(float x, float y) {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (this.isRaster || selfRasterized || g == null) {
         return null;
      }

      Matrix3x2f pose = new Matrix3x2f(g.pose());
      float m00 = pose.m00;
      float m11 = pose.m11;
      if (m00 <= 0.0F || Math.abs(pose.m01) > 1.0E-5F * m00 || Math.abs(pose.m10) > 1.0E-5F * m00 || Math.abs(m11 - m00) > 0.01F * m00) {
         return null;
      }

      int guiScale = Minecraft.getInstance().getWindow().getGuiScale();
      float d = m00 * guiScale * 0.5F;
      if (d < 0.05F || Math.abs(d - 1.0F) < 0.01F) {
         return null;
      }

      float want = this.size * d;
      float rs = Math.max(4.0F, Math.min(96.0F, Math.round(want * 4.0F) / 4.0F));
      FontRenderer raster = this.getRaster(rs);
      if (raster == this) {
         return null;
      }

  // 光栅字号与理想值只差 0.25 取整误差时按 1 纹素 = 1 像素画（最锐利）；被夹住或借用其他字号时按比例线性缩放
      float texel = d * this.size / raster.size;
      if (Math.abs(this.size * d - raster.size) <= 0.13F) {
         texel = 1.0F;
      }

      rDensity = d;
      rTexel = texel;
      rLinear = Math.abs(texel - 1.0F) > 0.01F;
  // 主字体基线在局部坐标里的位置，对齐到整像素
      float by = y + this.primaryAscent;
      float sx = (pose.m20 + x * 0.5F * m00) * guiScale;
      float sy = (pose.m21 + by * 0.5F * m11) * guiScale;
      float snapX = (Math.round(sx) - sx) / d;
      float snapY = (Math.round(sy) - sy) / d;
      rOriginX = x + snapX;
      rOriginY = by + snapY;
      return raster;
   }

  /** 用副本画一个字，返回本体的字宽（排版宽度保持不变，与 getStringWidth 一致）。 */
   private int drawRasterChar(FontRenderer raster, char chr, int offset, int color) {
      raster.drawGlyphAtBaseline(chr, Math.round(offset * rDensity), rTexel, rLinear, color);
      return this.getOrGenerateCharWidthMap(chr >> '\b')[chr & 255];
   }

  /** 以 rOrigin 为基线原点、1 单位 = 1 像素画字形，左边缘在 px。 */
   private void drawGlyphAtBaseline(char chr, float px, float texel, boolean linear, int color) {
      int region = chr >> '\b';
      int id = chr & 255;
      int width = this.getOrGenerateCharWidthMap(region)[id];
      float top = -(float)(this.cellPad + this.cellBaseline) * texel;
      float d = rDensity;
      this.addGlyph(this.batchFor(region, linear), id, width, rOriginX + px / d, rOriginY + top / d, width * texel / d, this.fontHeight * texel / d, color);
   }

  /**
  * 取（必要时生成）指定光栅字号的副本。返回 this 表示该字号生成失败，用本体。
  * 缩放动画期间密度每帧都在变：同一字号被连续请求 150ms（动画停下）才生成，其余帧借用最接近的已有副本。
  */
   private FontRenderer getRaster(float rs) {
      FontRenderer raster = this.rasters.get(rs);
      if (raster != null) {
         return raster;
      }

      long now = System.currentTimeMillis();
      long[] seen = this.pendingRasters.get(rs);
      if (seen == null || now - seen[1] > 100L) {
         if (this.pendingRasters.size() > 32) {
            this.pendingRasters.entrySet().removeIf(e -> now - e.getValue()[1] > 1000L);
         }

         seen = new long[]{now, now};
         this.pendingRasters.put(rs, seen);
      }

      seen[1] = now;
      boolean settled = now - seen[0] >= 150L;
      if (!this.rasters.isEmpty() && (!settled || now - this.lastRasterCreate < 250L)) {
         FontRenderer best = this;
         float bestDiff = Float.MAX_VALUE;
         for (Map.Entry<Float, FontRenderer> e : this.rasters.entrySet()) {
            float diff = Math.abs(e.getKey() - rs);
            if (diff < bestDiff) {
               bestDiff = diff;
               best = e.getValue();
            }
         }

         return best;
      }

      this.lastRasterCreate = now;
      this.pendingRasters.remove(rs);
      return this.createRaster(rs);
   }

  /**
  * 预先生成"按 GUI 缩放 scaleFactor 绘制时"会用到的高清副本，并预热 text 的字形。
  */
   public final void prewarmRaster(int scaleFactor, String text) {
      if (this.isRaster) {
         return;
      }

      float d = scaleFactor / 2.0F;
      if (Math.abs(d - 1.0F) >= 0.01F) {
         float rs = Math.max(4.0F, Math.min(96.0F, Math.round(this.size * d * 4.0F) / 4.0F));
         if (!this.rasters.containsKey(rs) && this.rasters.size() < MAX_RASTERS) {
            this.createRaster(rs);
         }
      }

      this.preload(text);
   }

   private FontRenderer createRaster(float rs) {
      FontRenderer raster;
      if (this.rasters.size() >= MAX_RASTERS) {
         Iterator<FontRenderer> it = this.rasters.values().iterator();
         FontRenderer eldest = it.next();
         it.remove();
         if (eldest != this) {
            eldest.releaseTextures();
         }
      }

      try {
         raster = new FontRenderer(this.font.deriveFont(rs), this.antiAlias, true);
      } catch (RuntimeException e) {
  // 字形格子超过 127（极大字号/图标字体）：记成 this，不再每帧重试
         raster = this;
      }

      this.rasters.put(rs, raster);
      return raster;
   }

   private void releaseTextures() {
      if (batchTexture != null) {
         endBatch();
      }
      for (int i = 0; i < this.textures.length; i++) {
         if (this.textures[i] != null) {
            this.textures[i].close();
            this.textures[i] = null;
         }
      }
   }

  /** 1.8 getName() returned a String; 1.21 returns a Component. */
   public int drawString(net.minecraft.network.chat.Component text, float x, float y, int color) {
      return this.drawString(text.getString(), x, y, color);
   }

   public void drawStringWithShadow(net.minecraft.network.chat.Component text, double x, double y, int color) {
      this.drawStringWithShadow(text.getString(), x, y, color);
   }

   public int drawString(String str, float x, float y, int color) {
      return this.drawString(str, x, y, color, false);
   }

   public void drawStringDynamic(String text, double x, double y, int tick1, int tick2) {
      this.drawStringDynamic(text, x, y, tick1, tick2, 1.0F);
   }

   public void drawStringDynamic(String text, double x, double y, int tick1, int tick2, float opacity) {
      GradientUtil.applyGradientHorizontal(
         (float)x,
         (float)y,
         this.getStringWidth(text),
         this.getHeight(),
         opacity,
         new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(tick1)),
         new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(tick2)),
         () -> this.drawString(text, (float)x, (float)y, -1, true)
      );
   }

   public int drawString(String str, double x, double y, int color) {
      return this.drawString(str, (float)x, (float)y, color, false);
   }

   public int drawStringNoFormat(String str, double x, double y, int color) {
      return this.drawString(str, (float)x, (float)y, color, false);
   }

   public final void drawStringWithShadowNoFormat(String str, float x, float y, int color) {
      this.drawStringNoFormat(str, x + 0.5F, y + 0.5F, color, true);
      this.drawStringNoFormat(str, x, y, color, false);
   }

   private static int argb(int rgb, int alpha) {
      return alpha << 24 | rgb & 0xFFFFFF;
   }

   public final int drawStringNoFormat(String str, float x, float y, int color, boolean darken) {
      str = str.replace("▬", "=");
      str = fakeName(str);

      y -= 2.0F;
      x *= 2.0F;
      y *= 2.0F;
      y -= 2.0F;
      int offset = 0;
      if (darken) {
         color = (color & 16579836) >> 2 | color & 0xFF000000;
      }

      int a = color >> 24 & 0xFF;
      if (a == 0) {
         a = 255;
      }

      int drawColor = argb(color, a);
      FontRenderer raster = this.beginRaster(x, y);
      char[] chars = str.toCharArray();

      try {
         for (int i = 0; i < chars.length; i++) {
            char chr = chars[i];
            if (chr == 167 && i != chars.length - 1) {
               i++;
            } else {
               offset += raster != null ? this.drawRasterChar(raster, chr, offset, drawColor) : this.drawChar(chr, x + offset, y, drawColor);
            }
         }
      } finally {
         endBatch();
      }

      return offset;
   }

   public final int drawString(String str, float x, float y, int color, boolean darken) {
      str = str.replace("▬", "=");
      str = fakeName(str);

      y -= 2.0F;
      x *= 2.0F;
      y *= 2.0F;
      y -= 2.0F;
      int offset = 0;
      if (darken) {
         color = (color & 16579836) >> 2 | color & 0xFF000000;
      }

      int a = color >> 24 & 0xFF;
      if (a == 0) {
         a = 255;
      }

      int drawColor = argb(color, a);
      FontRenderer raster = this.beginRaster(x, y);
      char[] chars = str.toCharArray();

      try {
         for (int i = 0; i < chars.length; i++) {
            char chr = chars[i];
            if (chr == 167 && i != chars.length - 1) {
               int code = "0123456789abcdef".indexOf(chars[++i]);
               if (code != -1) {
                  if (darken) {
                     code |= 16;
                  }

                  drawColor = argb(colorCode[code], a);
               }
            } else {
               offset += raster != null ? this.drawRasterChar(raster, chr, offset, drawColor) : this.drawChar(chr, x + offset, y, drawColor);
            }
         }
      } finally {
         endBatch();
      }

      return offset;
   }

   public float getMiddleOfBox(float height) {
      return height / 2.0F - this.getHeight() / 2.0F;
   }

   public final int getStringWidth(String text) {
      if (text == null) {
         return 0;
      } else {
         text = fakeName(text);

         int width = 0;
         char[] currentData = text.toCharArray();
         int size = text.length();

         for (int i = 0; i < size; i++) {
            char chr = currentData[i];
            char character = text.charAt(i);
            if (character == 167) {
               i++;
            } else {
               width += this.getOrGenerateCharWidthMap(chr >> '\b')[chr & 255];
            }
         }

         return width / 2;
      }
   }

   public final float getSize() {
      return this.size;
   }

  /**
  * 提前生成这段文字用到的字宽表和字形贴图页（每页 256 个字形，第一次用到时要光栅化、上传）。
  */
   public final void preload(String text) {
  // 生成贴图要在渲染线程
      if (text == null || !RenderSystem.isOnRenderThread()) {
         return;
      }

      for (int i = 0; i < text.length(); i++) {
         char chr = text.charAt(i);
         if (chr == 167) {
            i++;
         } else {
            this.getOrGenerateCharWidthMap(chr >> '\b');
            this.getOrGenerateCharTexture(chr >> '\b');
         }
      }

      for (FontRenderer raster : this.rasters.values()) {
         if (raster != this) {
            raster.preload(text);
         }
      }
   }

   private BufferedImage generateCharImage(int id) {
      int offset = id << 8;
      BufferedImage img = new BufferedImage(this.textureWidth, this.textureHeight, 2);
      Graphics2D g = (Graphics2D)img.getGraphics();
      if (this.antiAlias) {
         g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
         g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      }

      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setColor(Color.WHITE);
      int baseline = this.cellBaseline;

      for (int y = 0; y < 16; y++) {
         for (int x = 0; x < 16; x++) {
            char chr = (char)(y << 4 | x | offset);
            Font drawFont = this.font.canDisplay(chr) ? this.font : this.fallbackFont;
            g.setFont(drawFont);
            g.drawString(String.valueOf(chr), x * this.fontWidth, y * this.fontHeight + this.cellPad + baseline);
         }
      }

      g.dispose();
      return img;
   }

   private DynamicTexture generateCharTexture(int id) {
      BufferedImage img = this.generateCharImage(id);
      NativeImage image = new NativeImage(this.textureWidth, this.textureHeight, false);
      int[] argb = img.getRGB(0, 0, this.textureWidth, this.textureHeight, null, 0, this.textureWidth);
      for (int py = 0; py < this.textureHeight; py++) {
         for (int px = 0; px < this.textureWidth; px++) {
            image.setPixel(px, py, argb[py * this.textureWidth + px]);
         }
      }

      String name = "moonlight font " + this.font.getFontName() + " " + this.size + " #" + id;
      return new DynamicTexture(() -> name, image);
   }

   private DynamicTexture getOrGenerateCharTexture(int id) {
      return this.textures[id] == null ? (this.textures[id] = this.generateCharTexture(id)) : this.textures[id];
   }

   private int resizeToOpenGLSupportResolution(int size) {
      int power = 0;

      while (size > 1 << power) {
         power++;
      }

      return 1 << power;
   }

   private byte[] generateCharWidthMap(int id) {
      int offset = id << 8;
      byte[] widthmap = new byte[256];

      for (int i = 0; i < widthmap.length; i++) {
         char chr = (char)(i | offset);
         Font widthFont = this.font.canDisplay(chr) ? this.font : this.fallbackFont;
  // Font.getStringBounds() 内部同样会走 FontDesignMetrics，显式 FRC 也不能避免屏幕查询。
         widthmap[i] = (byte)Math.ceil(widthFont.createGlyphVector(this.context, String.valueOf(chr)).getLogicalBounds().getWidth());
      }

      return widthmap;
   }

   private final byte[] getOrGenerateCharWidthMap(int id) {
      return this.charwidth[id] == null ? (this.charwidth[id] = this.generateCharWidthMap(id)) : this.charwidth[id];
   }

   public final void drawStringWithShadow(String newstr, float i, float i1, int rgb) {
      this.drawString(newstr, i + 0.5F, i1 + 0.5F, rgb, true);
      this.drawString(newstr, i, i1, rgb);
   }

   public final void drawLimitedString(String text, float x, float y, int color, float maxWidth) {
      this.drawLimitedStringWithAlpha(text, x, y, color, (color >> 24 & 0xFF) / 255.0F, maxWidth);
   }

  /** 1.8 版在 0.5 缩放矩阵里逐字调用 drawString；这里把坐标换回 GUI 单位后逐字画，结果一致。 */
   public final void drawLimitedStringWithAlpha(String text, float x, float y, int color, float alpha, float maxWidth) {
      x *= 2.0F;
      y *= 2.0F;
      float originalX = x;
      float curWidth = 0.0F;
      int currentColor = color;
      text = fakeName(text);

      char[] characters = text.toCharArray();
      int index = 0;

      for (char c : characters) {
         if (c == '\r') {
            x = originalX;
         }

         if (c == '\n') {
            y += this.getHeight() * 2.0F;
         }

         if (c == 167 || index != 0 && index != characters.length - 1 && characters[index - 1] == 167) {
            if (c == ' ') {
               x += this.getStringWidth(" ");
            } else if (c == 167 && index != characters.length - 1) {
               int codeIndex = "0123456789abcdefklmnor".indexOf(text.charAt(index + 1));
               if (codeIndex < 0) {
                  continue;
               }

               if (codeIndex < 16) {
                  currentColor = colorCode[codeIndex];
               } else if (codeIndex == 21) {
                  currentColor = Color.WHITE.getRGB();
               }
            }
         } else {
            if (index >= 1 && characters[index - 1] == 167) {
               continue;
            }

            this.drawString(Character.toString(c), x * 0.5F, y * 0.5F, ColorUtil.reAlpha(new Color(currentColor), (int)alpha).getRGB(), false);
            curWidth += this.getStringWidth(Character.toString(c)) * 2.0F;
            x += this.getStringWidth(Character.toString(c)) * 2.0F;
            if (curWidth > maxWidth) {
               break;
            }
         }

         index++;
      }
   }

   public final void drawOutlinedString(String str, float x, float y, int internalCol, int externalCol) {
      this.drawString(str, x - 0.5F, y, externalCol);
      this.drawString(str, x + 0.5F, y, externalCol);
      this.drawString(str, x, y - 0.5F, externalCol);
      this.drawString(str, x, y + 0.5F, externalCol);
      this.drawString(str, x, y, internalCol);
   }

   public void drawStringWithShadow(String z, double x, double positionY, int mainTextColor) {
      this.drawStringWithShadow(z, (float)x, (float)positionY, mainTextColor);
   }

   public void drawCenteredStringWithOutline(String text, double x, double y, int color) {
      this.drawCenteredString(text, x - 0.5, y, 0);
      this.drawCenteredString(text, x + 0.5, y, 0);
      this.drawCenteredString(text, x, y - 0.5, 0);
      this.drawCenteredString(text, x, y + 0.5, 0);
      this.drawCenteredString(text, x, y, color);
   }

   public void drawCenteredStringWithOutline(String text, double x, double y, int color, int outlineColor) {
      this.drawCenteredString(text, x - 0.5, y, outlineColor);
      this.drawCenteredString(text, x + 0.5, y, outlineColor);
      this.drawCenteredString(text, x, y - 0.5, outlineColor);
      this.drawCenteredString(text, x, y + 0.5, outlineColor);
      this.drawCenteredString(text, x, y, color);
   }

   public float drawStringWithShadow(String text, double x, double y, double sWidth, int color) {
      float shadowWidth = this.drawString(text, (float)(x + sWidth), (float)(y + sWidth), color, true);
      return Math.max(shadowWidth, (float)this.drawString(text, (float)x, (float)y, color, false));
   }

   public void drawScaledString(String text, double x, double y, double scale, int color) {
      GuiGraphicsExtractor g = RenderContext.graphics();
      if (g == null) {
         return;
      }
      g.pose().pushMatrix();
      g.pose().translate((float)x, (float)y);
      g.pose().scale((float)scale, (float)scale);
      this.drawStringWithShadow(text, 0.0F, 0.0F, color);
      g.pose().popMatrix();
   }

   public void drawGradientWithShadow(String text, float x, float y, GradientApplier colorSupplier) {
      char[] string = text.toCharArray();
      int index = 0;

      for (char ch : string) {
         if (ch != 167) {
            index++;
            String character = String.valueOf(ch);
            this.drawString(character, x, y, colorSupplier.colour(index).getRGB(), true);
            x += this.getStringWidth(character);
         }
      }
   }

   public String trimStringToWidth(String p_trimStringToWidth_1_, int p_trimStringToWidth_2_) {
      return this.trimStringToWidth(p_trimStringToWidth_1_, p_trimStringToWidth_2_, false);
   }

   public String trimStringToWidth(String p_trimStringToWidth_1_, int p_trimStringToWidth_2_, boolean p_trimStringToWidth_3_) {
      StringBuilder stringbuilder = new StringBuilder();
      int i = 0;
      int j = p_trimStringToWidth_3_ ? p_trimStringToWidth_1_.length() - 1 : 0;
      int k = p_trimStringToWidth_3_ ? -1 : 1;
      boolean flag = false;
      boolean flag2 = false;

      for (int l = j; l >= 0 && l < p_trimStringToWidth_1_.length() && i < p_trimStringToWidth_2_; l += k) {
         char c0 = p_trimStringToWidth_1_.charAt(l);
         int i2 = this.getStringWidth(String.valueOf(c0));
         if (flag) {
            flag = false;
            if (c0 == 'l' || c0 == 'L') {
               flag2 = true;
            } else if (c0 == 'r' || c0 == 'R') {
               flag2 = false;
            }
         } else if (i2 < 0) {
            flag = true;
         } else {
            i += i2;
            if (flag2) {
               i++;
            }
         }

         if (i > p_trimStringToWidth_2_) {
            break;
         }

         if (p_trimStringToWidth_3_) {
            stringbuilder.insert(0, c0);
         } else {
            stringbuilder.append(c0);
         }
      }

      return stringbuilder.toString();
   }

   static {
      for (int i = 0; i < 32; i++) {
         int base = (i >> 3 & 1) * 85;
         int r = (i >> 2 & 1) * 170 + base;
         int g = (i >> 1 & 1) * 170 + base;
         int b = (i & 1) * 170 + base;
         if (i == 6) {
            r += 85;
         }

         if (i >= 16) {
            r /= 4;
            g /= 4;
            b /= 4;
         }

         colorCode[i] = (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF;
      }
   }
}
