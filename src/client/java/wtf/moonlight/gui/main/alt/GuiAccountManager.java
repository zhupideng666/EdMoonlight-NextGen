// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import wtf.moonlight.util.render.RenderUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import wtf.moonlight.util.render.legacy.LegacyButton;
import net.minecraft.client.gui.screens.Screen;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import java.awt.Color;
import java.awt.Component;
import java.awt.HeadlessException;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import wtf.moonlight.util.render.legacy.Gui;
// EdMoonlight-PORT: 1.8 import net.minecraft.client.gui.GuiSlot
import wtf.moonlight.util.render.legacy.GlStateManager;
import org.apache.commons.lang3.StringUtils;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.config.impl.AccountConfig;
import wtf.moonlight.gui.main.MainMenu;
import wtf.moonlight.gui.main.alt.auth.Account;
import wtf.moonlight.gui.main.alt.auth.MicrosoftAuth;
import wtf.moonlight.gui.main.alt.auth.SessionManager;
import wtf.moonlight.gui.main.alt.gui.GuiAltCracked;
import wtf.moonlight.gui.main.alt.gui.GuiMicrosoftAuth;
import wtf.moonlight.gui.main.alt.gui.GuiSessionLogin;
import wtf.moonlight.gui.main.alt.utils.Notification;
import wtf.moonlight.util.SkinUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.StencilUtil;

public class GuiAccountManager extends LegacyScreen {
   private static final SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss");
   private int selectedAccount = -1;
   private LegacyButton loginButton = null;
   private LegacyButton deleteButton = null;
   private LegacyButton cancelButton = null;
   private final Screen previousScreen;
   private ExecutorService executor = null;
   private Notification notification = null;
   private CompletableFuture<Void> task = null;
   private GuiAccountManager.GuiAccountList guiAccountList = null;
   /** 世界外：账号排在月亮右侧的轨道上，与主菜单 / 单人 / 多人同一种语言 */
   private final wtf.moonlight.gui.main.OrbitList orbit = new wtf.moonlight.gui.main.OrbitList("alt");
   private long lastOrbitClick;

   public GuiAccountManager(Screen previousScreen) {
      this.previousScreen = previousScreen;
   }

   public GuiAccountManager(Screen previousScreen, Notification notification) {
      this.previousScreen = previousScreen;
      this.notification = notification;
   }

   @Override
   public void initGui() {
      Keyboard.enableRepeatEvents(true);
      this.buttonList.clear();
      if (wtf.moonlight.gui.main.MenuSky.active()) {
         this.initOrbit();
         return;
      }

      this.buttonList.add(this.loginButton = new LegacyButton(0, this.width / 2.0F - 160.0F, this.height - 48, 78.0F, 20.0F, "Login"));
      this.buttonList.add(new LegacyButton(5, this.width / 2.0F + 3.0F, this.height - 48, 78.0F, 20.0F, "Token"));
      this.buttonList.add(new LegacyButton(1, this.width / 2.0F - 160.0F, this.height - 24, 78.0F, 20.0F, "Microsoft"));
      this.buttonList.add(new LegacyButton(4, this.width / 2.0F + 3.0F, this.height - 24, 78.0F, 20.0F, "Offline"));
      this.buttonList.add(new LegacyButton(7, this.width / 2.0F - 78.0F, this.height - 24, 78.0F, 20.0F, "Change Skin"));
      this.buttonList.add(this.deleteButton = new LegacyButton(2, this.width / 2.0F + 84.0F, this.height - 48, 78.0F, 20.0F, "Delete"));
      this.buttonList.add(this.cancelButton = new LegacyButton(3, this.width / 2.0F + 84.0F, this.height - 24, 78.0F, 20.0F, "Back"));
      this.guiAccountList = new GuiAccountManager.GuiAccountList(this.mc);
      this.guiAccountList.registerScrollButtons(11, 12);
      this.updateScreen();
   }

   /**
    * 世界外：底部一行"点 + 文字"操作——左下角 Back，右边 Login（主要操作）、Microsoft、Offline、Token、Change Skin、Delete。
    * GuiAccountList 仍然保留，只用它的选中 / 双击登录逻辑，不再用它画列表。
    */
   private void initOrbit() {
      wtf.moonlight.gui.main.MenuStyle.OrbitAction back = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(3, "Back");
      wtf.moonlight.gui.main.MenuStyle.OrbitAction login = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(0, "Login");
      wtf.moonlight.gui.main.MenuStyle.OrbitAction microsoft = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(1, "Microsoft");
      wtf.moonlight.gui.main.MenuStyle.OrbitAction offline = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(4, "Offline");
      wtf.moonlight.gui.main.MenuStyle.OrbitAction token = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(5, "Token");
      wtf.moonlight.gui.main.MenuStyle.OrbitAction skin = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(7, "Change Skin");
      wtf.moonlight.gui.main.MenuStyle.OrbitAction delete = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(2, "Delete");
      login.primary = true;
      this.loginButton = login;
      this.deleteButton = delete;
      this.cancelButton = back;
      for (LegacyButton b : new LegacyButton[]{back, login, microsoft, offline, token, skin, delete}) {
         this.buttonList.add(b);
      }

      wtf.moonlight.gui.main.MenuStyle.layoutActions(
         back, new wtf.moonlight.gui.main.MenuStyle.OrbitAction[]{login, microsoft, offline, token, skin, delete}, this.width, this.height
      );
      this.guiAccountList = new GuiAccountManager.GuiAccountList(this.mc);
      this.orbit.reset();
      this.updateScreen();
      // 条目里的文字提前生成字形，头像提前开始下载，免得淡入时才做、卡一下
      java.util.List<String> texts = new java.util.ArrayList<>();
      texts.add("Account Manager");
      texts.add("Username: " + Minecraft.getInstance().getUser().getName());
      texts.add("Microsoft  ·  Token  ·  Offline");
      for (int i = 0; i < AccountConfig.size(); i++) {
         Account account = AccountConfig.get(i);
         texts.add(StringUtils.isBlank(account.getUsername()) ? "???" : account.getUsername());
         texts.add(sdf.format(new Date(account.getTimestamp())));
         String uuid = account.getUUID();
         SkinUtil.getResourceLocation(uuid == null || uuid.isEmpty() ? "8667ba71-b85a-4004-af54-457a9734eed7" : uuid);
      }

      wtf.moonlight.gui.main.MenuStyle.preload(texts.toArray(new String[0]));
   }

   /** 世界外的绘制：夜空场景 + 左上角标题和状态 + 轨道上的账号。 */
   private void drawOrbit(int mouseX, int mouseY, float partialTicks) {
      wtf.moonlight.gui.main.MenuSky.drawScene(this.width, this.height);
      float tw = wtf.moonlight.gui.main.MenuStyle.textWidth("Account Manager", 20.0F, true);
      wtf.moonlight.gui.main.MenuStyle.title("Account Manager", 16.0F, 22.0F);
      wtf.moonlight.gui.main.MenuStyle.text(String.valueOf(AccountConfig.size()), 16.0F + tw + 10.0F, 23.0F, 13.0F, true, 0.32F);
      // 标题下面一行：登录进度 / 结果，平时是当前用户名
      String status = this.notification != null && !this.notification.isExpired()
         ? this.notification.getMessage()
         : "Username: " + Minecraft.getInstance().getUser().getName();
      wtf.moonlight.gui.main.MenuStyle.text(status, 16.0F, 37.0F, 11.0F, false, 0.45F);
      if (this.selectedAccount >= AccountConfig.size()) {
         this.selectedAccount = AccountConfig.size() - 1;
      }

      this.orbit.ensureVisible(this.selectedAccount);
      this.orbit.layout(AccountConfig.size(), this.width, this.height, 52.0F, this.height - 40.0F, mouseX, mouseY);
      String current = SessionManager.getSession().getName();
      this.orbit.draw(this.selectedAccount, (i, x, cy, maxW, emph, selected, alpha) -> {
         Account account = AccountConfig.get(i);
         String username = StringUtils.isBlank(account.getUsername()) ? "???" : account.getUsername();
         String type = !StringUtils.isBlank(account.getRefreshToken()) ? "Microsoft" : (!StringUtils.isBlank(account.getAccessToken()) ? "Token" : "Offline");
         float head = 20.0F;
         // 头像：圆角裁剪，随文字一起淡入
         this.renderHead(x, cy - head / 2.0F, (int)head, account.getUUID(), alpha * (0.6F + 0.4F * emph));
         float tx = x + head + 8.0F;
         float a = (0.55F + 0.45F * emph) * alpha;
         float nw = wtf.moonlight.gui.main.MenuStyle.text(wtf.moonlight.gui.main.MenuStyle.trim(username, 15.0F, true, maxW - head - 24.0F), tx, cy - 5.5F, 15.0F, true, a);
         if (current.equals(username)) {
            // 当前登录的账号：名字后面一颗主题色的点
            java.awt.Color accent = new java.awt.Color(Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.Interface.class).color(0) | 0xFF000000, true);
            wtf.moonlight.gui.main.MenuStyle.dot(tx + nw + 6.0F, cy - 5.5F, 1.8F, accent, alpha);
            GlStateManager.enableTexture2D();
         }

         String meta = type + "  ·  " + sdf.format(new Date(account.getTimestamp()));
         wtf.moonlight.gui.main.MenuStyle.text(wtf.moonlight.gui.main.MenuStyle.trim(meta, 11.0F, false, maxW - head - 8.0F), tx, cy + 7.5F, 11.0F, false, (0.3F + 0.15F * emph) * alpha);
      });
      super.drawScreen(mouseX, mouseY, partialTicks);
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
      super.mouseClicked(mouseX, mouseY, mouseButton);
      if (mouseButton != 0 || !wtf.moonlight.gui.main.MenuSky.active() || Minecraft.getInstance().gui.screen() != this || this.guiAccountList == null) {
         return;
      }

      int i = this.orbit.hovered();
      if (this.orbit.interactive(i)) {
         long now = net.minecraft.util.Util.getMillis();
         boolean dbl = i == this.selectedAccount && now - this.lastOrbitClick < 250L;
         this.lastOrbitClick = now;
         this.guiAccountList.elementClicked(i, dbl, mouseX, mouseY);
         this.orbit.ensureVisible(i);
      }
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float renderPartialTicks) {
      if (wtf.moonlight.gui.main.MenuSky.active()) {
         this.drawOrbit(mouseX, mouseY, renderPartialTicks);
         return;
      }

      this.drawDefaultBackground();
      if (this.guiAccountList != null) {
         this.guiAccountList.drawScreen(mouseX, mouseY, renderPartialTicks);
      }

      this.drawCenteredString(this.font, String.format("§rAccount Manager §8(§7%s§8)§r", AccountConfig.size()), this.width / 2, 10.0F, -1);
      if (this.notification != null && !this.notification.isExpired()) {
         this.drawCenteredString(this.font, this.notification.getMessage(), Minecraft.getInstance().gui.screen().width / 2, 22.0F, -1);
      } else {
         this.drawCenteredString(this.font, "Username: §7" + Minecraft.getInstance().getUser().getName(), Minecraft.getInstance().gui.screen().width / 2, 22.0F, -1);
      }

      super.drawScreen(mouseX, mouseY, renderPartialTicks);
   }

   @Override
   public void onGuiClosed() {
      Keyboard.enableRepeatEvents(false);
      if (this.task != null && !this.task.isDone()) {
         this.task.cancel(true);
      }

      if (this.executor != null && !this.executor.isShutdown()) {
         this.executor.shutdownNow();
         this.executor = null;
      }
   }

   @Override
   public void updateScreen() {
      if (this.loginButton != null && this.deleteButton != null) {
         this.loginButton.enabled = this.deleteButton.enabled = this.selectedAccount >= 0 && (this.task == null || this.task.isDone());
      }

      if (this.notification != null && this.notification.isExpired()) {
         this.notification = null;
      }
   }

   @Override
   public void handleMouseInput() throws IOException {
      if (wtf.moonlight.gui.main.MenuSky.active()) {
         int wheel = wtf.moonlight.util.input.Mouse.getEventDWheel();
         if (wheel != 0) {
            this.orbit.scroll(wheel > 0 ? -1 : 1);
         }
      } else if (this.guiAccountList != null) {
         this.guiAccountList.handleMouseInput();
      }

      super.handleMouseInput();
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) {
      switch (keyCode) {
         case 1:
            this.actionPerformed(this.cancelButton);
            break;
         case 28:
            if (this.loginButton.enabled) {
               this.actionPerformed(this.loginButton);
            }
            break;
         case 200:
            if (this.selectedAccount > 0) {
               this.selectedAccount--;
               this.guiAccountList.scrollBy(-this.guiAccountList.getSlotHeight());
               if (Minecraft.getInstance().hasControlDown()) {
                  AccountConfig.swap(this.selectedAccount, this.selectedAccount + 1);
               }
            }
            break;
         case 208:
            if (this.selectedAccount < AccountConfig.size() - 1) {
               this.selectedAccount++;
               this.guiAccountList.scrollBy(this.guiAccountList.getSlotHeight());
               if (Minecraft.getInstance().hasControlDown()) {
                  AccountConfig.swap(this.selectedAccount, this.selectedAccount - 1);
               }
            }
            break;
         case 211:
            if (this.deleteButton.enabled) {
               this.actionPerformed(this.deleteButton);
            }
      }

      if (isKeyComboCtrlC(keyCode) && this.selectedAccount >= 0 && this.selectedAccount < AccountConfig.size()) {
         Account acc = AccountConfig.get(this.selectedAccount);
         if (acc != null && !StringUtils.isBlank(acc.getUsername()) && !acc.getUsername().equals("???")) {
            setClipboardString(acc.getUsername());
            this.notification = new Notification("§aCopied username to clipboard!", 2000L);
         } else if (acc != null && !StringUtils.isBlank(acc.getAccessToken())) {
            setClipboardString(acc.getAccessToken());
            this.notification = new Notification("§aCopied access token to clipboard!", 2000L);
         }
      }
   }

   @Override
   public void actionPerformed(LegacyButton button) {
      if (button != null && button.enabled) {
         switch (button.id) {
            case 0:
               if (this.task != null && !this.task.isDone()) {
                  return;
               }

               if (this.executor == null || this.executor.isShutdown()) {
                  this.executor = Executors.newSingleThreadExecutor();
               }

               Account account = AccountConfig.get(this.selectedAccount);
               String originalUsername = StringUtils.isBlank(account.getUsername()) ? "???" : account.getUsername();
               this.notification = new Notification(String.format("§7Logging in... (%s)§r", originalUsername), -1L);
               this.updateScreen();
               if (StringUtils.isBlank(account.getRefreshToken()) && !StringUtils.isBlank(account.getAccessToken())) {
                  this.task = CompletableFuture.runAsync(
                        () -> {
                           try {
                              String token = account.getAccessToken();
                              String[] playerInfo = GuiSessionLogin.getProfileInfo(token);
                              SessionManager.setSession(SessionManager.create(playerInfo[0], playerInfo[1], token, "mojang"));
                              account.setUsername(playerInfo[0]);
                              account.setTimestamp(System.currentTimeMillis());
                              this.notification = new Notification(String.format("§aLogged in as %s!§r", playerInfo[0]), 5000L);
                           } catch (IOException var5x) {
                              this.notification = new Notification(
                                 String.format(
                                    "§cLogin failed for %s: %s§r",
                                    originalUsername,
                                    var5x.getMessage() != null && var5x.getMessage().contains("401") ? "Invalid/Expired Token" : "API Error"
                                 ),
                                 5000L
                              );
                           } catch (Exception var6x) {
                              this.notification = new Notification(String.format("§cLogin failed for %s: Error processing profile§r", originalUsername), 5000L);
                           }
                        },
                        this.executor
                     )
                     .whenComplete((res, ex) -> this.updateScreen());
               } else if (!StringUtils.isBlank(account.getRefreshToken())) {
                  AtomicReference<String> currentRefreshToken = new AtomicReference<>(account.getRefreshToken());
                  AtomicReference<String> currentAccessToken = new AtomicReference<>(account.getAccessToken());
                  CompletableFuture<User> loginAttemptFuture = MicrosoftAuth.login(currentAccessToken.get(), this.executor).handle((session, error) -> {
                     if (session != null) {
                        this.notification = new Notification(String.format("§aSuccessful login! (%s)§r", session.getName()), 5000L);
                        return CompletableFuture.completedFuture(session);
                     } else if (StringUtils.isBlank(currentRefreshToken.get())) {
                        throw new RuntimeException("Current access token invalid and no refresh token available.");
                     } else {
                        this.notification = new Notification(String.format("§7Refreshing Microsoft access tokens... (%s)§r", originalUsername), -1L);
                        return MicrosoftAuth.refreshMSAccessTokens(currentRefreshToken.get(), this.executor).thenComposeAsync(msAccessTokens -> {
                           this.notification = new Notification(String.format("§7Acquiring Xbox access token... (%s)§r", originalUsername), -1L);
                           currentRefreshToken.set(msAccessTokens.get("refresh_token"));
                           return MicrosoftAuth.acquireXboxAccessToken(msAccessTokens.get("access_token"), this.executor);
                        }, this.executor).thenComposeAsync(xboxAccessToken -> {
                           this.notification = new Notification(String.format("§7Acquiring Xbox XSTS token... (%s)§r", originalUsername), -1L);
                           return MicrosoftAuth.acquireXboxXstsToken(xboxAccessToken, this.executor);
                        }, this.executor).thenComposeAsync(xboxXstsData -> {
                           this.notification = new Notification(String.format("§7Acquiring Minecraft access token... (%s)§r", originalUsername), -1L);
                           return MicrosoftAuth.acquireMCAccessToken(xboxXstsData.get("Token"), xboxXstsData.get("uhs"), this.executor);
                        }, this.executor).thenComposeAsync(mcToken -> {
                           this.notification = new Notification(String.format("§7Fetching your Minecraft profile... (%s)§r", originalUsername), -1L);
                           currentAccessToken.set(mcToken);
                           return MicrosoftAuth.login(mcToken, this.executor);
                        }, this.executor);
                     }
                  }).thenCompose(Function.identity());
                  this.task = loginAttemptFuture.thenAccept(finalSession -> {
                     account.setRefreshToken(currentRefreshToken.get());
                     account.setAccessToken(finalSession.getAccessToken());
                     account.setUsername(finalSession.getName());
                     account.setTimestamp(System.currentTimeMillis());
                     SessionManager.setSession(finalSession);
                     if (this.notification == null || !this.notification.getMessage().startsWith("§aSuccessful login")) {
                        this.notification = new Notification(String.format("§aSuccessful login! (%s)§r", finalSession.getName()), 5000L);
                     }
                  }).exceptionally(ex -> {
                     Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                     this.notification = new Notification(String.format("§cLogin failed for %s: %s§r", originalUsername, cause.getMessage()), 5000L);
                     return null;
                  }).whenComplete((res, ex) -> this.updateScreen());
               } else {
                  this.notification = new Notification(String.format("§cCannot login: Account %s has no token information.§r", originalUsername), 5000L);
                  this.updateScreen();
               }
               break;
            case 1:
               Minecraft.getInstance().gui.setScreen(new GuiMicrosoftAuth(this.previousScreen));
               break;
            case 2:
               if (this.selectedAccount >= 0 && this.selectedAccount < AccountConfig.size()) {
                  AccountConfig.remove(this.selectedAccount);
                  if (this.selectedAccount >= AccountConfig.size() && AccountConfig.size() > 0) {
                     this.selectedAccount = AccountConfig.size() - 1;
                  } else if (AccountConfig.size() == 0) {
                     this.selectedAccount = -1;
                  }
               }

               this.updateScreen();
               break;
            case 3:
               Minecraft.getInstance().gui.setScreen((Screen)(this.previousScreen instanceof MainMenu ? this.previousScreen : new MainMenu()));
               break;
            case 4:
               Minecraft.getInstance().gui.setScreen(new GuiAltCracked(this));
               break;
            case 5:
               Minecraft.getInstance().gui.setScreen(new GuiSessionLogin(this));
               break;
            case 6:
            default:
               if (this.guiAccountList != null) {
                  this.guiAccountList.actionPerformed(button);
               }
               break;
            case 7:
               try {
                  JFileChooser jFileChooser = new JFileChooser() {
                     @Override
                     protected JDialog createDialog(Component parent) throws HeadlessException {
                        JDialog dialog = super.createDialog(parent);
                        dialog.setModal(true);
                        dialog.setAlwaysOnTop(true);
                        return dialog;
                     }
                  };
                  int returnVal = jFileChooser.showOpenDialog(null);
                  if (returnVal == 0) {
                     File skinFile = jFileChooser.getSelectedFile();
                     String url = "https://api.minecraftservices.com/minecraft/profile/skins";
                     Map<String, String> headers = new HashMap<>();
                     if (!skinFile.getName().endsWith(".png")) {
                        SwingUtilities.invokeLater(() -> this.notification = new Notification("Its seems that the file isn't a skin..", 2000L));
                     } else {
                        int result = JOptionPane.showConfirmDialog(null, "Is this a slim skin?", "alert", 1);
                        if (result != 2) {
                           String skinType;
                           if (result == 0) {
                              skinType = "slim";
                           } else {
                              skinType = "classic";
                           }

                           headers.put("Accept", "*/*");
                           headers.put("Authorization", "Bearer " + Minecraft.getInstance().getUser().getAccessToken());
                           headers.put("User-Agent", "MojangSharp/0.1");
                           HttpResponse response = HttpRequest.post(url).headerMap(headers, true).form("variant", skinType).form("file", skinFile).execute();
                           if (response.getStatus() != 200 && response.getStatus() != 204) {
                              SwingUtilities.invokeLater(() -> this.notification = new Notification("Failed to change skin.", 2000L));
                              Client.LOGGER.error(response);
                           } else {
                              SwingUtilities.invokeLater(() -> this.notification = new Notification("Skin changed!", 2000L));
                           }
                        }
                     }
                  }
               } catch (Exception var10) {
                  SwingUtilities.invokeLater(() -> this.notification = new Notification("Failed to change skin.", 2000L));
                  var10.printStackTrace();
               }
         }
      }
   }

   private void renderHead(double x, double y, int size, String uuid) {
      this.renderHead(x, y, size, uuid, 1.0F);
   }

   /** 圆角头像；alpha < 1 时半透明（模板只决定形状，透明度在贴图绘制时乘上去）。 */
   private void renderHead(double x, double y, int size, String uuid, float alpha) {
      if (uuid == null || uuid.isEmpty()) {
         uuid = "8667ba71-b85a-4004-af54-457a9734eed7";
      }

      StencilUtil.initStencilToWrite();
      RoundedUtil.drawRound((float)x, (float)y, size, size, 2.5F, Color.WHITE);
      StencilUtil.readStencilBuffer(1);
      RenderUtil.bindTexture(SkinUtil.getResourceLocation(uuid));
      GlStateManager.enableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, alpha);
      Gui.drawModalRectWithCustomSizedTexture((float)x, (float)y, 0.0F, 0.0F, size, size, size, size);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      StencilUtil.uninitStencilBuffer();
   }

   class GuiAccountList extends wtf.moonlight.util.render.legacy.LegacySlot {
      public GuiAccountList(Minecraft mc) {
         super(mc, GuiAccountManager.this.width, GuiAccountManager.this.height, 32, GuiAccountManager.this.height - 64, 27);
      }

      @Override
      protected int getSize() {
         return AccountConfig.size();
      }

      @Override
      protected void elementClicked(int slotIndex, boolean isDoubleClick, int mouseX, int mouseY) {
         if (slotIndex >= 0 && slotIndex < this.getSize()) {
            GuiAccountManager.this.selectedAccount = slotIndex;
            GuiAccountManager.this.updateScreen();
            if (isDoubleClick && GuiAccountManager.this.loginButton.enabled) {
               GuiAccountManager.this.actionPerformed(GuiAccountManager.this.loginButton);
            }
         }
      }

      @Override
      protected boolean isSelected(int slotIndex) {
         return slotIndex == GuiAccountManager.this.selectedAccount;
      }

      @Override
      protected int getContentHeight() {
         return this.getSize() * this.slotHeight;
      }

      @Override
      protected void drawBackground() {
         GuiAccountManager.this.drawDefaultBackground();
      }

      @Override
      protected void drawSlot(int entryID, int x, int y, int k, int mouseXIn, int mouseYIn) {
         if (entryID >= 0 && entryID < this.getSize()) {
            Account account = AccountConfig.get(entryID);
            String username = StringUtils.isBlank(account.getUsername()) ? "???" : account.getUsername();
            String accountType = "";
            String accountTypeColor = "§7";
            if (!StringUtils.isBlank(account.getRefreshToken())) {
               accountType = " (Microsoft)";
               accountTypeColor = "§9";
            } else if (!StringUtils.isBlank(account.getAccessToken())) {
               accountType = " (Token)";
               accountTypeColor = "§6";
            } else if (username.equals("???")) {
               accountTypeColor = "§7";
            }

            String displayName = String.format(
               "%s%s%s§r", SessionManager.getSession().getName().equals(username) ? "§a§l" : accountTypeColor, username, accountType
            );
            GuiAccountManager.this.drawString(GuiAccountManager.this.font, displayName, x + 30, y + 3, -1);
            String time = String.format("§8§o%s§r", GuiAccountManager.sdf.format(new Date(account.getTimestamp())));
            GuiAccountManager.this.renderHead((double)(x + 3), (double)(y + 1.0F), 21, account.getUUID());
            GuiAccountManager.this.drawString(GuiAccountManager.this.font, time, x + 30, y + 14, -1);
         }
      }
   }
}
