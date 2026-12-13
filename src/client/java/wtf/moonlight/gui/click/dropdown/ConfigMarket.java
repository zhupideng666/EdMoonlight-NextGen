package wtf.moonlight.gui.click.dropdown;

import com.google.gson.JsonObject;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import wtf.moonlight.config.CloudConfigStore;
import wtf.moonlight.config.CloudConfigStore.Entry;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.render.RenderUtil;
import static wtf.moonlight.gui.click.dropdown.modules.Widgets.inside;

/**
 * 配置页的 Market 视图。左边是市场列表（搜索 / 全部·我的 / 排序），右边是选中配置的详情卡片：
 * 和 My Configs 卡片同样的分类指纹、“应用后会开 / 关哪些模块”，以及 Try（可撤销）、Save to My Configs、Share。
 * 右上角 Publish 在详情区打开发布表单：选一份本地配置、起名、写一行简介。
 * 打开只发一个 rev 请求；配置体只在选中某一行时才下载（按哈希缓存）。网络回调一律 mc.execute 回主线程。
 */
final class ConfigMarket {
   private static final float HEAD_H = 30.0F;
   private static final float BANNER_H = 22.0F;
   private static final float ROW_H = 32.0F;
   private static final float AVATAR = 20.0F;
   private static final float PAD = 12.0F;
   private static final float BTN_H = 18.0F;
   private static final Color RED = new Color(255, 69, 58);
   private static final Color GREEN = new Color(52, 199, 89);
   private static final Color AMBER = new Color(255, 179, 64);
   private static final String[] SORTS = {"Newest", "Name", "Author", "Size"};
   private static final Object LOADING = new Object();
   private static final float FADE_MS = 140.0F;

   private final ConfigPage page;
   private float x;
   private float y;
   private float w;
   private float h;
  // 列表
   private String search = "";
   private int sort;
   private boolean mineOnly;
   private float scroll;
   private float scrollTarget;
   private String selectedId;
   private long selectedAt;
   private float[] listRect;
  /** 配置体：JsonObject / Throwable / LOADING。 */
   private final Map<String, Object> payloads = new HashMap<>();
  /** 下载失败的时间：失败结果不永久缓存，过 RETRY_MS 后再选中 / 显示时自动重试。 */
   private final Map<String, Long> failedAt = new HashMap<>();
   private static final long RETRY_MS = 5_000L;
  /** 已下载配置体的分类计数 {开启, 总数}，列表迷你柱和详情共用，避免每帧解析 JSON。 */
   private final Map<String, int[][]> countsCache = new HashMap<>();
   private final Map<String, ConfigPage.Print> printCache = new HashMap<>();
  // 发布表单
   private boolean publishing;
   private String pubLocal;
   private String pubName = "";
   private String pubDesc = "";
   private boolean pubBusy;
   private Entry pubResult;
   private String pubError;
  /** 0 无 / 1 搜索 / 2 发布名 / 3 简介。 */
   private int focus;
  // 提示
   private String toast = "";
   private Color toastColor = DropdownStyle.TEXT_DIM;
   private long toastUntil;
   private String confirmDelete;
   private long confirmUntil;
  /** 本帧可点的区域：{kind, arg, x, y, w, h}。 */
   private final List<Object[]> hits = new ArrayList<>();

   ConfigMarket(ConfigPage page) {
      this.page = page;
   }

   void refresh() {
      CloudConfigStore.get().refresh();
   }

   void layout(float screenW, float top, float bottom) {
  // 与 Modules 页三栏的外框一样大（同一套宽高上下限和竖直位置）
      float[] nav = new float[4];
      float[] list = new float[4];
      float[] pane = new float[4];
      wtf.moonlight.gui.click.dropdown.modules.ModulesPage.columns(screenW, top, bottom, nav, list, pane);
      this.x = nav[0];
      this.w = pane[0] + pane[2] - nav[0];
      this.y = nav[1];
      this.h = Math.max(170.0F, nav[3]);
   }

   boolean contains(int mx, int my) {
      return mx >= this.x && mx <= this.x + this.w && my >= this.y && my <= this.y + this.h;
   }

   boolean isTyping() {
      return this.focus != 0;
   }

   void blur() {
      this.focus = 0;
   }

   private void say(String text, Color color) {
      this.toast = text;
      this.toastColor = color;
      this.toastUntil = System.currentTimeMillis() + 4500L;
   }

   private static void main(Runnable r) {
      Minecraft.getInstance().execute(r);
   }

   private static boolean animations() {
      return DropdownStyle.setting().dropdownAnimations.get();
   }

  /** 从 My Configs 卡片进来：打开发布表单并选好这份本地配置。 */
   void openPublish(String local) {
      this.publishing = true;
      this.pubResult = null;
      this.pubError = null;
      this.pickLocal(local);
      this.selectedAt = System.currentTimeMillis();
      this.focus = 0;
   }

   private void pickLocal(String local) {
      this.pubLocal = local;
      this.pubName = local == null ? "" : CloudConfigStore.suggestName(local);
      this.pubError = null;
   }

  // ---------------------------------------------------------------- 数据

   private List<Entry> rows() {
      CloudConfigStore store = CloudConfigStore.get();
      String q = this.search.toLowerCase(Locale.ROOT);
      List<Entry> list = new ArrayList<>();
      for (Entry e : store.entries()) {
         if (this.mineOnly && !store.isMine(e)) {
            continue;
         }

         if (!q.isEmpty() && !e.name().toLowerCase(Locale.ROOT).contains(q) && !e.by().toLowerCase(Locale.ROOT).contains(q)) {
            continue;
         }

         list.add(e);
      }

      switch (this.sort) {
         case 1 -> list.sort(Comparator.comparing(e -> e.name().toLowerCase(Locale.ROOT)));
         case 2 -> list.sort(Comparator.comparing(e -> e.by().toLowerCase(Locale.ROOT)));
         case 3 -> list.sort(Comparator.comparingLong(Entry::size).reversed());
         default -> {
         }
      }

      return list;
   }

   private Entry selected(List<Entry> rows) {
      for (Entry e : rows) {
         if (e.id().equals(this.selectedId)) {
            return e;
         }
      }

  // 选中的被过滤掉 / 下架了：退到第一行
      if (!rows.isEmpty()) {
         this.select(rows.get(0));
         return rows.get(0);
      }

      return null;
   }

   private void select(Entry e) {
      if (e != null && !e.id().equals(this.selectedId)) {
         this.selectedId = e.id();
         this.selectedAt = System.currentTimeMillis();
         this.confirmDelete = null;
      }
   }

  /** 选中才下载配置体（第三级），下载后按哈希缓存。 */
   private Object payload(Entry e) {
      Object p = this.payloads.get(e.id());
      if (p instanceof Throwable && System.currentTimeMillis() - this.failedAt.getOrDefault(e.id(), 0L) >= RETRY_MS) {
         p = null;
      }

      if (p == null) {
         this.payloads.put(e.id(), LOADING);
         CloudConfigStore.get().fetchEntry(e.id()).whenComplete((json, err) -> main(() -> {
            if (err != null) {
               this.failedAt.put(e.id(), System.currentTimeMillis());
            } else {
               this.failedAt.remove(e.id());
            }

            this.payloads.put(e.id(), err != null ? err : json);
         }));
         return LOADING;
      }

      return p;
   }

   private ConfigPage.Print printFor(Entry e) {
      ConfigPage.Print cached = this.printCache.get(e.id());
      if (cached != null) {
         return cached;
      }

      if (!(this.payloads.get(e.id()) instanceof JsonObject payload) || !payload.has("modules") || !payload.get("modules").isJsonObject()) {
         return null;
      }

      ConfigPage.Print print = ConfigPage.printOf(payload.getAsJsonObject("modules"));
      this.printCache.put(e.id(), print);
      this.countsCache.put(e.id(), ConfigPage.counts(print));
      return print;
   }

   private int[][] countsFor(Entry e) {
      return this.printFor(e) == null ? null : this.countsCache.get(e.id());
   }

   private void forget(String id) {
      this.payloads.remove(id);
      this.printCache.remove(id);
      this.countsCache.remove(id);
   }

  // ---------------------------------------------------------------- 绘制

   private static Color withAlpha(Color c, int a) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
   }

  /** 名字首字的方块标记：普通是浅灰底，选中 / 试用中是主题色淡底，和 Active 胶囊一样。 */
   private static void avatar(String name, float ax, float ay, float s, boolean highlight) {
      Color a = DropdownStyle.accent();
      DropdownStyle.round(ax, ay, s, s, 5.0F, highlight ? withAlpha(a, 60) : DropdownStyle.white(14));
      if (name.isEmpty()) {
         return;
      }

      String letter = name.substring(0, Character.charCount(name.codePointAt(0))).toUpperCase(Locale.ROOT);
      DropdownFont f = s >= 26.0F ? DropdownStyle.header() : DropdownStyle.label();
      f.drawString(letter, ax + (s - f.getStringWidth(letter)) / 2.0F, DropdownStyle.textY(f, ay + s / 2.0F), (highlight ? a : DropdownStyle.TEXT_DIM).getRGB());
   }

  /** 每个分类一根小竖条，高度 = 开启比例。返回宽度。 */
   private static float miniBars(int[][] counts, float right, float baseY, float maxH) {
      float bw = 2.5F;
      float gap = 1.5F;
      int n = counts.length;
      float total = n * bw + (n - 1) * gap;
      float bx = right - total;
      for (int i = 0; i < n; i++) {
         float x = bx + i * (bw + gap);
         DropdownStyle.round(x, baseY - maxH, bw, maxH, 1.0F, DropdownStyle.white(22));
         float frac = counts[i][1] == 0 ? 0.0F : (float)counts[i][0] / counts[i][1];
         if (frac > 0.0F) {
            float bh = Math.max(1.5F, maxH * frac);
            DropdownStyle.round(x, baseY - bh, bw, bh, 1.0F, DropdownStyle.accent());
         }
      }

      return total;
   }

   void draw(DropdownGUI gui, int mx, int my, boolean interactive) {
      this.hits.clear();
      CloudConfigStore store = CloudConfigStore.get();
      DropdownStyle.round(this.x, this.y, this.w, this.h, DropdownStyle.RADIUS + 2.0F, DropdownStyle.panel());
      this.drawHeader(store, mx, my, interactive);
      float top = this.y + HEAD_H;
      Entry trial = CloudConfigStore.trial();
      if (trial != null) {
         this.drawTrialBanner(trial, top, mx, my, interactive);
         top += BANNER_H + 6.0F;
      }

      float bottom = this.y + this.h - PAD;
      float lw = Math.max(150.0F, Math.min(230.0F, this.w * 0.37F));
      float lx = this.x + PAD;
      List<Entry> rows = this.rows();
      this.drawList(gui, store, rows, lx, top, lw, bottom, mx, my, interactive);
      float dx = lx + lw + 10.0F;
      float dw = this.x + this.w - PAD - dx;
      DropdownStyle.round(dx, top, dw, bottom - top, 8.0F, DropdownStyle.white(8));
      float base = DropdownStyle.alpha();
      float fade = animations() ? Math.min(1.0F, (System.currentTimeMillis() - this.selectedAt) / FADE_MS) : 1.0F;
      DropdownStyle.setAlpha(base * (0.35F + 0.65F * fade));
      try {
         if (this.publishing) {
            this.drawPublish(store, dx, top, dw, bottom, mx, my, interactive);
         } else {
            this.drawDetail(store, this.selected(rows), rows.isEmpty(), dx, top, dw, bottom, mx, my, interactive);
         }
      } finally {
         DropdownStyle.setAlpha(base);
      }
   }

   private void drawHeader(CloudConfigStore store, int mx, int my, boolean interactive) {
      DropdownFont title = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      float cy = this.y + HEAD_H / 2.0F + 2.0F;
      title.drawString("Market", this.x + PAD, DropdownStyle.textY(title, cy), DropdownStyle.TEXT.getRGB());
      float tx = this.x + PAD + title.getStringWidth("Market") + 10.0F;
      String text;
      Color color;
      if (System.currentTimeMillis() < this.toastUntil) {
         text = this.toast;
         color = this.toastColor;
      } else {
         CloudConfigStore.Status status = store.status();
         Color dot = status == CloudConfigStore.Status.ONLINE ? GREEN : status == CloudConfigStore.Status.OFFLINE ? RED : AMBER;
         DropdownStyle.round(tx, cy - 2.5F, 5.0F, 5.0F, 2.5F, dot);
         tx += 9.0F;
         int n = store.entries().size();
         String net = switch (status) {
            case ONLINE -> n + (n == 1 ? " config" : " configs");
            case OFFLINE -> "Offline, showing cache";
            default -> "Syncing…";
         };
         String who = store.loggedIn() ? "signed in as " + store.account() : CloudConfigStore.loggingIn() ? "waiting for browser…" : "browsing as guest";
         text = net + "  ·  " + who;
         color = DropdownStyle.TEXT_DIM;
      }

      float right = this.x + this.w - PAD;
      DropdownFont f = DropdownStyle.small();
      float pubW = f.getStringWidth("Publish") + 18.0F;
      boolean pubHover = interactive && DropdownStyle.hovered(right - pubW, cy - 8.0F, pubW, 16.0F, mx, my);
      this.button(right - pubW, cy - 8.0F, pubW, 16.0F, "Publish", true, this.publishing || pubHover, "openPublish", null);
      right -= pubW + 5.0F;
      right -= this.chip(right, cy, "Refresh", "refresh", null, mx, my, interactive, false) + 4.0F;
      small.drawString(DropdownStyle.trim(small, text, right - tx - 8.0F), tx, DropdownStyle.textY(small, cy), color.getRGB());
   }

   private void drawTrialBanner(Entry trial, float top, int mx, int my, boolean interactive) {
      DropdownFont small = DropdownStyle.small();
      float bx = this.x + PAD;
      float bw = this.w - PAD * 2.0F;
      Color a = DropdownStyle.accent();
      DropdownStyle.round(bx, top, bw, BANNER_H, BANNER_H / 2.0F, new Color(a.getRed(), a.getGreen(), a.getBlue(), 46));
      float cy = top + BANNER_H / 2.0F;
      float right = bx + bw - 6.0F;
      right -= this.chip(right, cy, "Revert", "revert", null, mx, my, interactive, false) + 4.0F;
      right -= this.chip(right, cy, "Keep it", "keep", null, mx, my, interactive, false) + 4.0F;
      String text = "Trying " + trial.name() + " by " + trial.by() + "  ·  not saved, Revert brings your setup back";
      small.drawString(DropdownStyle.trim(small, text, right - bx - 14.0F), bx + 10.0F, DropdownStyle.textY(small, cy), DropdownStyle.TEXT.getRGB());
   }

   private void drawList(DropdownGUI gui, CloudConfigStore store, List<Entry> rows, float lx, float top, float lw, float bottom, int mx, int my, boolean interactive) {
  // 搜索 + 过滤
      this.field(lx, top, lw, 16.0F, this.search, "Search name or author", 1, true, mx, my, interactive);
      float cy = top + 16.0F + 12.0F;
      float cx = lx;
      if (store.loggedIn()) {
         cx += this.segment(cx, cy, "All", !this.mineOnly, "all", mx, my, interactive) + 3.0F;
         cx += this.segment(cx, cy, "Mine", this.mineOnly, "mine", mx, my, interactive) + 3.0F;
      }

      this.chip(lx + lw, cy, "Sort: " + SORTS[this.sort], "sort", null, mx, my, interactive, false);
      float listTop = cy + 10.0F;
      this.listRect = new float[]{lx, listTop, lw, bottom - listTop};
      float viewH = bottom - listTop;
      float maxScroll = Math.max(0.0F, rows.size() * ROW_H - viewH);
      this.scrollTarget = Math.max(0.0F, Math.min(maxScroll, this.scrollTarget));
      this.scroll = Math.abs(this.scroll - this.scrollTarget) < 0.05F ? this.scrollTarget : RenderUtil.animate(this.scroll, this.scrollTarget, 16.0F);
      DropdownFont label = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      if (rows.isEmpty()) {
         String msg = store.entries().isEmpty()
            ? store.status() == CloudConfigStore.Status.OFFLINE ? "Can't reach the market" : store.status() == CloudConfigStore.Status.ONLINE ? "Nothing here yet" : "Loading…"
            : "No matches";
         small.drawString(msg, lx + (lw - small.getStringWidth(msg)) / 2.0F, DropdownStyle.textY(small, listTop + 24.0F), DropdownStyle.TEXT_FAINT.getRGB());
         return;
      }

      gui.scissor(lx, listTop, lw, viewH);
      try {
         boolean inList = interactive && mx >= lx && mx <= lx + lw && my >= listTop && my <= bottom;
         for (int i = 0; i < rows.size(); i++) {
            float ry = listTop + i * ROW_H - this.scroll;
            if (ry + ROW_H < listTop || ry > bottom) {
               continue;
            }

            Entry e = rows.get(i);
            boolean sel = !this.publishing && e.id().equals(this.selectedId);
            boolean hover = inList && my >= ry && my < ry + ROW_H;
            if (sel) {
               DropdownStyle.drawSelection(lx, ry + 1.0F, lw, ROW_H - 2.0F, 1.0F);
            } else if (hover) {
               DropdownStyle.round(lx, ry + 1.0F, lw, ROW_H - 2.0F, 5.0F, DropdownStyle.white(10));
            }

            boolean mine = store.isMine(e);
            boolean trying = e.equals(CloudConfigStore.trial());
            boolean fresh = System.currentTimeMillis() / 1000L - e.time() < 86400L;
            float ax = lx + 8.0F;
            avatar(e.name(), ax, ry + (ROW_H - AVATAR) / 2.0F, AVATAR, sel || trying);
            float right = lx + lw - 8.0F;
            float nameRight = right;
            String tag = trying ? "Trying" : mine ? "Yours" : fresh ? "New" : null;
            if (tag != null) {
               float tw = small.getStringWidth(tag) + 10.0F;
               Color a = DropdownStyle.accent();
               Color bg = trying ? withAlpha(a, 60) : DropdownStyle.white(20);
               DropdownStyle.round(right - tw, ry + 5.0F, tw, 12.0F, 6.0F, bg);
               small.drawString(tag, right - tw + 5.0F, DropdownStyle.textY(small, ry + 11.0F), (trying ? a : DropdownStyle.TEXT_DIM).getRGB());
               nameRight -= tw + 6.0F;
            }

            float metaRight = right;
            int[][] counts = this.countsFor(e);
            if (counts != null) {
               metaRight -= miniBars(counts, right, ry + ROW_H - 7.0F, 8.0F) + 6.0F;
            }

            float tx = ax + AVATAR + 8.0F;
            label.drawString(DropdownStyle.trim(label, e.name(), nameRight - tx), tx, DropdownStyle.textY(label, ry + 11.0F), (sel ? DropdownStyle.TEXT : DropdownStyle.lerp(DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, 0.7F)).getRGB());
            String meta = e.by() + "  ·  " + ConfigPage.ago(e.time() * 1000L);
            small.drawString(DropdownStyle.trim(small, meta, metaRight - tx), tx, DropdownStyle.textY(small, ry + 22.0F), DropdownStyle.TEXT_FAINT.getRGB());
            this.hits.add(new Object[]{"row", e, lx, ry, lw, ROW_H});
         }
      } finally {
         RenderUtil.stopGlScissor();
      }
   }

   private void drawDetail(CloudConfigStore store, Entry e, boolean empty, float dx, float top, float dw, float bottom, int mx, int my, boolean interactive) {
      DropdownFont title = DropdownStyle.header();
      DropdownFont label = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      float px = dx + PAD;
      float pw = dw - PAD * 2.0F;
      if (e == null) {
         float cy = (top + bottom) / 2.0F;
         String a = empty && store.entries().isEmpty() ? "Be the first to share a config" : "Pick a config on the left";
         label.drawString(a, px + (pw - label.getStringWidth(a)) / 2.0F, DropdownStyle.textY(label, cy - 10.0F), DropdownStyle.TEXT_DIM.getRGB());
         if (empty && store.entries().isEmpty()) {
            float bw = small.getStringWidth("Publish one of mine") + 20.0F;
            this.button(px + (pw - bw) / 2.0F, cy + 2.0F, bw, BTN_H, "Publish one of mine", true, interactive && DropdownStyle.hovered(px + (pw - bw) / 2.0F, cy + 2.0F, bw, BTN_H, mx, my), "openPublish", null);
         }

         return;
      }

      boolean mine = store.isMine(e);
      float cy = top + PAD + 6.0F;
      float titleMax = pw;
      if (mine) {
         boolean confirming = e.name().equals(this.confirmDelete) && System.currentTimeMillis() < this.confirmUntil;
         titleMax -= this.chip(px + pw, cy, confirming ? "Click again to remove" : "Unpublish", "delete", e, mx, my, interactive, true) + 6.0F;
      }

      float av = 28.0F;
      avatar(e.name(), px, cy - 9.0F, av, e.equals(CloudConfigStore.trial()));
      float hx = px + av + 9.0F;
      title.drawString(DropdownStyle.trim(title, e.name(), titleMax - av - 9.0F), hx, DropdownStyle.textY(title, cy), DropdownStyle.TEXT.getRGB());
      String meta = "by " + e.by() + "  ·  " + ConfigPage.ago(e.time() * 1000L) + "  ·  code " + CloudConfigStore.shareCode(e);
      small.drawString(DropdownStyle.trim(small, meta, pw - av - 9.0F), hx, DropdownStyle.textY(small, cy + 13.0F), DropdownStyle.TEXT_FAINT.getRGB());
      float by = bottom - PAD - BTN_H;
      float yy = cy + 28.0F;
      Object p = this.payload(e);
      if (p == LOADING) {
         this.drawPlaceholder(px, yy, pw, by - 8.0F, "Loading preview…", DropdownStyle.TEXT_FAINT);
      } else if (p instanceof Throwable t) {
         this.drawPlaceholder(px, yy, pw, by - 8.0F, "Couldn't load: " + CloudConfigStore.describe(t) + " · retrying", RED);
      } else {
         JsonObject payload = (JsonObject)p;
         String desc = CloudConfigStore.descOf(payload);
         if (!desc.isEmpty()) {
            label.drawString(DropdownStyle.trim(label, desc, pw), px, DropdownStyle.textY(label, yy + 4.0F), DropdownStyle.TEXT_DIM.getRGB());
            yy += 14.0F;
         }

         ConfigPage.Print print = this.printFor(e);
         if (print == null) {
            this.drawPlaceholder(px, yy, pw, by - 8.0F, "This config has no module data", AMBER);
         } else {
            int[][] counts = this.countsFor(e);
            List<List<String>> diff = ConfigPage.diff(print);
  // 空间够才画统计卡片和组成条；指纹和差异自己会按剩余高度收缩
            if (by - 8.0F - yy >= 150.0F) {
               yy = this.drawStats(e, counts, diff, px, yy + 4.0F, pw) + 4.0F;
            }

            yy = this.drawFingerprint(counts, px, yy + 4.0F, pw, by - 8.0F);
            this.drawDiff(diff, px, yy + 4.0F, pw, by - 6.0F);
         }
      }

  // 按钮：Try（试用中变 Revert） / Save to My Configs / Share
      boolean trying = e.equals(CloudConfigStore.trial());
      boolean ready = p instanceof JsonObject;
      float shareW = small.getStringWidth("Share") + 18.0F;
      float saveW = small.getStringWidth("Save to My Configs") + 18.0F;
      float tryW = pw - shareW - saveW - 8.0F;
      if (tryW < 50.0F) {
         saveW = small.getStringWidth("Save") + 18.0F;
         tryW = pw - shareW - saveW - 8.0F;
      }

      String saveText = saveW > small.getStringWidth("Save") + 20.0F ? "Save to My Configs" : "Save";
      this.button(px, by, tryW, BTN_H, trying ? "Revert" : ready ? "Try it" : "…", !trying && ready,
         interactive && ready && DropdownStyle.hovered(px, by, tryW, BTN_H, mx, my), ready ? (trying ? "revert" : "try") : "none", e);
      this.button(px + tryW + 4.0F, by, saveW, BTN_H, saveText, false,
         interactive && ready && DropdownStyle.hovered(px + tryW + 4.0F, by, saveW, BTN_H, mx, my), ready ? "save" : "none", e);
      this.button(px + pw - shareW, by, shareW, BTN_H, "Share", false,
         interactive && DropdownStyle.hovered(px + pw - shareW, by, shareW, BTN_H, mx, my), "share", e);
   }

   private void drawPlaceholder(float px, float yy, float pw, float maxY, String text, Color color) {
      DropdownFont small = DropdownStyle.small();
  // 指纹的灰色占位条，下载完成前布局不跳
      int rows = Math.max(0, Math.min(ConfigPage.CATEGORIES.length, (int)((maxY - yy - 14.0F) / 11.0F)));
      for (int i = 0; i < rows; i++) {
         float ry = yy + 14.0F + i * 11.0F;
         DropdownStyle.round(px, ry + 3.0F, 34.0F, 4.0F, 2.0F, DropdownStyle.white(14));
         DropdownStyle.round(px + 50.0F, ry + 4.0F, pw - 80.0F, 3.0F, 1.5F, DropdownStyle.white(14));
      }

      small.drawString(DropdownStyle.trim(small, text, pw), px, DropdownStyle.textY(small, yy + 5.0F), color.getRGB());
   }

  /** 三张统计卡片：开启模块数 / 与当前的相似度 / 大小。返回底边。 */
   private float drawStats(Entry e, int[][] counts, List<List<String>> diff, float px, float yy, float pw) {
      DropdownFont small = DropdownStyle.small();
      DropdownFont big = DropdownStyle.module();
      float th = 32.0F;
      float gap = 5.0F;
      float tw = (pw - gap * 2.0F) / 3.0F;
      int on = ConfigPage.total(counts);
      int all = 0;
      for (int[] c : counts) {
         all += c[1];
      }

      int changes = diff.get(0).size() + diff.get(1).size();
      int match = all == 0 ? 100 : Math.round(100.0F * Math.max(0, all - changes) / all);
      String[] labels = {"ENABLED", "MATCH", "SIZE"};
      String[] values = {on + " / " + all, match + "%", size(e.size())};
      for (int i = 0; i < 3; i++) {
         float tx = px + i * (tw + gap);
         DropdownStyle.round(tx, yy, tw, th, 6.0F, DropdownStyle.white(8));
         small.drawString(labels[i], tx + 7.0F, DropdownStyle.textY(small, yy + 9.0F), DropdownStyle.TEXT_FAINT.getRGB());
         Color vc = DropdownStyle.TEXT;
         big.drawString(DropdownStyle.trim(big, values[i], tw - 14.0F), tx + 7.0F, DropdownStyle.textY(big, yy + 20.0F), vc.getRGB());
         float barY = yy + th - 5.0F;
         float barW = tw - 14.0F;
         float frac = i == 0 ? (all == 0 ? 0.0F : (float)on / all) : i == 1 ? match / 100.0F : -1.0F;
         if (frac >= 0.0F) {
            DropdownStyle.round(tx + 7.0F, barY - 0.5F, barW, 3.0F, 1.5F, DropdownStyle.white(22));
            if (frac > 0.0F) {
               DropdownStyle.round(tx + 7.0F, barY - 0.5F, Math.max(3.0F, barW * frac), 3.0F, 1.5F, DropdownStyle.accent());
            }
         }
      }

      return yy + th;
   }

  /** 分类指纹：色点 + 名称 + 细条 + 数字，白色刻度是你当前的开启数；行高随可用空间在 9–12 之间。返回底边。 */
   private float drawFingerprint(int[][] counts, float px, float yy, float pw, float maxY) {
      int n = ConfigPage.CATEGORIES.length;
      int[][] now = ConfigPage.counts(null);
  // 一列 8 行放得下（留出下面“应用后”两行）就用一列；否则两列各 4 行；再放不下就不画
      float rowH = Math.max(9.0F, Math.min(12.0F, (maxY - yy - 30.0F) / n));
      if (yy + rowH * n <= maxY) {
         for (int i = 0; i < n; i++) {
            this.fingerprintRow(counts, now, i, px, yy + i * rowH + rowH / 2.0F, pw);
         }

         return yy + rowH * n;
      }

      int half = (n + 1) / 2;
      rowH = Math.max(8.0F, Math.min(11.0F, (maxY - yy) / half));
      if (yy + rowH * half > maxY) {
         return yy;
      }

      float colW = (pw - 12.0F) / 2.0F;
      for (int i = 0; i < n; i++) {
         this.fingerprintRow(counts, now, i, px + (i < half ? 0.0F : colW + 12.0F), yy + (i % half) * rowH + rowH / 2.0F, colW);
      }

      return yy + rowH * half;
   }

   private void fingerprintRow(int[][] counts, int[][] now, int i, float px, float cy, float pw) {
      DropdownFont small = DropdownStyle.small();
      int on = counts[i][0];
      int total = Math.max(1, counts[i][1]);
      float nameW = Math.min(64.0F, pw * 0.38F);
      float barX = px + nameW;
      float barW = Math.max(10.0F, pw - nameW - 34.0F);
      small.drawString(DropdownStyle.trim(small, ConfigPage.CATEGORIES[i].getName(), nameW - 4.0F), px, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_DIM.getRGB());
      DropdownStyle.round(barX, cy - 1.5F, barW, 3.0F, 1.5F, DropdownStyle.white(22));
      float fill = barW * on / total;
      if (fill > 0.5F) {
         DropdownStyle.round(barX, cy - 1.5F, Math.max(3.0F, fill), 3.0F, 1.5F, DropdownStyle.accent());
      }

  // 当前状态的浅色刻度：和配置的条对比，一眼看出多开还是少开
      float tick = barX + barW * Math.min(now[i][0], total) / total;
      DropdownStyle.rect(Math.min(barX + barW - 1.0F, Math.max(barX, tick - 0.5F)), cy - 3.0F, 1.0F, 6.0F, DropdownStyle.white(120).getRGB());
      String c = on + "/" + counts[i][1];
      small.drawString(c, px + pw - small.getStringWidth(c), DropdownStyle.textY(small, cy), (on > 0 ? DropdownStyle.TEXT_DIM : DropdownStyle.TEXT_FAINT).getRGB());
   }

  /** 应用后会开 / 关的模块（与当前状态比），以绿 / 红胶囊排开，放不下的折成 +N。 */
   private void drawDiff(List<List<String>> d, float px, float yy, float pw, float maxY) {
      DropdownFont small = DropdownStyle.small();
      if (yy + 24.0F > maxY) {
         return;
      }

      small.drawString("IF APPLIED", px, DropdownStyle.textY(small, yy + 5.0F), DropdownStyle.TEXT_FAINT.getRGB());
      int onN = d.get(0).size();
      int offN = d.get(1).size();
      if (onN == 0 && offN == 0) {
         small.drawString("Same modules as what's on now", px, DropdownStyle.textY(small, yy + 16.0F), DropdownStyle.TEXT_DIM.getRGB());
         return;
      }

      String onText = "+" + onN + " on";
      String offText = "−" + offN + " off";
      float lgx = px + pw - small.getStringWidth(onText + "   " + offText);
      small.drawString(onText, lgx, DropdownStyle.textY(small, yy + 5.0F), GREEN.getRGB());
      small.drawString(offText, lgx + small.getStringWidth(onText + "   "), DropdownStyle.textY(small, yy + 5.0F), RED.getRGB());
      List<String> names = new ArrayList<>(d.get(0));
      names.addAll(d.get(1));
      float chipH = 12.0F;
      float lineH = chipH + 3.0F;
      float cx = px;
      float top = yy + 11.0F;
      for (int i = 0; i < names.size(); i++) {
         boolean turnOn = i < onN;
         String text = names.get(i);
         float signW = small.getStringWidth(turnOn ? "+" : "−") + 3.0F;
         float cw = Math.min(pw, small.getStringWidth(text) + signW + 10.0F);
         String more = "+" + (names.size() - i);
         float moreW = small.getStringWidth(more) + 10.0F;
         if (cx + cw > px + pw && cx > px) {
            if (top + lineH * 2.0F > maxY) {
               this.diffChip(null, null, more, cx, top, moreW, chipH);
               return;
            }

            cx = px;
            top += lineH;
         }

  // 最后一行：给 “+N” 留位置
         if (top + lineH * 2.0F > maxY && i < names.size() - 1 && cx + cw + 3.0F + moreW > px + pw) {
            this.diffChip(null, null, more, cx, top, moreW, chipH);
            return;
         }

         this.diffChip(turnOn ? "+" : "−", turnOn ? GREEN : RED, DropdownStyle.trim(small, text, cw - signW - 10.0F), cx, top, cw, chipH);
         cx += cw + 3.0F;
      }
   }

  /** 灰色小胶囊（与 Shared / Yours 同款），sign 不为空时在前面画绿 + / 红 −，和 My Configs 卡片的符号一致。 */
   private void diffChip(String sign, Color signColor, String text, float cx, float cy, float cw, float ch) {
      DropdownFont small = DropdownStyle.small();
      DropdownStyle.round(cx, cy, cw, ch, ch / 2.0F, DropdownStyle.white(sign == null ? 20 : 14));
      float tx = cx + 5.0F;
      float ty = DropdownStyle.textY(small, cy + ch / 2.0F);
      if (sign != null) {
         small.drawString(sign, tx, ty, signColor.getRGB());
         tx += small.getStringWidth(sign) + 3.0F;
      }

      small.drawString(text, tx, ty, (sign == null || signColor == GREEN ? DropdownStyle.TEXT_DIM : DropdownStyle.TEXT_FAINT).getRGB());
   }

  // ---------------------------------------------------------------- 发布表单

   private void drawPublish(CloudConfigStore store, float dx, float top, float dw, float bottom, int mx, int my, boolean interactive) {
      DropdownFont title = DropdownStyle.header();
      DropdownFont label = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      float px = dx + PAD;
      float pw = dw - PAD * 2.0F;
      float cy = top + PAD + 6.0F;
      title.drawString(this.pubResult != null ? "Published" : "Publish to Market", px, DropdownStyle.textY(title, cy), DropdownStyle.TEXT.getRGB());
      float by = bottom - PAD - BTN_H;
  // 发布不需要登录：没登录就以 Anonymous 发布，下架靠本机的发布密钥。
      if (!store.loggedIn()) {
         small.drawString("No account needed — it will show as " + CloudConfigStore.ANONYMOUS + ".", px, DropdownStyle.textY(small, cy + 13.0F), DropdownStyle.TEXT_FAINT.getRGB());
      }

      if (this.pubResult != null) {
         Entry r = this.pubResult;
         small.drawString("Everyone can find it in the Market now.", px, DropdownStyle.textY(small, cy + 13.0F), DropdownStyle.TEXT_FAINT.getRGB());
         float my2 = (top + bottom) / 2.0F - 14.0F;
         label.drawString(r.name() + "  ·  " + size(r.size()), px, DropdownStyle.textY(label, my2), DropdownStyle.TEXT.getRGB());
         small.drawString("Share code", px, DropdownStyle.textY(small, my2 + 16.0F), DropdownStyle.TEXT_FAINT.getRGB());
         DropdownFont code = DropdownStyle.module();
         code.drawString(CloudConfigStore.shareCode(r), px + small.getStringWidth("Share code") + 8.0F, DropdownStyle.textY(code, my2 + 16.0F), DropdownStyle.accent().getRGB());
         float cw = (pw - 8.0F) / 3.0F;
         this.button(px, by, cw, BTN_H, "Copy code", true, interactive && DropdownStyle.hovered(px, by, cw, BTN_H, mx, my), "share", r);
         this.button(px + cw + 4.0F, by, cw, BTN_H, "View it", false, interactive && DropdownStyle.hovered(px + cw + 4.0F, by, cw, BTN_H, mx, my), "viewResult", r);
         this.button(px + (cw + 4.0F) * 2.0F, by, cw, BTN_H, "Done", false, interactive && DropdownStyle.hovered(px + (cw + 4.0F) * 2.0F, by, cw, BTN_H, mx, my), "closePublish", null);
         return;
      }

      small.drawString(DropdownStyle.trim(small, "Shared as " + store.author() + ". Includes module settings and your HUD layout.", pw), px, DropdownStyle.textY(small, cy + 13.0F), DropdownStyle.TEXT_FAINT.getRGB());
      float yy = cy + 28.0F;
      List<String> locals = this.page.localConfigs();
      if (this.pubLocal == null && !locals.isEmpty()) {
         this.pickLocal(this.page.current());
      }

  // 高度不够时收紧：胶囊最多两行 → 一行 → 左右箭头切换；名字和简介从上下两行并成一行
      float avail = by - 6.0F - yy;
      int chipRows = this.chipRows(locals, pw);
      int allowed = avail >= 9.0F + 30.0F + 4.0F + 54.0F ? 2 : 1;
      boolean stacked = avail >= 9.0F + 15.0F * Math.min(chipRows, allowed) + 4.0F + 54.0F;
      small.drawString("FROM MY CONFIGS", px, DropdownStyle.textY(small, yy), DropdownStyle.TEXT_FAINT.getRGB());
      yy += 9.0F;
      if (chipRows <= allowed) {
         this.drawLocalChips(locals, px, yy, pw, mx, my, interactive);
         yy += 6.0F + chipRows * 15.0F + 2.0F;
      } else {
         this.drawLocalSelector(locals, px, yy, pw, mx, my, interactive);
         yy += 6.0F + 15.0F + 2.0F;
      }

      boolean valid = CloudConfigStore.validName(this.pubName);
      Entry existing = null;
      for (Entry e : store.entries()) {
         if (store.isMine(e) && e.name().equalsIgnoreCase(this.pubName)) {
            existing = e;
         }
      }

      String hint = this.pubName.isEmpty() ? "" : !valid ? "letters, digits, 汉字, _ and - only" : existing != null ? "replaces your " + existing.name() : "";
      float nameW = stacked ? pw : pw * 0.4F;
      small.drawString("NAME", px, DropdownStyle.textY(small, yy), DropdownStyle.TEXT_FAINT.getRGB());
      if (!hint.isEmpty()) {
         float hx = stacked ? px + pw - small.getStringWidth(hint) : px + small.getStringWidth("NAME") + 8.0F;
         small.drawString(DropdownStyle.trim(small, hint, stacked ? pw * 0.6F : nameW - 30.0F), hx, DropdownStyle.textY(small, yy), (valid ? DropdownStyle.TEXT_FAINT : RED).getRGB());
      }

      this.field(px, yy + 5.0F, nameW, 16.0F, this.pubName, "Name in the Market", 2, false, mx, my, interactive);
      float descX = stacked ? px : px + nameW + 6.0F;
      float descY = stacked ? yy + 27.0F : yy;
      small.drawString("DESCRIPTION  (optional)", descX, DropdownStyle.textY(small, descY), DropdownStyle.TEXT_FAINT.getRGB());
      this.field(descX, descY + 5.0F, px + pw - descX, 16.0F, this.pubDesc, "e.g. Legit for Hypixel, low CPS", 3, false, mx, my, interactive);
      yy = descY + 27.0F;
  // 预览：这份本地配置的指纹
      if (this.pubLocal != null) {
         this.drawFingerprint(ConfigPage.counts(this.page.print(this.pubLocal)), px, yy, pw, by - (this.pubError != null ? 18.0F : 8.0F));
      }

      if (this.pubError != null) {
         small.drawString(DropdownStyle.trim(small, this.pubError, pw), px, DropdownStyle.textY(small, by - 9.0F), RED.getRGB());
      }

      boolean can = valid && this.pubLocal != null && !this.pubBusy;
      float cancelW = small.getStringWidth("Cancel") + 22.0F;
      float pubW = pw - cancelW - 4.0F;
      String text = this.pubBusy ? "Publishing…" : existing != null ? "Update " + this.pubName : "Publish";
      this.button(px, by, pubW, BTN_H, text, can, interactive && can && DropdownStyle.hovered(px, by, pubW, BTN_H, mx, my), can ? "doPublish" : "none", null);
      this.button(px + pubW + 4.0F, by, cancelW, BTN_H, "Cancel", false, interactive && DropdownStyle.hovered(px + pubW + 4.0F, by, cancelW, BTN_H, mx, my), "closePublish", null);
   }

  /** 本地配置胶囊排成几行。 */
   private int chipRows(List<String> locals, float pw) {
      float chipX = 0.0F;
      int rows = locals.isEmpty() ? 0 : 1;
      for (String name : locals) {
         float cw = DropdownStyle.chipWidth(name) + 4.0F;
         if (chipX + cw > pw && chipX > 0.0F) {
            rows++;
            chipX = 0.0F;
         }

         chipX += cw + 4.0F;
      }

      return rows;
   }

   private void drawLocalChips(List<String> locals, float px, float yy, float pw, int mx, int my, boolean interactive) {
      DropdownFont small = DropdownStyle.small();
      float chipX = px;
      int line = 0;
      for (String name : locals) {
         float cw = DropdownStyle.chipWidth(name) + 4.0F;
         if (chipX + cw > px + pw && chipX > px) {
            line++;
            chipX = px;
         }

         float ccy = yy + 6.0F + line * 15.0F;
         boolean on = name.equals(this.pubLocal);
         boolean hover = interactive && DropdownStyle.hovered(chipX, ccy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H, mx, my);
         Color a = DropdownStyle.accent();
         DropdownStyle.round(chipX, ccy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H, DropdownStyle.CHIP_H / 2.0F,
            on ? new Color(a.getRed(), a.getGreen(), a.getBlue(), 90) : DropdownStyle.white(hover ? 26 : 14));
         small.drawString(name, chipX + (cw - small.getStringWidth(name)) / 2.0F, DropdownStyle.textY(small, ccy), (on || hover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
         this.hits.add(new Object[]{"local", name, chipX, ccy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H});
         chipX += cw + 4.0F;
      }
   }

  /** 放不下胶囊时：‹ 当前配置 (2/9) › */
   private void drawLocalSelector(List<String> locals, float px, float yy, float pw, int mx, int my, boolean interactive) {
      DropdownFont small = DropdownStyle.small();
      float ccy = yy + 6.0F;
      int idx = Math.max(0, locals.indexOf(this.pubLocal));
      float aw = DropdownStyle.CHIP_H + 6.0F;
      boolean lh = interactive && DropdownStyle.hovered(px, ccy - DropdownStyle.CHIP_H / 2.0F, aw, DropdownStyle.CHIP_H, mx, my);
      boolean rh = interactive && DropdownStyle.hovered(px + pw - aw, ccy - DropdownStyle.CHIP_H / 2.0F, aw, DropdownStyle.CHIP_H, mx, my);
      DropdownStyle.round(px, ccy - DropdownStyle.CHIP_H / 2.0F, pw, DropdownStyle.CHIP_H, DropdownStyle.CHIP_H / 2.0F, DropdownStyle.white(14));
      small.drawString("<", px + (aw - small.getStringWidth("<")) / 2.0F, DropdownStyle.textY(small, ccy), (lh ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
      small.drawString(">", px + pw - aw + (aw - small.getStringWidth(">")) / 2.0F, DropdownStyle.textY(small, ccy), (rh ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
      String text = (this.pubLocal == null ? "-" : this.pubLocal) + "   " + (idx + 1) + "/" + locals.size();
      small.drawString(DropdownStyle.trim(small, text, pw - aw * 2.0F), px + (pw - small.getStringWidth(text)) / 2.0F, DropdownStyle.textY(small, ccy), DropdownStyle.TEXT.getRGB());
      if (!locals.isEmpty()) {
         this.hits.add(new Object[]{"local", locals.get((idx - 1 + locals.size()) % locals.size()), px, ccy - DropdownStyle.CHIP_H / 2.0F, aw, DropdownStyle.CHIP_H});
         this.hits.add(new Object[]{"local", locals.get((idx + 1) % locals.size()), px + pw - aw, ccy - DropdownStyle.CHIP_H / 2.0F, aw, DropdownStyle.CHIP_H});
      }
   }

  // ---------------------------------------------------------------- 控件

  /** 圆角按钮：primary = 主题色实心；否则浅灰。登记命中区域。 */
   private void button(float bx, float byy, float bw, float bh, String text, boolean primary, boolean hover, String kind, Object arg) {
      DropdownFont f = DropdownStyle.small();
      Color accent = DropdownStyle.accent();
      Color bg = primary ? hover ? DropdownStyle.lerp(accent, Color.WHITE, 0.14F) : accent : DropdownStyle.white(hover ? 36 : 20);
      DropdownStyle.round(bx, byy, bw, bh, bh / 2.0F, bg);
      String shown = DropdownStyle.trim(f, text, bw - 10.0F);
      Color fg = primary ? DropdownStyle.onAccent() : hover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM;
      f.drawString(shown, bx + (bw - f.getStringWidth(shown)) / 2.0F, DropdownStyle.textY(f, byy + bh / 2.0F), fg.getRGB());
      this.hits.add(new Object[]{kind, arg, bx, byy, bw, bh});
   }

  /** 胶囊按钮（右对齐），返回宽度。 */
   private float chip(float right, float cy, String text, String kind, Object arg, int mx, int my, boolean interactive, boolean danger) {
      float cw = DropdownStyle.chipWidth(text);
      boolean hover = interactive && DropdownStyle.hovered(right - cw, cy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H, mx, my);
      DropdownStyle.drawChip(right, cy, text, false, danger, hover);
      this.hits.add(new Object[]{kind, arg, right - cw, cy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H});
      return cw;
   }

  /** 左对齐的分段胶囊（All / Mine），返回宽度。 */
   private float segment(float left, float cy, String text, boolean on, String kind, int mx, int my, boolean interactive) {
      DropdownFont f = DropdownStyle.small();
      float cw = f.getStringWidth(text) + 12.0F;
      boolean hover = interactive && DropdownStyle.hovered(left, cy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H, mx, my);
      DropdownStyle.round(left, cy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H, DropdownStyle.CHIP_H / 2.0F, DropdownStyle.white(on ? 34 : hover ? 20 : 10));
      f.drawString(text, left + 6.0F, DropdownStyle.textY(f, cy), (on ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM).getRGB());
      this.hits.add(new Object[]{kind, null, left, cy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H});
      return cw;
   }

   private void field(float fx, float fy, float fw, float fh, String value, String placeholder, int id, boolean magnifier, int mx, int my, boolean interactive) {
      boolean active = this.focus == id;
      boolean hover = interactive && DropdownStyle.hovered(fx, fy, fw, fh, mx, my);
      DropdownStyle.round(fx, fy, fw, fh, fh / 2.0F, DropdownStyle.white(active ? 26 : hover ? 20 : 14));
      DropdownFont small = DropdownStyle.small();
      float tx = fx + 8.0F;
      if (magnifier) {
         DropdownStyle.drawMagnifier(fx + 9.0F, fy + fh / 2.0F, 6.0F, active || !value.isEmpty() ? DropdownStyle.TEXT : DropdownStyle.TEXT_FAINT);
         tx = fx + 18.0F;
      }

      float cy = fy + fh / 2.0F;
      if (value.isEmpty() && !active) {
         small.drawString(DropdownStyle.trim(small, placeholder, fw - (tx - fx) - 6.0F), tx, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
      } else {
         String shown = value;
         while (!shown.isEmpty() && small.getStringWidth(shown) > fw - (tx - fx) - 8.0F) {
            shown = shown.substring(1);
         }

         small.drawString(shown, tx, DropdownStyle.textY(small, cy), DropdownStyle.TEXT.getRGB());
         float caret = tx + (shown.isEmpty() ? 0.0F : small.getStringWidth(shown));
         if (active) {
            wtf.moonlight.ingameime.TextInputs.report(this, caret, fy + 4.0F);
            if (System.currentTimeMillis() / 530L % 2L == 0L) {
               DropdownStyle.rect(caret + 0.5F, fy + 4.0F, 0.75F, fh - 8.0F, DropdownStyle.TEXT.getRGB());
            }
         }
      }

      this.hits.add(new Object[]{"field" + id, null, fx, fy, fw, fh});
   }

  // ---------------------------------------------------------------- 交互

   void mouseClicked(int mx, int my, int button) {
      if (button != 0) {
         return;
      }

      for (int i = this.hits.size() - 1; i >= 0; i--) {
         Object[] hit = this.hits.get(i);
         float hx = (Float)hit[2];
         float hy = (Float)hit[3];
         if (mx < hx || mx > hx + (Float)hit[4] || my < hy || my > hy + (Float)hit[5]) {
            continue;
         }

         String kind = (String)hit[0];
  // 列表行滚出可见区时不响应
         if (kind.equals("row") && !inside(this.listRect, mx, my)) {
            continue;
         }

         this.focus = 0;
         this.click(kind, hit[1]);
         return;
      }

      this.focus = 0;
   }

   private void click(String kind, Object arg) {
      CloudConfigStore store = CloudConfigStore.get();
      switch (kind) {
         case "field1" -> this.focus = 1;
         case "field2" -> this.focus = 2;
         case "field3" -> this.focus = 3;
         case "row" -> {
            this.publishing = false;
            this.select((Entry)arg);
         }
         case "refresh" -> {
            store.refresh(true);
            this.say("Checking for new configs…", DropdownStyle.TEXT_DIM);
         }
         case "all" -> this.mineOnly = false;
         case "mine" -> this.mineOnly = true;
         case "sort" -> this.sort = (this.sort + 1) % SORTS.length;
         case "openPublish" -> {
            if (!this.publishing) {
               this.openPublish(this.page.current());
            }
         }
         case "closePublish" -> {
            this.publishing = false;
            this.selectedAt = System.currentTimeMillis();
         }
         case "local" -> this.pickLocal((String)arg);
         case "login" -> {
            if (!CloudConfigStore.startLogin()) {
               this.say("IRC module unavailable", RED);
            }
         }
         case "doPublish" -> this.publish();
         case "viewResult" -> {
            this.publishing = false;
            this.mineOnly = false;
            this.search = "";
            this.select((Entry)arg);
         }
         case "try" -> this.tryOn((Entry)arg);
         case "revert" -> {
            if (CloudConfigStore.revertTrial()) {
               this.say("Reverted to your setup", GREEN);
            }
         }
         case "keep" -> this.keep();
         case "save" -> this.saveLocal((Entry)arg);
         case "share" -> this.share((Entry)arg);
         case "delete" -> this.unpublish((Entry)arg);
         default -> {
         }
      }
   }

   void scroll(int direction) {
      this.scrollTarget -= direction * ROW_H * 2.0F;
   }

   void keyTyped(char c, int keyCode) {
      if (this.focus == 0) {
         if (!this.publishing && (keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_DOWN)) {
            this.moveSelection(keyCode == Keyboard.KEY_DOWN ? 1 : -1);
            return;
         }

         if (!this.publishing && keyCode == Keyboard.KEY_RETURN) {
            Entry e = this.selected(this.rows());
            if (e != null && this.payload(e) instanceof JsonObject) {
               this.tryOn(e);
            }

            return;
         }

  // 列表里直接打字就开始搜索
         if (!this.publishing && net.minecraft.util.StringUtil.isAllowedChatCharacter(c) && c != ' ') {
            this.focus = 1;
         } else {
            return;
         }
      }

      String value = this.focus == 1 ? this.search : this.focus == 2 ? this.pubName : this.pubDesc;
      int max = this.focus == 3 ? CloudConfigStore.DESC_MAX : 32;
      if (keyCode == Keyboard.KEY_BACK) {
         if (!value.isEmpty()) {
            value = Minecraft.getInstance().hasControlDown() ? "" : value.substring(0, value.length() - 1);
         }
      } else if (keyCode == Keyboard.KEY_RETURN) {
         if (this.focus == 2) {
            this.focus = 3;
         } else if (this.focus == 3) {
            this.focus = 0;
            this.publish();
         } else {
            this.focus = 0;
         }

         return;
      } else if (keyCode == Keyboard.KEY_TAB && this.focus >= 2) {
         this.focus = this.focus == 2 ? 3 : 2;
         return;
      } else if (net.minecraft.util.StringUtil.isAllowedChatCharacter(c) && value.length() < max) {
  // 名字只收市场允许的字符，打不进去比提交时报错好
         if (this.focus != 2 || CloudConfigStore.validName(String.valueOf(c))) {
            value = value + c;
         }
      }

      switch (this.focus) {
         case 1 -> {
            this.search = value;
            this.scrollTarget = 0.0F;
         }
         case 2 -> {
            this.pubName = value;
            this.pubError = null;
         }
         default -> this.pubDesc = value;
      }
   }

   private void moveSelection(int delta) {
      List<Entry> rows = this.rows();
      if (rows.isEmpty()) {
         return;
      }

      int i = 0;
      for (int k = 0; k < rows.size(); k++) {
         if (rows.get(k).id().equals(this.selectedId)) {
            i = k;
         }
      }

      int next = Math.max(0, Math.min(rows.size() - 1, i + delta));
      this.select(rows.get(next));
      float ry = next * ROW_H;
      float viewH = this.listRect == null ? 0.0F : this.listRect[3];
      if (ry < this.scrollTarget) {
         this.scrollTarget = ry;
      } else if (ry + ROW_H > this.scrollTarget + viewH) {
         this.scrollTarget = ry + ROW_H - viewH;
      }
   }

  // ---------------------------------------------------------------- 操作

   private void publish() {
      CloudConfigStore store = CloudConfigStore.get();
      if (this.pubBusy || this.pubLocal == null || !CloudConfigStore.validName(this.pubName)) {
         return;
      }

      if (this.pubLocal.equalsIgnoreCase(this.page.current())) {
  // 正在用的配置：先存一下，发出去的与卡片上看到的一致
         wtf.moonlight.Client.INSTANCE.getConfigManager().saveModuleConfig(this.pubLocal);
      }

      byte[] bytes;
      try {
         bytes = CloudConfigStore.snapshotLocal(this.pubLocal, this.pubName, this.pubDesc);
      } catch (java.io.IOException e) {
         this.pubError = e.getMessage();
         return;
      }

      this.pubBusy = true;
      this.pubError = null;
      store.upload(this.pubName, bytes).whenComplete((entry, err) -> main(() -> {
         this.pubBusy = false;
         if (err != null) {
            this.pubError = "Couldn't publish: " + CloudConfigStore.describe(err);
         } else {
            this.pubResult = entry;
            this.pubDesc = "";
            this.forget(entry.id());
         }
      }));
   }

   private void tryOn(Entry e) {
      Object p = this.payloads.get(e.id());
      if (!(p instanceof JsonObject payload)) {
         return;
      }

      try {
         CloudConfigStore.startTrial(e, payload);
         this.say("Trying " + e.name() + ". Revert anytime, nothing is saved", GREEN);
      } catch (RuntimeException ex) {
         CloudConfigStore.revertTrial();
         this.say("This config doesn't fit your version, nothing changed", RED);
      }
   }

   private void keep() {
      Entry t = CloudConfigStore.trial();
      Object p = t == null ? null : this.payloads.get(t.id());
      if (!(p instanceof JsonObject payload)) {
         return;
      }

      try {
         String saved = CloudConfigStore.keepTrial(payload);
         this.page.refresh();
         this.say("Kept as " + saved + " in My Configs, now active", GREEN);
      } catch (java.io.IOException ex) {
         this.say("Couldn't keep it: " + ex.getMessage(), RED);
      }
   }

   private void saveLocal(Entry e) {
      Object p = this.payloads.get(e.id());
      if (!(p instanceof JsonObject payload)) {
         return;
      }

      try {
         String saved = CloudConfigStore.saveLocal(payload, e.name());
         this.page.refresh();
         this.say("Saved to My Configs as " + saved, GREEN);
      } catch (java.io.IOException ex) {
         this.say("Couldn't save: " + ex.getMessage(), RED);
      }
   }

   private void share(Entry e) {
      String text = ".config get " + CloudConfigStore.shareCode(e);
      Minecraft.getInstance().keyboardHandler.setClipboard(text);
      this.say("Copied \"" + text + "\", paste it to a friend", GREEN);
   }

   private void unpublish(Entry e) {
      long now = System.currentTimeMillis();
      if (!e.name().equals(this.confirmDelete) || now > this.confirmUntil) {
         this.confirmDelete = e.name();
         this.confirmUntil = now + 3000L;
         return;
      }

      this.confirmDelete = null;
      CloudConfigStore.get().delete(e.name()).whenComplete((ok, err) -> main(() -> {
         if (err != null) {
            this.say("Couldn't unpublish: " + CloudConfigStore.describe(err), RED);
         } else {
            this.say(ok ? "Removed " + e.name() + " from the Market" : e.name() + " was already gone", ok ? GREEN : DropdownStyle.TEXT_DIM);
         }
      }));
   }

   static String size(long bytes) {
      return bytes < 1024L ? bytes + " B" : String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
   }
}
