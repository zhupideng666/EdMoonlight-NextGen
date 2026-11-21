package wtf.moonlight.gui.bind;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.Workers;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.RenderContext;
import wtf.moonlight.util.render.legacy.LegacyScreen;

/**
 * {@code .bind}: module list with search on the left, a slightly tilted tenkeyless keyboard on the right.
 * Bound keys are accent keycaps carrying the module name; the selected module's key pulses. Click a keycap
 * (or press Enter, then any key) to bind the selected module, right-click a keycap to clear it.
 * {@code .bind <module>} opens with that module selected and already listening for a key, and closes after binding.
 */
public final class BindKeyboardScreen extends LegacyScreen {
   private static final float L = BindCamera.LOCAL;
   private static final float KB_W = BindKeyLayout.TKL_WIDTH;
   private static final float KB_D = BindKeyLayout.DEPTH;
   private static final float REST = 0.42F;
   private static final float PRESSED = 0.16F;
   private static final float LIFT = 0.56F;
   private static final float ROW_H = 19.0F;
   /** Space above the first and below the last row, so the edge fades never cover a row at rest. */
   private static final float LIST_PAD = 6.0F;

   // palette: the ClickGUI's (DropdownStyle) panel / text tiers and the ClickGUI Color as the one accent,
   // refreshed every frame so changing the theme colour or Panel Alpha shows here too
   private static final int TEXT = DropdownStyle.TEXT.getRGB();
   private static final int MUTED = DropdownStyle.TEXT_DIM.getRGB();
   private static final int FAINT = DropdownStyle.TEXT_FAINT.getRGB();
   /** Same red as the ClickGUI's danger chips. */
   private static final int WARN = 0xFFFF786E;
   private static final float RADIUS = DropdownStyle.RADIUS + 2.0F;

   private int accent;
   private int accentDeep;
   private int accentLight;
   private int onAccent;
   private int panel;
   private int panelLift;

   private record Cap(int back, int front, int skirt, int legend) {
   }

   private Cap capAlpha;
   private Cap capMod;
   private Cap capBound;
   private Cap capHot;
   private int caseTop;
   private int caseSideLit;
   private int caseSideLow;
   private int caseBottom;
   private int caseWell;

   private final List<BindKeyLayout.Key> keys = BindKeyLayout.tenkeyless();
   private final List<BindKeyLayout.Key> drawOrder = new ArrayList<>(this.keys);
   private final BindCamera cam = new BindCamera();
   private final boolean direct;
   private final Map<Integer, List<Module>> binds = new HashMap<>();
   private final List<Row> rows = new ArrayList<>();
   private final List<Ripple> ripples = new ArrayList<>();

   private String query;
   private Module selected;
   private boolean listening;
   private int resultCount;
   private BindKeyLayout.Key hovered;
   private float scroll;
   private float scrollTarget;
   private long closeAt;
   private String feedback;
   private int feedbackColor;
   private long feedbackAt;
   private boolean dirty;
   private long lastRowClick;

   private long openedAt;
   private long lastFrame;
   private float yaw;
   private int mouseX;
   private int mouseY;
   private int[] testMouse;

   // layout of the current frame
   private float listX;
   private float listY;
   private float listW;
   private float listH;
   private float panelX;
   private float panelY;
   private float panelW;
   private float panelH;

   /** A list line: a section header (module == null) or a module. */
   private record Row(String header, Module module) {
   }

   private record Ripple(float x, float z, long start) {
   }

   private BindKeyboardScreen(Module module, String query) {
      this.direct = module != null;
      this.selected = module;
      this.listening = module != null;
      this.query = query == null ? "" : query;
   }

   /** Opens after the chat screen that ran the command has closed. */
   public static void open(Module module, String query) {
      Minecraft mc = Minecraft.getInstance();
      Workers.Default.execute(() -> mc.execute(() -> mc.gui.setScreen(new BindKeyboardScreen(module, query))));
   }

   @Override
   public void initGui() {
      if (this.openedAt == 0) {
         this.openedAt = System.currentTimeMillis();
         this.lastFrame = System.nanoTime();
         this.collectBinds();
         this.rebuildRows(true);
      }
   }

   @Override
   public void onGuiClosed() {
      if (this.dirty) {
         Client.INSTANCE.getConfigManager().saveConfig(Client.INSTANCE.getConfigManager().getSetting());
         this.dirty = false;
      }
   }

   @Override
   public boolean doesGuiPauseGame() {
      return false;
   }

   // ================================================================ data

   private void collectBinds() {
      this.binds.clear();
      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         if (module.getKeyBind() > 0) {
            this.binds.computeIfAbsent(module.getKeyBind(), c -> new ArrayList<>()).add(module);
         }
      }
      for (List<Module> list : this.binds.values()) {
         list.sort(Comparator.comparing(Module::getName, String.CASE_INSENSITIVE_ORDER));
      }
   }

   /** Empty query: bound modules, then every other module. Otherwise the matches, prefix matches first. */
   private void rebuildRows(boolean keepSelection) {
      this.rows.clear();
      List<Module> all = new ArrayList<>(Client.INSTANCE.getModuleManager().getModules());
      all.sort(Comparator.comparing(Module::getName, String.CASE_INSENSITIVE_ORDER));
      String q = normalize(this.query);
      if (q.isEmpty()) {
         List<Module> bound = new ArrayList<>();
         List<Module> rest = new ArrayList<>();
         for (Module module : all) {
            (module.getKeyBind() > 0 ? bound : rest).add(module);
         }
         if (!bound.isEmpty()) {
            this.rows.add(new Row("BOUND  ·  " + bound.size(), null));
            bound.forEach(m -> this.rows.add(new Row(null, m)));
         }
         this.rows.add(new Row("ALL MODULES", null));
         rest.forEach(m -> this.rows.add(new Row(null, m)));
         this.resultCount = all.size();
      } else {
         List<Module> matches = new ArrayList<>();
         for (Module module : all) {
            if (normalize(module.getName()).contains(q)) {
               matches.add(module);
            }
         }
         matches.sort(Comparator.comparingInt(m -> normalize(m.getName()).startsWith(q) ? 0 : 1));
         matches.forEach(m -> this.rows.add(new Row(null, m)));
         this.resultCount = matches.size();
      }
      if (!keepSelection || this.selected == null || this.rowOf(this.selected) < 0) {
         this.selected = null;
         for (Row row : this.rows) {
            if (row.module != null) {
               this.selected = row.module;
               break;
            }
         }
         this.scrollTarget = 0;
      }
      this.revealSelected();
   }

   private int rowOf(Module module) {
      for (int i = 0; i < this.rows.size(); i++) {
         if (this.rows.get(i).module == module) {
            return i;
         }
      }
      return -1;
   }

   private void moveSelection(int delta) {
      int i = this.rowOf(this.selected);
      int n = this.rows.size();
      for (int step = 0; step < n; step++) {
         i = Math.floorMod(i + delta, n);
         if (this.rows.get(i).module != null) {
            this.selected = this.rows.get(i).module;
            break;
         }
      }
      this.revealSelected();
   }

   private void revealSelected() {
      int i = this.rowOf(this.selected);
      if (i < 0 || this.listH <= 0) {
         return;
      }
      float top = LIST_PAD + i * ROW_H;
      if (top < this.scrollTarget + ROW_H) {
         this.scrollTarget = Math.max(0, top - ROW_H);
      } else if (top + ROW_H > this.scrollTarget + this.listH - ROW_H) {
         this.scrollTarget = top + 2 * ROW_H - this.listH;
      }
      this.clampScroll();
   }

   private void clampScroll() {
      float max = Math.max(0, this.rows.size() * ROW_H + LIST_PAD * 2 - this.listH);
      this.scrollTarget = Math.max(0, Math.min(max, this.scrollTarget));
   }

   // ================================================================ actions

   private void bind(Module module, int code) {
      List<Module> sharing = new ArrayList<>(this.binds.getOrDefault(code, List.of()));
      sharing.remove(module);
      module.setKeyBind(code);
      this.dirty = true;
      BindKeyLayout.Key key = this.keyFor(code);
      if (key != null) {
         key.flash = 1.0F;
         key.lift = PRESSED;
         this.ripples.add(new Ripple(wx(key.cx()), wz(key.cy()), System.currentTimeMillis()));
      }
      String text = module.getName() + " → " + keyName(code);
      if (!sharing.isEmpty()) {
         text += "   shared with " + sharing.get(0).getName() + (sharing.size() > 1 ? " +" + (sharing.size() - 1) : "");
      }
      this.say(text, this.accentLight);
      this.afterChange();
   }

   private void unbind(Module module) {
      module.setKeyBind(0);
      this.dirty = true;
      this.say(module.getName() + " unbound", WARN);
      this.afterChange();
   }

   private void clearKey(BindKeyLayout.Key key) {
      List<Module> modules = this.binds.get(key.code);
      if (modules == null || modules.isEmpty()) {
         return;
      }
      for (Module module : modules) {
         module.setKeyBind(0);
      }
      this.dirty = true;
      key.flash = 0.7F;
      this.say(keyName(key.code) + " cleared", WARN);
      this.afterChange();
   }

   private void afterChange() {
      this.listening = false;
      this.collectBinds();
      this.rebuildRows(true);
      if (this.direct) {
         this.closeAt = System.currentTimeMillis() + 650;
      }
   }

   private void say(String text, int color) {
      this.feedback = text;
      this.feedbackColor = color;
      this.feedbackAt = System.currentTimeMillis();
   }

   // ================================================================ input

   @Override
   protected void keyTyped(char typedChar, int keyCode) throws IOException {
      if (this.closeAt != 0) {
         return;
      }
      if (this.listening) {
         if (keyCode <= 0) {
            return;
         }
         if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.listening = false;
            if (this.direct) {
               this.mc.gui.setScreen(null);
            }
         } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) {
            this.unbind(this.selected);
         } else {
            this.bind(this.selected, keyCode);
         }
         return;
      }

      if (keyCode == 0) {
         if (typedChar > ' ' && typedChar != 127 && this.query.length() < 24) {
            this.query += typedChar;
            this.rebuildRows(false);
         }
         return;
      }
      switch (keyCode) {
         case GLFW.GLFW_KEY_ESCAPE -> {
            if (!this.query.isEmpty()) {
               this.query = "";
               this.rebuildRows(false);
            } else {
               this.mc.gui.setScreen(null);
            }
         }
         case GLFW.GLFW_KEY_BACKSPACE -> {
            if (!this.query.isEmpty()) {
               this.query = isCtrlKeyDown() ? "" : this.query.substring(0, this.query.length() - 1);
               this.rebuildRows(false);
            }
         }
         case GLFW.GLFW_KEY_UP -> this.moveSelection(-1);
         case GLFW.GLFW_KEY_DOWN -> this.moveSelection(1);
         case GLFW.GLFW_KEY_TAB -> this.moveSelection(isShiftKeyDown() ? -1 : 1);
         case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
            if (this.selected != null) {
               this.listening = true;
            }
         }
         case GLFW.GLFW_KEY_DELETE -> {
            if (this.selected != null && this.selected.getKeyBind() > 0) {
               this.unbind(this.selected);
            }
         }
         default -> {
            if (isKeyComboCtrlV(keyCode)) {
               this.query = (this.query + getClipboardString().replace(" ", "").trim());
               this.query = this.query.substring(0, Math.min(24, this.query.length()));
               this.rebuildRows(false);
            }
         }
      }
   }

   @Override
   protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
      if (this.closeAt != 0) {
         return;
      }
      this.mouseX = mouseX;
      this.mouseY = mouseY;
      this.updateHover();

      Module rowModule = this.rowAt(mouseX, mouseY);
      if (rowModule != null) {
         long now = System.currentTimeMillis();
         if (mouseButton == 1) {
            if (rowModule.getKeyBind() > 0) {
               this.unbind(rowModule);
            }
         } else if (mouseButton == 0) {
            boolean again = rowModule == this.selected && now - this.lastRowClick < 400;
            this.selected = rowModule;
            this.listening = again;
            this.lastRowClick = now;
         }
         return;
      }

      if (this.hovered != null) {
         if (mouseButton == 1) {
            this.clearKey(this.hovered);
         } else if (mouseButton == 0 && this.selected != null) {
            this.bind(this.selected, this.hovered.code);
         }
      } else if (mouseButton == 1 && this.listening) {
         this.listening = false;
      }
   }

   @Override
   public void handleMouseInput() throws IOException {
      int wheel = Mouse.getEventDWheel();
      if (wheel != 0) {
         this.scrollTarget -= wheel / 120.0F * ROW_H * 3;
         this.clampScroll();
      }
   }

   private Module rowAt(float x, float y) {
      if (x < this.listX || x > this.listX + this.listW || y < this.listY || y > this.listY + this.listH) {
         return null;
      }
      int i = (int) Math.floor((y - this.listY - LIST_PAD + this.scroll) / ROW_H);
      return i >= 0 && i < this.rows.size() ? this.rows.get(i).module : null;
   }

   private BindKeyLayout.Key keyFor(int code) {
      for (BindKeyLayout.Key key : this.keys) {
         if (key.code == code) {
            return key;
         }
      }
      return null;
   }

   // ================================================================ frame

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      long nowNs = System.nanoTime();
      float dt = Math.min(0.1F, Math.max(0.0F, (nowNs - this.lastFrame) / 1.0E9F));
      this.lastFrame = nowNs;
      long now = System.currentTimeMillis();
      this.mouseX = this.testMouse != null ? this.testMouse[0] : mouseX;
      this.mouseY = this.testMouse != null ? this.testMouse[1] : mouseY;
      if (this.closeAt != 0 && now >= this.closeAt) {
         this.mc.gui.setScreen(null);
         return;
      }

      this.refreshPalette();
      // same backdrop as the ClickGUI: no blur, a dark gradient that deepens towards the bottom
      if (DropdownStyle.setting().dropdownBackdrop.get()) {
         Draw2D.gradientVertical(0, 0, this.width, this.height, 0x2005060C, 0x8C05060C);
      }
      float intro = easeOutCubic(clamp01((now - this.openedAt) / 450.0F));

      this.layout(intro);
      this.collectBinds();
      this.scroll += (this.scrollTarget - this.scroll) * Math.min(1.0F, dt * 16.0F);

      this.updateHover();
      this.updateKeys(dt, now);

      this.drawPanel(now);
      this.drawChassis();
      this.drawKeys(now);
      this.drawRipples(now);
      this.drawStatus(now);
      this.drawTooltip();
   }

   private void layout(float intro) {
      float m = 14;
      this.panelW = Math.max(130, Math.min(200, this.width * 0.24F));
      this.panelX = m - (1 - intro) * 30;
      this.panelY = m;
      this.panelH = this.height - m * 2;
      this.listX = this.panelX + 6;
      this.listY = this.panelY + 58;
      this.listW = this.panelW - 12;
      this.listH = this.panelH - 62;

      float ax = m + this.panelW + m;
      float aw = this.width - ax - m;
      float ay = m;
      float ah = this.height - m * 2 - 52;
      float pitch = 62.0F;
      float targetYaw = (this.mouseX / (float) Math.max(1, this.width) - 0.5F) * 5.0F;
      this.yaw += (targetYaw - this.yaw) * 0.08F;
      float sinP = (float) Math.sin(Math.toRadians(pitch));
      float cosP = (float) Math.cos(Math.toRadians(pitch));
      float d = BindCamera.distance();
      float focal = Math.min(aw * 0.94F * d / (KB_W + 1.2F), ah * 0.94F * d / ((KB_D + 1.2F) * sinP + 0.7F * cosP));
      this.cam.set(ax + aw / 2.0F, ay + ah / 2.0F + 6 + (1 - intro) * 20, focal, this.yaw, pitch);
   }

   private void updateHover() {
      this.hovered = null;
      if (this.closeAt != 0 || this.mouseX < this.panelX + this.panelW) {
         return;
      }
      for (int i = this.drawOrder.size() - 1; i >= 0; i--) {
         BindKeyLayout.Key key = this.drawOrder.get(i);
         if (inQuad(key.quad, this.mouseX, this.mouseY)) {
            this.hovered = key;
            return;
         }
      }
   }

   private void updateKeys(float dt, long now) {
      float elapsed = now - this.openedAt;
      for (BindKeyLayout.Key key : this.keys) {
         float target = REST;
         if (Keyboard.isKeyDown(key.code)) {
            target = PRESSED;
         } else if (key == this.hovered && this.selected != null) {
            target = LIFT;
         }
         float appear = easeOutBack(clamp01((elapsed - 60.0F - (key.x * 0.9F + key.y * 2.0F) * 9.0F) / 260.0F));
         target *= appear;
         key.lift += (target - key.lift) * Math.min(1.0F, dt * 18.0F);
         key.flash = Math.max(0.0F, key.flash - dt * 2.2F);
         this.cam.project(wx(key.cx()), key.lift, wz(key.cy()));
         key.depth = this.cam.depth;
      }
      this.drawOrder.sort((a, b) -> Float.compare(b.depth, a.depth));
   }

   // ================================================================ drawing: list panel

   private void refreshPalette() {
      this.accent = DropdownStyle.accent().getRGB() | 0xFF000000;
      this.accentDeep = mix(this.accent, 0xFF000000, 0.35F);
      this.accentLight = mix(this.accent, 0xFFFFFFFF, 0.35F);
      this.onAccent = DropdownStyle.onAccent().getRGB() | 0xFF000000;
      this.panel = DropdownStyle.panel().getRGB();
      this.panelLift = mix(this.panel | 0xFF000000, 0xFFFFFFFF, 0.06F) & 0x00FFFFFF | Math.max(this.panel >>> 24, 0xF0) << 24;
      // keycaps and case share the panels' near-black with the same 7 % accent tint
      this.capAlpha = new Cap(this.tint(0xFF2B2C31), this.tint(0xFF232428), this.tint(0xFF17181B), 0xFFD9DAE0);
      this.capMod = new Cap(this.tint(0xFF202125), this.tint(0xFF1A1B1F), this.tint(0xFF121316), MUTED);
      this.capBound = new Cap(mix(this.capAlpha.back, this.accent, 0.26F), mix(this.capAlpha.front, this.accent, 0.22F),
         mix(this.capAlpha.skirt, this.accent, 0.16F), this.accentLight);
      this.capHot = new Cap(mix(this.capAlpha.back, this.accent, 0.42F), mix(this.capAlpha.front, this.accent, 0.36F),
         mix(this.capAlpha.skirt, this.accent, 0.24F), 0xFFFFFFFF);
      this.caseTop = this.tint(0xFF222328);
      this.caseSideLit = this.tint(0xFF3E4047);
      this.caseSideLow = this.tint(0xFF19191D);
      this.caseBottom = this.tint(0xFF0B0B0E);
      this.caseWell = this.tint(0xFF0E0E11);
   }

   private int tint(int color) {
      return mix(color, this.accent, 0.07F);
   }

   private void drawPanel(long now) {
      float x = this.panelX;
      float y = this.panelY;
      float w = this.panelW;
      Draw2D.round(x, y, w, this.panelH, RADIUS, this.panel);

      // column header, like the ClickGUI's "Combat   5 / 19"
      FontRenderer title = strong(18.0F);
      FontRenderer meta = text(13.0F);
      float hy = y + 14;
      title.drawString("Keybinds", x + 11, centerY(title, hy), TEXT);
      int boundCount = 0;
      for (List<Module> list : this.binds.values()) {
         boundCount += list.size();
      }
      String info = this.query.isEmpty() ? boundCount + " bound" : this.resultCount + " found";
      meta.drawString(info, x + w - 11 - meta.getStringWidth(info), centerY(meta, hy), this.resultCount == 0 ? WARN : FAINT);

      // search pill
      FontRenderer field = text(15.0F);
      float fx = x + 7;
      float fy = y + 28;
      float fw = w - 14;
      float fh = 22;
      boolean typing = !this.listening;
      Draw2D.round(fx, fy, fw, fh, fh / 2.0F, typing && !this.query.isEmpty() ? 0x1CFFFFFF : 0x10FFFFFF);
      this.drawSearchIcon(fx + 12, fy + fh / 2.0F, this.query.isEmpty() ? FAINT : TEXT);
      float tx = fx + 22;
      float ty = centerY(field, fy + fh / 2.0F);
      String shown = fit(field, this.query, fw - 34);
      if (this.query.isEmpty()) {
         field.drawString("Search modules", tx, ty, FAINT);
      } else {
         field.drawString(shown, tx, ty, TEXT);
      }
      if (typing && (now / 530) % 2 == 0) {
         float cx = tx + (this.query.isEmpty() ? -2 : field.getStringWidth(shown) + 1.0F);
         Draw2D.rect(cx, fy + 6, 0.75F, fh - 12, TEXT);
      }

      // list
      FontRenderer name = text(16.0F);
      FontRenderer header = strong(12.0F);
      FontRenderer chip = strong(13.0F);
      Draw2D.pushClipScreen(this.listX, this.listY, this.listW, this.listH);
      Module hoverRow = this.rowAt(this.mouseX, this.mouseY);
      int first = Math.max(0, (int) ((this.scroll - LIST_PAD) / ROW_H) - 1);
      int last = Math.min(this.rows.size(), first + (int) (this.listH / ROW_H) + 3);
      for (int i = first; i < last; i++) {
         Row row = this.rows.get(i);
         float ry = this.listY + LIST_PAD + i * ROW_H - this.scroll;
         if (row.module == null) {
            float my = ry + ROW_H / 2.0F + 2;
            header.drawString(row.header, this.listX + 5, centerY(header, my), FAINT);
            continue;
         }
         Module module = row.module;
         boolean sel = module == this.selected;
         if (sel) {
            // DropdownStyle.drawSelection: light fill + short accent bar
            Draw2D.round(this.listX, ry + 1, this.listW, ROW_H - 2, 5, this.listening ? alpha(this.accent, 0.14F) : 0x10FFFFFF);
            Draw2D.round(this.listX + 1.5F, ry + ROW_H * 0.3F, 2, ROW_H * 0.4F, 1, this.accent);
         } else if (module == hoverRow) {
            Draw2D.round(this.listX, ry + 1, this.listW, ROW_H - 2, 5, 0x09FFFFFF);
         }
         float chipW = 0;
         int code = module.getKeyBind();
         float cy = ry + ROW_H / 2.0F;
         if (sel && this.listening) {
            float pulse = 0.5F + 0.5F * (float) Math.sin(now / 160.0);
            chipW = this.drawChip("Press a key", this.listX + this.listW - 5, cy, chip, alpha(this.accent, (60 + 50 * pulse) / 255.0F), TEXT);
         } else if (code > 0) {
            chipW = sel
               ? this.drawChip(keyName(code), this.listX + this.listW - 5, cy, chip, this.accent, this.onAccent)
               : this.drawChip(keyName(code), this.listX + this.listW - 5, cy, chip, module == hoverRow ? 0x1AFFFFFF : 0x0EFFFFFF, MUTED);
         }
         int color = sel ? TEXT : module == hoverRow ? mix(MUTED, TEXT, 0.5F) : code > 0 ? mix(MUTED, TEXT, 0.4F) : MUTED;
         name.drawString(fit(name, module.getName(), this.listW - 18 - chipW), this.listX + 9, centerY(name, cy), color);
      }
      Draw2D.popClip();

      float content = this.rows.size() * ROW_H + LIST_PAD * 2;
      if (content > this.listH) {
         float barH = Math.max(16, this.listH * this.listH / content);
         float barY = this.listY + (this.listH - barH) * clamp01(this.scroll / (content - this.listH));
         Draw2D.round(x + w - 3.5F, barY, 1.5F, barH, 0.75F, 0x2DFFFFFF);
      }
      if (this.rows.isEmpty() || this.resultCount == 0) {
         FontRenderer empty = text(15.0F);
         String msg = "No matching modules";
         empty.drawString(msg, x + (w - empty.getStringWidth(msg)) / 2.0F, this.listY + 20, FAINT);
      }
   }

   /** ClickGUI-style pill chip centred on {@code cy}, right-aligned at {@code right}; returns its width. */
   private float drawChip(String label, float right, float cy, FontRenderer font, int bg, int fg) {
      float w = font.getStringWidth(label) + 10;
      float h = 12;
      float x = right - w;
      Draw2D.round(x, cy - h / 2.0F, w, h, h / 2.0F, bg);
      font.drawString(label, x + 5, centerY(font, cy), fg);
      return w;
   }

   private void drawSearchIcon(float cx, float cy, int color) {
      Draw2D.circleOutline(cx - 0.8F, cy - 0.8F, 3.4F, 1.1F, color);
      Draw2D.line(cx + 1.7F, cy + 1.7F, cx + 4.0F, cy + 4.0F, 1.1F, color);
   }

   // ================================================================ drawing: keyboard

   private void drawChassis() {
      float x0 = wx(-0.5F);
      float x1 = wx(KB_W + 0.5F);
      float z0 = wz(-0.5F);
      float z1 = wz(KB_D + 0.5F);
      float bottom = -0.55F;
      if (this.cam.pushPlane(x0, bottom, z0, x1 - x0, z1 - z0)) {
         Draw2D.shadow(0, 8, (x1 - x0) * L, (z1 - z0) * L, 30, 34, 0xA0000000);
         this.cam.pop();
      }
      float[][] outline = roundRect(x0, z0, x1, z1, 0.55F, 6);
      int n = outline.length;
      float[] tx = new float[n];
      float[] ty = new float[n];
      float[] bx = new float[n];
      float[] by = new float[n];
      for (int i = 0; i < n; i++) {
         this.cam.project(outline[i][0], 0, outline[i][1]);
         tx[i] = this.cam.sx;
         ty[i] = this.cam.sy;
         this.cam.project(outline[i][0], bottom, outline[i][1]);
         bx[i] = this.cam.sx;
         by[i] = this.cam.sy;
      }
      Draw2D.polygon(bx, by, this.caseBottom);
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         float ex = outline[j][0] - outline[i][0];
         float ez = outline[j][1] - outline[i][1];
         float len = (float) Math.sqrt(ex * ex + ez * ez);
         if (len < 1.0E-4F || -ex / len < -0.05F) {
            continue;
         }
         float light = clamp01(-ex / len * 0.8F + ez / len * 0.15F + 0.15F);
         int top = mix(this.caseSideLow, this.caseSideLit, light);
         int low = mix(this.caseBottom, this.caseSideLow, light);
         Draw2D.quad(tx[i], ty[i], bx[i], by[i], bx[j], by[j], tx[j], ty[j], top, low, low, top);
      }
      Draw2D.polygon(tx, ty, this.caseTop);
      // chamfer highlight on the front top edge
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         float ex = outline[j][0] - outline[i][0];
         float len = (float) Math.hypot(ex, outline[j][1] - outline[i][1]);
         if (len > 1.0E-4F && -ex / len > 0.3F) {
            Draw2D.line(tx[i], ty[i], tx[j], ty[j], 0.8F, 0x2EFFFFFF);
         }
      }
      float[][] well = roundRect(wx(-0.1F), wz(-0.1F), wx(KB_W + 0.1F), wz(KB_D + 0.1F), 0.25F, 4);
      float[] wxs = new float[well.length];
      float[] wys = new float[well.length];
      for (int i = 0; i < well.length; i++) {
         this.cam.project(well[i][0], 0.002F, well[i][1]);
         wxs[i] = this.cam.sx;
         wys[i] = this.cam.sy;
      }
      Draw2D.polygon(wxs, wys, this.caseWell);
   }

   private void drawKeys(long now) {
      FontRenderer big = strong(22.0F);
      FontRenderer legend = text(16.0F);
      FontRenderer name = strong(18.0F);
      int selectedCode = this.selected != null ? this.selected.getKeyBind() : 0;
      float pulse = 0.5F + 0.5F * (float) Math.sin(now / 200.0);
      for (BindKeyLayout.Key key : this.drawOrder) {
         List<Module> modules = this.binds.get(key.code);
         boolean bound = modules != null && !modules.isEmpty();
         boolean mine = key.code == selectedCode;
         boolean target = key == this.hovered && this.selected != null;
         Cap cap = target || mine ? this.capHot : bound ? this.capBound : isAlpha(key) ? this.capAlpha : this.capMod;
         if ((bound || mine) && this.cam.pushPlane(wx(key.x + 0.06F), 0.004F, wz(key.y + 0.06F), key.w - 0.12F, key.h - 0.12F)) {
            float a = mine ? 0.25F + 0.3F * pulse : 0.22F;
            // normal blend: the additive glow pipeline ignores the colour's alpha
            Draw2D.shadow(0, 0, (key.w - 0.12F) * L, (key.h - 0.12F) * L, 6, mine ? 10 : 6, alpha(mine ? this.accent : this.accentDeep, a));
            this.cam.pop();
         }
         this.drawCap(wx(key.x + 0.04F), wz(key.y + 0.04F), key.w - 0.08F, key.h - 0.08F, key.lift, cap, key.quad, face -> {
            float fw = face[0];
            float fd = face[1];
            if (key.flash > 0) {
               Draw2D.round(0, 0, fw, fd, 5, alpha(0xFFFFFFFF, key.flash * 0.6F));
            }
            if ((bound || mine) && (key.w < 1.7F || !bound)) {
               Draw2D.round(fw * 0.3F, fd - 3.2F, fw * 0.4F, 1.6F, 0.8F, alpha(this.accent, mine ? 0.65F + 0.35F * pulse : 0.8F));
            }
            if (bound && key.w < 1.7F) {
               // too small for a module name: the legend stays, the colour says "bound", the list and tooltip name it
               if (isAlpha(key)) {
                  bold(big, key.label, (fw - big.getStringWidth(key.label)) / 2.0F, centerY(big, fd / 2.0F), cap.legend);
               } else {
                  legend.drawString(fit(legend, key.label, fw - 8), 5, 3, cap.legend);
               }
               if (modules.size() > 1) {
                  Draw2D.circle(fw - 5, 5, 1.8F, this.accent);
               }
            } else if (bound) {
               legend.drawString(fit(legend, key.label, fw - 8), 5, 3, alpha(cap.legend, 0.7F));
               String more = modules.size() > 1 ? "+" + (modules.size() - 1) : "";
               float moreW = more.isEmpty() ? 0 : name.getStringWidth(more) + 3;
               float y = fd - name.getHeight() - 3;
               drawFit(name, modules.get(0).getName(), 5, y, fw - 9 - moreW, cap.legend);
               if (!more.isEmpty()) {
                  name.drawString(more, fw - 4 - name.getStringWidth(more), y, alpha(cap.legend, 0.7F));
               }
            } else if (isAlpha(key) && key.w < 1.5F) {
               bold(big, key.label, (fw - big.getStringWidth(key.label)) / 2.0F, centerY(big, fd / 2.0F), cap.legend);
            } else if (!key.label.isEmpty()) {
               legend.drawString(fit(legend, key.label, fw - 8), 5, 3, cap.legend);
            }
         });
      }
   }

   /** One keycap: stacked rounded slices for the skirt, then the dished top face; {@code face} draws on it. */
   private void drawCap(float x, float z, float w, float d, float top, Cap cap, float[] quadOut, java.util.function.Consumer<float[]> face) {
      int slices = 5;
      int skirtLow = mix(cap.skirt, 0xFF000000, 0.55F);
      for (int i = 0; i < slices; i++) {
         float t = i / (float) (slices - 1);
         float y = top * t * 0.94F;
         float inset = 0.07F * t;
         if (this.cam.pushPlane(x + inset, y, z + inset, w - inset * 2, d - inset * 2)) {
            Draw2D.round(0, 0, (w - inset * 2) * L, (d - inset * 2) * L, 6, mix(skirtLow, cap.skirt, 0.25F + 0.75F * t));
            this.cam.pop();
         }
      }
      float fx = x + 0.1F;
      float fz = z + 0.06F;
      float fw = w - 0.2F;
      float fd = d - 0.2F;
      this.cam.project(fx, top, fz);
      quadOut[0] = this.cam.sx;
      quadOut[1] = this.cam.sy;
      this.cam.project(fx + fw, top, fz);
      quadOut[2] = this.cam.sx;
      quadOut[3] = this.cam.sy;
      this.cam.project(fx + fw, top, fz + fd);
      quadOut[4] = this.cam.sx;
      quadOut[5] = this.cam.sy;
      this.cam.project(fx, top, fz + fd);
      quadOut[6] = this.cam.sx;
      quadOut[7] = this.cam.sy;
      if (this.cam.pushPlane(fx, top, fz, fw, fd)) {
         float lw = fw * L;
         float ld = fd * L;
         Draw2D.roundGradient(0, 0, lw, ld, 5, cap.back, cap.back, cap.front, cap.front);
         Draw2D.roundGradient(1.5F, 1.5F, lw - 3, ld * 0.55F, 4, 0x22FFFFFF, 0x22FFFFFF, 0x00FFFFFF, 0x00FFFFFF);
         face.accept(new float[]{lw, ld});
         this.cam.pop();
      }
   }

   private void drawRipples(long now) {
      this.ripples.removeIf(r -> now - r.start > 800);
      for (Ripple ripple : this.ripples) {
         float t = (now - ripple.start) / 800.0F;
         float size = 8.0F;
         if (this.cam.pushPlane(ripple.x - size / 2, REST + 0.01F, ripple.z - size / 2, size, size)) {
            float c = size * L / 2;
            Draw2D.circleOutline(c, c, Math.max(1, easeOutCubic(t) * 3.5F * L), 3.0F * (1 - t) + 1, alpha(this.accent, 0.85F * (1 - t)));
            this.cam.pop();
         }
      }
   }

   // ================================================================ drawing: status line, tooltip

   private void drawStatus(long now) {
      this.cam.project(wx(-0.5F), -0.55F, wz(KB_D + 0.5F));
      float leftX = this.cam.sx;
      this.cam.project(wx(KB_W + 0.5F), -0.55F, wz(KB_D + 0.5F));
      float y = Math.min(this.height - 50, this.cam.sy + 14);
      // middle of the case's front edge as drawn (the yaw parallax moves it off the projection centre)
      float cx = (leftX + this.cam.sx) / 2.0F;
      FontRenderer main = strong(19.0F);
      FontRenderer chip = strong(14.5F);
      FontRenderer hint = text(14.5F);

      boolean showFeedback = this.feedback != null && now - this.feedbackAt < 2000;
      String line;
      String key = null;
      int color = TEXT;
      if (showFeedback) {
         line = this.feedback;
         color = alpha(this.feedbackColor, Math.max(0.05F, clamp01((2000 - (now - this.feedbackAt)) / 300.0F)));
      } else if (this.selected == null) {
         line = "Select a module";
         color = MUTED;
      } else if (this.listening) {
         line = "Press a key for " + this.selected.getName();
      } else {
         line = this.selected.getName();
         key = this.selected.getKeyBind() > 0 ? keyName(this.selected.getKeyBind()) : "None";
      }
      float lw = main.getStringWidth(line);
      float chipW = key == null ? 0 : chip.getStringWidth(key) + 12;
      boolean dot = this.listening && !showFeedback;
      float dotW = dot ? 12 : 0;
      float total = dotW + lw + (key == null ? 0 : 10 + chipW);
      // one pill like the ClickGUI's bottom tab bar
      float pillH = 26;
      float pillW = total + 28;
      float mid = y + pillH / 2.0F;
      Draw2D.round(cx - pillW / 2.0F, y, pillW, pillH, pillH / 2.0F, this.panel);
      float x = cx - total / 2.0F;
      if (dot) {
         float pulse = 0.5F + 0.5F * (float) Math.sin(now / 160.0);
         Draw2D.circle(x + 3, mid, 3.0F, alpha(this.accent, 0.4F + 0.6F * pulse));
         x += dotW;
      }
      bold(main, line, x, centerY(main, mid), color);
      if (key != null) {
         boolean bound = this.selected.getKeyBind() > 0;
         this.drawChip(key, x + lw + 10 + chipW, mid, chip, bound ? this.accent : 0x14FFFFFF, bound ? this.onAccent : MUTED);
      }

      String hints = this.listening
         ? "Esc  cancel   ·   Backspace  unbind"
         : "Click a key to bind   ·   Right-click to clear   ·   Enter  listen   ·   Del  unbind   ·   Esc  close";
      hint.drawString(hints, cx - hint.getStringWidth(hints) / 2.0F, y + pillH + 8, FAINT);
   }

   /** Hover card in the HUD cards' layout: title + count pill, hairline, then one row per module. */
   private void drawTooltip() {
      if (this.hovered == null || this.listening) {
         return;
      }
      List<Module> modules = this.binds.get(this.hovered.code);
      if (modules == null || modules.isEmpty()) {
         return;
      }
      FontRenderer title = strong(16.0F);
      FontRenderer line = text(15.0F);
      FontRenderer small = text(13.0F);
      FontRenderer count = strong(12.0F);
      String head = keyName(this.hovered.code);
      String n = String.valueOf(modules.size());
      float pillW = Math.max(10, count.getStringWidth(n) + 8);
      float w = title.getStringWidth(head) + 14 + pillW;
      for (Module module : modules) {
         w = Math.max(w, line.getStringWidth(module.getName()) + 14 + small.getStringWidth(module.getCategory().getName()) + 12);
      }
      w += 20;
      float headH = 22;
      float rowH = 16;
      float h = headH + 4 + modules.size() * rowH + 4;
      float x = Math.min(this.mouseX + 12, this.width - w - 4);
      float y = Math.max(4, Math.min(this.mouseY - h - 8, this.height - h - 4));
      Draw2D.round(x, y, w, h, RADIUS, this.panelLift);
      float hm = y + headH / 2.0F;
      bold(title, head, x + 10, centerY(title, hm), TEXT);
      float px = x + w - 10 - pillW;
      Draw2D.round(px, hm - 5, pillW, 10, 5, alpha(this.accent, 0.24F));
      count.drawString(n, px + (pillW - count.getStringWidth(n)) / 2.0F, centerY(count, hm), this.accentLight);
      Draw2D.rect(x + 10, y + headH - 0.25F, w - 20, 0.5F, 0x16FFFFFF);
      float cy = y + headH + 4 + rowH / 2.0F;
      for (Module module : modules) {
         Draw2D.circle(x + 12.5F, cy, 2.2F, this.accent);
         line.drawString(module.getName(), x + 20, centerY(line, cy), TEXT);
         String cat = module.getCategory().getName();
         small.drawString(cat, x + w - 10 - small.getStringWidth(cat), centerY(small, cy), FAINT);
         cy += rowH;
      }
   }

   // ================================================================ helpers

   private static float wx(float layoutX) {
      return layoutX - KB_W / 2.0F;
   }

   private static float wz(float layoutY) {
      return layoutY - KB_D / 2.0F;
   }

   private static final Map<Integer, String> LABELS = new HashMap<>();

   static {
      for (BindKeyLayout.Key key : BindKeyLayout.create()) {
         LABELS.putIfAbsent(key.code, key.label);
      }
   }

   static String keyName(int code) {
      if (code == GLFW.GLFW_KEY_SPACE) {
         return "Space";
      }
      String label = LABELS.get(code);
      if (label != null && !label.isEmpty()) {
         if (code >= GLFW.GLFW_KEY_KP_0 && code <= GLFW.GLFW_KEY_KP_EQUAL) {
            return "Num " + label;
         }
         if (code >= GLFW.GLFW_KEY_LEFT_SHIFT && code <= GLFW.GLFW_KEY_RIGHT_SUPER) {
            return (code <= GLFW.GLFW_KEY_LEFT_SUPER ? "L" : "R") + label;
         }
         return label;
      }
      return Keyboard.getKeyName(code);
   }

   private static boolean isAlpha(BindKeyLayout.Key key) {
      return key.code == GLFW.GLFW_KEY_SPACE || key.label.length() == 1 && key.label.charAt(0) < 0x80;
   }

   private static FontRenderer text(float size) {
      return Fonts.interMedium.get(size);
   }

   private static FontRenderer strong(float size) {
      return Fonts.interSemiBold.get(size);
   }

   private static float capHeight(FontRenderer font) {
      return font.getSize() * 0.5F * 0.727F;
   }

   /** drawString y that puts the capitals' vertical middle on {@code middle} (Inter cap height 0.727 em). */
   private static float centerY(FontRenderer font, float middle) {
      return middle + capHeight(font) / 2.0F - font.baselineDrop();
   }

   private static void bold(FontRenderer font, String text, float x, float y, int color) {
      font.drawString(text, x, y, color);
   }

   /** Inside a pushed plane: text scaled down to fit {@code maxW} (to 65 %), then truncated. */
   private static void drawFit(FontRenderer font, String text, float x, float y, float maxW, int color) {
      float w = font.getStringWidth(text);
      float scale = w <= maxW ? 1.0F : Math.max(0.65F, maxW / w);
      String shown = fit(font, text, maxW / scale);
      var pose = RenderContext.graphics().pose();
      pose.pushMatrix();
      pose.translate(x, y + font.getHeight() * (1 - scale));
      pose.scale(scale, scale);
      bold(font, shown, 0, 0, color);
      pose.popMatrix();
   }

   private static String normalize(String text) {
      return text.replace(" ", "").toLowerCase(Locale.ROOT);
   }

   private static String fit(FontRenderer font, String text, float max) {
      if (font.getStringWidth(text) <= max) {
         return text;
      }
      for (int n = text.length() - 1; n > 0; n--) {
         String s = text.substring(0, n) + "…";
         if (font.getStringWidth(s) <= max) {
            return s;
         }
      }
      return text.substring(0, 1);
   }

   private static float[][] roundRect(float x0, float z0, float x1, float z1, float r, int segments) {
      float[][] centers = {{x0 + r, z0 + r}, {x1 - r, z0 + r}, {x1 - r, z1 - r}, {x0 + r, z1 - r}};
      float[] startDeg = {180, 270, 0, 90};
      float[][] points = new float[4 * (segments + 1)][];
      int n = 0;
      for (int c = 0; c < 4; c++) {
         for (int s = 0; s <= segments; s++) {
            double a = Math.toRadians(startDeg[c] + 90.0 * s / segments);
            points[n++] = new float[]{centers[c][0] + r * (float) Math.cos(a), centers[c][1] + r * (float) Math.sin(a)};
         }
      }
      return points;
   }

   private static boolean inQuad(float[] q, float x, float y) {
      if (q[0] == 0 && q[1] == 0 && q[2] == 0 && q[3] == 0) {
         return false;
      }
      boolean pos = false;
      boolean neg = false;
      for (int i = 0; i < 4; i++) {
         float ax = q[i * 2];
         float ay = q[i * 2 + 1];
         float bx = q[(i + 1) % 4 * 2];
         float by = q[(i + 1) % 4 * 2 + 1];
         float cross = (bx - ax) * (y - ay) - (by - ay) * (x - ax);
         if (cross > 0) {
            pos = true;
         } else if (cross < 0) {
            neg = true;
         }
      }
      return !(pos && neg);
   }

   private static int mix(int a, int b, float t) {
      t = clamp01(t);
      int aa = a >>> 24, ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
      int ba = b >>> 24, br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
      return Math.round(aa + (ba - aa) * t) << 24 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
   }

   /** Replaces the alpha; never fully transparent (the font renderer draws alpha 0 as opaque). */
   private static int alpha(int color, float alpha) {
      int a = Math.max(3, Math.min(255, Math.round(clamp01(alpha) * 255)));
      return a << 24 | color & 0xFFFFFF;
   }

   private static float clamp01(float v) {
      return v < 0 ? 0 : v > 1 ? 1 : v;
   }

   private static float easeOutCubic(float t) {
      float f = 1 - t;
      return 1 - f * f * f;
   }

   private static float easeOutBack(float t) {
      float c1 = 1.70158F;
      float c3 = c1 + 1;
      float f = t - 1;
      return 1 + c3 * f * f * f + c1 * f * f;
   }

   // ================================================================ test hooks

   public void testType(String text) {
      for (char c : text.toCharArray()) {
         this.dispatchTest(c, 0);
      }
   }

   public void testKey(int code) {
      this.dispatchTest('\0', code);
   }

   /** Pins the virtual mouse onto a key's top face (null = release). */
   public void testHover(Integer code) {
      BindKeyLayout.Key key = code == null ? null : this.keyFor(code);
      this.testMouse = key == null ? null : new int[]{Math.round((key.quad[0] + key.quad[4]) / 2), Math.round((key.quad[1] + key.quad[5]) / 2)};
   }

   public void testClick(int button) {
      if (this.testMouse != null) {
         try {
            this.mouseClicked(this.testMouse[0], this.testMouse[1], button);
         } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
         }
      }
   }

   public String testState() {
      return (this.listening ? "LISTEN" : "LIST") + " selected=" + (this.selected == null ? "-" : this.selected.getName()) + " query=" + this.query
         + " results=" + this.resultCount + " hovered=" + (this.hovered == null ? "-" : keyName(this.hovered.code));
   }

   private void dispatchTest(char c, int code) {
      try {
         this.keyTyped(c, code);
      } catch (IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }
}
