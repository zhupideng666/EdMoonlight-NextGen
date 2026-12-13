package wtf.moonlight.module.impl.visual;

import net.minecraft.client.Minecraft;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * DeadEffect 的连杀播报：FPS 击杀勋章风格（DOUBLE KILL / KILLING SPREE ...）。
 *
 * 构图（自上而下）：像素勋章 → 中文主标题 → 英文小字 → 连杀数像素块。
 * 勋章按档位换图案：骷髅（2-3）→ 交叉双刀（4）→ 火焰骷髅（5-6）→ 皇冠骷髅（7+）。
 * 中文标题用原版字体画（它的中文本身是像素点阵），按整数倍放大，所以和其它像素元素对齐不糊。
 * 全部是整数像素格，不用圆角、渐变和描边。出场时徽章砸下（缩放回弹 + 横向抖动 + 白色闪光 + 八向像素火星），
 * 这就是"打击感"的主要来源。
 *
 * 计数在收到服务器重生包或切换世界时清零（由 DeadEffect 调用 {@link #reset()}）。
 */
public final class KillStreak {
   private static final int GLYPH_W = 5;
   private static final int GLYPH_H = 7;
   private static final long LIFE_MS = 2200L;
   private static final long IN_MS = 180L;
   private static final long OUT_MS = 460L;

   private static final String CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 +-!";
   /** 每个字模 7 行、每行 5 位，'/' 分隔。 */
   private static final String[] GLYPHS = {
      "01110/10001/10001/11111/10001/10001/10001", // A
      "11110/10001/10001/11110/10001/10001/11110", // B
      "01110/10001/10000/10000/10000/10001/01110", // C
      "11110/10001/10001/10001/10001/10001/11110", // D
      "11111/10000/10000/11110/10000/10000/11111", // E
      "11111/10000/10000/11110/10000/10000/10000", // F
      "01110/10001/10000/10111/10001/10001/01111", // G
      "10001/10001/10001/11111/10001/10001/10001", // H
      "11111/00100/00100/00100/00100/00100/11111", // I
      "00111/00010/00010/00010/00010/10010/01100", // J
      "10001/10010/10100/11000/10100/10010/10001", // K
      "10000/10000/10000/10000/10000/10000/11111", // L
      "10001/11011/10101/10101/10001/10001/10001", // M
      "10001/11001/10101/10011/10001/10001/10001", // N
      "01110/10001/10001/10001/10001/10001/01110", // O
      "11110/10001/10001/11110/10000/10000/10000", // P
      "01110/10001/10001/10001/10101/10010/01101", // Q
      "11110/10001/10001/11110/10100/10010/10001", // R
      "01111/10000/10000/01110/00001/00001/11110", // S
      "11111/00100/00100/00100/00100/00100/00100", // T
      "10001/10001/10001/10001/10001/10001/01110", // U
      "10001/10001/10001/10001/10001/01010/00100", // V
      "10001/10001/10001/10101/10101/11011/10001", // W
      "10001/10001/01010/00100/01010/10001/10001", // X
      "10001/10001/01010/00100/00100/00100/00100", // Y
      "11111/00001/00010/00100/01000/10000/11111", // Z
      "01110/10011/10101/10101/10101/11001/01110", // 0
      "00100/01100/00100/00100/00100/00100/01110", // 1
      "01110/10001/00001/00110/01000/10000/11111", // 2
      "11111/00010/00100/00010/00001/10001/01110", // 3
      "00010/00110/01010/10010/11111/00010/00010", // 4
      "11111/10000/11110/00001/00001/10001/01110", // 5
      "00110/01000/10000/11110/10001/10001/01110", // 6
      "11111/00001/00010/00100/01000/01000/01000", // 7
      "01110/10001/10001/01110/10001/10001/01110", // 8
      "01110/10001/10001/01111/00001/00010/01100", // 9
      "00000/00000/00000/00000/00000/00000/00000", // space
      "00000/00100/00100/11111/00100/00100/00000", // +
      "00000/00000/00000/11111/00000/00000/00000", // -
      "00100/00100/00100/00100/00100/00000/00100"  // !
   };

   /** 字模拆好的行数组，避免每帧对字符串 split。 */
   private static final byte[][][] BITS = new byte[GLYPHS.length][GLYPH_H][GLYPH_W];

   /** 徽章外形 13×12：'#' 是盾牌像素。 */
   private static final String[] PLATE = {
      "...#######...",
      "..#########..",
      ".###########.",
      "#############",
      "#############",
      "#############",
      "#############",
      "#############",
      "#############",
      "#############",
      ".###########.",
      "..#########.."
   };
   /** 勋章内图 9×9：'#' 骨白，'o' 深色空洞（眼窝），'x' 档位主色。 */
   private static final String[] SKULL = {
      ".#######.",
      "#########",
      "#########",
      "##oo#oo##",
      "##oo#oo##",
      "#########",
      ".#######.",
      ".#.#.#.#.",
      "..#.#.#.."
   };
   private static final String[] SWORDS = {
      "#.......#",
      ".#.....#.",
      "..#...#..",
      "...#.#...",
      "....#....",
      "...#.#...",
      "xx#...#xx",
      "xx.....xx",
      "x.......x"
   };
   private static final String[] FLAME_SKULL = {
      "....x....",
      "...xx.x..",
      "..xxx#x..",
      ".xx###xx.",
      ".x#####x.",
      "x##o#o##x",
      "x#######x",
      ".x#.#.#x.",
      "..xxxxx.."
   };
   private static final String[] CROWN_SKULL = {
      "x...x...x",
      "xx.xxx.xx",
      "xxxxxxxxx",
      ".#######.",
      "##oo#oo##",
      "##oo#oo##",
      "#########",
      ".#.#.#.#.",
      "..#.#.#.."
   };

   static {
      for (int g = 0; g < GLYPHS.length; g++) {
         String[] rows = GLYPHS[g].split("/");
         for (int row = 0; row < GLYPH_H; row++) {
            for (int col = 0; col < GLYPH_W; col++) {
               BITS[g][row][col] = (byte)(rows[row].charAt(col) == '1' ? 1 : 0);
            }
         }
      }
   }

   private int kills;
   private String title = "";
   private String subtitle = "";
   private String[] art = SKULL;
   private int tierColor = 0xFFFFFFFF;
   private long startedAt;
   private boolean active;

   /** 一次击杀；第一杀不出横幅（连杀从第二杀开始）。 */
   public void onKill() {
      this.kills++;
      if (this.kills < 2) {
         return;
      }

      this.showBanner();
   }

   public void reset() {
      this.kills = 0;
      this.active = false;
      this.title = "";
      this.subtitle = "";
   }

   public int kills() {
      return this.kills;
   }

   public boolean isActive() {
      return this.active;
   }

   /** 测试用：直接摆出某一连杀的横幅。 */
   public void show(int streak) {
      this.kills = Math.max(1, streak);
      if (this.kills < 2) {
         this.reset();
         return;
      }

      this.showBanner();
   }

   private void showBanner() {
      this.title = titleFor(this.kills);
      this.subtitle = subtitleFor(this.kills);
      this.art = artFor(this.kills);
      this.tierColor = colorFor(this.kills);
      this.startedAt = System.currentTimeMillis();
      this.active = true;
   }

   private static String titleFor(int n) {
      return switch (n) {
         case 2 -> "双杀";
         case 3 -> "三连杀";
         case 4 -> "四连杀";
         case 5 -> "大杀特杀";
         case 6 -> "杀人如麻";
         case 7 -> "无人能挡";
         case 8 -> "超神";
         default -> "传说";
      };
   }

   private static String subtitleFor(int n) {
      return switch (n) {
         case 2 -> "DOUBLE KILL";
         case 3 -> "TRIPLE KILL";
         case 4 -> "MULTI KILL";
         case 5 -> "KILLING SPREE";
         case 6 -> "RAMPAGE";
         case 7 -> "UNSTOPPABLE";
         case 8 -> "GODLIKE";
         default -> "LEGENDARY";
      };
   }

   private static String[] artFor(int n) {
      if (n >= 7) {
         return CROWN_SKULL;
      }

      if (n >= 5) {
         return FLAME_SKULL;
      }

      return n == 4 ? SWORDS : SKULL;
   }

   /** FPS 击杀提示的档位配色：白 → 青 → 绿 → 黄 → 橙 → 红。 */
   private static int colorFor(int n) {
      return switch (n) {
         case 2 -> 0xFFF2F6FF;
         case 3 -> 0xFF8CF0FF;
         case 4 -> 0xFF7DFFB0;
         case 5 -> 0xFFFFD84A;
         case 6 -> 0xFFFFA23E;
         case 7 -> 0xFFFF7A3D;
         case 8 -> 0xFFFF4D5E;
         default -> 0xFFFF2D2D;
      };
   }

   public void render(Render2DEvent event, float scale) {
      if (!this.active || event.graphics() == null || event.scaledResolution() == null) {
         return;
      }

      long now = System.currentTimeMillis();
      long elapsed = now - this.startedAt;
      if (elapsed < 0L || elapsed > LIFE_MS) {
         this.active = false;
         return;
      }

      float in = clamp01(elapsed / (float)IN_MS);
      float out = elapsed > LIFE_MS - OUT_MS ? (elapsed - (LIFE_MS - OUT_MS)) / (float)OUT_MS : 0.0F;
      float alpha = in * (1.0F - clamp01(out));
      if (alpha <= 0.0F) {
         return;
      }

      float ease = easeOutCubic(in);
      float pop = 1.0F + 0.22F * (1.0F - easeOutBack(in));
      float rise = -14.0F * (1.0F - ease) - 18.0F * clamp01(out);

      // 一个"像素"的 GUI 尺寸；取整保证方块边缘不糊
      float unit = Math.max(1.0F, Math.round(scale));
      float subUnit = Math.max(1.0F, Math.round(unit * 0.34F));
      float medalUnit = Math.max(1.0F, Math.round(unit * 1.15F));
      net.minecraft.client.gui.Font font = Minecraft.getInstance().font;

      float medalW = PLATE[0].length() * medalUnit;
      float medalH = PLATE.length * medalUnit;
      // 原版字体的中文是 8px 高的点阵，整数倍放大
      float titleScale = unit;
      // +1：加粗时右移一格多出的宽度
      float titleW = (font.width(this.title) + 1) * titleScale;
      float titleH = 8.0F * titleScale;
      float subW = textWidth(this.subtitle, subUnit, 1.0F);
      float subH = GLYPH_H * subUnit;

      int shown = Math.min(this.kills, 10);
      float sq = Math.max(2.0F, Math.round(unit * 1.1F));
      float sqGap = Math.max(2.0F, Math.round(unit * 0.9F));
      float pipsW = shown * sq + (shown - 1) * sqGap;

      float gapA = Math.max(3.0F, Math.round(unit * 1.2F));
      float gapB = Math.max(2.0F, Math.round(unit * 0.8F));
      float gapC = Math.max(3.0F, Math.round(unit * 1.0F));
      float totalH = medalH + gapA + titleH + gapB + subH + gapC + sq;

      float cx = event.scaledResolution().getScaledWidth() / 2.0F;
      float cy = event.scaledResolution().getScaledHeight() * 0.3F;
      float top = cy + rise - totalH / 2.0F;

      // 出场抖动：头 260ms 横向衰减
      float shake = 0.0F;
      if (elapsed < 260L) {
         shake = (float)Math.sin(elapsed * 0.075) * 1.6F * unit * (1.0F - elapsed / 260.0F);
      }

      float medalX = Math.round(cx - medalW / 2.0F + shake);
      float medalY = Math.round(top);
      float medalCx = medalX + medalW / 2.0F;
      float medalCy = medalY + medalH / 2.0F;

      int accent = ColorUtil.applyOpacity(this.tierColor, alpha);
      int accentSoft = ColorUtil.applyOpacity(this.tierColor, alpha * 0.85F);
      int white = ColorUtil.applyOpacity(0xFFFFFFFF, alpha);
      int whiteSoft = ColorUtil.applyOpacity(0xFFFFFFFF, alpha * 0.8F);

      event.graphics().pose().pushMatrix();
      event.graphics().pose().translate(cx, cy);
      event.graphics().pose().scale(pop, pop);
      event.graphics().pose().translate(-cx, -cy);

      // 1. 八向像素火星：从勋章中心向外扩散并缩小
      drawSparks(medalCx, medalCy, medalH, elapsed, alpha, this.tierColor);

      // 2. 白色闪光：贴住勋章轮廓，140ms 内褪掉
      float flash = 1.0F - clamp01(elapsed / 140.0F);
      if (flash > 0.0F) {
         int flashColor = ColorUtil.applyOpacity(0xFFFFFFFF, flash * 0.75F * alpha);
         drawShield(medalX, medalY, medalUnit, flashColor, flashColor);
      }

      // 3. 盾牌勋章 + 档位图案（眼窝留成深色空洞，任何档位都看得清）
      int plateFill = ColorUtil.applyOpacity(0xFF101014, alpha * 0.92F);
      drawShield(medalX, medalY, medalUnit, accent, plateFill);
      drawArt(this.art, medalX + 2 * medalUnit, medalY + 2 * medalUnit, medalUnit, white, plateFill, accent);

      // 4. 中文主标题：原版点阵字体整数倍放大，右移一格再画一次做加粗，自带 1 格硬投影；
      //    alpha 太低时原版会当成不透明，直接不画
      float titleY = Math.round(medalY + medalH + gapA);
      if (alpha > 0.04F) {
         event.graphics().pose().pushMatrix();
         event.graphics().pose().translate(Math.round(cx - titleW / 2.0F), titleY);
         event.graphics().pose().scale(titleScale, titleScale);
         RenderUtil.drawVanillaString(font, this.title, 0.0F, 0.0F, accent, true);
         RenderUtil.drawVanillaString(font, this.title, 1.0F, 0.0F, accent, false);
         event.graphics().pose().popMatrix();
      }

      // 5. 英文小字
      float subY = Math.round(titleY + titleH + gapB);
      text(this.subtitle, Math.round(cx - subW / 2.0F), subY, subUnit, 1.0F, whiteSoft);

      // 6. 连杀数：一排像素方块，超过 10 只画满
      float sqX = Math.round(cx - pipsW / 2.0F);
      float sqY = Math.round(subY + subH + gapC);
      for (int i = 0; i < shown; i++) {
         Draw2D.rect(sqX + i * (sq + sqGap), sqY, sq, sq, accentSoft);
      }

      event.graphics().pose().popMatrix();
   }

   /** 八向火星，像素方块，没有模糊。 */
   private static void drawSparks(float cx, float cy, float medalH, long elapsed, float alpha, int color) {
      float t = clamp01(elapsed / 540.0F);
      if (t >= 1.0F) {
         return;
      }

      float ease = easeOutCubic(t);
      float radius = medalH * (0.55F + 0.85F * ease);
      float size = Math.max(1.0F, medalH * 0.11F * (1.0F - t));
      int sparkColor = ColorUtil.applyOpacity(color, alpha * (1.0F - t) * 0.95F);

      for (int i = 0; i < 8; i++) {
         double angle = Math.toRadians(i * 45.0 + 22.5);
         float x = cx + (float)Math.cos(angle) * radius;
         float y = cy + (float)Math.sin(angle) * radius;
         Draw2D.rect(Math.round(x - size / 2.0F), Math.round(y - size / 2.0F), size, size, sparkColor);
      }
   }

   /** 盾牌：外轮廓用 outline 画满，内缩一格用 fill 盖掉，得到 1 像素亮边。 */
   private static void drawShield(float x, float y, float u, int outline, int fill) {
      for (int row = 0; row < PLATE.length; row++) {
         int lo = PLATE[row].indexOf('#');
         int hi = PLATE[row].lastIndexOf('#');
         if (lo < 0 || hi < lo) {
            continue;
         }

         Draw2D.rect(x + lo * u, y + row * u, (hi - lo + 1) * u, u, outline);
         if (hi - lo >= 2) {
            Draw2D.rect(x + (lo + 1) * u, y + row * u, (hi - lo - 1) * u, u, fill);
         }
      }
   }

   /** 点阵图：'#' 用 body，'o' 用 eye，'x' 用 accent，同色连续像素合并成一个矩形。 */
   private static void drawArt(String[] art, float x, float y, float u, int body, int eye, int accent) {
      for (int row = 0; row < art.length; row++) {
         String line = art[row];
         int col = 0;
         while (col < line.length()) {
            char ch = line.charAt(col);
            if (ch == '.') {
               col++;
               continue;
            }

            int start = col;
            while (col < line.length() && line.charAt(col) == ch) {
               col++;
            }

            Draw2D.rect(x + start * u, y + row * u, (col - start) * u, u, ch == 'o' ? eye : ch == 'x' ? accent : body);
         }
      }
   }

   private static float clamp01(float value) {
      return value < 0.0F ? 0.0F : Math.min(value, 1.0F);
   }

   private static float easeOutCubic(float x) {
      float inv = 1.0F - x;
      return 1.0F - inv * inv * inv;
   }

   private static float easeOutBack(float x) {
      float c1 = 1.70158F;
      float c3 = c1 + 1.0F;
      float inv = x - 1.0F;
      return 1.0F + c3 * inv * inv * inv + c1 * inv * inv;
   }

   /** 文本宽度（GUI px），tracking 是字间额外空格的像素格数。 */
   private static float textWidth(String text, float unit, float tracking) {
      int n = text.length();
      if (n <= 0) {
         return 0.0F;
      }

      return (n * (GLYPH_W + 1 + tracking) - 1.0F - tracking) * unit;
   }

   /** 按行把连续的亮像素合并成一个矩形再画，避免每个像素一个几何体。 */
   private static void text(String text, float x, float y, float unit, float tracking, int color) {
      float cursor = x;
      for (int i = 0; i < text.length(); i++) {
         int index = CHARS.indexOf(Character.toUpperCase(text.charAt(i)));
         if (index >= 0) {
            for (int row = 0; row < GLYPH_H; row++) {
               byte[] bits = BITS[index][row];
               int col = 0;
               while (col < GLYPH_W) {
                  if (bits[col] == 0) {
                     col++;
                     continue;
                  }

                  int start = col;
                  while (col < GLYPH_W && bits[col] == 1) {
                     col++;
                  }

                  Draw2D.rect(cursor + start * unit, y + row * unit, (col - start) * unit, unit, color);
               }
            }
         }

         cursor += (GLYPH_W + 1 + tracking) * unit;
      }
   }
}
