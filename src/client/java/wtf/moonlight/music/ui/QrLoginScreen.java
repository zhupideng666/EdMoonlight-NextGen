// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.ui;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import net.minecraft.client.Minecraft;

import net.minecraft.client.gui.screens.Screen;

import java.awt.Color;
import java.io.IOException;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.music.core.MusicCore;
import wtf.moonlight.music.core.auth.LoginManager;
import wtf.moonlight.music.core.auth.QrImage;
import wtf.moonlight.music.core.cache.ImageCache;
import wtf.moonlight.music.render.TextureBridge;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * M1 的临时扫码页（M2 并入完整面板的登录页）。打开即开始扫码，关闭时若还没登录就取消轮询。
 * 视觉沿用 Dropdown：panel() 底色、RADIUS 圆角、TEXT / TEXT_DIM 文字色。
 */
public final class QrLoginScreen extends LegacyScreen {
   private static final String QR_KEY = "music:qr";
   private static final float CARD_W = 168.0F;
   private static final float CARD_H = 212.0F;
   private static final float QR_BOX = 132.0F;
   private QrImage uploaded;
   private int qrTexture = -1;
   private long loggedInAt;

   @Override
   public void initGui() {
      MusicCore core = MusicCore.get();
      if (core == null) {
         return;
      }

      LoginManager login = core.login();
      LoginManager.State s = login.state();
      if (s != LoginManager.State.LOGGED_IN && s != LoginManager.State.QR_WAITING && s != LoginManager.State.QR_SCANNED) {
         login.startQrLogin();
      }
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      this.drawDefaultBackground();
      MusicCore core = MusicCore.get();
      float left = this.width / 2.0F - CARD_W / 2.0F;
      float top = this.height / 2.0F - CARD_H / 2.0F;
      RoundedUtil.drawRound(left, top, CARD_W, CARD_H, DropdownStyle.RADIUS, DropdownStyle.panel());
      FontRenderer title = Fonts.interSemiBold.get(16.0F);
      FontRenderer body = Fonts.interRegular.get(13.0F);
      float cx = this.width / 2.0F;
      title.drawCenteredString("网易云音乐 · 扫码登录", cx, top + 12.0F, DropdownStyle.TEXT.getRGB());
      if (core == null) {
         body.drawCenteredString("音乐模块未初始化", cx, top + CARD_H / 2.0F, DropdownStyle.TEXT_DIM.getRGB());
         return;
      }

      LoginManager login = core.login();
      float boxX = cx - QR_BOX / 2.0F;
      float boxY = top + 32.0F;
      RoundedUtil.drawRound(boxX, boxY, QR_BOX, QR_BOX, 4.0F, Color.WHITE);
      QrImage qr = login.qr();
      if (qr != null && qr != this.uploaded) {
         this.qrTexture = TextureBridge.INSTANCE.put(QR_KEY, new ImageCache.Pixels(qr.size(), qr.size(), qr.argb()), false);
         this.uploaded = qr;
      }

      if (qr != null && this.qrTexture >= 0) {
         // 按整数倍放大，模块边缘才清晰可扫
         int scale = Math.max(1, (int)((QR_BOX - 8.0F) / qr.size()));
         float side = qr.size() * scale;
         GlStateManager.enableTexture2D();
         GlStateManager.enableBlend();
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         GlStateManager.bindTexture(this.qrTexture);
         Gui.drawModalRectWithCustomSizedTexture(Math.round(cx - side / 2.0F), Math.round(boxY + QR_BOX / 2.0F - side / 2.0F), 0.0F, 0.0F, side, side, side, side);
      } else if (login.state() != LoginManager.State.LOGGED_IN) {
         body.drawCenteredString("正在获取二维码…", cx, boxY + QR_BOX / 2.0F - 4.0F, new Color(0, 0, 0, 140).getRGB());
      }

      String status;
      switch (login.state()) {
         case QR_WAITING -> status = "打开网易云音乐 App 扫一扫";
         case QR_SCANNED -> status = "已扫码，请在手机上确认登录";
         case LOGGED_IN -> status = "登录成功：" + login.account().nickname();
         default -> status = login.error() != null ? login.error() : "未登录";
      }

      body.drawCenteredString(status, cx, boxY + QR_BOX + 12.0F, DropdownStyle.TEXT.getRGB());
      String hint = login.state() == LoginManager.State.LOGGED_OUT || login.state() == LoginManager.State.EXPIRED ? "按 R 重新获取 · Esc 关闭" : "Esc 关闭";
      body.drawCenteredString(hint, cx, boxY + QR_BOX + 26.0F, DropdownStyle.TEXT_FAINT.getRGB());
      if (login.isLoggedIn()) {
         if (this.loggedInAt == 0L) {
            this.loggedInAt = System.currentTimeMillis();
         } else if (System.currentTimeMillis() - this.loggedInAt > 900L) {
            Minecraft.getInstance().gui.setScreen(null);
         }
      }
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) throws IOException {
      MusicCore core = MusicCore.get();
      if (keyCode == Keyboard.KEY_R && core != null && !core.login().isLoggedIn()) {
         core.login().startQrLogin();
         return;
      }

      super.keyTyped(typedChar, keyCode);
   }

   @Override
   public void onGuiClosed() {
      MusicCore core = MusicCore.get();
      if (core != null && !core.login().isLoggedIn()) {
         core.login().cancel();
      }
   }

   @Override
   public boolean doesGuiPauseGame() {
      return false;
   }
}
