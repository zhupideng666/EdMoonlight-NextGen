package wtf.moonlight.gui.click.jello;

import java.awt.Color;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import wtf.moonlight.Client;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.jello.JelloDraw;
import wtf.moonlight.gui.jello.JelloTheme;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ButtonValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.KeyValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.util.KeyUtil;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.legacy.LegacyScreen;

/**
 * Sigma 5 Jello ClickGUI。几何全部按 Sigma 像素 × 0.5 换成 GUI 单位：
 * 分类面板 200×350（头 60、行 30），右键模块弹出居中的 500 宽设置卡片，顶部搜索框。
 */
public class JelloGUI extends LegacyScreen {
   private static JelloGUI instance;

   static final float PANEL_W = 100.0F;
   static final float PANEL_H = 175.0F;
   static final float HEADER = 30.0F;
   static final float ROW = 15.0F;
   static final float GAP = 5.0F;
   static final float MARGIN = 15.0F;
   static final float TOP = 36.0F;

   /** Sigma ClickGUI 模块按钮：开启 #29A6FF（悬停 #29B8FF），关闭 70% #F5F5F5。 */
   static final int ON = 0xFF29A6FF;
   static final int ON_HOVER = 0xFF29B8FF;
   static final int DEEP_TEAL = 0xFF010101;

   private final Map<Categor, Panel> panels = new EnumMap<>(Categor.class);
   private final Map<Module, RowAnim> rowAnim = new HashMap<>();
   private final JelloDraw.Anim open = new JelloDraw.Anim(450L, 125L);
   private final Search search = new Search();
   private Settings settings;
   private boolean closing;
   private Panel dragging;
   private float dragDX;
   private float dragDY;
   private int mouseX;
   private int mouseY;

   public static JelloGUI get() {
      if (instance == null) {
         instance = new JelloGUI();
      }

      return instance;
   }

   @Override
   public void initGui() {
      this.closing = false;
      this.open.set(0.0F);
      this.open.forward(true);
      this.settings = null;
      this.dragging = null;
      this.layout();
   }

   private void layout() {
      List<Categor> cats = new ArrayList<>();

      for (Categor c : Categor.values()) {
         if (c != Categor.Config && c != Categor.Search && !Client.INSTANCE.getModuleManager().getModulesByCategory(c).isEmpty()) {
            cats.add(c);
         }
      }

      int cols = Math.max(1, (int)((this.width - MARGIN * 2.0F + GAP) / (PANEL_W + GAP)));

      for (int i = 0; i < cats.size(); i++) {
         Categor c = cats.get(i);
         Panel p = this.panels.get(c);
         if (p == null) {
            p = new Panel(c);
            p.x = MARGIN + (i % cols) * (PANEL_W + GAP);
            p.y = TOP + (i / cols) * (PANEL_H + GAP);
            this.panels.put(c, p);
         }

         p.x = Math.max(0.0F, Math.min(p.x, this.width - PANEL_W));
         p.y = Math.max(0.0F, Math.min(p.y, this.height - HEADER));
      }
   }

   // ------------------------------------------------------------------ render

   @Override
   public void drawScreen(int mx, int my, float partialTicks) {
      this.mouseX = mx;
      this.mouseY = my;
      float p = this.open.get();
      if (this.closing && p <= 0.0F) {
         this.mc.gui.setScreen(null);
         return;
      }

      float e = this.closing ? JelloDraw.easeInQuad(p) : JelloDraw.easeOutQuad(p);
      Draw2D.blur(0.0F, 0.0F, this.width, this.height, 0.0F, e);
      Draw2D.rect(0.0F, 0.0F, this.width, this.height, JelloTheme.withAlpha(0xFF000000, 0.1F * e));
      float s = this.closing ? 0.9F + 0.1F * e : 0.9F + 0.1F * JelloDraw.easeOutBack(p);
      boolean blocked = this.settings != null;
      JelloDraw.scale(this.width / 2.0F, this.height / 2.0F, s, () -> {
         for (Panel panel : this.panels.values()) {
            if (panel != this.dragging) {
               panel.render(mx, my, e, blocked);
            }
         }

         if (this.dragging != null) {
            this.dragging.render(mx, my, e, blocked);
         }

         this.search.render(mx, my, e);
         this.renderHudButton(mx, my, e);
      });
      if (this.settings != null) {
         if (!this.settings.render(mx, my)) {
            this.settings = null;
         }
      }
   }

   private float[] hudButton() {
      FontRenderer f = JelloTheme.light(20.0F);
      float w = f.getStringWidth("HUD Editor") + 16.0F;
      return new float[]{MARGIN, this.height - 25.0F, w, 15.0F};
   }

   private void renderHudButton(int mx, int my, float a) {
      float[] b = this.hudButton();
      boolean hover = in(mx, my, b[0], b[1], b[2], b[3]) && this.settings == null;
      JelloDraw.card(b[0], b[1], b[2], b[3], 7.5F, false, JelloTheme.panel(), a * (hover ? 1.0F : 0.85F));
      FontRenderer f = JelloTheme.light(20.0F);
      JelloDraw.text(f, "HUD Editor", b[0] + 8.0F, b[1] + midY(f, b[3]), JelloTheme.alpha(hover ? ON : JelloTheme.text(), a));
   }

   static float midY(FontRenderer f, float h) {
      return (h - f.getHeight()) / 2.0F;
   }

   static boolean in(double mx, double my, float x, float y, float w, float h) {
      return mx >= x && mx < x + w && my >= y && my < y + h;
   }

   /** 屏幕坐标 → 面板层坐标（面板层在开场动画里整体缩放）。 */
   private float[] toLayer(int mx, int my) {
      float p = this.open.get();
      float s = this.closing ? 1.0F : 0.9F + 0.1F * JelloDraw.easeOutBack(p);
      float cx = this.width / 2.0F;
      float cy = this.height / 2.0F;
      return new float[]{cx + (mx - cx) / s, cy + (my - cy) / s};
   }

   boolean matches(Module m) {
      String q = this.search.text.trim().toLowerCase();
      return q.isEmpty() || m.getName().toLowerCase().contains(q) || m.getCategory().getName().toLowerCase().contains(q);
   }

   private static final class RowAnim {
      float t;
      long last = System.currentTimeMillis();
   }

   float rowShift(Module m) {
      RowAnim a = this.rowAnim.computeIfAbsent(m, k -> {
         RowAnim r = new RowAnim();
         r.t = m.isEnabled() ? 1.0F : 0.0F;
         return r;
      });
      long now = System.currentTimeMillis();
      float dt = Math.max(0L, Math.min(250L, now - a.last)) / 1000.0F;
      a.last = now;
      float target = m.isEnabled() ? 1.0F : 0.0F;
      float step = dt * 60.0F * 0.07F * 1.5F;
      a.t = a.t < target ? Math.min(target, a.t + step) : Math.max(target, a.t - step);
      return a.t;
   }

   // ------------------------------------------------------------------ input

   @Override
   protected void keyTyped(char c, int key) {
      if (this.settings != null) {
         if (this.settings.key(c, key)) {
            return;
         }

         if (key == 256) {
            this.settings.close();
         }

         return;
      }

      if (key == 256) {
         this.close();
         return;
      }

      this.search.key(c, key);
   }

   public void close() {
      if (!this.closing) {
         this.closing = true;
         this.open.forward(false);
      }
   }

   @Override
   protected void mouseClicked(int mx, int my, int button) {
      if (this.closing) {
         return;
      }

      if (this.settings != null) {
         this.settings.click(mx, my, button);
         return;
      }

      float[] b = this.hudButton();
      if (button == 0 && in(mx, my, b[0], b[1], b[2], b[3])) {
         DropdownGUI dropdown = Client.INSTANCE.getDropdownGUI();
         this.mc.gui.setScreen(dropdown);
         dropdown.openTab(DropdownGUI.TAB_HUD);
         return;
      }

      float[] l = this.toLayer(mx, my);
      if (this.search.click(l[0], l[1], button)) {
         return;
      }

      List<Panel> order = new ArrayList<>(this.panels.values());
      for (int i = order.size() - 1; i >= 0; i--) {
         Panel p = order.get(i);
         if (in(l[0], l[1], p.x, p.y, PANEL_W, PANEL_H)) {
            if (l[1] < p.y + HEADER) {
               if (button == 0) {
                  this.dragging = p;
                  this.dragDX = l[0] - p.x;
                  this.dragDY = l[1] - p.y;
               }
            } else {
               Module m = p.moduleAt(l[1]);
               if (m != null) {
                  if (button == 0) {
                     m.toggle();
                  } else if (button == 1) {
                     this.settings = new Settings(this, m);
                  }
               }
            }

            return;
         }
      }
   }

   @Override
   protected void mouseClickMove(int mx, int my, int button, long time) {
      if (this.settings != null) {
         this.settings.drag(mx, my);
         return;
      }

      if (this.dragging != null) {
         float[] l = this.toLayer(mx, my);
         this.dragging.x = Math.max(0.0F, Math.min(this.width - PANEL_W, l[0] - this.dragDX));
         this.dragging.y = Math.max(0.0F, Math.min(this.height - HEADER, l[1] - this.dragDY));
      }
   }

   @Override
   protected void mouseReleased(int mx, int my, int button) {
      this.dragging = null;
      if (this.settings != null) {
         this.settings.release();
      }
   }

   @Override
   public void handleMouseInput() {
      int wheel = Mouse.getEventDWheel();
      if (wheel == 0) {
         return;
      }

      float dir = wheel > 0 ? -1.0F : 1.0F;
      if (this.settings != null) {
         this.settings.scroll(dir * 20.0F);
         return;
      }

      float[] l = this.toLayer(this.mouseX, this.mouseY);
      for (Panel p : this.panels.values()) {
         if (in(l[0], l[1], p.x, p.y + HEADER, PANEL_W, PANEL_H - HEADER)) {
            p.scrollTarget += dir * ROW * 2.0F;
         }
      }
   }

   public void testOpenSettings(Module module) {
      this.settings = module == null ? null : new Settings(this, module);
   }

   public void testSearch(String text) {
      this.search.text = text;
      this.search.focused = !text.isEmpty();
   }

   @Override
   public boolean doesGuiPauseGame() {
      return false;
   }

   // ------------------------------------------------------------------ panel

   final class Panel {
      final Categor category;
      float x;
      float y;
      float scroll;
      float scrollTarget;

      Panel(Categor category) {
         this.category = category;
      }

      List<Module> modules() {
         List<Module> list = new ArrayList<>();
         for (Module m : Client.INSTANCE.getModuleManager().getModulesByCategory(this.category)) {
            if (JelloGUI.this.matches(m)) {
               list.add(m);
            }
         }

         list.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
         return list;
      }

      Module moduleAt(float ly) {
         List<Module> list = this.modules();
         int idx = (int)Math.floor((ly - this.y - HEADER + this.scroll) / ROW);
         return idx >= 0 && idx < list.size() ? list.get(idx) : null;
      }

      void render(int smx, int smy, float a, boolean blocked) {
         float[] l = JelloGUI.this.toLayer(smx, smy);
         float mx = blocked ? -1.0E4F : l[0];
         float my = blocked ? -1.0E4F : l[1];
         List<Module> list = this.modules();
         float bodyH = PANEL_H - HEADER;
         float max = Math.max(0.0F, list.size() * ROW - bodyH);
         this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget));
         this.scroll += (this.scrollTarget - this.scroll) * 0.3F;
         if (Math.abs(this.scrollTarget - this.scroll) < 0.05F) {
            this.scroll = this.scrollTarget;
         }

         int panel = JelloTheme.panel();
         Draw2D.shadow(this.x, this.y, PANEL_W, PANEL_H, 0.0F, 10.0F, JelloTheme.alpha(0x30000000, a));
         Draw2D.rect(this.x, this.y, PANEL_W, PANEL_H, JelloTheme.alpha(panel, a));
         Draw2D.rect(this.x, this.y, PANEL_W, HEADER, JelloTheme.alpha(panel, 0.9F * a));
         FontRenderer title = JelloTheme.light(25.0F);
         JelloDraw.text(title, this.category.getName(), this.x + 10.0F, this.y + midY(title, HEADER), JelloTheme.alpha(JelloTheme.text(), 0.5F * a));
         FontRenderer f = JelloTheme.light(20.0F);
         Draw2D.pushClip(this.x, this.y + HEADER, PANEL_W, bodyH, 0.0F);

         try {
            for (int i = 0; i < list.size(); i++) {
               Module m = list.get(i);
               float ry = this.y + HEADER + i * ROW - this.scroll;
               if (ry + ROW < this.y + HEADER || ry > this.y + PANEL_H) {
                  continue;
               }

               boolean hover = in(mx, my, this.x, ry, PANEL_W, ROW) && my >= this.y + HEADER;
               float t = JelloGUI.this.rowShift(m);
               int off = hover ? 0x00F5F5F5 : 0x70F5F5F5;
               if (JelloTheme.dark()) {
                  off = hover ? 0x18FFFFFF : 0x00000000;
               }

               int on = hover ? ON_HOVER : ON;
               int fill = JelloTheme.mix(off, on, t);
               Draw2D.rect(this.x, ry, PANEL_W, ROW, JelloTheme.alpha(fill, a));
               int color = JelloTheme.mix(JelloTheme.text(), 0xFFFEFEFE, t);
               JelloDraw.text(f, m.getName(), this.x + 11.0F + 4.0F * t, ry + midY(f, ROW), JelloTheme.alpha(color, a));
            }
         } finally {
            Draw2D.popClip();
         }

         if (this.scroll > 0.5F) {
            Draw2D.gradientVertical(this.x, this.y + HEADER, PANEL_W, 5.0F,
               JelloTheme.alpha(0x22000000, a * Math.min(1.0F, this.scroll / 10.0F)), 0);
         }
      }
   }

   // ------------------------------------------------------------------ search

   final class Search {
      String text = "";
      boolean focused;
      float widthAnim;

      float[] rect() {
         float target = this.focused || !this.text.isEmpty() ? 135.0F : JelloTheme.light(20.0F).getStringWidth("Search modules...") + 24.0F;
         if (this.widthAnim == 0.0F) {
            this.widthAnim = target;
         }

         this.widthAnim += (target - this.widthAnim) * 0.2F;
         return new float[]{(JelloGUI.this.width - this.widthAnim) / 2.0F, 8.0F, this.widthAnim, 20.0F};
      }

      void render(int mx, int my, float a) {
         float[] r = this.rect();
         JelloDraw.card(r[0], r[1], r[2], r[3], 10.0F, false, JelloTheme.panel(), a * 0.95F);
         FontRenderer f = JelloTheme.light(20.0F);
         boolean empty = this.text.isEmpty();
         String shown = empty ? "Search modules..." : this.text;
         Draw2D.pushClip(r[0] + 8.0F, r[1], r[2] - 16.0F, r[3], 0.0F);

         try {
            float tw = f.getStringWidth(shown);
            float tx = empty ? r[0] + (r[2] - tw) / 2.0F : r[0] + 10.0F - Math.max(0.0F, tw - (r[2] - 22.0F));
            JelloDraw.text(f, shown, tx, r[1] + midY(f, r[3]),
               JelloTheme.alpha(empty ? JelloTheme.subText() : JelloTheme.text(), a));
            if (this.focused && System.currentTimeMillis() / 500L % 2L == 0L) {
               float cx = empty ? r[0] + 10.0F : tx + tw + 1.0F;
               Draw2D.rect(cx, r[1] + 5.0F, 0.5F, r[3] - 10.0F, JelloTheme.alpha(JelloTheme.text(), a));
            }
         } finally {
            Draw2D.popClip();
         }
      }

      boolean click(float mx, float my, int button) {
         float[] r = this.rect();
         boolean hit = in(mx, my, r[0], r[1], r[2], r[3]);
         this.focused = hit;
         if (hit && button == 1) {
            this.text = "";
         }

         return hit;
      }

      void key(char c, int key) {
         if (key == 259) {
            if (!this.text.isEmpty()) {
               this.text = isCtrlKeyDown() ? "" : this.text.substring(0, this.text.length() - 1);
            }
         } else if (key == 257) {
            this.focused = false;
         } else if (key == 86 && isCtrlKeyDown()) {
            this.text += getClipboardString().replace("\n", "");
         } else if (c >= ' ' && c != 127) {
            this.focused = true;
            this.text += c;
         } else {
            return;
         }

         for (Panel p : JelloGUI.this.panels.values()) {
            p.scrollTarget = 0.0F;
         }
      }
   }

   // ------------------------------------------------------------------ settings overlay

   /** Sigma SettingGroup：全屏 45% 深色遮罩 + 居中 500×min(600, 70% 高) 卡片，标题 Medium 40 在卡片上方。 */
   static final class Settings {
      final JelloGUI gui;
      final Module module;
      final JelloDraw.Anim anim = new JelloDraw.Anim(200L, 120L);
      boolean closing;
      float scroll;
      float scrollTarget;
      float contentH;
      Value focusText;
      KeyValue listening;
      ListValue openList;
      float[] openListRect;
      Value dragValue;
      int dragPart;
      final Map<Value, float[]> rects = new HashMap<>();
      final Map<Value, float[]> boolAnim = new HashMap<>();

      Settings(JelloGUI gui, Module module) {
         this.gui = gui;
         this.module = module;
         this.anim.forward(true);
      }

      void close() {
         if (!this.closing) {
            this.closing = true;
            this.anim.forward(false);
         }
      }

      float[] card() {
         float w = 250.0F;
         float h = Math.min(300.0F, this.gui.height * 0.7F);
         return new float[]{(this.gui.width - w) / 2.0F, (this.gui.height - h) / 2.0F + 10.0F, w, h};
      }

      boolean render(int mx, int my) {
         float p = this.anim.get();
         if (this.closing && p <= 0.0F) {
            return false;
         }

         float a = this.closing ? JelloDraw.easeInQuad(p) : JelloDraw.easeOutQuad(p);
         Draw2D.rect(0.0F, 0.0F, this.gui.width, this.gui.height, JelloTheme.withAlpha(DEEP_TEAL, 0.45F * a));
         float[] c = this.card();
         float s = 0.92F + 0.08F * (this.closing ? a : JelloDraw.easeOutBack(p));
         JelloDraw.scale(c[0] + c[2] / 2.0F, c[1] + c[3] / 2.0F, s, () -> this.renderCard(c, mx, my, a));
         return true;
      }

      private void renderCard(float[] c, int mx, int my, float a) {
         JelloDraw.card(c[0], c[1], c[2], c[3], 5.0F, false, JelloTheme.panel(), a);
         FontRenderer title = JelloTheme.medium(40.0F);
         JelloDraw.text(title, this.module.getName(), c[0], c[1] - title.getHeight() - 8.0F, JelloTheme.alpha(0xFFFEFEFE, a));
         float max = Math.max(0.0F, this.contentH - (c[3] - 20.0F));
         this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget));
         this.scroll += (this.scrollTarget - this.scroll) * 0.3F;
         this.rects.clear();
         float x = c[0] + 15.0F;
         float right = c[0] + c[2] - 15.0F;
         float y0 = c[1] + 12.0F;
         float y = y0 - this.scroll;
         Draw2D.pushClip(c[0], c[1] + 5.0F, c[2], c[3] - 10.0F, 0.0F);

         try {
            FontRenderer f = JelloTheme.light(20.0F);
            int text = JelloTheme.alpha(JelloTheme.text(), a);
            boolean any = false;

            List<Value> shown = new ArrayList<>();
            for (Value v : this.module.getValues()) {
               if (v.canDisplay()) {
                  shown.add(v);
               }
            }

            for (int i = 0; i < shown.size(); i++) {
               Value v = shown.get(i);
               if (v instanceof LabelValue && (i + 1 >= shown.size() || shown.get(i + 1) instanceof LabelValue)) {
                  continue;
               }

               float h = this.drawValue(v, f, x, y, right, mx, my, a, text);
               if (h > 0.0F) {
                  any = true;
                  y += h + 5.0F;
               }
            }

            if (!any) {
               JelloDraw.text(f, "No settings.", x, y, JelloTheme.alpha(JelloTheme.subText(), a));
               y += 12.0F;
            }
         } finally {
            Draw2D.popClip();
         }

         this.contentH = y + this.scroll - y0;
         if (this.openList != null && this.openListRect != null) {
            this.drawListPopup(mx, my, a);
         }
      }

      private float drawValue(Value v, FontRenderer f, float x, float y, float right, int mx, int my, float a, int text) {
         String name = v.getName();
         if (v instanceof LabelValue label) {
            FontRenderer m = JelloTheme.medium(label.isHeader() ? 20.0F : 18.0F);
            JelloDraw.text(m, name, x, y + 1.0F, JelloTheme.alpha(JelloTheme.subText(), a));
            return 12.0F;
         }

         if (v instanceof BoolValue b) {
            JelloDraw.text(f, name, x, y + midY(f, 12.0F), text);
            float bx = right - 12.0F;
            this.rects.put(v, new float[]{bx, y, 12.0F, 12.0F});
            float[] an = this.boolAnim.computeIfAbsent(v, k -> new float[]{b.get() ? 1.0F : 0.0F});
            an[0] += ((b.get() ? 1.0F : 0.0F) - an[0]) * 0.25F;
            float t = an[0];
            Draw2D.circleOutline(bx + 6.0F, y + 6.0F, 5.5F, 1.0F, JelloTheme.alpha(JelloTheme.line(), a * (1.0F - t)));
            Draw2D.circle(bx + 6.0F, y + 6.0F, 6.0F * (0.6F + 0.4F * t), JelloTheme.alpha(ON, a * t));
            if (t > 0.5F) {
               int w = JelloTheme.alpha(0xFFFEFEFE, a * (t - 0.5F) * 2.0F);
               Draw2D.line(bx + 3.5F, y + 6.2F, bx + 5.3F, y + 8.0F, 1.1F, w);
               Draw2D.line(bx + 5.3F, y + 8.0F, bx + 8.7F, y + 4.2F, 1.1F, w);
            }

            return 12.0F;
         }

         if (v instanceof SliderValue sv) {
            float min = sv.getMin();
            float maxv = sv.getMax();
            float t = maxv > min ? (sv.getValue() - min) / (maxv - min) : 0.0F;
            this.slider(v, name, fmt(sv.getValue(), sv.getIncrement()), f, x, y, right, new float[]{t}, a, text);
            return 12.0F;
         }

         if (v instanceof RangeValue rv) {
            float min = rv.getMin();
            float maxv = rv.getMax();
            float span = maxv > min ? maxv - min : 1.0F;
            this.slider(v, name, fmt(rv.getLow(), rv.getIncrement()) + " - " + fmt(rv.getHigh(), rv.getIncrement()), f, x, y, right,
               new float[]{(rv.getLow() - min) / span, (rv.getHigh() - min) / span}, a, text);
            return 12.0F;
         }

         if (v instanceof ListValue lv) {
            JelloDraw.text(f, name, x, y + midY(f, 13.5F), text);
            FontRenderer s = JelloTheme.light(18.0F);
            float w = 60.0F;
            for (String mode : lv.getModes()) {
               w = Math.max(w, s.getStringWidth(mode) + 20.0F);
            }

            w = Math.min(w, 110.0F);
            float bx = right - w;
            this.rects.put(v, new float[]{bx, y, w, 13.5F});
            boolean hover = in(mx, my, bx, y, w, 13.5F) && this.openList == null;
            Draw2D.round(bx, y, w, 13.5F, 3.0F, JelloTheme.alpha(hover ? JelloTheme.mix(JelloTheme.panel(), JelloTheme.line(), 0.35F) : JelloTheme.panel(), a));
            Draw2D.roundOutline(bx, y, w, 13.5F, 3.0F, 0.6F, JelloTheme.alpha(JelloTheme.line(), a));
            Draw2D.pushClip(bx, y, w - 12.0F, 13.5F, 0.0F);
            JelloDraw.text(s, lv.getValue(), bx + 5.0F, y + midY(s, 13.5F), text);
            Draw2D.popClip();
            chevron(bx + w - 7.5F, y + 6.75F, this.openList == lv, JelloTheme.alpha(JelloTheme.subText(), a));
            if (this.openList == lv) {
               this.openListRect = new float[]{bx, y + 15.0F, w};
            }

            return 13.5F;
         }

         if (v instanceof MultiBoolValue mb) {
            JelloDraw.text(f, name, x, y, text);
            FontRenderer s = JelloTheme.light(16.0F);
            float cx = x;
            float cy = y + 13.0F;
            float maxX = right;
            List<float[]> chips = new ArrayList<>();
            for (BoolValue opt : mb.getValues()) {
               float w = s.getStringWidth(opt.getName()) + 10.0F;
               if (cx + w > maxX && cx > x) {
                  cx = x;
                  cy += 13.0F;
               }

               boolean on = opt.get();
               boolean hover = in(mx, my, cx, cy, w, 11.0F) && this.openList == null;
               Draw2D.round(cx, cy, w, 11.0F, 5.5F, JelloTheme.alpha(on ? (hover ? ON_HOVER : ON) : (hover ? JelloTheme.mix(JelloTheme.panel(), JelloTheme.line(), 0.35F) : JelloTheme.panel()), a));
               if (!on) {
                  Draw2D.roundOutline(cx, cy, w, 11.0F, 5.5F, 0.6F, JelloTheme.alpha(JelloTheme.line(), a));
               }

               JelloDraw.text(s, opt.getName(), cx + 5.0F, cy + midY(s, 11.0F), on ? JelloTheme.alpha(0xFFFEFEFE, a) : text);
               chips.add(new float[]{cx, cy, w, 11.0F});
               cx += w + 3.0F;
            }

            float[] packed = new float[chips.size() * 4];
            for (int i = 0; i < chips.size(); i++) {
               System.arraycopy(chips.get(i), 0, packed, i * 4, 4);
            }

            this.rects.put(v, packed);
            return cy + 11.0F - y;
         }

         if (v instanceof StringValue st) {
            JelloDraw.text(f, name, x, y + midY(f, 13.5F), text);
            float w = 90.0F;
            float bx = right - w;
            this.rects.put(v, new float[]{bx, y, w, 13.5F});
            boolean focus = this.focusText == v;
            Draw2D.round(bx, y, w, 13.5F, 3.0F, JelloTheme.alpha(JelloTheme.panel(), a));
            Draw2D.roundOutline(bx, y, w, 13.5F, 3.0F, 0.6F, JelloTheme.alpha(focus ? ON : JelloTheme.line(), a));
            FontRenderer s = JelloTheme.light(18.0F);
            Draw2D.pushClip(bx + 3.0F, y, w - 6.0F, 13.5F, 0.0F);
            String val = st.getText();
            float tw = s.getStringWidth(val);
            float tx = bx + 5.0F - Math.max(0.0F, tw - (w - 12.0F));
            JelloDraw.text(s, val, tx, y + midY(s, 13.5F), text);
            if (focus && System.currentTimeMillis() / 500L % 2L == 0L) {
               Draw2D.rect(tx + tw + 0.5F, y + 3.0F, 0.5F, 7.5F, text);
            }

            Draw2D.popClip();
            return 13.5F;
         }

         if (v instanceof ColorValue cv) {
            JelloDraw.text(f, name, x, y, text);
            float w = 80.0F;
            float bx = right - w;
            float sbH = 40.0F;
            this.rects.put(v, new float[]{bx, y, w, sbH, bx, y + sbH + 3.0F, w, 5.0F});
            int hueColor = Color.HSBtoRGB(cv.getHue(), 1.0F, 1.0F) | 0xFF000000;
            int al = Math.round(255.0F * a) << 24;
            Draw2D.roundGradient(bx, y, w, sbH, 3.0F, 0xFFFFFF | al, hueColor & 0xFFFFFF | al, al, al);
            Draw2D.circleOutline(bx + cv.getSaturation() * w, y + (1.0F - cv.getBrightness()) * sbH, 2.5F, 1.0F, JelloTheme.alpha(0xFFFEFEFE, a));
            float hy = y + sbH + 3.0F;
            int segs = 6;
            for (int i = 0; i < segs; i++) {
               int c0 = Color.HSBtoRGB(i / (float)segs, 1.0F, 1.0F) & 0xFFFFFF | al;
               int c1 = Color.HSBtoRGB((i + 1) / (float)segs, 1.0F, 1.0F) & 0xFFFFFF | al;
               Draw2D.gradientHorizontal(bx + w * i / segs, hy, w / segs + 0.2F, 5.0F, c0, c1);
            }

            Draw2D.rect(bx + cv.getHue() * w - 0.5F, hy - 1.0F, 1.0F, 7.0F, JelloTheme.alpha(0xFFFEFEFE, a));
            Draw2D.round(x, y + 13.0F, 12.0F, 12.0F, 3.0F, JelloTheme.alpha(cv.get().getRGB() | 0xFF000000, a));
            return sbH + 8.0F;
         }

         if (v instanceof ButtonValue bt) {
            String cap = bt.getCaption();
            if (cap == null || cap.isEmpty()) {
               cap = name;
            }

            JelloDraw.text(f, name, x, y + midY(f, 13.5F), text);
            FontRenderer s = JelloTheme.light(18.0F);
            float w = s.getStringWidth(cap) + 14.0F;
            float bx = right - w;
            boolean hover = in(mx, my, bx, y, w, 13.5F) && this.openList == null;
            this.rects.put(v, new float[]{bx, y, w, 13.5F});
            Draw2D.round(bx, y, w, 13.5F, 6.75F, JelloTheme.alpha(hover ? ON_HOVER : ON, a));
            JelloDraw.text(s, cap, bx + 7.0F, y + midY(s, 13.5F), JelloTheme.alpha(0xFFFEFEFE, a));
            return 13.5F;
         }

         if (v instanceof KeyValue kv) {
            JelloDraw.text(f, name, x, y + midY(f, 13.5F), text);
            FontRenderer s = JelloTheme.light(18.0F);
            String cap = this.listening == kv ? "..." : (kv.isBound() ? kv.getKeyName() : "None");
            float w = Math.max(40.0F, s.getStringWidth(cap) + 14.0F);
            float bx = right - w;
            this.rects.put(v, new float[]{bx, y, w, 13.5F});
            Draw2D.round(bx, y, w, 13.5F, 3.0F, JelloTheme.alpha(JelloTheme.panel(), a));
            Draw2D.roundOutline(bx, y, w, 13.5F, 3.0F, 0.6F, JelloTheme.alpha(this.listening == kv ? ON : JelloTheme.line(), a));
            JelloDraw.text(s, cap, bx + (w - s.getStringWidth(cap)) / 2.0F, y + midY(s, 13.5F), text);
            return 13.5F;
         }

         return 0.0F;
      }

      private void slider(Value v, String name, String valueText, FontRenderer f, float x, float y, float right,
                          float[] ts, float a, int text) {
         JelloDraw.text(f, name, x, y + midY(f, 12.0F), text);
         float w = 63.0F;
         float bx = right - w;
         FontRenderer s = JelloTheme.light(14.0F);
         JelloDraw.text(s, valueText, bx - 5.0F - s.getStringWidth(valueText), y + midY(s, 12.0F), JelloTheme.alpha(JelloTheme.subText(), a));
         float ly = y + 6.0F;
         this.rects.put(v, new float[]{bx, y, w, 12.0F});
         Draw2D.round(bx, ly - 0.75F, w, 1.5F, 0.75F, JelloTheme.alpha(JelloTheme.line(), a));
         float lo = ts.length > 1 ? clamp01(ts[0]) : 0.0F;
         float hi = clamp01(ts[ts.length - 1]);
         Draw2D.round(bx + w * lo, ly - 0.75F, w * (hi - lo), 1.5F, 0.75F, JelloTheme.alpha(ON, a));

         for (float t : ts) {
            float kx = bx + w * clamp01(t);
            Draw2D.shadow(kx - 4.0F, ly - 4.0F, 8.0F, 8.0F, 4.0F, 3.0F, JelloTheme.alpha(0x40000000, a));
            Draw2D.circle(kx, ly, 4.0F, JelloTheme.alpha(0xFFFEFEFE, a));
         }
      }

      private void drawListPopup(int mx, int my, float a) {
         ListValue lv = this.openList;
         float[] r = this.openListRect;
         String[] modes = lv.getModes();
         float h = modes.length * 13.5F;
         FontRenderer s = JelloTheme.light(18.0F);
         JelloDraw.card(r[0], r[1], r[2], h, 3.0F, false, JelloTheme.panel(), a);
         Draw2D.roundOutline(r[0], r[1], r[2], h, 3.0F, 0.6F, JelloTheme.alpha(JelloTheme.line(), a));

         for (int i = 0; i < modes.length; i++) {
            float ry = r[1] + i * 13.5F;
            boolean sel = lv.is(modes[i]);
            if (in(mx, my, r[0], ry, r[2], 13.5F)) {
               Draw2D.rect(r[0] + 0.6F, ry, r[2] - 1.2F, 13.5F, JelloTheme.alpha(JelloTheme.line(), 0.5F * a));
            }

            JelloDraw.text(s, modes[i], r[0] + 5.0F, ry + midY(s, 13.5F), JelloTheme.alpha(sel ? ON : JelloTheme.text(), a));
         }
      }

      static void chevron(float cx, float cy, boolean up, int color) {
         float d = up ? -1.0F : 1.0F;
         Draw2D.line(cx - 2.5F, cy - 1.2F * d, cx, cy + 1.2F * d, 0.8F, color);
         Draw2D.line(cx, cy + 1.2F * d, cx + 2.5F, cy - 1.2F * d, 0.8F, color);
      }

      static float clamp01(float v) {
         return Math.max(0.0F, Math.min(1.0F, v));
      }

      static String fmt(float v, float inc) {
         if (inc >= 1.0F && Math.abs(v - Math.round(v)) < 1.0E-4F) {
            return String.valueOf(Math.round(v));
         }

         int digits = inc >= 0.1F ? 1 : inc >= 0.01F ? 2 : 3;
         return String.format(java.util.Locale.ROOT, "%." + digits + "f", v);
      }

      // -------- input (screen coordinates; card scale ≈ 1 once open)

      void scroll(float d) {
         if (this.openList == null) {
            this.scrollTarget += d;
         }
      }

      void click(int mx, int my, int button) {
         if (this.closing) {
            return;
         }

         this.focusText = null;
         if (this.openList != null) {
            float[] r = this.openListRect;
            String[] modes = this.openList.getModes();
            if (r != null && in(mx, my, r[0], r[1], r[2], modes.length * 13.5F)) {
               this.openList.setValue(modes[(int)((my - r[1]) / 13.5F)]);
            }

            this.openList = null;
            this.openListRect = null;
            return;
         }

         float[] c = this.card();
         if (!in(mx, my, c[0], c[1], c[2], c[3])) {
            this.close();
            return;
         }

         if (this.listening != null) {
            this.listening = null;
         }

         for (Map.Entry<Value, float[]> e : this.rects.entrySet()) {
            Value v = e.getKey();
            float[] r = e.getValue();
            if (v instanceof MultiBoolValue mb) {
               List<BoolValue> opts = mb.getValues();
               for (int i = 0; i * 4 < r.length && i < opts.size(); i++) {
                  if (in(mx, my, r[i * 4], r[i * 4 + 1], r[i * 4 + 2], r[i * 4 + 3])) {
                     opts.get(i).toggle();
                     return;
                  }
               }

               continue;
            }

            if (v instanceof ColorValue cv && button == 0) {
               if (in(mx, my, r[0], r[1], r[2], r[3])) {
                  this.dragValue = v;
                  this.dragPart = 0;
                  this.drag(mx, my);
                  return;
               }

               if (in(mx, my, r[4], r[5] - 1.0F, r[6], r[7] + 2.0F)) {
                  this.dragValue = v;
                  this.dragPart = 1;
                  this.drag(mx, my);
                  return;
               }

               continue;
            }

            boolean sliderLike = v instanceof SliderValue || v instanceof RangeValue;
            float pad = sliderLike ? 4.0F : 0.0F;
            if (!in(mx, my, r[0] - pad, r[1], r[2] + pad * 2.0F, r[3])) {
               continue;
            }

            if (v instanceof BoolValue b) {
               b.toggle();
            } else if (v instanceof ListValue lv) {
               if (button == 0) {
                  this.openList = lv;
               } else {
                  String[] modes = lv.getModes();
                  int idx = java.util.Arrays.asList(modes).indexOf(lv.getValue());
                  lv.setValue(modes[(idx - 1 + modes.length) % modes.length]);
               }
            } else if (sliderLike && button == 0) {
               this.dragValue = v;
               if (v instanceof RangeValue rv) {
                  float span = Math.max(1.0E-4F, rv.getMax() - rv.getMin());
                  float lo = r[0] + r[2] * (rv.getLow() - rv.getMin()) / span;
                  float hi = r[0] + r[2] * (rv.getHigh() - rv.getMin()) / span;
                  this.dragPart = Math.abs(mx - lo) <= Math.abs(mx - hi) ? 0 : 1;
               }

               this.drag(mx, my);
            } else if (v instanceof StringValue) {
               this.focusText = v;
            } else if (v instanceof ButtonValue bt) {
               bt.press();
            } else if (v instanceof KeyValue kv) {
               if (button == 0) {
                  this.listening = kv;
               } else {
                  kv.set(KeyUtil.NONE);
               }
            }

            return;
         }
      }

      void drag(int mx, int my) {
         Value v = this.dragValue;
         if (v == null) {
            return;
         }

         float[] r = this.rects.get(v);
         if (r == null) {
            return;
         }

         float t = clamp01((mx - r[0]) / r[2]);
         if (v instanceof SliderValue sv) {
            float raw = sv.getMin() + (sv.getMax() - sv.getMin()) * t;
            sv.setValue(snap(raw, sv.getMin(), sv.getIncrement()));
         } else if (v instanceof RangeValue rv) {
            float raw = snap(rv.getMin() + (rv.getMax() - rv.getMin()) * t, rv.getMin(), rv.getIncrement());
            if (this.dragPart == 0) {
               rv.setLow(Math.min(raw, rv.getHigh()));
            } else {
               rv.setHigh(Math.max(raw, rv.getLow()));
            }
         } else if (v instanceof ColorValue cv) {
            if (this.dragPart == 0) {
               cv.setSaturation(t);
               cv.setBrightness(1.0F - clamp01((my - r[1]) / r[3]));
            } else {
               cv.setHue(clamp01((mx - r[4]) / r[6]));
            }
         }
      }

      static float snap(float v, float min, float inc) {
         if (inc <= 0.0F) {
            return v;
         }

         return min + Math.round((v - min) / inc) * inc;
      }

      void release() {
         this.dragValue = null;
      }

      /** @return true = 键被设置面板吃掉。 */
      boolean key(char c, int key) {
         if (this.listening != null) {
            if (key != 0) {
               this.listening.set(key == 256 || key == 259 ? KeyUtil.NONE : key);
               this.listening = null;
            }

            return true;
         }

         if (this.focusText instanceof StringValue st) {
            if (key == 256 || key == 257) {
               this.focusText = null;
            } else if (key == 259) {
               String t = st.getText();
               if (!t.isEmpty()) {
                  st.setText(t.substring(0, t.length() - 1));
               }
            } else if (key == 86 && isCtrlKeyDown()) {
               st.setText(st.getText() + getClipboardString().replace("\n", ""));
            } else if (c >= ' ' && c != 127 && (!st.isOnlyNumber() || Character.isDigit(c) || c == '.' || c == '-')) {
               st.setText(st.getText() + c);
            }

            return true;
         }

         if (key == 256 && this.openList != null) {
            this.openList = null;
            this.openListRect = null;
            return true;
         }

         return false;
      }
   }
}
