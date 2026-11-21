package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.AbstractClientPlayer;
import wtf.moonlight.util.render.legacy.Gui;
import net.minecraft.client.gui.screens.ChatScreen;
import wtf.moonlight.util.render.legacy.GlStateManager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.component.TargetBlockRate;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.StencilUtil;
import wtf.moonlight.util.render.m3.M3Color;

/**
 * OpenOnyx（openonyx.features.hud.TargetHUD）与 Naven（moe.ichinomiya.naven.ui.widgets.TargetHUDWidget）的 TargetHUD。
 * Onyx：反编译产物里变量多数丢失，按常量/默认元素布局还原（头像 26、内边距 8/11、血条 3、圆角 12、默认缩放 0.85），
 * 配色为 Material 3 暗色方案（种子 #6750A4），primary 换成 Interface 主题色；字体 Google Sans Flex 没随源码提供，用 Inter。
 * Naven：逐行照搬；字体用 NavenFont（siyuan18 预渲染字形、opensans.ttf 14 运行时生成），与 Naven 的 GlyphPageFontRenderer 一致。
 */
final class OnyxNavenTargets implements InstanceAccess {
   static final String ONYX = "Onyx";
   static final String NAVEN = "Naven";
   // ---- Onyx 常量（TargetHUD 里的 static final）----
   private static final float ONYX_SCALE = 0.85F;
   private static final float AVATAR = 26.0F;
   private static final float PAD = 8.0F;
   private static final float SIDE = 11.0F;
   private static final float GAP = 9.0F;
   private static final float MIN_TEXT = 62.0F;
   private static final float BAR = 3.0F;
   private static final float RADIUS = 12.0F;
   private static final String DOT = " · ";
   // Material 3 dark（种子 #6750A4）
   private static final Color SURFACE_HIGH = new Color(0x2B, 0x29, 0x30);
   private static final Color SURFACE_HIGHEST = new Color(0x36, 0x34, 0x3B);
   private static final Color ON_SURFACE = new Color(0xE6, 0xE0, 0xE9);
   private static final Color ON_SURFACE_VARIANT = new Color(0xCA, 0xC4, 0xD0);
   private static final Color OUTLINE_VARIANT = new Color(0x49, 0x45, 0x4F);
   private static final Color ERROR = new Color(0xF2, 0xB8, 0xB5);
   private static final Color TERTIARY = new Color(0xEF, 0xB8, 0xC8);
   private static final Map<Player, OnyxState> ONYX_STATES = new HashMap<>();
   // ---- Naven ----
   private static final int NAVEN_BG = new Color(23, 22, 38, 200).getRGB();
   private static final Color NAVEN_BAR = new Color(148, 42, 43);
   private static final Map<Player, float[]> NAVEN_HEALTH = new HashMap<>();

   private OnyxNavenTargets() {
   }

   static boolean is(String mode) {
      return ONYX.equals(mode) || NAVEN.equals(mode);
   }

   static void cleanup(Set<Player> active) {
      ONYX_STATES.keySet().removeIf(p -> !active.contains(p));
      NAVEN_HEALTH.keySet().removeIf(p -> !active.contains(p));
   }

   static float width(String mode, Player t) {
      if (NAVEN.equals(mode)) {
         return navenWidth(t);
      } else {
         OnyxState s = ONYX_STATES.get(t);
         float text = s != null && s.width > 0.0F ? s.width : onyxTextWidth(t);
         return (SIDE + AVATAR + GAP + text + SIDE) * ONYX_SCALE;
      }
   }

   static float height(String mode) {
      return NAVEN.equals(mode) ? 56.0F : onyxHeight() * ONYX_SCALE;
   }

   static void render(String mode, float x, float y, Player target, float open, boolean shader, Interface setting) {
      if (NAVEN.equals(mode)) {
         naven(x, y, target, open, shader);
      } else {
         onyx(x, y, target, open, shader, setting);
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   // ================================================================ Onyx

   private static final class OnyxState {
      float fill = -1.0F;
      float trail;
      float hold;
      float width;
      long last;
   }

   // Product Sans 是随包字体里最接近 Google Sans 的
   private static FontRenderer nameFont() {
      return Fonts.psBold.get(21.0F);
   }

   private static FontRenderer smallFont() {
      return Fonts.psRegular.get(20.0F);
   }

   private static float onyxHeight() {
      // 文字两行（14 + 4 + 12 行高）与头像取大，上下 8，血条前 6，血条 3
      float text = 14.0F + 4.0F + 12.0F;
      return PAD + Math.max(AVATAR, text) + 6.0F + BAR + PAD;
   }

   private static float total(Player t) {
      return t.getHealth() + Math.max(0.0F, t.getAbsorptionAmount());
   }

   private static String onyxHealth(Player t) {
      return String.format(Locale.ROOT, "%.1f", total(t));
   }

   private static String onyxDistance(Player t) {
      return t == mc.player ? "" : String.format(Locale.ROOT, "%.1fm", mc.player.distanceTo(t));
   }

   /** 自己的血量 + 吸收 与对方之差：>1 Winning，<-1 Losing。 */
   private static float lead(Player t) {
      if (t == mc.player || !mc.player.isAlive() || !t.isAlive()) {
         return 0.0F;
      }

      return total(mc.player) - total(t);
   }

   private static String onyxStatus(Player t) {
      if (t == mc.player) {
         return mc.gui.screen() instanceof ChatScreen ? "Drag to move" : "Even";
      }

      float lead = lead(t);
      return lead > 1.0F ? "Winning" : lead < -1.0F ? "Losing" : "Even";
   }

   private static String onyxLower(Player t) {
      String distance = onyxDistance(t);
      String status = onyxStatus(t);
      return distance.isEmpty() ? status : distance + DOT + status;
   }

   private static float onyxTextWidth(Player t) {
      String name = trim(nameFont(), t.getName().getString(), 80.0F);
      float top = nameFont().getStringWidth(name) + 8.0F + nameFont().getStringWidth(onyxHealth(t));
      float bottom = smallFont().getStringWidth(onyxLower(t));
      return Math.max(MIN_TEXT, Math.max(top, bottom));
   }

   private static String trim(FontRenderer f, String s, float max) {
      if (f.getStringWidth(s) <= max) {
         return s;
      }

      String out = s;
      while (out.length() > 1 && f.getStringWidth(out + "...") > max) {
         out = out.substring(0, out.length() - 1);
      }

      return out + "...";
   }

   /** 与帧率无关的指数逼近：tau 毫秒内走完约 63%。 */
   private static float approach(float value, float target, float dt, float tau) {
      return value + (target - value) * (1.0F - (float)Math.exp(-dt / tau));
   }

   private static Color alpha(Color c, float a) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, (int)(c.getAlpha() * a))));
   }

   private static Color mix(Color a, Color b, float t) {
      return ColorUtil.interpolateColorC(a, b, Math.max(0.0F, Math.min(1.0F, t)));
   }

   private static void pill(float x, float y, float w, float h, Color c) {
      if (w <= 0.5F) {
         return;
      }

      RoundedUtil.drawRound(x, y, w, h, Math.min(h, w) / 2.0F - 0.01F, c);
   }

   private static void onyx(float x, float y, Player t, float open, boolean shader, Interface setting) {
      OnyxState s = ONYX_STATES.computeIfAbsent(t, k -> new OnyxState());
      float max = Math.max(1.0F, t.getMaxHealth());
      float hp = Math.max(0.0F, Math.min(t.getHealth(), max)) / max;
      float absorption = Math.max(0.0F, t.getAbsorptionAmount()) / max;
      float textWidth = onyxTextWidth(t);
      if (!shader) {
         long now = System.currentTimeMillis();
         float dt = s.last == 0L ? 16.0F : Math.min(now - s.last, 100L);
         s.last = now;
         if (s.fill < 0.0F) {
            s.fill = s.trail = hp;
            s.width = textWidth;
         }

         s.fill = approach(s.fill, hp, dt, 80.0F);
         s.width = approach(s.width, textWidth, dt, 100.0F);
         // 伤害拖尾：掉血后停 400ms 再慢慢追上
         if (hp >= s.trail) {
            s.trail = s.fill;
            s.hold = 0.0F;
         } else {
            s.hold += dt;
            if (s.hold >= 400.0F) {
               s.trail = approach(s.trail, hp, dt, 160.0F);
            }
         }
      }

      float w = SIDE + AVATAR + GAP + s.width + SIDE;
      float h = onyxHeight();
      // 打开动画：0.94 → 1 缩放 + 淡入
      float scale = ONYX_SCALE * (0.94F + 0.06F * open);
      float a = Math.max(0.0F, Math.min(1.0F, open));
      GlStateManager.pushMatrix();
      GlStateManager.translate(x + w * ONYX_SCALE / 2.0F, y + h * ONYX_SCALE / 2.0F, 0.0F);
      GlStateManager.scale(scale, scale, 1.0F);
      GlStateManager.translate(-w / 2.0F, -h / 2.0F, 0.0F);
      if (shader) {
         RoundedUtil.drawRound(0.0F, 0.0F, w, h, RADIUS, Color.BLACK);
         GlStateManager.popMatrix();
         return;
      }

      // 主题色映射到暗色方案 primary（tone 80），而不是直接用原色
      Color primary = new Color(M3Color.primary(setting.color(0)));
      boolean editing = mc.gui.screen() instanceof ChatScreen;
      Color border = editing ? mix(OUTLINE_VARIANT, primary, 0.6F) : OUTLINE_VARIANT;
      RoundedUtil.drawRoundOutline(0.0F, 0.0F, w, h, RADIUS, 0.5F, alpha(SURFACE_HIGH, a), alpha(border, a));
      // 头像
      float avY = PAD + (Math.max(AVATAR, 30.0F) - AVATAR) / 2.0F;
      RoundedUtil.drawRound(SIDE, avY, AVATAR, AVATAR, 4.0F, alpha(SURFACE_HIGHEST, a));
      if (t instanceof AbstractClientPlayer acp) {
         StencilUtil.initStencilToWrite();
         // RenderUtil.drawRoundedRect 的半径是半单位（内部先缩放 0.5）
         RenderUtil.drawRoundedRect(SIDE, avY, AVATAR, AVATAR, 8.0F, -1);
         StencilUtil.readStencilBuffer(1);
         float hurt = t.hurtTime == 0 ? 0.0F : Math.max(0.0F, (t.hurtTime - mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) / 10.0F);
         GlStateManager.enableBlend();
         GlStateManager.blendFunc(770, 771);
         GlStateManager.color(1.0F, 1.0F - hurt * 0.5F, 1.0F - hurt * 0.5F, a);
         RenderUtil.bindHeadTexture(acp.getSkin().body().texturePath());
         Gui.drawScaledCustomSizeModalRect(SIDE, avY, 8.0F, 8.0F, 8, 8, AVATAR, AVATAR, 64.0F, 64.0F);
         if (t.isModelPartShown(PlayerModelPart.HAT)) {
            Gui.drawScaledCustomSizeModalRect(SIDE, avY, 40.0F, 8.0F, 8, 8, AVATAR, AVATAR, 64.0F, 64.0F);
         }

         StencilUtil.uninitStencilBuffer();
         GlStateManager.resetColor();
      }

      // 文字：第一行 名字 …… 血量（右对齐），第二行 距离 · 状态
      if (a >= 0.05F) {
         float tx = SIDE + AVATAR + GAP;
         float row1 = PAD + (Math.max(AVATAR, 30.0F) - 30.0F) / 2.0F;
         float row2 = row1 + 14.0F + 4.0F;
         FontRenderer nf = nameFont();
         FontRenderer sf = smallFont();
         String name = trim(nf, t.getName().getString(), 80.0F);
         nf.drawString(name, tx, row1 + nf.getMiddleOfBox(14.0F), ColorUtil.applyOpacity(ON_SURFACE.getRGB(), a));
         String health = onyxHealth(t);
         Color healthColor = hp <= 0.3F ? ERROR : primary;
         nf.drawString(health, w - SIDE - nf.getStringWidth(health), row1 + nf.getMiddleOfBox(14.0F), ColorUtil.applyOpacity(healthColor.getRGB(), a));
         String distance = onyxDistance(t);
         String status = onyxStatus(t);
         float lead = lead(t);
         Color statusColor = t == mc.player ? ON_SURFACE_VARIANT : lead > 1.0F ? primary : lead < -1.0F ? ERROR : ON_SURFACE_VARIANT;
         float sx = tx;
         if (!distance.isEmpty()) {
            String d = distance + DOT;
            sf.drawString(d, sx, row2 + sf.getMiddleOfBox(12.0F), ColorUtil.applyOpacity(ON_SURFACE_VARIANT.getRGB(), a));
            sx += sf.getStringWidth(d);
         }

         sf.drawString(status, sx, row2 + sf.getMiddleOfBox(12.0F), ColorUtil.applyOpacity(statusColor.getRGB(), a));
      }

      // 血条：填充 | 吸收 | 伤害拖尾 | 轨道，段与段之间留 3
      float barX = SIDE;
      float barY = h - PAD - BAR;
      float barW = w - SIDE * 2.0F;
      Color fillColor = hp <= 0.3F ? ERROR : primary;
      float used = drawSegment(barX, barY, barW, 0.0F, s.fill * barW, fillColor, a);
      used = drawSegment(barX, barY, barW, used, Math.min(absorption, 1.0F) * barW, TERTIARY, a);
      used = drawSegment(barX, barY, barW, used, Math.max(0.0F, s.trail - s.fill) * barW, alpha(ERROR, 0.55F), a);
      float start = used > 0.0F ? used + 3.0F : 0.0F;
      if (barW - start > 0.5F) {
         pill(barX + start, barY, barW - start, BAR, alpha(SURFACE_HIGHEST, a));
         // M3 线性进度条的 stop indicator：轨道末端的圆点
         if (barW - start > BAR * 2.0F) {
            pill(barX + barW - BAR, barY, BAR, BAR, alpha(fillColor, a));
         }
      }

      GlStateManager.popMatrix();
   }

   /** 在 used 之后（隔 3）接一段长 len 的胶囊，返回新的已用长度。 */
   private static float drawSegment(float x, float y, float total, float used, float len, Color c, float a) {
      float start = used > 0.0F ? used + 3.0F : 0.0F;
      len = Math.min(len, total - start);
      if (len <= 0.5F) {
         return used;
      }

      pill(x + start, y, len, BAR, alpha(c, a));
      return start + len;
   }

   // ================================================================ Naven

   private static wtf.moonlight.gui.font.NavenFont siyuan18() {
      return wtf.moonlight.gui.font.NavenFont.cached("siyuan", 18);
   }

   private static wtf.moonlight.gui.font.NavenFont opensans14() {
      return wtf.moonlight.gui.font.NavenFont.ttf("opensans", 14);
   }

   private static float navenWidth(Player t) {
      return Math.max(120, siyuan18().getStringWidth(t.getDisplayName().getString()) + 53);
   }

   /** SmoothAnimationTimer(0, 0.2f)：每秒走 max(10, |差| * 40) * 0.2。 */
   private static float navenHealth(Player t, float target, boolean advance) {
      float[] v = NAVEN_HEALTH.computeIfAbsent(t, k -> new float[]{target, System.currentTimeMillis()});
      if (advance) {
         long now = System.currentTimeMillis();
         float dt = Math.min(now - (long)v[1], 100L);
         v[1] = now;
         float step = Math.max(10.0F, Math.abs(v[0] - target) * 40.0F) * 0.2F * dt / 1000.0F;
         v[0] = v[0] < target ? Math.min(target, v[0] + step) : Math.max(target, v[0] - step);
      }

      return v[0];
   }

   private static void naven(float x, float y, Player t, float open, boolean shader) {
      float width = navenWidth(t);
      float animatedWidth = width * open;
      float animatedHeight = 56.0F * open;
      if (open <= 0.08F) {
         return;
      }

      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y, 0.0F);
      if (shader) {
         RenderUtil.drawRoundedRect((width - animatedWidth) / 2.0F, (56.0F - animatedHeight) / 2.0F, animatedWidth, animatedHeight, 12.0F, 0xFF000000);
         GlStateManager.popMatrix();
         return;
      }

      String name = t.getDisplayName().getString();
      StencilUtil.initStencilToWrite();
      RenderUtil.drawRoundedRect((width - animatedWidth) / 2.0F, (56.0F - animatedHeight) / 2.0F, animatedWidth, animatedHeight, 12.0F, -1);
      StencilUtil.readStencilBuffer(1);
      RenderUtil.drawRoundedRect(0.0F, 0.0F, width, 56.0F, 12.0F, NAVEN_BG);
      if (t instanceof AbstractClientPlayer acp) {
         GlStateManager.enableBlend();
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         RenderUtil.bindHeadTexture(acp.getSkin().body().texturePath());
         Gui.drawScaledCustomSizeModalRect(9, 10, 8.0F, 8.0F, 8, 8, 32, 32, 64.0F, 64.0F);
         if (t.isModelPartShown(PlayerModelPart.HAT)) {
            Gui.drawScaledCustomSizeModalRect(9, 10, 40.0F, 8.0F, 8, 8, 32, 32, 64.0F, 64.0F);
         }

         GlStateManager.bindTexture(0);
      }

      wtf.moonlight.gui.font.NavenFont nameFont = siyuan18();
      wtf.moonlight.gui.font.NavenFont small = opensans14();
      nameFont.drawStringWithShadow(name, 46.0F, 7.0F, 0xFFFFFFFF);
      small.drawStringWithShadow(
         "Health: " + Math.round(t.getHealth() * 10.0F) / 10.0F + (t.getAbsorptionAmount() > 0.0F ? "+" + Math.round(t.getAbsorptionAmount() * 10.0F) / 10.0F : ""),
         46.0F,
         19.0F,
         0xFFFFFFFF
      );
      // Naven 的 serverUsingItem / getBlockRate → 实体使用状态 / TargetBlockRate
      float rate = TargetBlockRate.rate(t);
      String percent = rate < 0.0F ? "--" : Math.round(rate * 100.0F) + "%";
      String blocking;
      if (InventoryUtil.isSword(t.getMainHandItem())) {
         blocking = t.isUsingItem() ? "Blocking (" + percent + ")" : "Not Blocking (" + percent + ")";
      } else {
         blocking = t.isUsingItem() ? "Using" : "Not Using";
      }

      small.drawStringWithShadow("Distance: " + Math.round(mc.player.distanceTo(t) * 10.0F) / 10.0F, 46.0F, 27.0F, 0xFFFFFFFF);
      small.drawStringWithShadow(blocking, 46.0F, 35.0F, 0xFFFFFFFF);
      float health = navenHealth(t, TargetHealth.ratio(t), true);
      if ((width - 16.0F) * health > 0.5F) {
         RenderUtil.drawRoundedRect(8.0F, 47.0F, (width - 16.0F) * health, 4.0F, 4.0F, NAVEN_BAR.getRGB());
      }

      StencilUtil.uninitStencilBuffer();
      GlStateManager.popMatrix();
   }
}
