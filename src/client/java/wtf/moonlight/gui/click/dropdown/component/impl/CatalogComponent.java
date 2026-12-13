package wtf.moonlight.gui.click.dropdown.component.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.accessory.Catalog;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.values.impl.CatalogValue;
import wtf.moonlight.util.render.MouseUtil;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 饰品选择器：名称 + 数量，搜索框，固定高度、可独立滚动的缩略图网格（第一格是 None），底部是当前选中 / 加载状态。
 * 头饰与翅膀的缩略图是实时 3D 模型（悬停时旋转），动态披风播放原始帧动画，其余披风与宠物用预览图。
 */
public class CatalogComponent extends Component {
   private static final float LABEL_H = 14.0F;
   private static final float SEARCH_H = 15.0F;
   private static final float GAP = 4.0F;
   private static final float TILE_MIN = 44.0F;
   private static final float NAME_H = 10.0F;
   private static final float STATUS_H = 13.0F;
   private static final int VISIBLE_ROWS = 3;
  /** 正在输入搜索的选择器（同时只有一个）。 */
   private static CatalogComponent typing;
  /** 鼠标在其网格上的选择器：设置栏滚轮先交给它。 */
   private static CatalogComponent hoveredGrid;
   private static long hoveredAt;
   private final CatalogValue setting;
   private String query = "";
   private String filteredFor;
   private final List<Catalog.Entry> filtered = new ArrayList<>();
   private float scroll;
   private float scrollTarget;
   private float spin;
   private long lastFrame;
   private int hoverIndex = -2;

   public CatalogComponent(CatalogValue setting) {
      this.setting = setting;
   }

   public static boolean isTyping() {
      return typing != null;
   }

   public static void cancelTyping() {
      typing = null;
   }

  /** 鼠标在某个选择器的网格上时消费滚轮，返回是否已处理。 */
   public static boolean scrollHovered(int direction) {
  // 只认最近一帧画过的选择器（切换模块后旧的不再接收滚轮）
      if (hoveredGrid == null || System.currentTimeMillis() - hoveredAt > 200L) {
         return false;
      }

      hoveredGrid.scrollTarget -= direction * 36.0F;
      return true;
   }

  /** gametest：缩略图网格中心（虚拟坐标）。 */
   public float[] testGridCenter() {
      return new float[]{this.innerX() + this.innerW() / 2.0F, this.gridY() + this.gridH() / 2.0F};
   }

  /** gametest：网格矩形 {x, y, w, h}。 */
   public float[] testGridRect() {
      return new float[]{this.innerX(), this.gridY(), this.innerW(), this.gridH()};
   }

  /** gametest：强制登记悬停（窗口没有焦点时 GLFW 不派发光标移动，真实悬停测不到）。 */
   public void testForceHover() {
      hoveredGrid = this;
      hoveredAt = System.currentTimeMillis();
   }

  /** gametest：当前是否有网格处于悬停。 */
   public static boolean testHovered() {
      return hoveredGrid != null;
   }

  /** gametest：最近一帧悬停网格的滚动目标；没有悬停网格时为 NaN。 */
   public static float testHoveredScrollTarget() {
      return hoveredGrid == null ? Float.NaN : hoveredGrid.scrollTarget;
   }

   public void blur() {
      if (typing == this) {
         typing = null;
      }
   }

   private Catalog catalog() {
      return this.setting.catalog();
   }

   private List<Catalog.Entry> entries() {
      if (!this.query.equals(this.filteredFor)) {
         this.filteredFor = this.query;
         this.filtered.clear();
         String q = this.query.toLowerCase().trim();
         for (Catalog.Entry e : this.catalog().entries) {
            if (q.isEmpty() || e.key.contains(q)) {
               this.filtered.add(e);
            }
         }
      }

      return this.filtered;
   }

  // ---------------------------------------------------------------- 布局

   private float innerX() {
      return this.getX() + DropdownStyle.SET_PAD - 2.0F;
   }

   private float innerW() {
      return this.getWidth() - (DropdownStyle.SET_PAD - 2.0F) * 2.0F;
   }

   private int columns() {
      return Math.max(2, (int)((this.innerW() + GAP) / (TILE_MIN + GAP)));
   }

   private float tileW() {
      int c = this.columns();
      return (this.innerW() - GAP * (c - 1)) / c;
   }

   private float thumbH() {
      return Math.min(this.tileW() * this.catalog().aspect, this.tileW() * 1.6F);
   }

   private float tileH() {
      return this.thumbH() + NAME_H + 2.0F;
   }

   private float gridY() {
      return this.getY() + LABEL_H + SEARCH_H + GAP;
   }

   private float gridH() {
      return this.tileH() * VISIBLE_ROWS + GAP * (VISIBLE_ROWS - 1);
   }

   private int rows() {
      return (this.entries().size() + 1 + this.columns() - 1) / this.columns();
   }

   private float maxScroll() {
      return Math.max(0.0F, this.rows() * (this.tileH() + GAP) - GAP - this.gridH());
   }

   @Override
   public float getHeight() {
      return LABEL_H + SEARCH_H + GAP + this.gridH() + GAP + STATUS_H;
   }

  /** 第 i 格（0 = None）的左上角。 */
   private float[] tile(int i) {
      int c = this.columns();
      float x = this.innerX() + i % c * (this.tileW() + GAP);
      float y = this.gridY() + i / c * (this.tileH() + GAP) - this.scroll;
      return new float[]{x, y};
   }

   private int tileAt(int mx, int my) {
      float gx = this.innerX();
      float gy = this.gridY();
      if (mx < gx || mx > gx + this.innerW() || my < gy || my > gy + this.gridH()) {
         return -2;
      }

      int c = this.columns();
      float lx = mx - gx;
      float ly = my - gy + this.scroll;
      int col = (int)(lx / (this.tileW() + GAP));
      int row = (int)(ly / (this.tileH() + GAP));
      if (col >= c || lx - col * (this.tileW() + GAP) > this.tileW() || ly - row * (this.tileH() + GAP) > this.tileH()) {
         return -2;
      }

      int i = row * c + col;
      return i <= this.entries().size() ? i : -2;
   }

  // ---------------------------------------------------------------- 绘制

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      long now = System.currentTimeMillis();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1000.0F);
      this.lastFrame = now;
      this.spin = (this.spin + dt * 90.0F) % 360.0F;
      List<Catalog.Entry> entries = this.entries();
      DropdownFont label = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      String count = entries.size() + " " + this.catalog().noun;
      float countW = small.getStringWidth(count);
      label.drawString(
         DropdownStyle.trim(label, this.setting.getName(), this.getWidth() - DropdownStyle.SET_PAD * 2.0F - countW - 6.0F),
         this.getX() + DropdownStyle.SET_PAD,
         DropdownStyle.textY(label, this.getY() + LABEL_H / 2.0F + 0.5F),
         DropdownStyle.TEXT_DIM.getRGB()
      );
      small.drawString(count, this.getX() + this.getWidth() - DropdownStyle.SET_PAD - countW, DropdownStyle.textY(small, this.getY() + LABEL_H / 2.0F + 0.5F),
         DropdownStyle.TEXT_FAINT.getRGB());
      this.drawSearch(mouseX, mouseY);
      this.scrollTarget = Math.max(0.0F, Math.min(this.maxScroll(), this.scrollTarget));
      this.scroll += (this.scrollTarget - this.scroll) * Math.min(1.0F, dt * 16.0F);
      if (Math.abs(this.scroll - this.scrollTarget) < 0.3F) {
         this.scroll = this.scrollTarget;
      }

      float gx = this.innerX(), gy = this.gridY(), gw = this.innerW(), gh = this.gridH();
      boolean overGrid = DropdownStyle.hovered(gx, gy, gw, gh, mouseX, mouseY);
      if (overGrid) {
         hoveredGrid = this;
         hoveredAt = now;
      } else if (hoveredGrid == this) {
         hoveredGrid = null;
      }

      this.hoverIndex = overGrid ? this.tileAt(mouseX, mouseY) : -2;
      DropdownStyle.round(gx - 1.0F, gy - 1.0F, gw + 2.0F, gh + 2.0F, 5.0F, DropdownStyle.white(6));
      DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
      if (gui != null) {
         gui.scissor(gx, gy, gw, gh);
      }

      try {
  // 3D 缩略图要深度测试：先清掉网格区域的深度（裁剪已限定范围）
         GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
         String selected = this.setting.getValue();
         int first = Math.max(0, (int)(this.scroll / (this.tileH() + GAP)) * this.columns());
         int last = Math.min(entries.size(), first + (VISIBLE_ROWS + 2) * this.columns());
         for (int i = first; i <= last; i++) {
            Catalog.Entry e = i == 0 ? null : entries.get(i - 1);
            boolean active = e == null ? selected.isEmpty() : e.id.equals(selected);
            this.drawTile(i, e, active, i == this.hoverIndex);
         }
      } finally {
         if (gui != null) {
            RenderUtil.stopGlScissor();
         }
      }

      float max = this.maxScroll();
      if (max > 0.0F) {
         float trackH = gh - 4.0F;
         float thumb = Math.max(14.0F, trackH * gh / (gh + max));
         float ty = gy + 2.0F + (trackH - thumb) * (this.scroll / max);
         DropdownStyle.round(gx + gw - 2.5F, ty, 2.0F, thumb, 1.0F, DropdownStyle.white(overGrid ? 60 : 30));
      }

      this.drawStatus();
      GlStateManager.resetColor();
   }

   private void drawSearch(int mouseX, int mouseY) {
      float x = this.innerX();
      float y = this.getY() + LABEL_H;
      float w = this.innerW();
      boolean focused = typing == this;
      boolean hover = DropdownStyle.hovered(x, y, w, SEARCH_H, mouseX, mouseY);
      DropdownStyle.round(x, y, w, SEARCH_H, 3.0F, DropdownStyle.white(focused ? 26 : hover ? 20 : 12));
      DropdownStyle.drawMagnifier(x + 8.0F, y + SEARCH_H / 2.0F, 6.0F, focused ? DropdownStyle.TEXT : DropdownStyle.TEXT_FAINT);
      DropdownFont font = DropdownStyle.small();
      float tx = x + 15.0F;
      float ty = DropdownStyle.textY(font, y + SEARCH_H / 2.0F);
      if (this.query.isEmpty() && !focused) {
         font.drawString("Search " + this.catalog().noun, tx, ty, DropdownStyle.TEXT_FAINT.getRGB());
         return;
      }

      String shown = this.query;
      while (!shown.isEmpty() && font.getStringWidth(shown) > w - 22.0F) {
         shown = shown.substring(1);
      }

      font.drawString(shown, tx, ty, DropdownStyle.TEXT.getRGB());
      if (focused) {
         float cx = tx + font.getStringWidth(shown) + 0.5F;
         wtf.moonlight.ingameime.TextInputs.report(this, cx, y + 3.0F);
         if (System.currentTimeMillis() / 530L % 2L == 0L) {
            DropdownStyle.rect(cx, y + 3.5F, 0.75F, SEARCH_H - 7.0F, DropdownStyle.TEXT.getRGB());
            GlStateManager.resetColor();
         }
      }
   }

   private void drawTile(int i, Catalog.Entry e, boolean active, boolean hover) {
      float[] p = this.tile(i);
      float w = this.tileW();
      float th = this.thumbH();
      float h = this.tileH();
      if (p[1] > this.gridY() + this.gridH() || p[1] + h < this.gridY()) {
         return;
      }

      Color bg = active ? DropdownStyle.accent() : DropdownStyle.white(hover ? 22 : 10);
      DropdownStyle.round(p[0], p[1], w, h, 4.0F, active ? new Color(bg.getRed(), bg.getGreen(), bg.getBlue(), 70) : bg);
      if (active) {
         DropdownStyle.drawSelection(p[0], p[1], w, h, 1.0F);
      }

      DropdownFont small = DropdownStyle.small();
      if (e == null) {
         String none = "None";
         small.drawString(none, p[0] + (w - small.getStringWidth(none)) / 2.0F, DropdownStyle.textY(small, p[1] + th / 2.0F),
            (active ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
      } else {
         float pad = 3.0F;
         float yaw = hover || active ? 205.0F + this.spin : 205.0F;
         boolean drawn = this.catalog().drawThumbnail(e, p[0] + pad, p[1] + pad, w - pad * 2.0F, th - pad * 2.0F, DropdownStyle.alpha(), yaw);
         if (!drawn) {
  // 加载中：一个淡淡的呼吸方块
            float pulse = 0.5F + 0.5F * (float)Math.sin(System.currentTimeMillis() / 240.0 + i);
            DropdownStyle.round(p[0] + w / 2.0F - 5.0F, p[1] + th / 2.0F - 5.0F, 10.0F, 10.0F, 3.0F, DropdownStyle.white(10 + Math.round(14 * pulse)));
         }
      }

      String name = e == null ? "" : DropdownStyle.trim(small, e.name, w - 4.0F);
      if (!name.isEmpty()) {
         Color c = active ? DropdownStyle.TEXT : hover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM;
         small.drawString(name, p[0] + (w - small.getStringWidth(name)) / 2.0F, DropdownStyle.textY(small, p[1] + th + NAME_H / 2.0F), c.getRGB());
      }

      GlStateManager.resetColor();
   }

   private void drawStatus() {
      DropdownFont small = DropdownStyle.small();
      float y = this.gridY() + this.gridH() + GAP + STATUS_H / 2.0F;
      Catalog.Entry sel = this.setting.selected();
      String status = this.setting.status();
      String text = sel == null ? "Nothing selected" : status != null ? sel.name + "  ·  " + status : sel.name;
      Color c = sel == null ? DropdownStyle.TEXT_FAINT : status != null && status.startsWith("Failed") ? new Color(235, 110, 110) : DropdownStyle.TEXT_DIM;
      small.drawString(DropdownStyle.trim(small, text, this.innerW()), this.innerX() + 1.0F, DropdownStyle.textY(small, y), c.getRGB());
   }

  // ---------------------------------------------------------------- 输入

   @Override
   public void mouseClicked(int mouseX, int mouseY, int button) {
      float sy = this.getY() + LABEL_H;
  // 点击时不能用 DropdownStyle.hovered：它的悬停裁剪区只在绘制期间有效，画完就清空了
      boolean inSearch = MouseUtil.isHovered2(this.innerX(), sy, this.innerW(), SEARCH_H, mouseX, mouseY);
      if (button == 0 && inSearch) {
         typing = this;
         return;
      }

      if (button == 1 && inSearch) {
         this.query = "";
         return;
      }

      this.blur();
      if (button != 0) {
         return;
      }

      int i = this.tileAt(mouseX, mouseY);
      if (i == 0) {
         this.setting.select(null);
      } else if (i > 0) {
         this.setting.select(this.entries().get(i - 1).id);
      }
   }

   @Override
   public void keyTyped(char typedChar, int keyCode) {
      if (typing != this) {
         return;
      }

      if (keyCode == Keyboard.KEY_BACK) {
         if (!this.query.isEmpty()) {
            this.query = this.query.substring(0, this.query.length() - 1);
            this.scrollTarget = 0.0F;
         }

         return;
      }

      if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_ESCAPE) {
         typing = null;
         return;
      }

      if (net.minecraft.util.StringUtil.isAllowedChatCharacter(typedChar) && this.query.length() < 32) {
         this.query += typedChar;
         this.scrollTarget = 0.0F;
      }
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
