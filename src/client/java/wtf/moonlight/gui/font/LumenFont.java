package wtf.moonlight.gui.font;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;
import wtf.moonlight.Client;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * Lumen 的 GlyphPageFontRenderer + GlyphPage 对齐（只保留颜色码，粗/斜/下划线等样式 Lumen 的 UI 里没用到）。
 * 两种来源与 Lumen 相同：
 * - createUseCache("siyuan", 18)：预渲染的思源黑体字形。原图 7168² 一张约 200MB 显存，这里由 _tmp/lumen_repack.py
 *  按每 256 个字符一页重新打包（字形像素原样），用到哪页才上传哪页；
 * - create(Font)：运行时用 AWT 把 ASCII 0~255 画进一张纹理（regular / opensans）。
 * 字形坐标是 2 倍单位（drawString 里 glScaled 0.5），每个字形宽度含 8px 余量，前进量 = 宽 - 8。
 * 26.2：页面是 DynamicTexture，字形按页批量提交给 Draw2D.QuadBatch（线性过滤，与 Lumen 的 GL_LINEAR 相同）。
 */
public final class LumenFont {
   private static final Map<String, LumenFont> CACHE = new HashMap<>();
   private static final int[] COLOR_CODE = new int[32];
   private final String name;
   private final boolean paged;
  // 每个字符：x, y, w, h（分页模式下 y = -1 表示只有前进量没有像素）
   private final short[] gx = new short[65536];
   private final short[] gy = new short[65536];
   private final short[] gw = new short[65536];
   private final short[] gh = new short[65536];
   private int maxFontHeight;
   private int texSize;
   private DynamicTexture texture;
   private final DynamicTexture[] pageTex = new DynamicTexture[256];
   private final boolean[] pageTried = new boolean[256];
   private final int[] pageW = new int[256];
   private final int[] pageH = new int[256];
   private final Map<String, Integer> widthCache = new HashMap<>();
   private float posX;
   private float posY;
   private int curColor = -1;
   private Draw2D.QuadBatch batch;
   private DynamicTexture batchTexture;

   static {
      for (int i = 0; i < 32; ++i) {
         int j = (i >> 3 & 1) * 85;
         int k = (i >> 2 & 1) * 170 + j;
         int l = (i >> 1 & 1) * 170 + j;
         int i1 = (i & 1) * 170 + j;
         if (i == 6) {
            k += 85;
         }

         if (i >= 16) {
            k /= 4;
            l /= 4;
            i1 /= 4;
         }

         COLOR_CODE[i] = (k & 255) << 16 | (l & 255) << 8 | i1 & 255;
      }
   }

   private LumenFont(String name, boolean paged) {
      this.name = name;
      this.paged = paged;
   }

  /** FontManager.siyuan18 等：预渲染字形。 */
   public static LumenFont cached(String name, int size) {
      return CACHE.computeIfAbsent(name + size, k -> {
         LumenFont f = new LumenFont(k, true);
         f.loadIndex();
         return f;
      });
   }

  /** FontManager.opensans14 / regular16 等：GlyphPageFontRenderer.create(getFont(file, size))。 */
   public static LumenFont ttf(String file, int size) {
      return CACHE.computeIfAbsent(file + "@" + size, k -> {
         LumenFont f = new LumenFont(k, false);
         f.generate(file, size);
         return f;
      });
   }

   private static InputStream resource(String path) {
      return Client.class.getResourceAsStream("/assets/" + Client.RESOURCE_ID + "/font/lumen/" + path);
   }

   private void loadIndex() {
      try (DataInputStream in = new DataInputStream(new BufferedInputStream(resource(this.name + ".idx")))) {
         short h = in.readShort();
         this.maxFontHeight = h;
         for (int i = 0; i < 65536; i++) {
            this.gx[i] = in.readShort();
            this.gy[i] = in.readShort();
            this.gw[i] = in.readShort();
            this.gh[i] = h;
         }
      } catch (Exception e) {
         throw new RuntimeException("Unable to load Lumen font " + this.name, e);
      }
   }

   private DynamicTexture page(int block) {
      if (this.pageTried[block]) {
         return this.pageTex[block];
      }

      this.pageTried[block] = true;
      try (InputStream in = resource(String.format("%s_%02x.png", this.name, block))) {
         if (in != null) {
            BufferedImage gray = ImageIO.read(in);
            BufferedImage img = new BufferedImage(gray.getWidth(), gray.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < gray.getHeight(); y++) {
               for (int x = 0; x < gray.getWidth(); x++) {
                  int a = gray.getRaster().getSample(x, y, 0);
                  img.setRGB(x, y, a << 24 | 0xFFFFFF);
               }
            }

            this.pageW[block] = img.getWidth();
            this.pageH[block] = img.getHeight();
            this.pageTex[block] = upload(this.name + "_" + block, img);
         }
      } catch (Exception e) {
         e.printStackTrace();
      }

      return this.pageTex[block];
   }

  /** GlyphPage.generateGlyphPage(ascii_chars)，antiAliasing / fractionalMetrics 都开。 */
   private void generate(String file, int size) {
      Font font;
      try (InputStream in = resource(file + ".ttf")) {
         font = Font.createFont(Font.PLAIN, in).deriveFont(Font.PLAIN, (float)size);
      } catch (Exception e) {
         font = new Font("Arial", Font.PLAIN, 0).deriveFont((float)size);
      }

      FontRenderContext frc = new FontRenderContext(new AffineTransform(), true, true);
      double maxWidth = -1.0;
      double maxHeight = -1.0;
      for (int ch = 0; ch < 256; ch++) {
         Rectangle2D bounds = font.createGlyphVector(frc, Character.toString((char)ch)).getLogicalBounds();
         maxWidth = Math.max(maxWidth, bounds.getWidth());
         maxHeight = Math.max(maxHeight, bounds.getHeight());
      }

      maxWidth += 2.0;
      maxHeight += 2.0;
      this.texSize = (int)Math.ceil(
            Math.max(Math.ceil(Math.sqrt(maxWidth * maxWidth * 256.0) / maxWidth), Math.ceil(Math.sqrt(maxHeight * maxHeight * 256.0) / maxHeight))
  * Math.max(maxWidth, maxHeight)
         )
         + 1;
      BufferedImage img = new BufferedImage(this.texSize, this.texSize, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = (Graphics2D)img.getGraphics();
      g.setFont(font);
      g.setColor(new Color(255, 255, 255, 0));
      g.fillRect(0, 0, this.texSize, this.texSize);
      g.setColor(Color.white);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
  // FontMetrics / Font.getStringBounds 会查询默认屏幕设备；FCL 的 AWT 环境可能没有屏幕。
      int ascent = (int)(0.95F + font.getLineMetrics("Ag", frc).getAscent());
      int rowHeight = 0;
      int px = 0;
      int py = 1;
      for (int ch = 0; ch < 256; ch++) {
         Rectangle2D bounds = font.createGlyphVector(frc, Character.toString((char)ch)).getLogicalBounds();
         int w = bounds.getBounds().width + 8;
         int h = bounds.getBounds().height;
         if (px + w >= this.texSize) {
            px = 0;
            py += rowHeight;
            rowHeight = 0;
         }

         this.gx[ch] = (short)px;
         this.gy[ch] = (short)py;
         this.gw[ch] = (short)w;
         this.gh[ch] = (short)h;
         this.maxFontHeight = Math.max(this.maxFontHeight, h);
         rowHeight = Math.max(rowHeight, h);
         g.drawString(Character.toString((char)ch), px + 2, py + ascent);
         px += w;
      }

      g.dispose();
      this.pendingImage = img;
   }

   private BufferedImage pendingImage;

   private DynamicTexture texture() {
      if (this.texture == null && this.pendingImage != null) {
         this.texture = upload(this.name, this.pendingImage);
         this.pendingImage = null;
      }

      return this.texture;
   }

  /** 1.8 TextureUtil.uploadTextureImageAllocate(blur = true)：ARGB 图上传为纹理。 */
   private static DynamicTexture upload(String label, BufferedImage img) {
      NativeImage image = new NativeImage(img.getWidth(), img.getHeight(), false);
      for (int y = 0; y < img.getHeight(); y++) {
         for (int x = 0; x < img.getWidth(); x++) {
            image.setPixel(x, y, img.getRGB(x, y));
         }
      }

      return new DynamicTexture(() -> "EdMoonlight Lumen font " + label, image);
   }

   private Draw2D.QuadBatch batchFor(DynamicTexture texture) {
      if (this.batch != null && this.batchTexture == texture) {
         return this.batch;
      }

      this.flush();
      this.batch = new Draw2D.QuadBatch(TextureSetup.singleTexture(texture.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)));
      this.batchTexture = texture;
      return this.batch;
   }

   private void flush() {
      if (this.batch != null) {
         this.batch.submit();
         this.batch = null;
      }

      this.batchTexture = null;
   }

  /** ASCII 页里没有的字符退回 '?'（GlyphPage.drawChar）。 */
   private int glyph(char ch) {
      if (!this.paged && ch > 255) {
         return '?';
      }

      return ch;
   }

   private float drawChar(char ch, float x, float y) {
      int c = this.glyph(ch);
      int w = this.gw[c];
      if (w <= 0) {
         return 0.0F;
      }

      int h = this.gh[c];
      float u0;
      float v0;
      float u1;
      float v1;
      DynamicTexture tex;
      if (this.paged) {
         if (this.gy[c] < 0) {
            return w - 8;
         }

         tex = this.page(c >> 8);
         if (tex == null) {
            return w - 8;
         }

         u0 = this.gx[c] / (float)this.pageW[c >> 8];
         v0 = this.gy[c] / (float)this.pageH[c >> 8];
         u1 = (this.gx[c] + w) / (float)this.pageW[c >> 8];
         v1 = (this.gy[c] + h) / (float)this.pageH[c >> 8];
      } else {
         tex = this.texture();
         if (tex == null) {
            return w - 8;
         }

         u0 = this.gx[c] / (float)this.texSize;
         v0 = this.gy[c] / (float)this.texSize;
         u1 = (this.gx[c] + w) / (float)this.texSize;
         v1 = (this.gy[c] + h) / (float)this.texSize;
      }

  // 两个三角形 = 一个四边形；坐标是 2 倍单位，这里换回 GUI 单位（1.8 glScaled(0.5)）
      this.batchFor(tex).add(x * 0.5F, y * 0.5F, (x + w) * 0.5F, (y + h) * 0.5F, u0, v0, u1, v1, this.curColor);
      return w - 8;
   }

  /** processStringNoCache。 */
   private static String process(String text) {
      if (text == null) {
         return "";
      }

      StringBuilder sb = new StringBuilder(text.length());
      for (char c : text.toCharArray()) {
         if ((c < 50000 || c > 60000) && c != 9917) {
            sb.append(c);
         }
      }

      return sb.toString().replace("\247r", "").replace('▬', '=').replace('❤', '♥').replace('✦', '·');
   }

   public int drawStringWithShadow(String text, float x, float y, int color) {
      return this.drawString(text, x, y, color, true);
   }

   public int drawString(String text, float x, float y, int color) {
      return this.drawString(text, x, y, color, false);
   }

   public int drawString(String text, float x, float y, int color, boolean shadow) {
      if (RenderContext.graphics() == null) {
         return this.getStringWidth(text);
      }

      int i;
      if (shadow) {
         i = this.render(text, x + 0.5F, y + 0.5F, color, true);
         i = Math.max(i, this.render(text, x, y, color, false));
      } else {
         i = this.render(text, x, y, color, false);
      }

      return i;
   }

   private int render(String text, float x, float y, int color, boolean shadow) {
      text = process(text);
      if ((color & 0xFC000000) == 0) {
         color |= 0xFF000000;
      }

      if (shadow) {
         color = (color & 0xFCFCFC) >> 2 | color & 0xFF000000;
      }

      float r = (color >> 16 & 255) / 255.0F;
      float g = (color >> 8 & 255) / 255.0F;
      float b = (color & 255) / 255.0F;
      float a = (color >> 24 & 255) / 255.0F;
      int alpha = color >>> 24 & 255;
      this.curColor = color;
      this.posX = x * 2.0F;
      this.posY = y * 2.0F;
      for (int i = 0; i < text.length(); ++i) {
         char c0 = text.charAt(i);
         if (c0 == 167 && i + 1 < text.length()) {
            int i1 = "0123456789abcdefklmnor".indexOf(Character.toLowerCase(text.charAt(i + 1)));
            if (i1 < 16) {
               if (i1 < 0) {
                  i1 = 15;
               }

               if (shadow) {
                  i1 += 16;
               }

               int j1 = COLOR_CODE[i1];
               this.curColor = alpha << 24 | j1 & 0xFFFFFF;
            } else if (i1 == 21) {
               this.curColor = color;
            }

            ++i;
         } else {
            this.posX += this.drawChar(c0, this.posX, this.posY);
         }
      }

      this.flush();
      return (int)(this.posX / 4.0F);
   }

   public int getFontHeight() {
      return this.maxFontHeight / 2;
   }

   public int getStringWidth(String text) {
      if (text == null) {
         return 0;
      }

      Integer cached = this.widthCache.get(text);
      if (cached != null) {
         return cached;
      }

      String s = text.replaceAll("\247.", "");
      int width = 0;
      for (int i = 0; i < s.length(); i++) {
         width += Math.max(0, this.gw[this.glyph(s.charAt(i))] - 8);
      }

      width /= 2;
      if (this.widthCache.size() > 2048) {
         this.widthCache.clear();
      }

      this.widthCache.put(text, width);
      return width;
   }
}
