// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.component.impl;
import net.minecraft.client.Minecraft;

import net.minecraft.client.gui.screens.Screen;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import wtf.moonlight.util.render.legacy.GlStateManager;
// EdMoonlight-PORT: 1.8 import net.minecraft.util.ChatAllowedCharacters
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.values.impl.MessageListValue;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.EaseOutSine;

/**
 * 消息列表（KillSay 连杀消息）：一行一条「序号 + 文本」，悬停出现 ↑ ↓ ×（上移 / 下移只交换文本，序号不动；× 点两次删除）。
 * 点文本进入编辑（自动换行，下方预览展开占位符后的样子和长度），点序号改序号（与已有序号相同时两条互换文本）。
 * 底部芯片：添加 / 重新编号 / 导入预设 / 重载。每次改动立即写回文件，文件被外部改了也会同步过来。
 */
public class MessageListComponent extends Component {
   private static final float LABEL_H = 14.0F;
   private static final float ROW_H = 13.0F;
   private static final float ROW_GAP = 1.0F;
   private static final float LINE_H = 9.0F;
   private static final float KEY_W = 14.0F;
   private static final float KEY_H = 9.0F;
   private static final float ICON_STEP = 9.0F;
   private static final float FOOTER_GAP = 3.0F;
   private static final int TEXT_MAX = 256;
   private static final int KEY_MAX = 3;
   private static final int CHAT_LIMIT = 100;
   private static final long ARM_MS = 2500L;
   private static final String SAMPLE_NAME = "Steve";
   private static final String WORST_NAME = "ABCDEFGHIJKLMNOP";
   private static final Color DANGER = new Color(235, 87, 87);
   private static final Color WARN = new Color(242, 190, 80);

   /** 正在输入的列表：DropdownGUI 用它决定 Esc 先退出输入、输入时暂停 InvMove */
   private static MessageListComponent typing;

   private final MessageListValue setting;
   private final List<Row> rows = new ArrayList<>();
   private TreeMap<Integer, String> synced;
   private long lastSync;

   private Row editing;
   private boolean editingKey;
   private String buffer = "";

   private Row armedRow;
   private long armedRowAt;
   private long presetArmedAt;
   private final EaseOutSine presetAnim = new EaseOutSine(200, 1.0);

   private String previewSource;
   private String previewText = "";
   private int previewWorst;

   private static final class Row {
      int key;
      String text;

      Row(int key, String text) {
         this.key = key;
         this.text = text;
      }
   }

   public MessageListComponent(MessageListValue setting) {
      this.setting = setting;
      this.presetAnim.setDirection(Direction.BACKWARDS);
   }

   public static boolean isTyping() {
      return typing != null;
   }

   /** Esc：放弃这次输入 */
   public static void cancelTyping() {
      if (typing != null) {
         typing.cancel();
      }
   }
   // ───────────── 数据 ─────────────

   /** 不在输入时每秒对一次文件（loader 自己按修改时间判断要不要重读），内容变了才重建行 */
   private void sync(boolean force) {
      long now = System.currentTimeMillis();
      if (this.editing != null || !force && this.synced != null && now - this.lastSync < 1000L) {
         return;
      }

      this.lastSync = now;
      TreeMap<Integer, String> data = this.setting.load();
      if (force || !data.equals(this.synced)) {
         this.synced = data;
         this.rows.clear();
         data.forEach((k, v) -> this.rows.add(new Row(k, v)));
         this.armedRow = null;
      }
   }

   private void persist() {
      this.rows.removeIf(row -> row.text.isEmpty());
      this.rows.sort((a, b) -> Integer.compare(a.key, b.key));
      TreeMap<Integer, String> data = new TreeMap<>();

      for (Row row : this.rows) {
         data.put(row.key, row.text);
      }

      this.setting.save(data);
      this.synced = data;
      this.lastSync = System.currentTimeMillis();
   }

   private int nextKey() {
      int max = 0;

      for (Row row : this.rows) {
         max = Math.max(max, row.key);
      }

      return max + 1;
   }

   private Row find(int key, Row except) {
      for (Row row : this.rows) {
         if (row != except && row.key == key) {
            return row;
         }
      }

      return null;
   }

   // ───────────── 输入 ─────────────

   private void start(Row row, boolean key) {
      if (typing != null && typing != this) {
         typing.commit();
      }

      this.commit();
      this.editing = row;
      this.editingKey = key;
      this.buffer = key ? String.valueOf(row.key) : row.text;
      this.previewSource = null;
      typing = this;
   }

   private void stopEditing() {
      this.editing = null;
      this.buffer = "";
      if (typing == this) {
         typing = null;
      }
   }

   /** 结束输入并保存：序号与别的行相同时两行互换文本；文本清空的新行直接丢掉，旧行清空视为撤销 */
   public void commit() {
      Row row = this.editing;
      if (row == null) {
         return;
      }

      boolean isNew = row.text.isEmpty();
      if (this.editingKey) {
         int key;
         try {
            key = Integer.parseInt(this.buffer);
         } catch (NumberFormatException var6) {
            key = -1;
         }

         if (key > 0 && key != row.key) {
            Row other = this.find(key, row);
            if (other != null) {
               String text = other.text;
               other.text = row.text;
               row.text = text;
            } else {
               row.key = key;
            }
         }
      } else {
         String text = this.buffer.replace("§", "").trim();
         if (!text.isEmpty()) {
            row.text = text;
         }
      }

      this.stopEditing();
      if (isNew && row.text.isEmpty()) {
         this.rows.remove(row);
      }

      this.persist();
   }

   private void cancel() {
      Row row = this.editing;
      this.stopEditing();
      if (row != null && row.text.isEmpty()) {
         this.rows.remove(row);
      }
   }

   /** 文本框之外的点击 / 切页 / 关闭界面：提交输入 */
   public void blur() {
      this.commit();
   }

   private void add() {
      this.commit();
      Row row = new Row(this.nextKey(), "");
      this.rows.add(row);
      this.start(row, false);
   }

   private void renumber() {
      this.commit();

      for (int i = 0; i < this.rows.size(); i++) {
         this.rows.get(i).key = i + 1;
      }

      this.persist();
   }

   private boolean presetArmed() {
      return System.currentTimeMillis() - this.presetArmedAt < ARM_MS;
   }

   /** 导入预设会替换整个列表：列表不为空时第一次点击只"上膛" */
   private void importPreset() {
      this.commit();
      if (!this.rows.isEmpty() && !this.presetArmed()) {
         this.presetArmedAt = System.currentTimeMillis();
         return;
      }

      this.presetArmedAt = 0L;
      this.rows.clear();
      String[] preset = this.setting.getPreset();

      for (int i = 0; i < preset.length; i++) {
         this.rows.add(new Row(i + 1, preset[i]));
      }

      this.persist();
   }

   /** 和相邻一行交换文本（dir = -1 上移，1 下移） */
   private void move(Row row, int dir) {
      this.commit();
      int a = this.rows.indexOf(row);
      int b = a + dir;
      if (a < 0 || b < 0 || b >= this.rows.size()) {
         return;
      }

      Row ra = this.rows.get(a);
      Row rb = this.rows.get(b);
      String text = ra.text;
      ra.text = rb.text;
      rb.text = text;
      this.persist();
   }

   private void remove(Row row) {
      if (this.armedRow != row || System.currentTimeMillis() - this.armedRowAt > ARM_MS) {
         this.armedRow = row;
         this.armedRowAt = System.currentTimeMillis();
         return;
      }

      this.commit();
      this.armedRow = null;
      this.rows.remove(row);
      this.persist();
   }

   private boolean armed(Row row) {
      return this.armedRow == row && System.currentTimeMillis() - this.armedRowAt <= ARM_MS;
   }
   // ───────────── 布局 ─────────────

   private float left() {
      return this.getX() + DropdownStyle.SET_PAD - 2.0F;
   }

   private float right() {
      return this.getX() + this.getWidth() - (DropdownStyle.SET_PAD - 2.0F);
   }

   private float keyX() {
      return this.left() + 2.0F;
   }

   private float textX() {
      return this.keyX() + KEY_W + 4.0F;
   }

   /** 编辑时文本占满整行；平时给右侧三个图标让位 */
   private float textMaxW(boolean edit) {
      return this.right() - 3.0F - this.textX() - (edit ? 0.0F : ICON_STEP * 3.0F + 1.0F);
   }

   private float iconX(int which) {
      return this.right() - 4.0F - ICON_STEP * (2 - which) - 3.0F;
   }

   /** 按字符宽度换行（中文没有空格可断） */
   private static List<String> wrap(DropdownFont font, String text, float maxW) {
      List<String> lines = new ArrayList<>();
      StringBuilder line = new StringBuilder();

      for (int i = 0; i < text.length(); i++) {
         line.append(text.charAt(i));
         if (line.length() > 1 && font.getStringWidth(line.toString()) > maxW) {
            line.setLength(line.length() - 1);
            lines.add(line.toString());
            line.setLength(0);
            line.append(text.charAt(i));
         }
      }

      lines.add(line.toString());
      return lines;
   }

   private List<String> editLines() {
      return wrap(DropdownStyle.small(), this.buffer, this.textMaxW(true) - 2.0F);
   }

   private float rowHeight(Row row) {
      if (row != this.editing || this.editingKey) {
         return ROW_H;
      }

      // 文本行 + 一行预览
      return 3.0F + this.editLines().size() * LINE_H + LINE_H + 2.0F;
   }

   private float rowsTop() {
      return this.getY() + LABEL_H;
   }

   private float footerY() {
      float y = this.rowsTop();
      if (this.rows.isEmpty()) {
         return y + ROW_H + FOOTER_GAP;
      }

      for (Row row : this.rows) {
         y += this.rowHeight(row) + ROW_GAP;
      }

      return y - ROW_GAP + FOOTER_GAP;
   }

   private List<String> chipLabels() {
      return Arrays.asList("+ Add", "Renumber", this.presetArmed() ? "Replace?" : "Preset", "Reload");
   }

   /** Chips.layout 的 y 是标题行的顶部，这里把标题高度减回去，让芯片直接接在列表下面 */
   private List<float[]> chipRects() {
      return Chips.layout(this.chipLabels(), this.getX(), this.footerY() - Chips.LABEL_H, this.getWidth());
   }

   @Override
   public float getHeight() {
      this.sync(false);
      List<float[]> chips = this.chipRects();
      float[] last = chips.get(chips.size() - 1);
      return last[1] + last[3] + Chips.BOTTOM - this.getY();
   }
   // ───────────── 绘制 ─────────────

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      Chips.drawLabel(this.setting.getName(), this.getX(), this.getY(), this.getWidth());
      DropdownFont small = DropdownStyle.small();
      String count = String.valueOf(this.rows.size());
      small.drawString(
         count,
         this.getX() + this.getWidth() - DropdownStyle.SET_PAD - small.getStringWidth(count),
         DropdownStyle.textY(small, this.getY() + LABEL_H / 2.0F + 0.5F),
         DropdownStyle.TEXT_FAINT.getRGB()
      );
      float y = this.rowsTop();
      if (this.rows.isEmpty()) {
         small.drawString("No messages  ·  + Add or Preset", this.textX() - KEY_W - 4.0F, DropdownStyle.textY(small, y + ROW_H / 2.0F), DropdownStyle.TEXT_FAINT.getRGB());
      }

      for (int i = 0; i < this.rows.size(); i++) {
         Row row = this.rows.get(i);
         float h = this.rowHeight(row);
         this.drawRow(row, i, y, h, mouseX, mouseY);
         y += h + ROW_GAP;
      }

      List<String> labels = this.chipLabels();
      List<float[]> rects = this.chipRects();
      this.presetAnim.setDirection(this.presetArmed() ? Direction.FORWARDS : Direction.BACKWARDS);

      for (int i = 0; i < labels.size(); i++) {
         float[] r = rects.get(i);
         Chips.drawChip(labels.get(i), r, i == 2 ? (float)this.presetAnim.getOutput() : 0.0F, DropdownStyle.hovered(r[0], r[1], r[2], r[3], mouseX, mouseY));
      }
   }

   private void drawRow(Row row, int index, float y, float h, int mouseX, int mouseY) {
      boolean edit = row == this.editing;
      boolean hover = DropdownStyle.hovered(this.left(), y, this.right() - this.left(), h, mouseX, mouseY);
      Color bg = edit ? DropdownStyle.white(26) : DropdownStyle.white(hover ? 20 : 12);
      DropdownStyle.round(this.left(), y, this.right() - this.left(), h, 3.0F, bg);
      DropdownFont small = DropdownStyle.small();
      float firstCy = y + ROW_H / 2.0F;

      // 序号小胶囊
      boolean keyEdit = edit && this.editingKey;
      float kx = this.keyX();
      float ky = firstCy - KEY_H / 2.0F;
      boolean keyHover = DropdownStyle.hovered(kx, ky, KEY_W, KEY_H, mouseX, mouseY);
      Color keyBg = keyEdit ? DropdownStyle.accent() : DropdownStyle.white(keyHover ? 34 : 20);
      DropdownStyle.round(kx, ky, KEY_W, KEY_H, KEY_H / 2.0F, keyBg);
      String key = keyEdit ? this.buffer : String.valueOf(row.key);
      Color keyColor = keyEdit ? DropdownStyle.onAccent() : DropdownStyle.TEXT_DIM;
      small.drawString(key, kx + (KEY_W - small.getStringWidth(key)) / 2.0F, DropdownStyle.textY(small, firstCy), keyColor.getRGB());
      if (keyEdit) {
         this.caret(kx + (KEY_W + small.getStringWidth(key)) / 2.0F + 0.5F, firstCy, DropdownStyle.onAccent());
      }

      float tx = this.textX();
      if (edit && !this.editingKey) {
         List<String> lines = this.editLines();
         float ly = y + 3.0F;

         for (String line : lines) {
            small.drawString(line, tx, DropdownStyle.textY(small, ly + LINE_H / 2.0F), DropdownStyle.TEXT.getRGB());
            ly += LINE_H;
         }

         String last = lines.get(lines.size() - 1);
         this.caret(tx + small.getStringWidth(last) + 0.5F, ly - LINE_H / 2.0F, DropdownStyle.TEXT);
         this.drawPreview(tx, ly, this.textMaxW(true));
         return;
      }

      String text = DropdownStyle.trim(small, row.text, this.textMaxW(false));
      small.drawString(text, tx, DropdownStyle.textY(small, firstCy), (hover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
      if (!hover || edit) {
         return;
      }

      // 悬停：↑ ↓ ×
      String[] glyphs = {"↑", "↓", this.armed(row) ? "!" : "×"};
      boolean[] enabled = {index > 0, index < this.rows.size() - 1, true};

      for (int i = 0; i < 3; i++) {
         float ix = this.iconX(i);
         boolean over = enabled[i] && DropdownStyle.hovered(ix - 1.0F, y, ICON_STEP, ROW_H, mouseX, mouseY);
         Color c;
         if (i == 2 && this.armed(row)) {
            c = DANGER;
         } else if (!enabled[i]) {
            c = DropdownStyle.white(40);
         } else {
            c = over ? (i == 2 ? DANGER : DropdownStyle.TEXT) : DropdownStyle.TEXT_FAINT;
         }

         small.drawString(glyphs[i], ix + (ICON_STEP - 2.0F - small.getStringWidth(glyphs[i])) / 2.0F, DropdownStyle.textY(small, firstCy), c.getRGB());
      }
   }

   private void drawPreview(float x, float y, float maxW) {
      if (!this.buffer.equals(this.previewSource)) {
         // <Random> 每次都不一样：只在文本变了时重新生成，避免预览闪烁
         this.previewSource = this.buffer;
         this.previewText = this.setting.preview(this.buffer, SAMPLE_NAME);
         this.previewWorst = this.setting.preview(this.buffer, WORST_NAME).length();
      }

      DropdownFont small = DropdownStyle.small();
      String length = this.previewWorst + "/" + CHAT_LIMIT;
      Color lengthColor = this.previewWorst > CHAT_LIMIT ? DANGER : this.previewWorst > CHAT_LIMIT - 10 ? WARN : DropdownStyle.TEXT_FAINT;
      float lengthW = small.getStringWidth(length);
      float cy = y + LINE_H / 2.0F;
      String shown = DropdownStyle.trim(small, this.previewText.isEmpty() ? "-" : this.previewText, maxW - lengthW - 4.0F);
      small.drawString(shown, x, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
      small.drawString(length, x + maxW - lengthW, DropdownStyle.textY(small, cy), lengthColor.getRGB());
   }

   private void caret(float x, float cy, Color color) {
      if (!this.editingKey) {
         // 局内输入法只接消息文本（序号只收数字，不开输入法）
         wtf.moonlight.ingameime.TextInputs.report(this, x, cy - 3.5F);
      }

      if (System.currentTimeMillis() / 530L % 2L == 0L) {
         // 细光标用普通矩形；圆角着色器在过细的形状上会变淡
         DropdownStyle.rect(x, cy - 3.5F, 0.75F, 7.0F, color.getRGB());
         GlStateManager.resetColor();
      }
   }
   // ───────────── 鼠标 / 键盘 ─────────────

   private static boolean inside(float x, float y, float w, float h, int mouseX, int mouseY) {
      return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      if (mouseButton != 0) {
         this.commit();
         return;
      }

      List<String> labels = this.chipLabels();
      List<float[]> rects = this.chipRects();

      for (int i = 0; i < labels.size(); i++) {
         if (Chips.inside(rects.get(i), mouseX, mouseY)) {
            switch (i) {
               case 0 -> this.add();
               case 1 -> this.renumber();
               case 2 -> this.importPreset();
               default -> {
                  this.commit();
                  this.sync(true);
               }
            }

            return;
         }
      }

      float y = this.rowsTop();

      for (int i = 0; i < this.rows.size(); i++) {
         Row row = this.rows.get(i);
         float h = this.rowHeight(row);
         if (inside(this.left(), y, this.right() - this.left(), h, mouseX, mouseY)) {
            float firstCy = y + ROW_H / 2.0F;
            if (inside(this.keyX() - 1.0F, firstCy - KEY_H / 2.0F - 1.0F, KEY_W + 2.0F, KEY_H + 2.0F, mouseX, mouseY)) {
               if (row != this.editing || !this.editingKey) {
                  this.start(row, true);
               }

               return;
            }

            if (row != this.editing && mouseY <= y + ROW_H) {
               // 图标只在悬停时出现，点击时鼠标一定在这一行上
               if (i > 0 && inside(this.iconX(0) - 1.0F, y, ICON_STEP, ROW_H, mouseX, mouseY)) {
                  this.move(row, -1);
                  return;
               }

               if (i < this.rows.size() - 1 && inside(this.iconX(1) - 1.0F, y, ICON_STEP, ROW_H, mouseX, mouseY)) {
                  this.move(row, 1);
                  return;
               }

               if (inside(this.iconX(2) - 1.0F, y, ICON_STEP, ROW_H, mouseX, mouseY)) {
                  this.remove(row);
                  return;
               }
            }

            if (row != this.editing || this.editingKey) {
               this.start(row, false);
            }

            return;
         }

         y += h + ROW_GAP;
      }

      this.commit();
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      if (this.editing == null) {
         return;
      }

      if (keyCode == Keyboard.KEY_ESCAPE) {
         this.cancel();
         return;
      }

      if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
         this.commit();
         return;
      }

      if (keyCode == Keyboard.KEY_TAB) {
         // Tab：序号 ⇄ 文本
         Row row = this.editing;
         boolean toKey = !this.editingKey;
         this.commit();
         if (this.rows.contains(row)) {
            this.start(row, toKey);
         }

         return;
      }

      int max = this.editingKey ? KEY_MAX : TEXT_MAX;
      if (keyCode == Keyboard.KEY_BACK) {
         if (!this.buffer.isEmpty()) {
            if (Minecraft.getInstance().hasControlDown()) {
               // Ctrl+退格：删到上一个空格
               String trimmed = this.buffer.replaceAll("\\s+$", "");
               int cut = trimmed.lastIndexOf(' ');
               this.buffer = cut < 0 ? "" : trimmed.substring(0, cut + 1);
            } else {
               this.buffer = this.buffer.substring(0, this.buffer.length() - 1);
            }
         }

         return;
      }

      if (wtf.moonlight.util.render.legacy.LegacyScreen.isKeyComboCtrlV(keyCode)) {
         String paste = net.minecraft.util.StringUtil.filterText(wtf.moonlight.util.render.legacy.LegacyScreen.getClipboardString().replace('\n', ' ').replace('\r', ' '));
         if (this.editingKey) {
            paste = paste.replaceAll("[^0-9]", "");
         }

         this.buffer = (this.buffer + paste).substring(0, Math.min(max, this.buffer.length() + paste.length()));
         return;
      }

      boolean allowed = this.editingKey ? Character.isDigit(typedChar) : net.minecraft.util.StringUtil.isAllowedChatCharacter(typedChar);
      if (allowed && this.buffer.length() < max) {
         this.buffer = this.buffer + typedChar;
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
