package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.EffectUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * Potion HUD "Type 1"：和 Keybinds 同一张卡片（HudCard 版式）。
 * 标题带 = 药瓶图标 + Potions + 效果数量；每行 = 效果图标（与标题图标同列）+ 名字（与标题同起点）+ 右侧时长键帽。
 * 增益效果键帽亮主题色、减益亮红；最后 10 秒键帽变红并呼吸闪烁。行进出/重排缓动。
 */
final class PotionCard {
   private static final float MIN_W = 104.0F;
   private static final Color SOFT_RED = new Color(255, 95, 95);

   private final Map<Holder<MobEffect>, Row> rows = new HashMap<>();
   private final List<Row> ordered = new ArrayList<>();
   private final long[] lastFrame = new long[1];
   private float panelW = MIN_W;
   private float panelH;
   private int count;

   private static final class Row {
      MobEffectInstance effect;
      String name = "";
      float nameW;
      String time = "";
      float timeW;
      float weight;
      float slot = -1.0F;
      int target;
      boolean visible;
   }

   float width() {
      return this.panelW;
   }

   float height() {
      return HudCard.HEADER_H + this.panelH;
   }

   void layout(Iterable<MobEffectInstance> effects, java.util.function.Function<MobEffectInstance, String> naming, boolean animate) {
      float k = HudCard.factor(this.lastFrame, animate);
      FontRenderer nameFont = Fonts.interMedium.get(14.0F);
      FontRenderer timeFont = Fonts.interSemiBold.get(12.0F);
      for (Row row : this.rows.values()) {
         row.visible = false;
      }

      List<Row> wanted = new ArrayList<>();
      for (MobEffectInstance effect : effects) {
         Row row = this.rows.computeIfAbsent(effect.getEffect(), h -> new Row());
         row.effect = effect;
         String name = naming.apply(effect);
         if (!name.equals(row.name)) {
            row.name = name;
            row.nameW = nameFont.getStringWidth(name);
         }
         String time = effect.isInfiniteDuration() ? "∞" : EffectUtil.duration(effect);
         if (!time.equals(row.time)) {
            row.time = time;
            row.timeW = timeFont.getStringWidth(time);
         }
         row.visible = true;
         wanted.add(row);
      }

      // 按名字固定顺序，时长变化不会让行跳来跳去
      wanted.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
      for (int i = 0; i < wanted.size(); i++) {
         wanted.get(i).target = i;
      }
      this.count = wanted.size();

      float maxRight = 0.0F;
      float extent = 0.0F;
      this.ordered.clear();
      for (Iterator<Row> it = this.rows.values().iterator(); it.hasNext(); ) {
         Row row = it.next();
         if (row.visible) {
            if (row.slot < 0.0F) {
               row.slot = row.target;
            }
            row.weight = HudCard.approach(row.weight, 1.0F, k);
            row.slot = HudCard.approach(row.slot, row.target, k);
            extent = Math.max(extent, row.target + 1.0F);
         } else {
            row.weight = HudCard.approach(row.weight, 0.0F, k);
            if (row.weight <= 0.0F) {
               it.remove();
               continue;
            }
         }
         this.ordered.add(row);
         // 时长按 "00:00" 宽度留位，倒计时数字变化时宽度不抖
         maxRight = Math.max(maxRight, row.nameW + 12.0F + HudCard.chipWidth(Math.max(row.timeW, timeFont.getStringWidth("00:00"))));
      }

      this.panelH = HudCard.approach(this.panelH, HudCard.listHeight(extent), k);
      float target = Math.max(MIN_W, Math.max(HudCard.headerWidth("Potions", String.valueOf(this.count)), HudCard.TEXT_X + maxRight + HudCard.PAD));
      this.panelW = HudCard.approach(this.panelW, target, k);
   }

   void draw(float x, float y, boolean shadow, int bg, int themeColor, wtf.moonlight.gui.widget.Widget owner, int factor, float scale, int windowH) {
      float h = this.height();
      RoundedUtil.drawRound(x, y, this.panelW, h, HudCard.RADIUS, shadow ? Color.BLACK : HudCard.base(bg));
      if (shadow) {
         return;
      }

      int accent = ColorUtil.swapAlpha(themeColor, 255.0F);
      drawFlask(HudCard.iconCenterX(x), y + HudCard.HEADER_H / 2.0F, accent);
      HudCard.header(x, y, this.panelW, this.panelH, "Potions", String.valueOf(this.count), accent);
      if (this.panelH <= 0.5F) {
         return;
      }

      float top = y + HudCard.HEADER_H;
      HudCard.scissor(owner, x, top, this.panelW, top + this.panelH, factor, scale, windowH);
      try {
         FontRenderer nameFont = Fonts.interMedium.get(14.0F);
         float pulse = (float)(0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 160.0));
         for (Row row : this.ordered) {
            float a = row.weight;
            if (a < 0.05F) {
               continue;
            }

            float cy = HudCard.rowCenter(y, row.slot);
            float slide = (1.0F - a) * 6.0F;
            float icx = HudCard.iconCenterX(x) + slide;
            EffectUtil.drawIcon(row.effect, icx - 4.5F, cy - 4.5F, 9, a);
            nameFont.drawString(row.name, x + HudCard.TEXT_X + slide, cy + HudCard.OFF_14, ColorUtil.swapAlpha(-1, 255.0F * a));

            boolean harmful = row.effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL;
            int tint = harmful ? SOFT_RED.getRGB() : accent;
            float lit = 1.0F;
            if (!row.effect.isInfiniteDuration() && row.effect.getDuration() < 200) {
               // 最后 10 秒：越接近结束越红，键帽呼吸
               float urgency = 1.0F - row.effect.getDuration() / 200.0F;
               tint = ColorUtil.interpolateColor2(new Color(tint | 0xFF000000), SOFT_RED, urgency);
               lit = 0.45F + 0.55F * pulse;
            }
            int textColor = HudCard.light(tint);
            HudCard.chip(x + this.panelW - HudCard.PAD + slide, cy, row.time, row.timeW, lit, tint, textColor, a);
         }
      } finally {
         RenderUtil.stopGlScissor();
      }
   }

   /** 标题图标：药瓶（瓶塞 + 瓶颈 + 圆瓶身描边 + 液面）。 */
   private static void drawFlask(float cx, float cy, int accent) {
      Color c = new Color(accent);
      // 瓶身：直径 7 的圆环，中心略低
      float by = cy + 1.0F;
      RoundedUtil.drawRoundOutline(cx - 3.0F, by - 3.0F, 6.0F, 6.0F, 3.0F, 1.0F, new Color(0, 0, 0, 0), c);
      // 液面：下半圆
      RoundedUtil.drawRound(cx - 2.0F, by - 0.2F, 4.0F, 2.2F, 1.1F, c);
      // 瓶颈 + 瓶塞
      RoundedUtil.drawRound(cx - 1.0F, by - 5.6F, 2.0F, 2.0F, 0.4F, c);
      RoundedUtil.drawRound(cx - 1.8F, by - 6.0F, 3.6F, 1.0F, 0.5F, c);
   }
}
