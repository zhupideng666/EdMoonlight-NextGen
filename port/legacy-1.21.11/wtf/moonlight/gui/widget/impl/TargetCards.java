// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget.impl;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import wtf.moonlight.component.TargetBlockRate;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.MoonDraw;

/**
 * TargetHUD 的两种现代样式（同一套玻璃卡片 + 大号血量数字）：
 * - Duel：左边自己、右边目标，血条从中缝往两侧分开，头像下 4 格盔甲耐久，中间胶囊写血量差；
 * - Armor：左侧小人剪影按每件盔甲耐久上色，中间大号血量，右侧标出目标最薄弱的一件。
 * 布局常量在这里，高度/宽度由 TargetHUDWidget 通过 width()/height() 取。
 */
final class TargetCards implements InstanceAccess {
   private static final float PAD = 8.0F;
   private static final float RADIUS = 10.0F;
   private static final float DUEL_AV = 20.0F;
   private static final float BODY_U = 2.3F;
   private static final Color INK = new Color(13, 15, 30);
   private static final Color GREEN = new Color(52, 211, 120);
   private static final Color ORANGE = new Color(255, 170, 60);
   private static final Color RED = new Color(255, 99, 99);
   private static final String[] SLOT_NAMES = {"Helmet", "Chestplate", "Leggings", "Boots"};
   private static final float BASE_22 = baseline(22.0F);
   private static final float BASE_26 = baseline(26.0F);
   private static final float BASE_12 = baseline(12.0F);
   private static final Map<Player, Smooth> STATES = new HashMap<>();
   private static final Smooth SELF = new Smooth();

   private TargetCards() {
   }

   private static float baseline(float size) {
      return -3.02F + 0.507F * size;
   }

   private static float off(float size) {
      return MoonDraw.textOffset(size);
   }

   static void cleanup(Set<Player> active) {
      STATES.keySet().removeIf(p -> !active.contains(p));
   }

   private static TargetHUD hud() {
      return INSTANCE.getModuleManager().getModule(TargetHUD.class);
   }

   // ---------------------------------------------------------------- 尺寸

   static float duelHeight() {
      return hud().showArmor.get() ? 50.0F : 40.0F;
   }

   static float duelWidth(Player target) {
      FontRenderer big = Fonts.interBold.get(22.0F);
      FontRenderer small = Fonts.interMedium.get(11.0F);
      float side = Math.max(big.getStringWidth("00.0"), small.getStringWidth(target.getName().getString()));
      float mid = hud().showDiff.get() ? Fonts.interBold.get(11.0F).getStringWidth("+00.0") + 8.0F : 0.0F;
      if (hud().showBlockRate.get()) {
         mid = Math.max(mid, small.getStringWidth("BLOCK ") + Fonts.interBold.get(11.0F).getStringWidth("100%"));
      }

      float inner = Math.max(side * 2.0F + mid + 16.0F, 110.0F);
      return PAD * 2.0F + DUEL_AV * 2.0F + 14.0F + inner;
   }

   static float bodyHeight() {
      return 48.0F;
   }

   static float bodyWidth(Player target) {
      FontRenderer name = Fonts.interMedium.get(13.0F);
      FontRenderer small = Fonts.interMedium.get(12.0F);
      float line1 = name.getStringWidth(target.getName().getString()) + (hud().showDistance.get() ? 10.0F + small.getStringWidth("00.0m") : 0.0F);
      float line2 = Fonts.interBold.get(26.0F).getStringWidth("00.0") + 2.0F + small.getStringWidth("HP") + 12.0F + armorColW()
         + (hud().showBlockRate.get() ? 10.0F + blockColW() : 0.0F);
      return Math.max(150.0F, PAD + BODY_U * 8.0F + 10.0F + Math.max(line1, line2) + PAD);
   }

   private static float armorColW() {
      return Math.max(Fonts.interBold.get(14.0F).getStringWidth("100%"), Fonts.interMedium.get(10.0F).getStringWidth("CHESTPLATE"));
   }

   private static float blockColW() {
      return Math.max(Fonts.interBold.get(14.0F).getStringWidth("100%"), Fonts.interMedium.get(10.0F).getStringWidth("BLOCK"));
   }

   /** 对方防砍率文字：没有样本时 "--"。 */
   private static String blockValue(Player target) {
      float r = TargetBlockRate.rate(target);
      return r < 0.0F ? "--" : Math.round(r * 100.0F) + "%";
   }

   /** 防砍率 ≥50% 橙色提示，其余白色；没有样本灰色。 */
   private static Color blockColor(Player target) {
      float r = TargetBlockRate.rate(target);
      if (r < 0.0F) {
         return white(120);
      } else {
         return r >= 0.5F ? ORANGE : Color.WHITE;
      }
   }

   // ---------------------------------------------------------------- 公共

   /** 卡片底板；mask 时画不透明黑（模糊/阴影遮罩里低 alpha 会被丢弃）。 */
   private static void card(float x, float y, float w, float h, float a, boolean mask, float pixel) {
      Color c = mask ? Color.BLACK : new Color(INK.getRed(), INK.getGreen(), INK.getBlue(), (int)(hud().cardAlpha.getValue() * a));
      ProgressBarWidget.fillRound(x, y, w, h, RADIUS, pixel, c, null, Float.MAX_VALUE);
   }

   private static void text(FontRenderer f, String s, float x, float y, Color c, float a) {
      f.drawString(s, x, y, ColorUtil.swapAlpha(c.getRGB(), c.getAlpha() * a));
   }

   private static Color white(int alpha) {
      return new Color(255, 255, 255, alpha);
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private static float hurt(Player p) {
      return p.hurtTime == 0 ? 0.0F : clamp01((p.hurtTime - mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) / 10.0F);
   }

   private static boolean lowHp(float pct) {
      return pct <= hud().lowHealth.getValue() / 100.0F;
   }

   /** 盔甲耐久 0..1，没穿 = -1；不掉耐久的头饰（南瓜/头颅）算满。顺序：头、胸、腿、靴。 */
   static float[] armor(Player p) {
      float[] out = new float[4];
      for (int i = 0; i < 4; i++) {
         ItemStack stack = InventoryUtil.armorSlot(p, 3 - i);
         if (stack == null) {
            out[i] = -1.0F;
         } else if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
            out[i] = 1.0F;
         } else {
            out[i] = clamp01(1.0F - (float)stack.getDamageValue() / stack.getMaxDamage());
         }
      }

      return out;
   }

   private static Color duraColor(float d) {
      if (d <= hud().armorWarn.getValue() / 100.0F) {
         return RED;
      } else {
         return d > 0.5F ? GREEN : ORANGE;
      }
   }

   private static int weakest(float[] armor) {
      int low = -1;
      for (int i = 0; i < 4; i++) {
         if (armor[i] >= 0.0F && (low < 0 || armor[i] < armor[low])) {
            low = i;
         }
      }

      return low;
   }

   // ---------------------------------------------------------------- Duel

   static void duel(Player target, float x, float y, float w, float open, boolean mask, Interface ui, float pixel) {
      float h = duelHeight();
      float a = clamp01(open);
      card(x, y, w, h, a, mask, pixel);
      if (mask) {
         return;
      }

      TargetHUD hud = hud();
      Smooth t = STATES.computeIfAbsent(target, p -> new Smooth());
      float tPct = clamp01(target.getHealth() / Math.max(1.0F, target.getMaxHealth()));
      float sPct = clamp01(mc.player.getHealth() / Math.max(1.0F, mc.player.getMaxHealth()));
      t.update(tPct);
      SELF.update(sPct);
      float avY = y + PAD;
      float leftAv = x + PAD;
      float rightAv = x + w - PAD - DUEL_AV;
      MoonDraw.roundedFace(mc.player, leftAv, avY, DUEL_AV, 4.5F, hurt(mc.player), a, pixel);
      MoonDraw.roundedFace(target, rightAv, avY, DUEL_AV, 4.5F, hurt(target), a, pixel);
      float lx = leftAv + DUEL_AV + 7.0F;
      float rr = rightAv - 7.0F;
      // 血条：从中缝往两边，左 = 自己（主题色渐变），右 = 目标（白，残血变红）
      float barY = y + 28.0F;
      float span = rr - lx;
      float half = span / 2.0F - 0.75F;
      float midX = lx + span / 2.0F;
      Color track = white((int)(28 * a));
      ProgressBarWidget.fillRound(lx, barY, half, 3.0F, 1.5F, pixel, track, null, Float.MAX_VALUE);
      ProgressBarWidget.fillRound(midX + 0.75F, barY, half, 3.0F, 1.5F, pixel, track, null, Float.MAX_VALUE);
      if (hud.damageGhost.get()) {
         Color ghost = white((int)(85 * a));
         bar(midX - 0.75F - half * SELF.ghost, barY, half * SELF.ghost, ghost, null, pixel);
         bar(midX + 0.75F, barY, half * t.ghost, ghost, null, pixel);
      }

      int accent = ColorUtil.swapAlpha(ui.color(0), 255.0F);
      int accent2 = ColorUtil.swapAlpha(ui.color(90), 255.0F);
      bar(midX - 0.75F - half * SELF.shown, barY, half * SELF.shown,
         ColorUtil.applyOpacity(new Color(accent2), a), ColorUtil.applyOpacity(new Color(accent), a), pixel);
      bar(midX + 0.75F, barY, half * t.shown, ColorUtil.applyOpacity(lowHp(tPct) ? RED : white(235), a), null, pixel);
      if (hud.showArmor.get()) {
         float[] self = armor(mc.player);
         float[] other = armor(target);
         ticks(leftAv, avY + DUEL_AV + 5.0F, DUEL_AV, self, a, pixel);
         ticks(rightAv, avY + DUEL_AV + 5.0F, DUEL_AV, other, a, pixel);
         if (a > 0.12F) {
            FontRenderer warnFont = Fonts.interMedium.get(11.0F);
            float warnY = y + 40.0F + off(11.0F);
            int low = weakest(other);
            if (low >= 0 && other[low] <= hud.armorWarn.getValue() / 100.0F) {
               String s = SLOT_NAMES[low] + " " + Math.round(other[low] * 100.0F) + "%";
               text(warnFont, s, rr - warnFont.getStringWidth(s), warnY, RED, a);
            }

            int mine = weakest(self);
            if (mine >= 0 && self[mine] <= hud.armorWarn.getValue() / 100.0F) {
               text(warnFont, SLOT_NAMES[mine] + " " + Math.round(self[mine] * 100.0F) + "%", lx, warnY, ORANGE, a);
            }
         }
      }

      if (a <= 0.12F) {
         return;
      }

      FontRenderer big = Fonts.interBold.get(22.0F);
      FontRenderer small = Fonts.interMedium.get(11.0F);
      String sHp = String.format("%.1f", mc.player.getHealth());
      String tHp = String.format("%.1f", target.getHealth());
      float numY = y + 13.0F + off(22.0F);
      text(big, sHp, lx, numY, lowHp(sPct) ? RED : Color.WHITE, a);
      text(big, tHp, rr - big.getStringWidth(tHp), numY, lowHp(tPct) ? RED : Color.WHITE, a);
      float labelY = y + 22.5F + off(11.0F);
      text(small, "YOU", lx, labelY, white(110), a);
      text(small, target.getName().getString(), rr - small.getStringWidth(target.getName().getString()), labelY, white(150), a);
      if (hud.showDiff.get()) {
         float diff = mc.player.getHealth() - target.getHealth();
         String ds = (diff >= 0.0F ? "+" : "-") + String.format("%.1f", Math.abs(diff));
         Color dc = diff >= 0.0F ? GREEN : RED;
         FontRenderer diffFont = Fonts.interBold.get(11.0F);
         float dw = diffFont.getStringWidth(ds) + 8.0F;
         ProgressBarWidget.fillRound(midX - dw / 2.0F, y + 9.0F, dw, 8.0F, 4.0F, pixel, new Color(dc.getRed(), dc.getGreen(), dc.getBlue(), (int)(46 * a)), null, Float.MAX_VALUE);
         text(diffFont, ds, midX - dw / 2.0F + 4.0F, y + 13.0F + off(11.0F), dc, a);
      }

      if (hud.showBlockRate.get()) {
         // 中间一列：BLOCK + 对方格挡到我攻击的比例，与两侧标签同一行
         FontRenderer valueFont = Fonts.interBold.get(11.0F);
         String value = blockValue(target);
         float bw = small.getStringWidth("BLOCK ") + valueFont.getStringWidth(value);
         float bx = midX - bw / 2.0F;
         text(small, "BLOCK ", bx, labelY, white(110), a);
         text(valueFont, value, bx + small.getStringWidth("BLOCK "), labelY, blockColor(target), a);
      }
   }

   private static void bar(float x, float y, float w, Color left, Color right, float pixel) {
      if (w > 0.3F) {
         ProgressBarWidget.fillRound(x, y, w, 3.0F, 1.5F, pixel, left, right, Float.MAX_VALUE);
      }
   }

   /** 头像下方 4 格：头/胸/腿/靴，没穿的格子很淡。 */
   private static void ticks(float x, float y, float w, float[] armor, float a, float pixel) {
      float gap = 1.5F;
      float seg = (w - gap * 3.0F) / 4.0F;
      for (int i = 0; i < 4; i++) {
         Color c = armor[i] < 0.0F ? white((int)(36 * a)) : ColorUtil.applyOpacity(duraColor(armor[i]), 0.92F * a);
         ProgressBarWidget.fillRound(x + i * (seg + gap), y, seg, 3.0F, 1.5F, pixel, c, null, Float.MAX_VALUE);
      }
   }

   // ---------------------------------------------------------------- Armor

   static void body(Player target, float x, float y, float w, float open, boolean mask, Interface ui, float pixel) {
      float h = bodyHeight();
      float a = clamp01(open);
      card(x, y, w, h, a, mask, pixel);
      if (mask) {
         return;
      }

      TargetHUD hud = hud();
      Smooth s = STATES.computeIfAbsent(target, p -> new Smooth());
      float pct = clamp01(target.getHealth() / Math.max(1.0F, target.getMaxHealth()));
      s.update(pct);
      float[] armor = armor(target);
      // 人形：头 4u / 躯干+手臂 5.5u / 腿 4u / 靴 1.6u，纵向居中
      float u = BODY_U;
      float figH = u * 15.1F + 3.0F;
      float bx = x + PAD + 1.0F;
      float by = y + (h - figH) / 2.0F;
      part(bx + u * 2.0F, by, u * 4.0F, u * 4.0F, armor[0], a, pixel);
      float torsoY = by + u * 4.0F + 1.0F;
      part(bx + u * 2.0F, torsoY, u * 4.0F, u * 5.5F, armor[1], a, pixel);
      part(bx, torsoY, u * 1.7F, u * 5.5F, armor[1], a, pixel);
      part(bx + u * 6.3F, torsoY, u * 1.7F, u * 5.5F, armor[1], a, pixel);
      float legY = torsoY + u * 5.5F + 1.0F;
      part(bx + u * 2.0F, legY, u * 1.9F, u * 4.0F, armor[2], a, pixel);
      part(bx + u * 4.1F, legY, u * 1.9F, u * 4.0F, armor[2], a, pixel);
      float bootY = legY + u * 4.0F + 1.0F;
      part(bx + u * 2.0F, bootY, u * 1.9F, u * 1.6F, armor[3], a, pixel);
      part(bx + u * 4.1F, bootY, u * 1.9F, u * 1.6F, armor[3], a, pixel);
      float tx = x + PAD + u * 8.0F + 10.0F;
      float right = x + w - PAD;
      float barW = right - tx;
      float barY = y + h - PAD - 2.0F;
      ProgressBarWidget.fillRound(tx, barY, barW, 2.0F, 1.0F, pixel, white((int)(30 * a)), null, Float.MAX_VALUE);
      if (hud.damageGhost.get() && s.ghost > s.shown + 0.002F) {
         ProgressBarWidget.fillRound(tx, barY, barW, 2.0F, 1.0F, pixel, white((int)(85 * a)), null, tx + barW * s.ghost);
      }

      if (s.shown > 0.002F) {
         Color l = lowHp(pct) ? new Color(255, 120, 110) : new Color(ColorUtil.swapAlpha(ui.color(0), 255.0F));
         Color r = lowHp(pct) ? new Color(255, 80, 120) : new Color(ColorUtil.swapAlpha(ui.color(90), 255.0F));
         ProgressBarWidget.fillRound(tx, barY, barW, 2.0F, 1.0F, pixel, ColorUtil.applyOpacity(l, a), ColorUtil.applyOpacity(r, a), tx + barW * s.shown);
      }

      if (a <= 0.12F) {
         return;
      }

      FontRenderer nameFont = Fonts.interMedium.get(13.0F);
      FontRenderer small = Fonts.interMedium.get(12.0F);
      FontRenderer big = Fonts.interBold.get(26.0F);
      text(nameFont, target.getName().getString(), tx, y + 11.0F + off(13.0F), white(175), a);
      if (hud.showDistance.get()) {
         String d = String.format("%.1fm", mc.player.distanceTo(target));
         text(small, d, right - small.getStringWidth(d), y + 11.0F + off(12.0F), white(110), a);
      }

      String hp = String.format("%.1f", target.getHealth());
      float hpY = y + 24.5F + off(26.0F);
      text(big, hp, tx, hpY, lowHp(pct) ? RED : Color.WHITE, a);
      // 单位与大号数字底对齐
      text(small, "HP", tx + big.getStringWidth(hp) + 2.0F, hpY + BASE_26 - BASE_12, white(120), a);
      int low = weakest(armor);
      FontRenderer pctFont = Fonts.interBold.get(14.0F);
      FontRenderer capFont = Fonts.interMedium.get(10.0F);
      String value = low >= 0 ? Math.round(armor[low] * 100.0F) + "%" : "-";
      String caption = low >= 0 ? SLOT_NAMES[low].toUpperCase() : "NO ARMOR";
      Color vc = low >= 0 ? duraColor(armor[low]) : white(120);
      text(pctFont, value, right - pctFont.getStringWidth(value), y + 22.0F + off(14.0F), vc, a);
      text(capFont, caption, right - capFont.getStringWidth(caption), y + 29.0F + off(10.0F), white(100), a);
      if (hud.showBlockRate.get()) {
         // 盔甲列左边再一列：对方格挡到我攻击的比例
         float colRight = right - armorColW() - 10.0F;
         String block = blockValue(target);
         text(pctFont, block, colRight - pctFont.getStringWidth(block), y + 22.0F + off(14.0F), blockColor(target), a);
         text(capFont, "BLOCK", colRight - capFont.getStringWidth("BLOCK"), y + 29.0F + off(10.0F), white(100), a);
      }
   }

   /** 人形的一块：按耐久上色；没穿 = 很淡的白。 */
   private static void part(float x, float y, float w, float h, float d, float a, float pixel) {
      Color c = d < 0.0F ? white((int)(30 * a)) : ColorUtil.applyOpacity(duraColor(d), 0.92F * a);
      ProgressBarWidget.fillRound(x, y, w, h, 0.9F, pixel, c, null, Float.MAX_VALUE);
   }

   /** 平滑血量：shown 约 120ms 追上；ghost 掉血后停 350ms 再较慢追下来，回血直接跟上。 */
   private static final class Smooth {
      float shown = -1.0F;
      float ghost;
      long last;
      long holdUntil;

      void update(float pct) {
         long now = System.currentTimeMillis();
         if (this.shown < 0.0F) {
            this.shown = pct;
            this.ghost = pct;
            this.last = now;
            return;
         }

         float dt = Math.min(0.1F, (now - this.last) / 1000.0F);
         this.last = now;
         if (dt <= 0.0F) {
            return;
         }

         if (pct < this.shown - 0.001F && this.ghost <= this.shown + 0.002F) {
            this.holdUntil = now + 350L;
         }

         this.shown += (pct - this.shown) * (1.0F - (float)Math.exp(-18.0F * dt));
         if (this.ghost < this.shown) {
            this.ghost = this.shown;
         } else if (now >= this.holdUntil) {
            this.ghost += (this.shown - this.ghost) * (1.0F - (float)Math.exp(-6.0F * dt));
         }
      }
   }
}
