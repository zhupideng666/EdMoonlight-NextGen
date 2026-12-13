package wtf.moonlight.gui.main;

import wtf.moonlight.util.render.MoonDraw;
import java.awt.Color;
import java.io.IOException;
import java.time.Instant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import wtf.moonlight.Client;
import wtf.moonlight.auth.AccountInfo;
import wtf.moonlight.auth.AccountProfile;
import wtf.moonlight.auth.AuthService;
import wtf.moonlight.auth.ui.AccountScreen;
import wtf.moonlight.auth.ui.AccountVisuals;
import wtf.moonlight.gui.SplashScreen;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.main.alt.GuiAccountManager;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import static wtf.moonlight.util.MathUtil.clamp01;
import static wtf.moonlight.util.render.animations.Ease.easeOutCubic;
import static wtf.moonlight.util.render.ColorUtil.withAlpha;
import static wtf.moonlight.util.render.ColorUtil.mixRgb;

/**
 * 主菜单（2026-11-29 版）：月亮在右侧，左边一列从上到下是网站账号和菜单项。
 *
 * <p>每个菜单项是"编号 + 标题"，标题下面一行实时信息（世界数、服务器数、当前小号、订阅……）。悬停时从这一项向月亮
 * 拉出一道很淡的光线，月亮把亮面转向这一项（方位 = 月心指向菜单项的角度）。点下后子界面保持这个光照。
 * 账号在列的顶部：头像 + 订阅环 + 名字 + 订阅摘要，悬停时下面多出一行点数 / 设备，点一下打开账号页。
 * 全部无边框、无底色，和子界面同一套文字和点（MenuStyle）。
 *
 * <p>启动衔接、回程转场照旧：月亮由 MenuSky 按 {@link MenuSky#setMainPose} 的机位画，菜单在月亮到位后依次淡入。
 * 菜单项、文字颜色和主题色来自 {@link MenuLayout}（轨道相关的参数不再使用）。
 */
public class MainMenu extends LegacyScreen {
  /** 静止光照：光从左下来，月牙（与 logo 同向）；启动画面和下载界面也用 */
   public static final float REST_DIR = 147.0F;
   public static final float REST_PHASE = 120.0F;
   private static final float HOVER_PHASE = 48.0F;
   private static final float EXIT_PHASE = 152.0F;
  /** 回程：月亮飞到这个进度后菜单开始淡入 */
   private static final float RETURN_GATE = 0.55F;
   private static final long RETURN_SWEEP_NS = 650_000_000L;

   private MenuLayout layout = MenuLayout.get();
   private java.util.List<MenuLayout.Item> items = this.layout.visibleItems();
   private String[] labels = labels(this.items);
   private boolean[] locked = new boolean[this.labels.length];
   private boolean lastSignedIn = !AuthService.get().isSignedIn();

   private float[] hover = new float[this.labels.length];
   private float[] reveal = new float[this.labels.length];
   private float[] itemX = new float[this.labels.length];
   private float[] itemY = new float[this.labels.length];
   private float[] itemW = new float[this.labels.length];
   private float itemH;
   private int hovered = -1;
   private int keySelected = -1;
   private int lastMouseX = Integer.MIN_VALUE;
   private int lastMouseY = Integer.MIN_VALUE;

   private float lightDir = REST_DIR;
   private float lightPhase = REST_PHASE;
   private long lastFrame;
   private long returnSweepStart = -1L;

   private float moonX;
   private float moonY;
   private float moonRadius;
   private boolean moonClickable;
   private final MenuEasterEggs easterEggs = new MenuEasterEggs();

  /** 顶部账号块：范围（点击用）、悬停、订阅环生长 */
   private float accX;
   private float accY;
   private float accW;
   private float accH;
   private float accHover;
   private float ringGrow;

   private String lockHint;
   private long lockHintAt;

   @Override
   public void initGui() {
      this.reloadLayout();
      this.lastFrame = 0L;
      this.moonClickable = false;
      this.easterEggs.reset();
      MenuPrewarm.begin();
      if (AuthService.get().isSignedIn()) {
         AuthService.get().account().ensureFresh();
      }
   }

   private static String[] labels(java.util.List<MenuLayout.Item> items) {
      String[] out = new String[items.size()];
      for (int i = 0; i < out.length; i++) {
         out[i] = items.get(i).label();
      }
      return out;
   }

  /** 布局文件或登录状态变了：重取菜单项，受限项置灰，未登录时"账号"项显示为"登录"。 */
   private void reloadLayout() {
      MenuLayout next = MenuLayout.get();
      boolean auth = AuthService.get().isSignedIn();
      if (next == this.layout && auth == this.lastSignedIn) {
         return;
      }
      this.layout = next;
      this.lastSignedIn = auth;
      this.items = next.visibleItems();
      String[] l = labels(this.items);
      int n = l.length;
      for (int i = 0; i < n; i++) {
         if (this.items.get(i).action() == MenuLayout.Action.ACCOUNT && !auth) {
            l[i] = "登录";
         }
      }
      if (n != this.labels.length) {
         this.hover = new float[n];
         this.reveal = new float[n];
         this.itemX = new float[n];
         this.itemY = new float[n];
         this.itemW = new float[n];
         this.keySelected = -1;
      }
      this.labels = l;
      this.locked = new boolean[n];
      for (int i = 0; i < n; i++) {
         this.locked[i] = this.items.get(i).action().online() && !auth;
      }
   }

   @Override
   public void updateScreen() {
      this.reloadLayout();
      if (!this.mc.isWindowActive()) {
         this.easterEggs.resetInput();
      }
   }

   @Override
   public boolean keyReleased(KeyEvent event) {
      this.easterEggs.keyReleased(event.key());
      return super.keyReleased(event);
   }

  // ───────────── 绘制 ─────────────

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      MenuSky.syncView();
      if (MenuSky.joining()) {
         this.moonClickable = false;
         JoinView.draw(this.width, this.height);
         return;
      }
      long now = System.nanoTime();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1.0E9F);
      this.lastFrame = now;
      MenuPrewarm.tick();
      if (mouseX != this.lastMouseX || mouseY != this.lastMouseY) {
         this.lastMouseX = mouseX;
         this.lastMouseY = mouseY;
         this.keySelected = -1;
      }
      this.reloadLayout();
      int n = this.labels.length;
  // 与子界面同一套缩放（MenuStyle.scale），再乘 layout.json 的 scale
      float s = MenuStyle.scale() * this.layout.scale;

  // 月亮：右侧，大半个画面高；窄屏时往右推，可以出画
      float x0 = MenuStyle.columnX(this.width);
      float colW = 210.0F * s;
      float radius = Math.max(50.0F, Math.min(200.0F, this.height * 0.25F));
      float cx = Math.max(this.width * 0.66F, x0 + colW + radius * 0.75F);
      float cy = this.height * 0.5F;

  // 左列：账号块 + 菜单项，整体垂直居中。行距与子界面同一个数（两行条目），
  // 放不下时按可用高度收缩（同 OrbitList 的处理）。
      float spacing = MenuStyle.fitSpacing(MenuStyle.spacingTwo(), n + 1, this.height - 96.0F * s);
      float accBlock = 30.0F * s;
      float total = accBlock + 22.0F * s + spacing * n;
      float top = cy - total / 2.0F;
      float firstY = top + accBlock + 22.0F * s + spacing * 0.5F;
      this.itemH = spacing;

  // 展开：启动衔接按 intro，回程等月亮基本到位后再来一次
      float sweep = clamp01((SplashScreen.intro() - 0.3F) / 0.7F);
      float back0 = MenuSky.returnProgress();
      if (back0 < 0.5F) {
         this.returnSweepStart = 0L;
      }
      if (this.returnSweepStart == 0L && back0 >= RETURN_GATE) {
         this.returnSweepStart = now;
      }
      if (this.returnSweepStart >= 0L) {
         float back = this.returnSweepStart == 0L ? 0.0F : clamp01((now - this.returnSweepStart) / (float)RETURN_SWEEP_NS);
         sweep = Math.min(sweep, back);
      }
      float accReveal = easeOutCubic(clamp01(sweep * 1.8F));

      float titleSize = MenuStyle.rowSize();
      int mouseHover = -1;
      for (int i = 0; i < n; i++) {
         this.reveal[i] = easeOutCubic(clamp01(sweep * 1.8F - 0.12F * (i + 1)));
         this.itemX[i] = x0;
         this.itemY[i] = firstY + spacing * i;
         this.itemW[i] = MenuStyle.INDEX_W * s + Math.max(MenuStyle.textWidth(this.labels[i], titleSize, true), 90.0F * s);
         if (this.reveal[i] > 0.6F && mouseX >= x0 - 12.0F && mouseX <= x0 + this.itemW[i] + 12.0F && mouseY >= this.itemY[i] - spacing / 2.0F && mouseY < this.itemY[i] + spacing / 2.0F) {
            mouseHover = i;
         }
      }
      this.hovered = this.keySelected >= 0 ? this.keySelected : mouseHover;

  // 光转向悬停项：方位 = 月心指向这一项标题的角度
      float targetDir = this.hovered >= 0 ? this.angle(this.hovered, cx, cy) : REST_DIR;
      float targetPhase = this.hovered >= 0 ? this.phaseOf(this.hovered) : REST_PHASE;
      float k = dt == 0.0F ? 1.0F : 1.0F - (float)Math.exp(-7.0F * dt);
      this.lightDir += (targetDir - this.lightDir) * k;
      this.lightPhase += (targetPhase - this.lightPhase) * k;
      float hk = dt == 0.0F ? 1.0F : 1.0F - (float)Math.exp(-14.0F * dt);
      for (int i = 0; i < n; i++) {
         this.hover[i] += ((i == this.hovered ? 1.0F : 0.0F) - this.hover[i]) * hk;
      }

      MenuSky.setMainPose(this.width, this.height, cx, cy, radius, this.lightDir, this.lightPhase);
      MenuSky.drawScene(this.width, this.height);
      this.moonX = cx;
      this.moonY = cy;
      this.moonRadius = radius;
      this.moonClickable = sweep >= 0.99F && MenuSky.arrival() >= 0.99F;

      Color accent = this.accent();
      for (int i = 0; i < n; i++) {
         this.drawItem(i, s, cx, cy, radius, accent);
      }
      this.drawAccount(x0, top + accBlock / 2.0F, s, mouseX, mouseY, dt, accReveal, accent);

      drawFooter(this.width, this.height, true);
      this.drawChristmasGreeting(accReveal);
      this.drawLockHint(now);
      this.easterEggs.draw(cx, cy, radius, this.width, this.height, now);
      super.drawScreen(mouseX, mouseY, partialTicks);
   }

  /**
  * 一个菜单项：编号（主题色）+ 标题，标题下一行实时信息。悬停时标题右移、编号前出现一小段主题色短线，
  * 并从标题末尾向月亮边缘拉出一道渐隐的光线。
  */
   private void drawItem(int i, float s, float cx, float cy, float radius, Color accent) {
      float show = this.reveal[i];
      if (show <= 0.01F) {
         return;
      }
      float h = this.hover[i];
      float x = this.itemX[i] - 10.0F * s * (1.0F - show);
      float y = this.itemY[i] - 4.0F * s;
  // 与 OrbitList 同一个编号列宽、同一组字号（标题 / 说明）
      float titleSize = MenuStyle.rowSize();
      float infoSize = MenuStyle.metaSize();
      float idxSize = MenuStyle.indexSize();
      boolean lock = this.locked[i];
      Color base = new Color(lock ? this.layout.disabledText : this.layout.text, true);
      float baseA = base.getAlpha() / 255.0F;

  // 编号；悬停时前面长出一段短线
      if (h > 0.01F) {
         Draw2D.rect(x - 14.0F * s * h, y - 0.5F, 9.0F * s * h, 1.0F, AccountVisuals.argb(accent, 0.9F * h * show));
      }
      String idx = String.format("%02d", i + 1);
      Color idxColor = mixRgb(new Color(this.layout.dot, true), accent, lock ? 0.0F : 0.35F + 0.65F * h);
      drawColored(idx, x, y, idxSize, true, idxColor, (0.55F + 0.45F * h) * show);

      float tx = x + MenuStyle.INDEX_W * s + 4.0F * s * h;
      float a = (0.72F + 0.28F * h) * show * baseA;
      drawColored(this.labels[i], tx, y, titleSize, true, base, a);
      String info = this.itemInfo(i);
      if (info != null && !info.isEmpty()) {
         MenuStyle.text(info, tx, y + (MenuStyle.ROW_META_DY - MenuStyle.ROW_TITLE_DY) * s, infoSize, false, (0.34F + 0.3F * h) * show);
      }

  // 光线：标题末尾 → 月亮边缘（朝这一项的那一点）
      if (h > 0.02F && !lock) {
         float lx = tx + MenuStyle.textWidth(this.labels[i], titleSize, true) + 12.0F * s;
         double ang = Math.atan2(y - cy, lx - cx);
         float ex = cx + (float)Math.cos(ang) * (radius + 6.0F);
         float ey = cy + (float)Math.sin(ang) * (radius + 6.0F);
         if (ex > lx + 20.0F) {
            float grow = easeOutCubic(h);
            float mx = lx + (ex - lx) * grow;
            float my = y + (ey - y) * grow;
            Draw2D.line(lx, y, mx, my, 1.0F, AccountVisuals.argb(accent, 0.0F), AccountVisuals.argb(accent, 0.28F * h * show));
         }
      }
   }

  // ───────────── 顶部账号块 ─────────────

  /**
  * 列顶部的网站账号：头像 + 订阅环，右边名字 / 订阅摘要；悬停时下面淡出一行点数和设备。
  * 订阅环按剩余比例顺时针画（绿 / 琥珀 3 天内 / 红过期 / 灰未订阅）。点一下打开账号页，未登录时打开登录。
  * layout.json 的 footer.showAccount=false 时不画。
  */
   private void drawAccount(float x, float cy, float s, int mouseX, int mouseY, float dt, float show, Color accent) {
      this.accW = 0.0F;
      if (show <= 0.01F || !this.layout.showAccount) {
         return;
      }
      AuthService auth = AuthService.get();
      AccountInfo.Snapshot snap = auth.isSignedIn() ? auth.account().snapshot() : null;
      AccountProfile p = snap != null ? snap.profile() : null;
      Instant now = Instant.now();
      String name;
      String detail;
      Color dot;
      if (auth.isSignedIn()) {
         name = p != null && !p.username().isEmpty() ? p.username() : auth.username();
         if (p != null) {
            detail = p.subscription().summary(now);
            dot = AccountScreen.statusColor(p.subscription(), now);
         } else {
            boolean err = snap.status() == AccountInfo.Status.ERROR;
            detail = err ? "账号信息不可用" : "读取中…";
            dot = err ? new Color(150, 150, 160) : accent;
         }
      } else {
         name = auth.isGuest() ? "受限模式" : "未登录";
         detail = "点击登录网站账号";
         dot = new Color(150, 150, 160);
      }
      String extra = p == null ? null : "点数 " + (p.points() >= 0L ? p.points() : "—") + "   ·   设备" + (p.hwidBound() ? "已绑定" : "未绑定");

      float r = 10.0F * s;
  // 名字用条目标题字号的一半弱，摘要用条目说明字号：与下面那一列同一套层级
      float nameSize = MenuStyle.rowSize() * 0.82F;
      float detailSize = MenuStyle.metaSize();
      float tx = x + r * 2.0F + 9.0F * s;
      float w = r * 2.0F + 9.0F * s + Math.max(MenuStyle.textWidth(name, nameSize, true), MenuStyle.textWidth(detail, detailSize, false));
      if (extra != null) {
         w = Math.max(w, tx - x + MenuStyle.textWidth(extra, detailSize, false));
      }
      boolean over = !MenuSky.joining() && mouseX >= x - 8.0F && mouseX <= x + w + 8.0F && mouseY >= cy - r - 6.0F && mouseY <= cy + r + 6.0F + (extra != null ? 12.0F * s * this.accHover : 0.0F);
      this.accHover += ((over ? 1.0F : 0.0F) - this.accHover) * (dt == 0.0F ? 1.0F : 1.0F - (float)Math.exp(-12.0F * dt));
      this.ringGrow = p == null ? 0.0F : Math.min(1.0F, this.ringGrow + dt * 1.3F);
      float h = this.accHover;
      this.accX = x - 8.0F;
      this.accY = cy - r - 6.0F;
      this.accW = w + 16.0F;
      this.accH = r * 2.0F + 12.0F + (extra != null ? 12.0F * s * h : 0.0F);

      float acx = x + r;
      AccountVisuals.ring(p != null ? p.subscription() : null, acx, cy, r, 1.5F, (0.7F + 0.3F * h) * show, easeOutCubic(this.ringGrow));
      AccountVisuals.avatar(p != null ? p.avatar() : "", auth.isSignedIn() ? name : "?", acx, cy, r, (0.85F + 0.15F * h) * show);
      if (p == null) {
         MenuStyle.dot(acx + r * 0.72F, cy + r * 0.72F, 2.2F, dot, show);
      }
  // 与下面那一列条目同一组透明度（标题 0.72 + 0.28h、说明 0.30 + 0.15h）
      MenuStyle.text(name, tx + 3.0F * s * h, cy - 5.0F * s, nameSize, true, (0.72F + 0.28F * h) * show);
      MenuStyle.text(detail, tx + 3.0F * s * h, cy + 7.0F * s, detailSize, false, (0.30F + 0.15F * h) * show);
      if (extra != null && h > 0.01F) {
         MenuStyle.text(extra, tx + 3.0F * s * h, cy + 7.0F * s + 13.0F * s * easeOutCubic(h), detailSize, false, 0.45F * h * show);
      }
   }

   private boolean overAccount(int mouseX, int mouseY) {
      return this.accW > 0.0F && mouseX >= this.accX && mouseX <= this.accX + this.accW && mouseY >= this.accY && mouseY <= this.accY + this.accH;
   }

  /** 菜单项标题下的一行；没有可说的返回 null */
   private String itemInfo(int i) {
      if (this.locked[i]) {
         return "登录后使用";
      }
      AuthService auth = AuthService.get();
      return switch (this.items.get(i).action()) {
         case SINGLEPLAYER -> {
            int c = MenuPrewarm.worldCount();
            yield c < 0 ? "本地世界" : c == 0 ? "还没有世界" : c + " 个世界";
         }
         case MULTIPLAYER -> {
            int c = MenuPrewarm.serverCount();
            yield c < 0 ? "服务器" : c == 0 ? "还没有服务器" : c + " 个服务器";
         }
         case ALT_MANAGER -> "当前 " + Minecraft.getInstance().getUser().getName();
         case ACCOUNT -> {
  // 订阅摘要已经在顶部的账号块里；这里只说这一项做什么，避免同一句话画两遍
            yield auth.isSignedIn() ? "管理网站账号" : "登录网站账号";
         }
         case SETTINGS -> "画面 · 声音 · 按键";
         case ONLINE_CONFIG -> "浏览在线配置";
         case IRC -> {
            wtf.moonlight.module.impl.misc.IRC irc = wtf.moonlight.module.impl.misc.IRC.get();
            yield irc != null && irc.isEnabled() ? "已开启" : "点击开启";
         }
         case EXIT -> "关闭游戏";
      };
   }

   private float angle(int i, float cx, float cy) {
      return (float)Math.toDegrees(Math.atan2(this.itemY[i] - cy, this.itemX[i] - cx));
   }

   private float phaseOf(int i) {
      return this.items.get(i).action() == MenuLayout.Action.EXIT ? EXIT_PHASE : HOVER_PHASE;
   }

   private Color accent() {
      int c = this.layout.accent;
      return c == -1 ? new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(0) | 0xFF000000, true) : new Color(c, true);
   }

  /** 圣诞期间顶部居中的一行问候（日期由 {@link MenuChristmas} 判断），随账号块一起淡入。 */
   private void drawChristmasGreeting(float show) {
      String text = MenuChristmas.greeting();
      if (text == null || show <= 0.01F) {
         return;
      }
      float size = MenuStyle.metaSize() * 1.15F;
      FontRenderer font = Fonts.interMedium.get(size);
  // 与页脚到底边同样的距离，放在顶部
      float y = Math.max(14.0F, this.height - MenuStyle.footerCy(this.height));
  // 字体里没有 ✦ / ❄，图标用贴图画
      float icon = size * 1.1F;
      float gap = 6.0F;
      float w = icon + gap + font.getStringWidth(text);
      float x = (this.width - w) / 2.0F;
      MenuChristmas.drawSnowflake(x, y - icon / 2.0F, icon, 0.9F * show);
      drawColored(text, x + icon + gap, y, size, true, Color.WHITE, 0.7F * show);
   }

   private void drawLockHint(long now) {
      if (this.lockHint == null) {
         return;
      }
      float t = (now - this.lockHintAt) / 1.0E9F;
      if (t > 2.6F) {
         this.lockHint = null;
         return;
      }
      float a = Math.min(1.0F, t * 6.0F) * Math.min(1.0F, (2.6F - t) * 2.5F);
      MenuStyle.centered(this.lockHint, this.width / 2.0F, this.height - 36.0F, 13.0F, true, 0.85F * a);
   }

  /** 页脚：左下角客户端名（启动衔接时由启动画面的名字落下来），右下角 Minecraft 用户名。下载界面也画它（不画用户名）。
  * 基线与子界面的底部动作行一致（{@link MenuStyle#footerCy}），进出界面时这条线不跳。 */
   public static void drawFooter(float width, float height, boolean showUser) {
      float cy = MenuStyle.footerCy(height);
      float show = SplashScreen.drawHandoffName(width, height, cy);
      float userShow = easeOutCubic(clamp01((SplashScreen.intro() - 0.6F) / 0.4F));
      float size = MenuStyle.footerSize();
      FontRenderer font = Fonts.interSemiBold.get(size);
      String name = clientName();
      int split = splitPoint(name);
      Color accent = new Color(Client.INSTANCE.getModuleManager().getModule(Interface.class).color(0) | 0xFF000000, true);
      float y = cy + MoonDraw.textOffset(size);
      if (0.45F * show >= 0.05F) {
         font.drawString(name.substring(0, split), 15.0F, y, withAlpha(accent, 0.7F * show).getRGB());
         font.drawString(name.substring(split), 15.0F + font.getStringWidth(name.substring(0, split)), y, withAlpha(Color.WHITE, 0.45F * show).getRGB());
      }
      if (showUser && MenuLayout.get().showUser && 0.3F * userShow >= 0.05F) {
         float smallSize = MenuStyle.metaSize();
         FontRenderer small = Fonts.interMedium.get(smallSize);
         String user = Minecraft.getInstance().getUser().getName();
         small.drawString(user, width - 15.0F - small.getStringWidth(user), cy + MoonDraw.textOffset(smallSize), withAlpha(Color.WHITE, 0.32F * userShow).getRGB());
      }
   }

  // ───────────── 输入 ─────────────

   private void activate(int i) {
      MenuLayout.Action action = this.items.get(i).action();
      if (this.locked[i]) {
         this.lockHint = wtf.moonlight.auth.OnlineGuard.hint(this.labels[i]) + "  ·  点“登录”解除限制";
         this.lockHintAt = System.nanoTime();
         return;
      }
  // 子界面里月亮保持朝向这一项
      MenuSky.setSun(this.angle(i, this.moonX, this.moonY), this.phaseOf(i));
      Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
      switch (action) {
         case SINGLEPLAYER -> Minecraft.getInstance().gui.setScreen(new SelectWorldScreen(this));
         case MULTIPLAYER -> Minecraft.getInstance().gui.setScreen(new JoinMultiplayerScreen(this));
         case ALT_MANAGER -> Minecraft.getInstance().gui.setScreen(new GuiAccountManager(this));
         case ACCOUNT -> Minecraft.getInstance().gui.setScreen(AccountScreen.open(this));
         case SETTINGS -> Minecraft.getInstance().gui.setScreen(new OptionsScreen(this, Minecraft.getInstance().options, false));
         case ONLINE_CONFIG -> Client.INSTANCE.getDropdownGUI().openMarket();
         case IRC -> {
            wtf.moonlight.module.impl.misc.IRC irc = wtf.moonlight.module.impl.misc.IRC.get();
            if (irc != null && !irc.isEnabled()) {
               irc.setEnabled(true);
            }
            this.lockHint = "IRC 已开启，进入游戏后用 .irc chat 聊天";
            this.lockHintAt = System.nanoTime();
         }
         case EXIT -> Minecraft.getInstance().stop();
      }
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) throws IOException {
      if (!MenuSky.joining()) {
         this.easterEggs.keyPressed(keyCode, System.nanoTime());
      }
      int n = this.labels.length;
      if ((keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_DOWN) && n > 0) {
         int from = this.hovered >= 0 ? this.hovered : (keyCode == Keyboard.KEY_UP ? n : -1);
         this.keySelected = Math.floorMod(from + (keyCode == Keyboard.KEY_UP ? -1 : 1), n);
      } else if ((keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) && this.hovered >= 0 && this.reveal[this.hovered] > 0.6F) {
         this.activate(this.hovered);
      } else {
         super.keyTyped(typedChar, keyCode);
      }
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
      if (mouseButton == 0 && !MenuSky.joining()) {
         float dx = mouseX - this.moonX;
         float dy = mouseY - this.moonY;
         if (this.moonClickable && dx * dx + dy * dy <= this.moonRadius * this.moonRadius) {
            this.easterEggs.tapMoon(System.nanoTime());
            return;
         }
         if (this.overAccount(mouseX, mouseY)) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
            Minecraft.getInstance().gui.setScreen(AccountScreen.open(this));
            return;
         }
         for (int i = 0; i < this.labels.length; i++) {
            if (this.reveal[i] > 0.6F
               && mouseX >= this.itemX[i] - 12.0F
               && mouseX <= this.itemX[i] + this.itemW[i] + 12.0F
               && mouseY >= this.itemY[i] - this.itemH / 2.0F
               && mouseY < this.itemY[i] + this.itemH / 2.0F) {
               this.activate(i);
               return;
            }
         }
      }
      super.mouseClicked(mouseX, mouseY, mouseButton);
   }

  /** GameTest：账号块中心（GUI 坐标）。 */
   public float[] testAccountCenter() {
      return new float[]{this.accX + 20.0F, this.accY + this.accH / 2.0F};
   }

  /** GameTest：第 i 个菜单项标题的位置（GUI 坐标）。 */
   public float[] testItemCenter(int i) {
      return new float[]{this.itemX[i] + this.itemW[i] / 2.0F, this.itemY[i]};
   }

  // ───────────── 工具 ─────────────

  /** 彩色文字（cap 中线在 cy）；太淡时不画（字体渲染器把 alpha=0 当不透明）。 */
   private static void drawColored(String text, float x, float cy, float size, boolean medium, Color c, float alpha) {
      if (alpha < 0.01F) {
         return;
      }
      FontRenderer font = (medium ? Fonts.interMedium : Fonts.interRegular).get(size);
      wtf.moonlight.util.render.legacy.GlStateManager.disableAlpha();
      font.drawString(text, x, cy + MoonDraw.textOffset(size), withAlpha(c, alpha).getRGB());
      wtf.moonlight.util.render.legacy.GlStateManager.enableAlpha();
   }

   private static String clientName() {
      String text = Client.INSTANCE.getModuleManager().getModule(Interface.class).clientName.getValue();
      return text == null || text.isEmpty() ? Client.INSTANCE.getClientName() : text;
   }

  /** 上色部分的长度：驼峰名在第二个大写字母处断开（EdMoonlight → Ed|Moonlight），否则沿用前 4 个字符。 */
   public static int splitPoint(String text) {
      for (int i = 1; i < text.length(); i++) {
         if (Character.isUpperCase(text.charAt(i))) {
            return i;
         }
      }
      return Math.min(4, text.length());
   }

   public static void renderColoredText(FontRenderer font, String text, float x, float y, int textColor, int defaultColor) {
      if (text != null && !text.isEmpty()) {
         int splitPoint = splitPoint(text);
         String colorPart = text.substring(0, splitPoint);
         String whitePart = text.substring(splitPoint);
         font.drawStringWithShadow(colorPart, x, y, textColor);
         font.drawStringWithShadow(whitePart, x + font.getStringWidth(colorPart), y, defaultColor);
      }
   }
}
