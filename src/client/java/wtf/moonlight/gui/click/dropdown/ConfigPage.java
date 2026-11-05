// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown;
import net.minecraft.client.Minecraft;

import net.minecraft.client.gui.screens.Screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.awt.Desktop;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.config.impl.ModuleConfig;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.visual.ClickGUI;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 配置页「Config Deck」：配置是一叠横向的卡片，滚轮 / 方向键翻动。
 * 每张卡片显示这份配置的“指纹”——各分类开了几个模块；聚焦的卡片额外显示加载它会让哪些模块开启 / 关闭（与当前状态对比），
 * 不用先加载再看。第一张是「New」：把当前状态存成新配置。
 */
public final class ConfigPage {
   private static final float CW = 176.0F;
   private static final float CH = 196.0F;
   private static final float SPACING = CW + 14.0F;
   private static final float PAD = 12.0F;
   private static final float FP_ROW = 11.0F;
   private static final Color RED = new Color(255, 69, 58);
   private static final Color GREEN = new Color(52, 199, 89);
   /** 不是模块配置的文件（HUD 位置、账号）。 */
   private static final List<String> RESERVED = Arrays.asList("elements", "account");
   private static final Categor[] CATEGORIES = new Categor[]{Categor.Combat, Categor.Movement, Categor.Player, Categor.Misc, Categor.Visual, Categor.Display};
   private List<String> configs = new ArrayList<>();
   private final Map<String, Print> prints = new HashMap<>();
   private long lastScan;
   private int focus;
   private float focusAnim;
   private boolean focusInit;
   private String input = "";
   private boolean typing;
   private String confirmDelete;
   private long confirmUntil;
   private final Map<String, Object[]> flashes = new HashMap<>();
   private String inputFlash;
   private long inputFlashUntil;
   private float areaX;
   private float areaY;
   private float areaW;
   private float areaH;
   private float cardY;
   /** 本帧各卡片的位置 {index, x, y}（命中用，按绘制顺序）。 */
   private final List<float[]> cardRects = new ArrayList<>();
   /** 聚焦卡片上的按钮 {load, save, delete} 各 {x, y, w, h}；New 卡片为 {input, create}。 */
   private float[][] buttons;

   /** 一份配置文件的内容摘要。 */
   private static final class Print {
      long modified;
      Map<String, Boolean> states = new HashMap<>();
      boolean ok;
   }

   // ---------------------------------------------------------------- 数据

   void refresh() {
      File[] files = Client.INSTANCE.getConfigDir().listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".json"));
      List<String> list = new ArrayList<>();
      if (files != null) {
         Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
         for (File file : files) {
            String name = file.getName().substring(0, file.getName().length() - 5);
            if (!RESERVED.contains(name.toLowerCase(Locale.ROOT))) {
               list.add(name);
            }
         }
      }

      String focused = this.configAt(this.focus);
      this.configs = list;
      this.lastScan = System.currentTimeMillis();
      // 第一次进来聚焦当前配置；之后保持聚焦在同一张卡片上（停在 New 卡片上时不跳走，
      // 之前每 2 秒的重新扫描会把 New 当成“没有聚焦”而跳回当前配置）
      String target = !this.focusInit ? this.current() : focused;
      if (target != null) {
         for (int i = 0; i < list.size(); i++) {
            if (list.get(i).equalsIgnoreCase(target)) {
               this.focus = i + 1;
            }
         }
      }

      this.focus = Math.max(0, Math.min(this.count() - 1, this.focus));
      if (!this.focusInit) {
         this.focusAnim = this.focus;
         this.focusInit = true;
      }
   }

   private File file(String name) {
      return new File(Client.INSTANCE.getConfigDir(), name + ".json");
   }

   /** 读取（按修改时间缓存）配置里每个模块的开关状态。 */
   private Print print(String name) {
      File f = this.file(name);
      long modified = f.lastModified();
      Print p = this.prints.get(name);
      if (p != null && p.modified == modified) {
         return p;
      }

      p = new Print();
      p.modified = modified;
      try (FileReader reader = new FileReader(f, java.nio.charset.StandardCharsets.UTF_8)) {
         JsonElement root = new JsonParser().parse(reader);
         if (root != null && root.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject().entrySet()) {
               if (e.getValue().isJsonObject()) {
                  JsonObject o = e.getValue().getAsJsonObject();
                  if (o.has("State")) {
                     p.states.put(e.getKey(), o.get("State").getAsBoolean());
                  }
               }
            }

            p.ok = true;
         }
      } catch (Exception var9) {
         p.ok = false;
      }

      this.prints.put(name, p);
      return p;
   }

   private static boolean ignored(Module m) {
      // ClickGUI 自己打开时总是“开着”，比较时忽略
      return m instanceof ClickGUI;
   }

   /** 各分类 {开启数, 总数}；print 为 null 时是当前状态。 */
   private static int[][] counts(Print print) {
      int[][] out = new int[CATEGORIES.length][2];
      for (int i = 0; i < CATEGORIES.length; i++) {
         for (Module m : Client.INSTANCE.getModuleManager().getModulesByCategory(CATEGORIES[i])) {
            if (ignored(m)) {
               continue;
            }

            out[i][1]++;
            boolean on = print == null ? m.isEnabled() : print.states.getOrDefault(m.getName(), false);
            if (on) {
               out[i][0]++;
            }
         }
      }

      return out;
   }

   private static int total(int[][] counts) {
      int n = 0;
      for (int[] c : counts) {
         n += c[0];
      }

      return n;
   }

   /** 加载这份配置时会 {开启的, 关闭的} 模块。 */
   private static List<List<String>> diff(Print print) {
      List<String> on = new ArrayList<>();
      List<String> off = new ArrayList<>();
      for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
         if (ignored(m) || !print.states.containsKey(m.getName())) {
            continue;
         }

         boolean target = print.states.get(m.getName());
         if (target && !m.isEnabled()) {
            on.add(m.getName());
         } else if (!target && m.isEnabled()) {
            off.add(m.getName());
         }
      }

      return Arrays.asList(on, off);
   }

   private String current() {
      String c = Client.INSTANCE.getConfigManager().getCurrentConfig();
      return c == null ? "default" : c;
   }

   String currentLabel() {
      return this.current();
   }

   private static String ago(long time) {
      long s = Math.max(0L, (System.currentTimeMillis() - time) / 1000L);
      if (s < 60L) {
         return "just now";
      } else if (s < 3600L) {
         return s / 60L + "m ago";
      } else if (s < 86400L) {
         return s / 3600L + "h ago";
      } else {
         return s / 86400L + "d ago";
      }
   }

   private void flash(String name, String text, Color color) {
      this.flashes.put(name, new Object[]{text, color, System.currentTimeMillis() + 1500L});
   }

   // ---------------------------------------------------------------- 布局

   void layout(float screenW, float top, float bottom) {
      this.areaX = 0.0F;
      this.areaW = screenW;
      this.areaY = top;
      this.areaH = Math.max(CH + 40.0F, bottom - top);
      // 卡片在可用区域里偏上居中，下方留给页码点和提示
      this.cardY = top + Math.max(6.0F, (bottom - top - CH - 34.0F) * 0.35F);
   }

   boolean contains(int mx, int my) {
      return my >= this.areaY && my <= this.areaY + this.areaH && mx >= this.areaX && mx <= this.areaX + this.areaW;
   }

   /** 卡片总数：第 0 张是 New，之后是各配置。 */
   private int count() {
      return this.configs.size() + 1;
   }

   /** 第 index 张卡片对应的配置名；New 卡片返回 null。 */
   private String configAt(int index) {
      return index >= 1 && index <= this.configs.size() ? this.configs.get(index - 1) : null;
   }

   private float cardX(int index) {
      return this.areaW / 2.0F - CW / 2.0F + (index - this.focusAnim) * SPACING;
   }

   // ---------------------------------------------------------------- 绘制

   void draw(DropdownGUI gui, int mx, int my, float bottomLimit, boolean interactive) {
      if (System.currentTimeMillis() - this.lastScan > 2000L) {
         this.refresh();
      }

      this.focus = Math.max(0, Math.min(this.count() - 1, this.focus));
      this.focusAnim = Math.abs(this.focusAnim - this.focus) < 0.002F ? this.focus : RenderUtil.animate(this.focusAnim, this.focus, 13.0F);
      this.cardRects.clear();
      this.buttons = null;
      // 远的先画，聚焦的最后画（在最上层）
      List<Integer> order = new ArrayList<>();
      for (int i = 0; i < this.count(); i++) {
         float x = this.cardX(i);
         if (x + CW > -20.0F && x < this.areaW + 20.0F) {
            order.add(i);
         }
      }

      order.sort((a, b) -> Float.compare(Math.abs(b - this.focusAnim), Math.abs(a - this.focusAnim)));
      float base = DropdownStyle.alpha();
      for (int i : order) {
         float d = Math.abs(i - this.focusAnim);
         // 两侧的卡片：变暗、略微下沉（不缩放，文字保持清晰）
         float a = d <= 1.0F ? 1.0F - 0.5F * d : Math.max(0.0F, 0.5F - (d - 1.0F) * 0.3F);
         if (a <= 0.02F) {
            continue;
         }

         float x = this.cardX(i);
         float y = this.cardY + Math.min(d, 2.0F) * 7.0F;
         boolean focused = i == this.focus && d < 0.5F;
         DropdownStyle.setAlpha(base * a);
         if (i > 0) {
            this.drawConfigCard(this.configs.get(i - 1), x, y, focused, mx, my, interactive);
         } else {
            this.drawNewCard(x, y, focused, mx, my, interactive);
         }

         this.cardRects.add(new float[]{i, x, y});
      }

      DropdownStyle.setAlpha(base);
      this.drawFooter(mx, my, interactive);
   }

   private void drawConfigCard(String name, float x, float y, boolean focused, int mx, int my, boolean interactive) {
      boolean active = name.equalsIgnoreCase(this.current());
      Color bg = DropdownStyle.panel();
      DropdownStyle.round(x, y, CW, CH, 10.0F, focused ? DropdownStyle.lerp(bg, DropdownStyle.white(bg.getAlpha()), 0.04F) : bg);
      DropdownFont title = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      float cy = y + PAD + 6.0F;
      float maxName = CW - PAD * 2.0F - (active ? 40.0F : 0.0F);
      String shown = DropdownStyle.trim(title, name, maxName);
      title.drawString(shown, x + PAD, DropdownStyle.textY(title, cy), (active ? DropdownStyle.accent() : DropdownStyle.TEXT).getRGB());
      if (active) {
         // “正在使用”的小胶囊
         float pw = small.getStringWidth("Active") + 10.0F;
         float px = x + CW - PAD - pw;
         DropdownStyle.round(px, cy - 6.0F, pw, 12.0F, 6.0F, new Color(DropdownStyle.accent().getRed(), DropdownStyle.accent().getGreen(), DropdownStyle.accent().getBlue(), 60));
         small.drawString("Active", px + 5.0F, DropdownStyle.textY(small, cy), DropdownStyle.accent().getRGB());
      }

      Print print = this.print(name);
      int[][] counts = counts(print);
      Object[] flash = this.flashes.get(name);
      if (flash != null && System.currentTimeMillis() < (Long)flash[2]) {
         small.drawString((String)flash[0], x + PAD, DropdownStyle.textY(small, cy + 13.0F), ((Color)flash[1]).getRGB());
      } else {
         String meta = print.ok ? "Edited " + ago(print.modified) + "  ·  " + total(counts) + " on" : "Unreadable file";
         small.drawString(meta, x + PAD, DropdownStyle.textY(small, cy + 13.0F), (print.ok ? DropdownStyle.TEXT_FAINT : RED).getRGB());
      }

      float fy = y + 44.0F;
      this.drawFingerprint(x, fy, counts, null);
      float dy = fy + CATEGORIES.length * FP_ROW + 8.0F;
      if (focused && print.ok) {
         this.drawDiff(x, dy, print);
      }

      if (focused) {
         this.drawButtons(name, x, y + CH - PAD - 16.0F, mx, my, interactive);
      }
   }

   /** 各分类一行：名称 + 细条（开启比例）+ 数字。compare 不为空时用浅色画出当前状态作对比。 */
   private void drawFingerprint(float x, float y, int[][] counts, int[][] compare) {
      DropdownFont small = DropdownStyle.small();
      float barX = x + PAD + 46.0F;
      float barW = CW - PAD * 2.0F - 46.0F - 26.0F;
      Color accent = DropdownStyle.accent();
      for (int i = 0; i < CATEGORIES.length; i++) {
         float ry = y + i * FP_ROW;
         float cy = ry + FP_ROW / 2.0F;
         small.drawString(CATEGORIES[i].getName(), x + PAD, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_DIM.getRGB());
         DropdownStyle.round(barX, cy - 1.5F, barW, 3.0F, 1.5F, DropdownStyle.white(22));
         int on = counts[i][0];
         int all = Math.max(1, counts[i][1]);
         float fill = barW * on / all;
         if (fill > 0.5F) {
            DropdownStyle.round(barX, cy - 1.5F, Math.max(3.0F, fill), 3.0F, 1.5F, accent);
         }

         String n = on + "/" + counts[i][1];
         small.drawString(n, x + CW - PAD - small.getStringWidth(n), DropdownStyle.textY(small, cy), (on > 0 ? DropdownStyle.TEXT_DIM : DropdownStyle.TEXT_FAINT).getRGB());
      }
   }

   /** 加载后会变化的模块：绿色 = 会开启，红色 = 会关闭。 */
   private void drawDiff(float x, float y, Print print) {
      DropdownFont small = DropdownStyle.small();
      List<List<String>> d = diff(print);
      small.drawString("IF LOADED", x + PAD, DropdownStyle.textY(small, y + 5.0F), DropdownStyle.TEXT_FAINT.getRGB());
      float maxW = CW - PAD * 2.0F - 10.0F;
      if (d.get(0).isEmpty() && d.get(1).isEmpty()) {
         small.drawString("Same as what's on now", x + PAD, DropdownStyle.textY(small, y + 17.0F), DropdownStyle.TEXT_DIM.getRGB());
         return;
      }

      float ly = y + 17.0F;
      if (!d.get(0).isEmpty()) {
         small.drawString("+", x + PAD, DropdownStyle.textY(small, ly), GREEN.getRGB());
         small.drawString(join(small, d.get(0), maxW), x + PAD + 9.0F, DropdownStyle.textY(small, ly), DropdownStyle.TEXT.getRGB());
         ly += 11.0F;
      }

      if (!d.get(1).isEmpty()) {
         small.drawString("−", x + PAD, DropdownStyle.textY(small, ly), RED.getRGB());
         small.drawString(join(small, d.get(1), maxW), x + PAD + 9.0F, DropdownStyle.textY(small, ly), DropdownStyle.TEXT_DIM.getRGB());
      }
   }

   /** 名称用逗号连起来，放不下的折成 “+N”。 */
   private static String join(DropdownFont f, List<String> names, float maxW) {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < names.size(); i++) {
         String next = (sb.length() == 0 ? "" : ", ") + names.get(i);
         String rest = " +" + (names.size() - i - 1);
         boolean last = i == names.size() - 1;
         if (f.getStringWidth(sb + next + (last ? "" : rest)) > maxW) {
            return sb.length() == 0 ? DropdownStyle.trim(f, names.get(0), maxW - f.getStringWidth(rest)) + rest : sb + " +" + (names.size() - i);
         }

         sb.append(next);
      }

      return sb.toString();
   }

   private void drawButtons(String name, float x, float y, int mx, int my, boolean interactive) {
      DropdownFont f = DropdownStyle.small();
      float h = 16.0F;
      boolean confirming = name.equals(this.confirmDelete) && System.currentTimeMillis() < this.confirmUntil;
      float delW = confirming ? f.getStringWidth("Delete?") + 14.0F : 16.0F;
      float delX = x + CW - PAD - delW;
      float saveW = f.getStringWidth("Save") + 16.0F;
      float saveX = delX - 4.0F - saveW;
      float loadX = x + PAD;
      float loadW = saveX - 4.0F - loadX;
      this.buttons = new float[][]{{loadX, y, loadW, h}, {saveX, y, saveW, h}, {delX, y, delW, h}};
      boolean loadHover = interactive && inside(this.buttons[0], mx, my);
      boolean saveHover = interactive && inside(this.buttons[1], mx, my);
      boolean delHover = interactive && inside(this.buttons[2], mx, my);
      Color accent = DropdownStyle.accent();
      DropdownStyle.round(loadX, y, loadW, h, h / 2.0F, loadHover ? DropdownStyle.lerp(accent, Color.WHITE, 0.12F) : accent);
      String load = name.equalsIgnoreCase(this.current()) ? "Reload" : "Load";
      f.drawString(load, loadX + (loadW - f.getStringWidth(load)) / 2.0F, DropdownStyle.textY(f, y + h / 2.0F), DropdownStyle.onAccent().getRGB());
      DropdownStyle.round(saveX, y, saveW, h, h / 2.0F, DropdownStyle.white(saveHover ? 36 : 22));
      f.drawString("Save", saveX + 8.0F, DropdownStyle.textY(f, y + h / 2.0F), (saveHover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
      if (confirming) {
         DropdownStyle.round(delX, y, delW, h, h / 2.0F, delHover ? DropdownStyle.lerp(RED, Color.WHITE, 0.12F) : RED);
         f.drawString("Delete?", delX + 7.0F, DropdownStyle.textY(f, y + h / 2.0F), Color.WHITE.getRGB());
      } else {
         DropdownStyle.round(delX, y, delW, h, h / 2.0F, delHover ? new Color(255, 69, 58, 90) : DropdownStyle.white(22));
         drawCross(delX + delW / 2.0F, y + h / 2.0F, delHover ? Color.WHITE : DropdownStyle.TEXT_DIM);
      }
   }

   /** 第一张：把当前状态存成新配置；指纹显示的就是当前状态。 */
   private void drawNewCard(float x, float y, boolean focused, int mx, int my, boolean interactive) {
      Color bg = DropdownStyle.panel();
      DropdownStyle.round(x, y, CW, CH, 10.0F, focused ? DropdownStyle.lerp(bg, DropdownStyle.white(bg.getAlpha()), 0.04F) : bg);
      DropdownFont title = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      float cy = y + PAD + 6.0F;
      title.drawString("New config", x + PAD, DropdownStyle.textY(title, cy), DropdownStyle.TEXT.getRGB());
      boolean flashing = this.inputFlash != null && System.currentTimeMillis() < this.inputFlashUntil;
      small.drawString(flashing ? this.inputFlash : "Saves what's on right now", x + PAD, DropdownStyle.textY(small, cy + 13.0F), (flashing ? RED : DropdownStyle.TEXT_FAINT).getRGB());
      int[][] counts = counts(null);
      this.drawFingerprint(x, y + 44.0F, counts, null);
      float ty = y + 44.0F + CATEGORIES.length * FP_ROW + 8.0F;
      small.drawString(total(counts) + " modules on", x + PAD, DropdownStyle.textY(small, ty + 5.0F), DropdownStyle.TEXT_FAINT.getRGB());
      if (!focused) {
         return;
      }

      // 名称输入 + Create
      DropdownFont f = DropdownStyle.small();
      float h = 16.0F;
      float by = y + CH - PAD - h;
      float createW = f.getStringWidth("Create") + 16.0F;
      float createX = x + CW - PAD - createW;
      float inX = x + PAD;
      float inW = createX - 4.0F - inX;
      this.buttons = new float[][]{{inX, by, inW, h}, {createX, by, createW, h}};
      boolean inHover = interactive && inside(this.buttons[0], mx, my);
      DropdownStyle.round(inX, by, inW, h, h / 2.0F, DropdownStyle.white(this.typing ? 30 : inHover ? 22 : 14));
      DropdownFont label = DropdownStyle.label();
      float tY = DropdownStyle.textY(label, by + h / 2.0F);
      if (this.input.isEmpty() && !this.typing) {
         label.drawString("Name", inX + 8.0F, tY, DropdownStyle.TEXT_FAINT.getRGB());
      } else {
         String shown = this.input;
         while (!shown.isEmpty() && label.getStringWidth(shown) > inW - 16.0F) {
            shown = shown.substring(1);
         }

         label.drawString(shown, inX + 8.0F, tY, DropdownStyle.TEXT.getRGB());
         if (this.typing) {
            wtf.moonlight.ingameime.TextInputs.report(this, inX + 8.0F + label.getStringWidth(shown), by + 4.0F);
         }

         if (this.typing && System.currentTimeMillis() / 530L % 2L == 0L) {
            DropdownStyle.rect(inX + 8.0F + label.getStringWidth(shown) + 0.5F, by + 4.0F, 0.75F, h - 8.0F, DropdownStyle.TEXT.getRGB());
         }
      }

      boolean enabled = !this.input.trim().isEmpty();
      boolean createHover = interactive && inside(this.buttons[1], mx, my);
      Color cbg = enabled ? DropdownStyle.accent() : DropdownStyle.white(createHover ? 26 : 16);
      if (enabled && createHover) {
         cbg = DropdownStyle.lerp(cbg, Color.WHITE, 0.12F);
      }

      DropdownStyle.round(createX, by, createW, h, h / 2.0F, cbg);
      f.drawString("Create", createX + 8.0F, DropdownStyle.textY(f, by + h / 2.0F), (enabled ? DropdownStyle.onAccent() : DropdownStyle.TEXT_DIM).getRGB());
   }

   /** 页码点 + 提示 + 打开文件夹。 */
   private void drawFooter(int mx, int my, boolean interactive) {
      float y = this.cardY + CH + 14.0F + 14.0F;
      int n = this.count();
      float dotGap = 5.0F;
      float total = 0.0F;
      for (int i = 0; i < n; i++) {
         total += (i == this.focus ? 12.0F : 4.0F) + (i < n - 1 ? dotGap : 0.0F);
      }

      float x = this.areaW / 2.0F - total / 2.0F;
      for (int i = 0; i < n; i++) {
         float w = i == this.focus ? 12.0F : 4.0F;
         DropdownStyle.round(x, y, w, 4.0F, 2.0F, i == this.focus ? DropdownStyle.TEXT : DropdownStyle.white(60));
         x += w + dotGap;
      }

      DropdownFont small = DropdownStyle.small();
      String hint = "Scroll or ← → to browse  ·  Enter to load  ·  ";
      String folder = "Open folder";
      float hw = small.getStringWidth(hint) + small.getStringWidth(folder);
      float hx = this.areaW / 2.0F - hw / 2.0F;
      float hy = y + 14.0F;
      small.drawString(hint, hx, DropdownStyle.textY(small, hy), DropdownStyle.TEXT_FAINT.getRGB());
      float fx = hx + small.getStringWidth(hint);
      boolean fh = interactive && mx >= fx && mx <= fx + small.getStringWidth(folder) && my >= hy - 6.0F && my <= hy + 6.0F;
      small.drawString(folder, fx, DropdownStyle.textY(small, hy), (fh ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
      this.folderRect = new float[]{fx, hy - 6.0F, small.getStringWidth(folder), 12.0F};
   }

   private float[] folderRect;

   private static boolean inside(float[] r, int mx, int my) {
      return r != null && mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
   }

   private static void drawCross(float cx, float cy, Color c) {
      float s = 2.4F;
      float t = 0.9F;
      wtf.moonlight.util.render.legacy.GlStateManager.pushMatrix();
      wtf.moonlight.util.render.legacy.GlStateManager.translate(cx, cy, 0.0F);
      wtf.moonlight.util.render.legacy.GlStateManager.rotate(45.0F, 0.0F, 0.0F, 1.0F);
      DropdownStyle.round(-s, -t / 2.0F, s * 2.0F, t, t / 2.0F, c);
      DropdownStyle.round(-t / 2.0F, -s, t, s * 2.0F, t / 2.0F, c);
      wtf.moonlight.util.render.legacy.GlStateManager.popMatrix();
   }

   // ---------------------------------------------------------------- 交互

   void mouseClicked(float bottomLimit, int mx, int my, int button) {
      if (button != 0) {
         return;
      }

      if (inside(this.folderRect, mx, my)) {
         this.openFolder();
         return;
      }

      // 聚焦卡片上的按钮优先
      if (this.buttons != null && Math.abs(this.focusAnim - this.focus) < 0.5F) {
         if (this.configAt(this.focus) != null) {
            String name = this.configAt(this.focus);
            if (inside(this.buttons[0], mx, my)) {
               this.load(name);
               return;
            }

            if (inside(this.buttons[1], mx, my)) {
               this.save(name);
               return;
            }

            if (inside(this.buttons[2], mx, my)) {
               this.requestDelete(name);
               return;
            }
         } else {
            if (inside(this.buttons[0], mx, my)) {
               this.typing = true;
               return;
            }

            if (inside(this.buttons[1], mx, my)) {
               this.create();
               return;
            }
         }
      }

      this.typing = false;
      // 点两侧的卡片 = 翻到它（最后画的在最上层，倒序命中）
      for (int i = this.cardRects.size() - 1; i >= 0; i--) {
         float[] r = this.cardRects.get(i);
         if (mx >= r[1] && mx <= r[1] + CW && my >= r[2] && my <= r[2] + CH) {
            int index = (int)r[0];
            if (index != this.focus) {
               this.focus = index;
               this.confirmDelete = null;
            } else if (index == 0) {
               this.typing = true;
            }

            return;
         }
      }
   }

   void scroll(int direction) {
      this.move(-direction);
   }

   private void move(int delta) {
      int next = Math.max(0, Math.min(this.count() - 1, this.focus + delta));
      if (next != this.focus) {
         this.focus = next;
         this.confirmDelete = null;
         this.typing = false;
      }
   }

   boolean isTyping() {
      return this.typing;
   }

   void blur() {
      this.typing = false;
   }

   /** 返回是否消费了按键。 */
   boolean keyTyped(char c, int keyCode) {
      if (this.typing) {
         if (keyCode == Keyboard.KEY_BACK) {
            if (!this.input.isEmpty()) {
               this.input = Minecraft.getInstance().hasControlDown() ? "" : this.input.substring(0, this.input.length() - 1);
            }
         } else if (keyCode == Keyboard.KEY_RETURN) {
            this.create();
         } else if ((Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == '.') && (c < 128 || Character.isIdeographic(c)) && this.input.length() < 24) {
            this.input = this.input + c;
         }

         return true;
      }

      if (keyCode == Keyboard.KEY_LEFT) {
         this.move(-1);
         return true;
      }

      if (keyCode == Keyboard.KEY_RIGHT) {
         this.move(1);
         return true;
      }

      if (keyCode == Keyboard.KEY_RETURN) {
         if (this.configAt(this.focus) != null) {
            this.load(this.configAt(this.focus));
         } else {
            this.typing = true;
         }

         return true;
      }

      if (keyCode == Keyboard.KEY_DELETE && this.configAt(this.focus) != null) {
         this.requestDelete(this.configAt(this.focus));
         return true;
      }

      // 在 New 卡片上直接打字就开始输入名称
      if (this.focus == 0 && Character.isLetterOrDigit(c) && c < 128) {
         this.typing = true;
         this.input = this.input + c;
         return true;
      }

      return false;
   }

   // ---------------------------------------------------------------- 操作

   private void create() {
      String name = this.input.trim();
      if (name.isEmpty()) {
         return;
      }

      if (RESERVED.contains(name.toLowerCase(Locale.ROOT))) {
         this.flashInput("\"" + name + "\" is reserved");
         return;
      }

      for (String existing : this.configs) {
         if (existing.equalsIgnoreCase(name)) {
            this.flashInput("Already exists");
            return;
         }
      }

      if (Client.INSTANCE.getConfigManager().saveConfig(new ModuleConfig(name))) {
         Client.INSTANCE.getConfigManager().setCurrentConfig(name);
         this.input = "";
         this.typing = false;
         this.refresh();
         // 新建的文件最新，紧挨在 New 后面；翻过去
         for (int i = 0; i < this.configs.size(); i++) {
            if (this.configs.get(i).equalsIgnoreCase(name)) {
               this.focus = i + 1;
            }
         }

         this.flash(name, "Created", GREEN);
      } else {
         this.flashInput("Failed to create");
      }
   }

   private void flashInput(String text) {
      this.inputFlash = text;
      this.inputFlashUntil = System.currentTimeMillis() + 1600L;
   }

   private void save(String name) {
      boolean ok = Client.INSTANCE.getConfigManager().saveConfig(new ModuleConfig(name));
      this.prints.remove(name);
      this.flash(name, ok ? "Saved" : "Failed to save", ok ? GREEN : RED);
   }

   private void load(String name) {
      boolean ok = Client.INSTANCE.getConfigManager().loadConfig(new ModuleConfig(name));
      if (ok) {
         Client.INSTANCE.getConfigManager().setCurrentConfig(name);
      }

      this.flash(name, ok ? "Loaded" : "Failed to load", ok ? GREEN : RED);
   }

   /** 删除不可撤销：第一次只把按钮变成红色的 Delete?，2.5 秒内再点一次才删。 */
   private void requestDelete(String name) {
      long now = System.currentTimeMillis();
      if (name.equals(this.confirmDelete) && now < this.confirmUntil) {
         this.delete(name);
      } else {
         this.confirmDelete = name;
         this.confirmUntil = now + 2500L;
      }
   }

   private void delete(String name) {
      this.confirmDelete = null;
      File file = this.file(name);
      if (file.exists() && file.delete()) {
         if (name.equalsIgnoreCase(this.current())) {
            Client.INSTANCE.getConfigManager().setCurrentConfig("default");
         }

         this.prints.remove(name);
         int keep = this.focus;
         this.refresh();
         this.focus = Math.max(0, Math.min(this.count() - 1, keep));
      } else {
         this.flash(name, "Failed to delete", RED);
      }
   }

   private void openFolder() {
      File dir = Client.INSTANCE.getConfigDir();
      // EdMoonlight 1.21: AWT 是 headless，没有 Desktop；平台打开器本身就在后台启动资源管理器
      net.minecraft.util.Util.getPlatform().openFile(dir);
   }
}
