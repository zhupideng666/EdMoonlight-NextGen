package wtf.moonlight.auth.ui;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import wtf.moonlight.auth.AuthResult;
import wtf.moonlight.auth.AuthService;
import wtf.moonlight.auth.AuthState;
import wtf.moonlight.auth.BrowserLogin;
import wtf.moonlight.gui.main.MainMenu;
import wtf.moonlight.gui.main.MenuSky;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.gui.main.OrbitList;
import wtf.moonlight.gui.main.alt.utils.PasswordField;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.render.legacy.LegacyButton;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import wtf.moonlight.util.render.legacy.LegacyTextField;

/**
 * In-game sign-in, in the menu's night-sky style (same camera as the alt login form). Opened from the main menu's
 * "登录" entry, and as the very first screen where the pre-launch window is not available ({@link AuthGate}).
 *
 * <p>{@code gate == true}: startup gate. Esc does nothing, the only ways on are signing in or confirming the skip.
 */
public final class LoginScreen extends LegacyScreen {
   private static final int ID_LOGIN = 0;
   private static final int ID_BROWSER = 1;
   private static final int ID_SKIP = 2;
   private static final int ID_BACK = 3;
   private static final int ID_CANCEL = 4;
   private static final int ID_REOPEN = 5;
   private static final int ID_CONFIRM_SKIP = 6;
   private static final int ID_KEEP = 7;
   private static final int ID_LOGOUT = 8;

   private enum View { FORM, BROWSER, CONFIRM_SKIP, VERIFYING }

   private final Screen previous;
   private final boolean gate;
   private final OrbitList orbit = new OrbitList("altForm").plain();
   private final Consumer<AuthState> listener = s -> Minecraft.getInstance().execute(this::onAuthChanged);
   private LegacyTextField email;
   private PasswordField password;
   private View view;
   private String status = "";
   private boolean statusError;
   private boolean busy;
   private BrowserLogin browser;
   private String code = "";
   private String url;
   private long deadline;

   public LoginScreen(Screen previous, boolean gate) {
      this.previous = previous;
      this.gate = gate;
      AuthService auth = AuthService.get();
      this.view = gate && auth.state() == AuthState.UNKNOWN ? View.VERIFYING : View.FORM;
      if (auth.notice() != null) {
         this.status = auth.notice();
         this.statusError = true;
      }
   }

   @Override
   public void initGui() {
      AuthService.get().removeListener(this.listener);
      AuthService.get().addListener(this.listener);
      this.buttonList.clear();
      if (this.email == null) {
         this.email = new LegacyTextField(0, this.mc.font, -10000, 0, 220, 18);
         this.password = new PasswordField(1, this.mc.font, -10000, 0, 220, 18);
         this.email.setMaxStringLength(254);
         this.password.setMaxStringLength(128);
         this.email.setFocused(true);
      }
      this.orbit.reset();
      Keyboard.enableRepeatEvents(true);

      MenuStyle.OrbitAction back;
      MenuStyle.OrbitAction[] right;
      switch (this.view) {
         case BROWSER -> {
            back = action(ID_CANCEL, "取消");
            MenuStyle.OrbitAction reopen = action(ID_REOPEN, "重新打开浏览器");
            if (!this.busy) {
               MenuStyle.OrbitAction retry = action(ID_BROWSER, "重新发起授权");
               retry.primary = true;
               right = new MenuStyle.OrbitAction[]{retry, reopen};
            } else {
               right = new MenuStyle.OrbitAction[]{reopen};
            }
         }
         case CONFIRM_SKIP -> {
            back = action(ID_KEEP, "返回登录");
            back.primary = true;
            MenuStyle.OrbitAction confirm = action(ID_CONFIRM_SKIP, "确认跳过");
            right = new MenuStyle.OrbitAction[]{confirm};
         }
         case VERIFYING -> {
            back = action(ID_SKIP, "跳过登录");
            right = new MenuStyle.OrbitAction[0];
         }
         default -> {
            back = action(this.gate ? ID_SKIP : ID_BACK, this.gate ? "跳过登录" : "返回");
            MenuStyle.OrbitAction login = action(ID_LOGIN, this.busy ? "正在登录…" : "登录");
            login.primary = true;
            login.enabled = !this.busy;
            MenuStyle.OrbitAction web = action(ID_BROWSER, "网页授权登录");
            web.enabled = !this.busy;
            if (!this.gate) {
               MenuStyle.OrbitAction skip = AuthService.get().isSignedIn() ? action(ID_LOGOUT, "退出登录") : action(ID_SKIP, "受限模式");
               right = new MenuStyle.OrbitAction[]{login, web, skip};
            } else {
               right = new MenuStyle.OrbitAction[]{login, web};
            }
         }
      }
  // the primary action first: Enter uses buttonList.get(0). Skipping sign-in is never the Enter target
      if (back.primary) {
         this.buttonList.add(back);
      }
      for (MenuStyle.OrbitAction a : right) {
         this.buttonList.add(a);
      }
      if (!back.primary) {
         this.buttonList.add(back);
      }
      MenuStyle.layoutActions(back, right, this.width, this.height);
   }

   private static MenuStyle.OrbitAction action(int id, String text) {
      return new MenuStyle.OrbitAction(id, text);
   }

   private void setView(View v) {
      this.view = v;
      this.initGui();
   }

  // ---------------------------------------------------------------- draw

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      MenuSky.drawScene(this.width, this.height);
      AuthService auth = AuthService.get();
      String title = switch (this.view) {
         case BROWSER -> "网页授权";
         case CONFIRM_SKIP -> "跳过登录？";
         case VERIFYING -> "EdMoonlight";
         default -> auth.isSignedIn() ? "账号" : "登录 EdMoonlight";
      };
      MenuStyle.formHeader(title, this.headerLine(auth));

      switch (this.view) {
         case FORM -> {
            this.orbit.layout(2, this.width, this.height, 52.0F, this.height - 40.0F, mouseX, mouseY);
            this.orbit.draw(this.password.isFocused() ? 1 : 0, (i, x, cy, maxW, emph, selected, alpha) -> {
               if (i == 0) {
                  MenuStyle.orbitField(this.email, "邮箱", x, cy, maxW, emph, alpha, 240.0F);
               } else {
                  MenuStyle.orbitField(this.password, "密码", x, cy, maxW, emph, alpha, 240.0F);
               }
            });
            this.drawStatus(this.height - 52.0F);
         }
         case BROWSER -> {
  // 授权码：左侧那一列，大字（同界面其余内容左对齐）
            float cx = MenuStyle.columnX(this.width);
            float cy = this.height / 2.0F - 10.0F;
            MenuStyle.text(this.code.isEmpty() ? "····-····" : this.code, cx, cy, 30.0F, true, 0.95F);
            String sub;
            if (this.busy) {
               long left = Math.max(0L, this.deadline - System.currentTimeMillis()) / 1000L;
               sub = this.deadline == 0L ? "正在请求授权码…" : String.format(Locale.ROOT, "在浏览器中确认此代码并点击“授权”  ·  剩余 %d:%02d", left / 60L, left % 60L);
            } else {
               sub = "";
            }
            MenuStyle.text(MenuStyle.trim(sub, 12.0F, false, this.width * 0.6F), cx, cy + 26.0F, 12.0F, false, 0.6F);
            this.drawStatus(cy + 46.0F);
         }
         case CONFIRM_SKIP -> {
            float x = MenuStyle.columnX(this.width);
            float y = 80.0F;
            String[] lines = {
               "跳过后进入受限模式，本次启动将无法使用：",
               "·  IRC 聊天与在线用户",
               "·  在线配置（配置市场的浏览、下载与发布）",
               "·  称号等网站账号功能",
               "",
               "之后可随时在主菜单点“登录”重新登录，",
               "登录成功后立即解除限制，无需重启。"
            };
            for (String line : lines) {
               MenuStyle.text(MenuStyle.trim(line, 12.0F, false, this.width * 0.62F), x, y, 12.0F, false, line.startsWith("·") ? 0.8F : 0.65F);
               y += 18.0F;
            }
         }
         case VERIFYING -> MenuStyle.text("正在验证登录状态…", MenuStyle.columnX(this.width), this.height / 2.0F, 13.0F, false, 0.7F);
      }

      super.drawScreen(mouseX, mouseY, partialTicks);
   }

   private String headerLine(AuthService auth) {
      return switch (auth.state()) {
         case SIGNED_IN -> "已登录：" + auth.username() + (auth.isVerified() ? "" : "（离线，未验证）");
         case GUEST -> "受限模式：IRC、在线配置不可用";
         default -> "登录以使用 IRC、在线配置等功能";
      };
   }

   private void drawStatus(float y) {
      if (this.status == null || this.status.isEmpty()) {
         return;
      }
      String s = (this.statusError ? "§c" : "§7") + MenuStyle.trim(this.status, 12.0F, false, this.width - 32.0F);
      MenuStyle.text(s, MenuStyle.columnX(this.width), y, 11.0F, false, 0.9F);
   }

   private void setStatus(String text, boolean error) {
      this.status = text;
      this.statusError = error;
   }

  // ---------------------------------------------------------------- actions

   @Override
   protected void actionPerformed(LegacyButton button) {
      switch (button.id) {
         case ID_LOGIN -> this.doPassword();
         case ID_BROWSER -> this.doBrowser();
         case ID_SKIP -> {
            if (AuthService.get().isGuest()) {
               this.close(); // already restricted, nothing to confirm
            } else {
               this.setView(View.CONFIRM_SKIP);
            }
         }
         case ID_CONFIRM_SKIP -> {
            AuthService.get().continueAsGuest();
            this.close();
         }
         case ID_KEEP -> this.setView(View.FORM);
         case ID_CANCEL -> {
            if (this.browser != null) {
               this.browser.cancel();
            }
            this.busy = false;
            this.setStatus("已取消网页授权", false);
            this.setView(View.FORM);
         }
         case ID_REOPEN -> {
            if (this.url != null) {
               openUri(this.url);
            }
         }
  // same confirmation as the account screen: one stray click must not revoke the session
         case ID_LOGOUT -> this.mc.gui.setScreen(new AccountScreen(this.previous, true));
         case ID_BACK -> this.close();
         default -> {
         }
      }
   }

   private void doPassword() {
      if (this.busy) {
         return;
      }
      if (this.email.getText().isBlank()) {
  // focus the empty field instead of letting the server answer "invalid credentials" and jumping to the password
         this.setStatus("请输入邮箱", true);
         this.password.setFocused(false);
         this.email.setFocused(true);
         return;
      }
      if (this.password.getText().isEmpty()) {
         this.setStatus("请输入密码", true);
         this.email.setFocused(false);
         this.password.setFocused(true);
         return;
      }
      char[] pw = this.password.getText().toCharArray();
      this.busy = true;
      this.setStatus("正在登录…", false);
      this.initGui();
      AuthService.get().loginPassword(this.email.getText(), pw).thenAccept(r -> this.mc.execute(() -> {
         this.busy = false;
  // the player may have left this screen while the request was running: do not pull them back
         if (this.mc.gui.screen() != this) {
            return;
         }
         if (r.isOk()) {
            this.close();
            return;
         }
         this.setStatus(r.message(), true);
         if (r.kind() == AuthResult.Kind.INVALID_CREDENTIALS) {
  // only a wrong password is worth retyping; network / rate-limit errors keep it
            this.password.setText("");
            this.email.setFocused(false);
            this.password.setFocused(true);
         }
         this.initGui();
      }));
   }

   private void doBrowser() {
      this.busy = true;
      this.code = "";
      this.url = null;
      this.deadline = 0L;
      this.setStatus("", false);
      this.setView(View.BROWSER);
      BrowserLogin b = AuthService.get().loginBrowser(LoginScreen::openUri, (c, u, d) -> this.mc.execute(() -> {
         this.code = c;
         this.url = u;
         this.deadline = d;
      }), Duration.ofSeconds(Long.getLong("edmoonlight.auth.browserTimeout", 180L)));
      this.browser = b;
      b.result().thenAccept(r -> this.mc.execute(() -> {
         if (b != this.browser) {
            return;
         }
         this.busy = false;
         if (this.mc.gui.screen() != this) {
            return;
         }
         if (r.isOk()) {
            this.close();
         } else if (r.kind() != AuthResult.Kind.CANCELLED) {
            this.setStatus(r.message(), true);
            this.initGui();
         }
      }));
   }

   private static void openUri(String url) {
  // last used browser profile, so Chrome's profile picker does not interrupt the sign-in
      wtf.moonlight.auth.BrowserOpener.open(url);
   }

   private void onAuthChanged() {
      if (this.mc.gui.screen() != this) {
         return;
      }
      AuthState s = AuthService.get().state();
      if (this.view == View.VERIFYING && s != AuthState.UNKNOWN) {
         if (s == AuthState.SIGNED_IN) {
            this.close();
         } else {
            if (AuthService.get().notice() != null) {
               this.setStatus(AuthService.get().notice(), true);
            }
            this.setView(View.FORM);
         }
      } else if (s == AuthState.SIGNED_IN && this.view == View.BROWSER) {
         this.close();
      }
   }

   private void close() {
      Screen next = this.previous != null ? this.previous : new MainMenu();
      this.mc.gui.setScreen(next);
   }

  // ---------------------------------------------------------------- input

   @Override
   protected void keyTyped(char character, int key) throws IOException {
      if (key == Keyboard.KEY_ESCAPE) {
         switch (this.view) {
            case CONFIRM_SKIP -> this.setView(View.FORM);
            case BROWSER -> this.actionPerformed(new LegacyButton(ID_CANCEL, 0, 0, ""));
            default -> {
               if (!this.gate) {
                  this.close();
               }
            }
         }
         return;
      }
      if (this.view != View.FORM) {
         if (this.view != View.VERIFYING && (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) && !this.buttonList.isEmpty() && this.buttonList.get(0).enabled) {
            this.actionPerformed(this.buttonList.get(0));
         }
         return;
      }
      if (character == '\t' || key == Keyboard.KEY_TAB) {
         boolean toPassword = this.email.isFocused();
         this.email.setFocused(!toPassword);
         this.password.setFocused(toPassword);
         return;
      }
      if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
         if (this.email.isFocused()) {
            this.email.setFocused(false);
            this.password.setFocused(true);
         } else {
            this.doPassword();
         }
         return;
      }
      if (!this.busy) {
         String before = this.email.getText() + " " + this.password.getText();
         this.email.textboxKeyTyped(character, key);
         this.password.textboxKeyTyped(character, key);
         if (this.statusError && !before.equals(this.email.getText() + " " + this.password.getText())) {
  // the old error no longer describes what is in the fields
            this.setStatus("", false);
         }
      }
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
      super.mouseClicked(mouseX, mouseY, button);
      if (this.view == View.FORM) {
         this.email.mouseClicked(mouseX, mouseY, button);
         this.password.mouseClicked(mouseX, mouseY, button);
      }
   }

   @Override
   public void updateScreen() {
      if (this.email != null) {
         this.email.updateCursorCounter();
         this.password.updateCursorCounter();
      }
   }

   @Override
   public void onGuiClosed() {
      Keyboard.enableRepeatEvents(false);
      AuthService.get().removeListener(this.listener);
  // leaving the screen ends a pending browser sign-in (frees the callback port)
      if (this.browser != null && this.browser.isRunning()) {
         this.browser.cancel();
      }
   }

   @Override
   public boolean shouldCloseOnEsc() {
      return !this.gate;
   }
}
