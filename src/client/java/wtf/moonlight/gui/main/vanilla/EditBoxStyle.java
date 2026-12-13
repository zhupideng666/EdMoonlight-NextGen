package wtf.moonlight.gui.main.vanilla;

import java.awt.Color;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.util.render.RenderUtil;

/** 1.8 GuiTextField.drawModern on a 1.21 EditBox: underline, Inter text, soft selection, breathing caret. */
final class EditBoxStyle {
  /** [0] first visible char, [1] last cursor, [2] last length */
   private static final Map<EditBox, int[]> SCROLL = new WeakHashMap<>();
   private static final Map<EditBox, long[]> BLINK = new WeakHashMap<>();

   private EditBoxStyle() {
   }

   private static FontRenderer font() {
      return Fonts.interMedium.get(MenuStyle.FIELD_TEXT);
   }

   static void draw(EditBox box, float x, float y, float w, float h, float focusAnim, float alpha) {
      MenuStyle.textField(x, y, w, h, box.isFocused(), focusAnim, alpha);
      String d = box.getValue();
      int cursor = Math.min(wtf.moonlight.gui.ext.EditBoxExt.of(box).ed$cursorPos(), d.length());
      int highlight = Math.min(wtf.moonlight.gui.ext.EditBoxExt.of(box).ed$highlightPos(), d.length());
      int[] st = SCROLL.computeIfAbsent(box, k -> new int[3]);
      long[] blink = BLINK.computeIfAbsent(box, k -> new long[1]);
      long now = System.nanoTime();
      if (cursor != st[1] || d.length() != st[2]) {
         st[1] = cursor;
         st[2] = d.length();
         blink[0] = now;
      }

      FontRenderer font = font();
      float inner = w - 6.0F;
  // keep the cursor inside the visible part
      st[0] = Math.max(0, Math.min(st[0], d.length()));
      if (cursor < st[0]) {
         st[0] = cursor;
      }

      while (st[0] < cursor && font.getStringWidth(d.substring(st[0], cursor)) > inner) {
         st[0]++;
      }

      int start = st[0];
      int end = start;
      while (end < d.length() && font.getStringWidth(d.substring(start, end + 1)) <= inner) {
         end++;
      }

      float tx = x + 3.0F;
      float cy = y + h / 2.0F - 0.5F;
      MenuStyle.scissor(x, y, w, h);
      int a = Math.max(start, Math.min(cursor, highlight));
      int b = Math.min(end, Math.max(cursor, highlight));
      if (b > a) {
         float sx0 = tx + font.getStringWidth(d.substring(start, a));
         float sx1 = tx + font.getStringWidth(d.substring(start, b));
         Color c = MenuStyle.accent();
         RenderUtil.drawRect(sx0, cy - 6.0F, sx1 - sx0, 12.0F, new Color(c.getRed(), c.getGreen(), c.getBlue(), (int)(80.0F * alpha)));
      }

      Component hint = wtf.moonlight.gui.ext.EditBoxExt.of(box).ed$hint();
  // 空的时候总显示提示（原版打开就聚焦搜索框，聚焦时不显示的话只剩一条线）；光标画在提示前面
      if (d.isEmpty() && hint != null) {
         MenuStyle.text(hint.getString(), tx, cy, MenuStyle.FIELD_TEXT, false, 0.35F * alpha);
      } else {
         MenuStyle.text(d.substring(start, end), tx, cy, MenuStyle.FIELD_TEXT, true, (box.isActive() && wtf.moonlight.gui.ext.EditBoxExt.of(box).ed$editable() ? 0.92F : 0.4F) * alpha);
      }

      if (box.isFocused() && cursor >= start && cursor <= end) {
         float t = (now - blink[0]) / 1.0E9F;
         float k = t < 0.5F ? 1.0F : 0.5F + 0.5F * (float)Math.cos((t - 0.5F) * Math.PI * 2.0);
         float cx = tx + font.getStringWidth(d.substring(start, cursor)) - 0.5F;
         RenderUtil.drawRect(cx, cy - 6.0F, 1.0F, 12.0F, new Color(1.0F, 1.0F, 1.0F, Math.max(0.0F, Math.min(1.0F, 0.9F * k * alpha * focusAnim))));
      }

      MenuStyle.endScissor();
   }
}
