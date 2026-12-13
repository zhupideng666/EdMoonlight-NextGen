package wtf.moonlight.auth.ui;

import java.awt.Color;
import java.io.IOException;
import java.time.Instant;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import wtf.moonlight.auth.AccountInfo;
import wtf.moonlight.auth.AccountProfile;
import wtf.moonlight.auth.AuthService;
import wtf.moonlight.auth.AuthState;
import wtf.moonlight.gui.main.MainMenu;
import wtf.moonlight.gui.main.MenuSky;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.legacy.LegacyButton;
import wtf.moonlight.util.render.legacy.LegacyScreen;

/**
 * The signed-in website account (main menu "Account" while signed in), from {@link AccountInfo}. Same camera as the
 * sign-in form ("altForm" in {@link MenuSky}, moon on the right); in the left column a subscription dial (days left)
 * with the name and a few lines beside it (see {@link #drawPanel}), actions along the bottom.
 * Nothing here grants anything, it only shows what the site reports.
 */
public final class AccountScreen extends LegacyScreen {
   private static final String SITE_URL = "https://edmoonlight.online/";
   private static final int ID_BACK = 0;
   private static final int ID_REFRESH = 1;
   private static final int ID_SITE = 2;
   private static final int ID_SWITCH = 3;
   private static final int ID_LOGOUT = 4;
   private static final int ID_CONFIRM_LOGOUT = 5;
   private static final int ID_KEEP = 6;


   private final Screen previous;
   private final Consumer<AuthState> listener = s -> Minecraft.getInstance().execute(this::onAuthChanged);
   private boolean confirmLogout;
   private String hint;
   private long hintAt;
   private boolean fetched;

   public AccountScreen(Screen previous) {
      this.previous = previous;
   }

  /** {@code confirmLogout}: open straight on the "退出登录？" page (sign-out from the sign-in screen). */
   public AccountScreen(Screen previous, boolean confirmLogout) {
      this.previous = previous;
      this.confirmLogout = confirmLogout;
   }

  /** Account screen when signed in, the sign-in form otherwise. */
   public static Screen open(Screen previous) {
      return AuthService.get().isSignedIn() ? new AccountScreen(previous) : new LoginScreen(previous, false);
   }

   @Override
   public void initGui() {
      AuthService auth = AuthService.get();
      auth.removeListener(this.listener);
      auth.addListener(this.listener);
      if (!this.fetched) {
         this.fetched = true;
         auth.account().ensureFresh();
      }
      this.buttonList.clear();
      MenuStyle.OrbitAction back;
      MenuStyle.OrbitAction[] right;
      if (this.confirmLogout) {
         back = new MenuStyle.OrbitAction(ID_KEEP, "取消");
         MenuStyle.OrbitAction confirm = new MenuStyle.OrbitAction(ID_CONFIRM_LOGOUT, "确认退出");
         confirm.primary = true;
         right = new MenuStyle.OrbitAction[]{confirm};
      } else {
         back = new MenuStyle.OrbitAction(ID_BACK, "返回");
         MenuStyle.OrbitAction refresh = new MenuStyle.OrbitAction(ID_REFRESH, "刷新");
         refresh.primary = true;
         right = new MenuStyle.OrbitAction[]{
            refresh,
            new MenuStyle.OrbitAction(ID_SITE, "官网管理"),
            new MenuStyle.OrbitAction(ID_SWITCH, "切换账号"),
            new MenuStyle.OrbitAction(ID_LOGOUT, "退出登录")
         };
      }
  // the primary action first: Enter uses buttonList.get(0)
      for (MenuStyle.OrbitAction a : right) {
         this.buttonList.add(a);
      }
      this.buttonList.add(back);
      MenuStyle.layoutActions(back, right, this.width, this.height);
   }

  // ---------------------------------------------------------------- draw

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      MenuSky.drawScene(this.width, this.height);
      AuthService auth = AuthService.get();
      AccountInfo.Snapshot snap = auth.account().snapshot();
      AccountProfile p = snap.profile();
      MenuStyle.formHeader(this.confirmLogout ? "退出登录？" : "账号", this.headerLine(auth, snap));

      if (this.confirmLogout) {
  // same layout as the sign-in screen's "skip sign-in?" page
         float y = 80.0F;
         String[] lines = {
            "退出后本机保存的登录凭据会被删除，网站上的这次授权也会撤销。",
            "IRC、在线配置、称号等功能需要重新登录后才能使用。"
         };
         for (String line : lines) {
            MenuStyle.text(MenuStyle.trim(line, 12.0F, false, this.colRight() - this.colLeft()), this.colLeft(), y, 12.0F, false, 0.65F);
            y += 18.0F;
         }
      } else if (p == null) {
         String msg = snap.status() == AccountInfo.Status.ERROR ? "§c" + MenuStyle.trim(snap.error(), 14.0F, false, this.width - 32.0F) : "正在读取账号信息…";
         MenuStyle.text(msg, this.colLeft(), this.height / 2.0F, 13.0F, false, 0.7F);
      } else {
         this.drawPanel(p, auth);
         String warn = this.renewHint(p.subscription());
  // the refresh cooldown hint uses the same line: show one at a time
         if (warn != null && this.hint == null) {
            MenuStyle.text("§e" + warn, this.colLeft(), this.height - 48.0F, 11.0F, false, 0.9F);
         }
      }

      this.drawHint();
      super.drawScreen(mouseX, mouseY, partialTicks);
   }

  /** 打开后的时间（头像淡入、订阅环生长、事实块依次淡入） */
   private long openedAt;

  /** 左侧那一列的左缘和右缘（右缘停在这个机位的月亮左边） */
   private float colLeft() {
      return MenuStyle.columnX(this.width);
   }

   private float colRight() {
      float[] moon = MenuSky.moonAt("altForm", this.width, this.height);
      return Math.max(this.colLeft() + 240.0F, Math.min(this.width - 24.0F, moon[0] - moon[2] - 26.0F));
   }

  /** 整页的缩放：与主菜单和其他子界面同一个（MenuStyle.scale） */
   private float scale() {
      return MenuStyle.scale();
   }

  /**
  * 账号页正文（2026-12-01）：不再画圆和表盘，和其他页面一样是左侧一列文字，只有一条细线表示订阅剩余时间。
  * <ul>
  *  <li>小头像 + 名字；下一行状态点 + 方案与到期日；</li>
  *  <li>一条两像素的细线：轨道很淡，已用主题色填到剩余比例，下面一行"剩 10 天"；</li>
  *  <li>再往下是点数 / 设备 / 邮箱 / 本机登录几行暗字。</li>
  * </ul>
  */
   private void drawPanel(AccountProfile p, AuthService auth) {
      if (this.openedAt == 0L) {
         this.openedAt = System.nanoTime();
      }
      float t = (System.nanoTime() - this.openedAt) / 1.0E9F;
      float show = Math.min(1.0F, t * 3.0F);
      float grow = 1.0F - (float)Math.pow(1.0F - Math.min(1.0F, t / 0.9F), 3.0);
      float s = this.scale();
      Instant now = Instant.now();
      AccountProfile.Subscription sub = p.subscription();
      Color status = statusColor(sub, now);
      Color accent = MenuStyle.accent();
      float x = this.colLeft();
      float right = this.colRight();
      float maxW = right - x;

  // 头像 + 名字
      float y = 64.0F * s;
      float ar = 9.0F * s;
      float a1 = show * Math.min(1.0F, Math.max(0.0F, t * 4.0F));
      String name = p.username().isEmpty() ? auth.username() : p.username();
      AccountVisuals.avatar(p.avatar(), name, x + ar + 2.0F - 8.0F * (1.0F - a1), y, ar, a1);
      MenuStyle.text(MenuStyle.trim(name, MenuStyle.rowSize(), true, maxW - ar * 2.0F - 10.0F * s), x + ar * 2.0F + 12.0F * s, y, MenuStyle.rowSize(), true, 0.92F * a1);

  // 状态点 + 方案
      y += 22.0F * s;
      String plan = sub.active()
         ? sub.planName() + (sub.lifetime() ? " · 永久有效" : " · 至 " + AccountProfile.date(sub.expiresAt()))
         : sub.expired() ? "订阅已于 " + AccountProfile.date(sub.expiresAt()) + " 到期" : "还没有订阅";
      MenuStyle.dot(x + 2.5F, y, 2.2F * s, status, a1);
      MenuStyle.text(MenuStyle.trim(plan, MenuStyle.metaSize(), true, maxW - 10.0F * s), x + 10.0F * s, y, MenuStyle.metaSize(), true, 0.8F * a1);

  // 剩余时间：一条细线
      y += 15.0F * s;
      float bw = Math.min(maxW * 0.62F, 240.0F * s);
      float bh = 2.0F * s;
      Draw2D.rect(x, y - bh / 2.0F, bw * grow, bh, AccountVisuals.argb(Color.WHITE, 0.09F * show));
      float f = sub.remainingFraction(now) * grow;
      if (f > 0.002F) {
         Draw2D.rect(x, y - bh / 2.0F, Math.max(bh, bw * f), bh, AccountVisuals.argb(accent, 0.9F * show));
      }
      String left = sub.active() ? (sub.lifetime() ? "永久有效" : sub.daysLeft(now) == 0L ? "今天到期" : "剩 " + sub.daysLeft(now) + " 天") : sub.expired() ? "已过期" : "未订阅";
      MenuStyle.text(left, x, y + 11.0F * s, MenuStyle.metaSize(), false, 0.42F * show);

  // 其余几行
      y += 30.0F * s;
      String[] lines = {
         (p.points() >= 0L ? p.points() : "—") + " 点",
         p.hwidBound() ? "设备已绑定" + (p.hwidId().isEmpty() ? "" : " · " + p.hwidId()) : "设备未绑定",
         (p.emailMasked().isEmpty() ? "" : p.emailMasked() + " · ") + p.providerName(),
         "本机登录有效至 " + AccountProfile.date(p.tokenExpiresAt())
      };
      for (int i = 0; i < lines.length; i++) {
         float a = show * Math.min(1.0F, Math.max(0.0F, (t - 0.2F - 0.07F * i) * 4.0F));
         MenuStyle.text(MenuStyle.trim(lines[i], MenuStyle.metaSize(), false, maxW), x + 6.0F * (1.0F - a), y, MenuStyle.metaSize(), false, 0.5F * a);
         y += 15.0F * s;
      }
   }

  /** Line under the title: only what the panel does not show (refreshing, an error, offline). */
   private String headerLine(AuthService auth, AccountInfo.Snapshot snap) {
      if (this.confirmLogout) {
         return "当前账号：" + auth.username();
      }
      String offline = auth.isVerified() ? "" : "离线，未验证";
      return switch (snap.status()) {
         case LOADING -> offline.isEmpty() ? "正在刷新…" : offline + "  ·  正在刷新…";
         case ERROR -> snap.profile() != null ? "§c" + snap.error() : offline;
         default -> offline;
      };
   }

   private String renewHint(AccountProfile.Subscription sub) {
      if (sub.expired()) {
         return "订阅已过期，可点“官网管理”续费";
      }
      if (sub.active() && !sub.lifetime()) {
         long d = sub.daysLeft(Instant.now());
         if (d >= 0L && d <= 3L) {
            return "订阅即将到期，可点“官网管理”续费";
         }
      }
      return null;
   }

  /** Green while active, amber in the last 3 days, red once expired, grey without a subscription. */
   public static Color statusColor(AccountProfile.Subscription sub, Instant now) {
      if (sub.active()) {
         long d = sub.daysLeft(now);
         return d >= 0L && d <= 3L ? new Color(240, 190, 80) : new Color(110, 210, 140);
      }
      return sub.expired() ? new Color(235, 100, 100) : new Color(150, 150, 160);
   }

  /** The same states as {@link #statusColor} as a text colour code. */
   private static String statusCode(AccountProfile.Subscription sub, Instant now) {
      if (sub.active()) {
         long d = sub.daysLeft(now);
         return d >= 0L && d <= 3L ? "§e" : "§a";
      }
      return sub.expired() ? "§c" : "§7";
   }

   private void drawHint() {
      if (this.hint == null) {
         return;
      }
      float t = (System.nanoTime() - this.hintAt) / 1.0E9F;
      if (t > 2.6F) {
         this.hint = null;
         return;
      }
      float a = Math.min(1.0F, t * 6.0F) * Math.min(1.0F, (2.6F - t) * 2.5F);
      MenuStyle.text(this.hint, this.colLeft(), this.height - 48.0F, 11.0F, false, 0.85F * a);
   }

   private void showHint(String text) {
      this.hint = text;
      this.hintAt = System.nanoTime();
   }

  // ---------------------------------------------------------------- actions

   @Override
   protected void actionPerformed(LegacyButton button) {
      switch (button.id) {
         case ID_BACK -> this.close();
         case ID_REFRESH -> {
            long wait = AuthService.get().account().refresh(true);
            if (wait > 0L) {
               this.showHint(wait + " 秒后可再次刷新");
            }
         }
         case ID_SITE -> wtf.moonlight.auth.BrowserOpener.open(SITE_URL);
         case ID_SWITCH -> this.mc.gui.setScreen(new LoginScreen(this.previous, false));
         case ID_LOGOUT -> {
            this.confirmLogout = true;
            this.initGui();
         }
         case ID_KEEP -> {
            this.confirmLogout = false;
            this.initGui();
         }
         case ID_CONFIRM_LOGOUT -> {
            AuthService.get().logout();
            this.mc.gui.setScreen(new LoginScreen(this.previous, false));
         }
         default -> {
         }
      }
   }

   private void onAuthChanged() {
  // signed out elsewhere (token rejected, .irc logout): show the sign-in form instead
      if (this.mc.gui.screen() == this && !AuthService.get().isSignedIn()) {
         this.mc.gui.setScreen(new LoginScreen(this.previous, false));
      }
   }

   private void close() {
      this.mc.gui.setScreen(this.previous != null ? this.previous : new MainMenu());
   }

   @Override
   protected void keyTyped(char character, int key) throws IOException {
      if (key == Keyboard.KEY_ESCAPE) {
         if (this.confirmLogout) {
            this.confirmLogout = false;
            this.initGui();
         } else {
            this.close();
         }
         return;
      }
      if (key == Keyboard.KEY_F5 || (key == Keyboard.KEY_R && !this.confirmLogout)) {
         this.actionPerformed(new LegacyButton(ID_REFRESH, 0, 0, ""));
      } else if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) && !this.buttonList.isEmpty() && this.buttonList.get(0).enabled) {
         this.actionPerformed(this.buttonList.get(0));
      }
   }

   @Override
   public void onGuiClosed() {
      AuthService.get().removeListener(this.listener);
   }
}
