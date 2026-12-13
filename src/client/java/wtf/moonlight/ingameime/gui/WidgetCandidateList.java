package wtf.moonlight.ingameime.gui;

import wtf.moonlight.util.render.animations.Ease;
import java.awt.Color;
import java.util.List;
import net.minecraft.client.Minecraft;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.ScaledResolution;

/**
 * 候选条：白色圆角卡片，「序号 候选」横排，当前项蓝色胶囊（切换时滑过去），末尾灰色下箭头。
 * 排版只在 setContent / 换位置时做；每帧只画。
 */
public class WidgetCandidateList extends Widget {
   private static final int MAX = 10;
   private static final String[] LABELS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "10"};
  /** 胶囊与卡片边缘的间距（参考图里选中框和外框之间留有一段） */
   private static final float PAD = 3.0F;
   private static final float CARD_RADIUS = 5.0F;
   private static final float PILL_RADIUS = 3.0F;
   private static final float PILL_H = 12.0F;
   private static final float ITEM_PAD = 3.5F;
   private static final float LABEL_GAP = 2.0F;
   private static final float CHEVRON_W = 11.0F;
   private static final float GAP = 3.0F;
   private List<String> Candidates = null;
   private int Selected = -1;
   private int count;
   private final String[] text = new String[MAX];
   private final float[] itemX = new float[MAX];
   private final float[] itemW = new float[MAX];
   private final float[] labelW = new float[MAX];
   private float cardW;
   private float cardH;
   private float anchorX;
   private float anchorY;
   private float anchorH;
   private float drawX;
   private float drawY;
  // 胶囊滑动
   private float pillFrom;
   private float pillFromW;
   private long pillStart;
   private int lastSelected = -1;
   private long appearStart;
   private boolean wasActive;

   WidgetCandidateList() {
      this.Padding = 3;
   }

   public void setContent(List<String> candidates, int selected) {
      this.Candidates = candidates;
      this.Selected = selected;
      this.isDirty = true;
      this.layout();
   }

   @Override
   public boolean isActive() {
      return this.Candidates != null && !this.Candidates.isEmpty();
   }

  /** 由组合串布局时调用：候选条放在组合串下方，下面放不下就放上方 */
   void anchor(float x, float y, float h) {
      if (x != this.anchorX || y != this.anchorY || h != this.anchorH) {
         this.anchorX = x;
         this.anchorY = y;
         this.anchorH = h;
         this.place();
      }
   }

   @Override
   public void setPos(int x, int y) {
      this.anchor(x, y, 0.0F);
   }

   @Override
   public void layout() {
      if (this.isDirty) {
         this.isDirty = false;
         this.count = 0;
         if (this.isActive()) {
            FontRenderer f = ImeStyle.font();
            ScaledResolution sr = new ScaledResolution(Minecraft.getInstance());
            float maxW = sr.getScaledWidth() - 4.0F;
            float x = PAD;
            int n = Math.min(MAX, this.Candidates.size());
            for (int i = 0; i < n; i++) {
               String s = this.Candidates.get(i);
               s = s == null ? "" : s;
               f.preload(s);
               float lw = f.getStringWidth(LABELS[i]);
               float w = ITEM_PAD * 2.0F + lw + LABEL_GAP + f.getStringWidth(s);
               if (i > 0 && x + w + CHEVRON_W + PAD > maxW) {
                  break;
               }

               this.text[i] = s;
               this.labelW[i] = lw;
               this.itemX[i] = x;
               this.itemW[i] = w;
               x += w + (i + 1 < n ? 1.5F : 0.0F);
               this.count = i + 1;
            }

            this.cardW = x + GAP + CHEVRON_W + PAD;
            this.cardH = PILL_H + PAD * 2.0F;
            this.Width = (int)Math.ceil(this.cardW);
            this.Height = (int)Math.ceil(this.cardH);
            int sel = this.Selected;
            if (sel != this.lastSelected) {
               if (this.lastSelected >= 0 && this.lastSelected < this.count && sel >= 0 && sel < this.count) {
                  float[] cur = this.pillNow();
                  this.pillFrom = cur[0];
                  this.pillFromW = cur[1];
                  this.pillStart = System.currentTimeMillis();
               } else {
                  this.pillStart = 0L;
               }

               this.lastSelected = sel;
            }

            this.place();
         } else {
            this.Width = this.Height = 0;
            this.lastSelected = -1;
         }
      }
   }

   private void place() {
      ScaledResolution sr = new ScaledResolution(Minecraft.getInstance());
      float x = this.anchorX;
      float below = this.anchorY + this.anchorH + 2.0F;
      float y = below + this.cardH <= sr.getScaledHeight() - 1 ? below : this.anchorY - 2.0F - this.cardH;
      this.drawX = Math.max(1.0F, Math.min(x, sr.getScaledWidth() - this.cardW - 1.0F));
      this.drawY = Math.max(1.0F, y);
      this.X = (int)this.drawX;
      this.Y = (int)this.drawY;
   }

   private final float[] pillTmp = new float[2];

  /** 胶囊当前的 x / 宽（120ms EaseOutCubic 从上一项滑到当前项） */
   private float[] pillNow() {
      int sel = this.lastSelected;
      float tx = this.itemX[sel];
      float tw = this.itemW[sel];
      float k = this.pillStart == 0L ? 1.0F : Ease.easeOutCubic((System.currentTimeMillis() - this.pillStart) / 120.0F);
      this.pillTmp[0] = this.pillFrom + (tx - this.pillFrom) * k;
      this.pillTmp[1] = this.pillFromW + (tw - this.pillFromW) * k;
      return this.pillTmp;
   }

   @Override
   public void draw() {
      boolean active = this.isActive() && this.count > 0;
      if (active && !this.wasActive) {
         this.appearStart = System.currentTimeMillis();
      }

      this.wasActive = active;
      if (!active) {
         return;
      }

      float a = Ease.easeOutCubic((System.currentTimeMillis() - this.appearStart) / 110.0F);
      float x = this.drawX;
      float y = this.drawY + (1.0F - a) * 2.0F;
      ImeStyle.card(x, y, this.cardW, this.cardH, CARD_RADIUS, a);
      float rowY = y + PAD;
      int sel = this.lastSelected;
      float pillX = -1.0F;
      float pillW = 0.0F;
      if (sel >= 0 && sel < this.count) {
         float[] p = this.pillNow();
         pillX = p[0];
         pillW = p[1];
         Color pc = ImeStyle.color(ImeStyle.SLOT_ACCENT, Math.round(255.0F * a));
         if (pc != null) {
            RoundedUtil.drawRound(x + pillX, rowY, pillW, PILL_H, PILL_RADIUS, pc);
         }
      }

      FontRenderer f = ImeStyle.font();
      float ty = ImeStyle.textY(rowY + PILL_H / 2.0F);
      for (int i = 0; i < this.count; i++) {
  // 胶囊盖住多少，文字就多接近白色（滑动时颜色跟着过渡）
         float cover = pillX < 0.0F ? 0.0F : Math.max(0.0F, Math.min(1.0F, 1.0F - Math.abs(pillX - this.itemX[i]) / Math.max(1.0F, this.itemW[i])));
         int textC = lerp(ImeStyle.TEXT, ImeStyle.SELECTED_TEXT, cover);
         int labelC = lerp(ImeStyle.INDEX, ImeStyle.SELECTED_TEXT, cover);
         float ix = x + this.itemX[i] + ITEM_PAD;
         int la = ImeStyle.argb(labelC, a * (0.85F + 0.15F * cover));
         int ta = ImeStyle.argb(textC, a);
         if (la != 0) {
            f.drawString(LABELS[i], ix, ty, la);
         }

         if (ta != 0) {
            f.drawString(this.text[i], ix + this.labelW[i] + LABEL_GAP, ty, ta);
         }
      }

      ImeStyle.chevron(x + this.cardW - PAD - CHEVRON_W / 2.0F, rowY + PILL_H / 2.0F, 2.4F, Math.round(255.0F * a));
   }

   private static int lerp(int c0, int c1, float t) {
      if (t <= 0.0F) {
         return c0;
      } else if (t >= 1.0F) {
         return c1;
      }

      int r = (int)((c0 >> 16 & 0xFF) + ((c1 >> 16 & 0xFF) - (c0 >> 16 & 0xFF)) * t);
      int g = (int)((c0 >> 8 & 0xFF) + ((c1 >> 8 & 0xFF) - (c0 >> 8 & 0xFF)) * t);
      int b = (int)((c0 & 0xFF) + ((c1 & 0xFF) - (c0 & 0xFF)) * t);
      return r << 16 | g << 8 | b;
   }
}
