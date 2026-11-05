package wtf.moonlight.ingameime.gui;

import ingameime.PreEditRect;
import net.minecraft.client.Minecraft;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.ingameime.ClientProxy;
import wtf.moonlight.ingameime.Internal;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * 组合串：贴在输入框光标处，白字 + 下划线（参考系统输入法的行内组合串），光标处一条细竖线。
 * 底下垫一块很淡的暗色圆角，组合串压在已有文字上时也看得清。
 */
public class WidgetPreEdit extends Widget {
   private static final float PAD_X = 2.0F;
   private static final float ROW_H = 10.0F;
   private String Content = null;
   private int Cursor = -1;
   private String CachedBefore = null;
   private String CachedAfter = null;
   private float beforeW;
   private float afterW;
   private long blinkStart;

   public void setContent(String content, int cursor) {
      this.Cursor = cursor;
      this.Content = content;
      if (this.Content != null) {
         int safeCursor = Math.max(0, Math.min(this.Cursor, this.Content.length()));
         this.CachedBefore = this.Content.substring(0, safeCursor);
         this.CachedAfter = this.Content.substring(safeCursor);
         FontRenderer f = ImeStyle.font();
         f.preload(this.Content);
         this.beforeW = f.getStringWidth(this.CachedBefore);
         this.afterW = f.getStringWidth(this.CachedAfter);
      } else {
         this.CachedBefore = null;
         this.CachedAfter = null;
         this.beforeW = 0.0F;
         this.afterW = 0.0F;
      }

      this.blinkStart = System.currentTimeMillis();
      this.isDirty = true;
      this.layout();
   }

   @Override
   public void layout() {
      if (this.isDirty) {
         if (this.isActive()) {
            this.Width = (int)Math.ceil(this.beforeW + this.afterW + PAD_X * 2.0F + 1.0F);
            this.Height = (int)ROW_H;
         } else {
            this.Width = this.Height = 0;
         }

         // 与原版输入框的文字行对齐（offsetY 是输入框文字顶边）
         ScaledResolution sr = new ScaledResolution(Minecraft.getInstance());
         this.X = Math.max(0, Math.min(this.offsetX - (int)PAD_X, sr.getScaledWidth() - this.Width));
         this.Y = Math.max(0, Math.min(this.offsetY - 1, sr.getScaledHeight() - this.Height));
         this.isDirty = false;
         WidgetCandidateList list = ClientProxy.Screen.CandidateList;
         list.anchor(this.X, this.Y, this.Height);
         if (Internal.LIBRARY_LOADED && Internal.InputCtx != null) {
            PreEditRect rect = new PreEditRect();
            rect.setX(this.X);
            rect.setY(this.Y);
            rect.setHeight(this.Height);
            rect.setWidth(this.Width);
            Internal.InputCtx.setPreEditRect(rect);
         }
      }
   }

   @Override
   public boolean isActive() {
      return this.Content != null && !this.Content.isEmpty();
   }

   @Override
   public void draw() {
      if (this.isActive()) {
         FontRenderer f = ImeStyle.font();
         float x = this.X;
         float y = this.Y;
         float w = this.Width;
         java.awt.Color back = ImeStyle.color(ImeStyle.SLOT_DARK, 200);
         wtf.moonlight.util.render.RoundedUtil.drawRound(x, y, w, ROW_H, 2.5F, back);
         float tx = x + PAD_X;
         float cy = y + ROW_H / 2.0F;
         float ty = ImeStyle.textY(cy);
         f.drawString(this.CachedBefore, tx, ty, 0xFF000000 | ImeStyle.PREEDIT);
         float caretX = tx + this.beforeW;
         f.drawString(this.CachedAfter, caretX + 1.0F, ty, 0xFF000000 | ImeStyle.PREEDIT);
         // 下划线：整段组合串
         float underY = Math.min(y + ROW_H - 1.0F, ImeStyle.baseline(ty) + 1.0F);
         Draw2D.rect(tx, underY, this.beforeW + this.afterW + 1.0F, Math.max(ImeStyle.hair, 0.5F), ImeStyle.argb(ImeStyle.PREEDIT, 0.85F));
         // 光标：前 0.5s 常亮，之后平滑明暗
         float t = (System.currentTimeMillis() - this.blinkStart) / 1000.0F;
         float blink = t < 0.5F ? 1.0F : 0.55F + 0.45F * (float)Math.cos((t - 0.5F) * Math.PI * 2.0);
         Draw2D.rect(caretX, y + 1.5F, Math.max(ImeStyle.hair, 0.5F), ROW_H - 3.0F, ImeStyle.argb(ImeStyle.PREEDIT, blink));
      }
   }
}
