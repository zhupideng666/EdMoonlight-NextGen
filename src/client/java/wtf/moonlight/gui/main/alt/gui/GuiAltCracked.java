// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.gui;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import net.minecraft.client.Minecraft;

import net.minecraft.ChatFormatting;
import wtf.moonlight.util.render.legacy.LegacyButton;
import wtf.moonlight.util.render.legacy.LegacyTextField;
import net.minecraft.client.gui.screens.Screen;

import java.io.IOException;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.gui.main.alt.utils.AltLoginThread;
import wtf.moonlight.gui.main.alt.utils.PasswordField;

public final class GuiAltCracked extends LegacyScreen {
   private PasswordField password;
   private final Screen previousScreen;
   private AltLoginThread thread;
   private LegacyTextField username;
   /** 世界外：两个输入框排在月亮右侧的轨道上 */
   private final wtf.moonlight.gui.main.OrbitList orbit = new wtf.moonlight.gui.main.OrbitList("altForm");

   public GuiAltCracked(Screen previousScreen) {
      this.previousScreen = previousScreen;
   }

   @Override
   protected void actionPerformed(LegacyButton button) {
      switch (button.id) {
         case 0:
            this.thread = new AltLoginThread(this.username.getText(), this.password.getText());
            this.thread.start();
            break;
         case 1:
            Minecraft.getInstance().gui.setScreen(this.previousScreen);
      }
   }

   @Override
   public void drawScreen(int x2, int y2, float partialTicks) {
      if (wtf.moonlight.gui.main.MenuSky.active()) {
         // 世界外：夜空场景，左上角标题和登录状态，中间一列输入框（上方是"点 + 字段名"），底部是"点 + 文字"操作
         wtf.moonlight.gui.main.MenuSky.drawScene(this.width, this.height);
         wtf.moonlight.gui.main.MenuStyle.formHeader("Alt Login", this.thread == null ? "Idle..." : this.thread.getStatus());
         this.orbit.layout(2, this.width, this.height, 52.0F, this.height - 40.0F, x2, y2);
         this.orbit.draw(this.password.isFocused() ? 1 : 0, (i, x, cy, maxW, emph, selected, alpha) -> {
            if (i == 0) {
               wtf.moonlight.gui.main.MenuStyle.orbitField(this.username, "Username / E-Mail", x, cy, maxW, emph, alpha, 220.0F);
            } else {
               wtf.moonlight.gui.main.MenuStyle.orbitField(this.password, "Password  \u00b7  leave empty for an offline name", x, cy, maxW, emph, alpha, 220.0F);
            }
         });
         super.drawScreen(x2, y2, partialTicks);
         return;
      }

      this.drawDefaultBackground();
      this.username.drawTextBox();
      this.password.drawTextBox();
      this.drawCenteredString(Minecraft.getInstance().font, "Alt Login", this.width / 2, 20.0F, -1);
      this.drawCenteredString(
         Minecraft.getInstance().font, this.thread == null ? ChatFormatting.GRAY + "Idle..." : this.thread.getStatus(), this.width / 2, 29.0F, -1
      );
      if (this.username.getText().isEmpty()) {
         this.drawString(Minecraft.getInstance().font, "Username / E-Mail", this.width / 2 - 96, 66, -7829368);
      }

      if (this.password.getText().isEmpty()) {
         this.drawString(Minecraft.getInstance().font, "Password", this.width / 2 - 96, 106, -7829368);
      }

      super.drawScreen(x2, y2, partialTicks);
   }

   @Override
   public void initGui() {
      if (wtf.moonlight.gui.main.MenuSky.active()) {
         wtf.moonlight.gui.main.MenuStyle.OrbitAction login = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(0, "Login");
         wtf.moonlight.gui.main.MenuStyle.OrbitAction back = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(1, "Back");
         login.primary = true;
         // Login 必须是 buttonList 的第一个：回车键取的是 buttonList.get(0)
         this.buttonList.add(login);
         this.buttonList.add(back);
         wtf.moonlight.gui.main.MenuStyle.layoutActions(back, new wtf.moonlight.gui.main.MenuStyle.OrbitAction[]{login}, this.width, this.height);
         // 位置每帧由轨道给出（MenuStyle.orbitField），这里先放在屏幕外
         this.username = new LegacyTextField(0, Minecraft.getInstance().font, -10000, 0, 220, 18);
         this.password = new PasswordField(20, Minecraft.getInstance().font, -10000, 0, 220, 18);
         this.orbit.reset();
         this.username.setFocused(true);
         Keyboard.enableRepeatEvents(true);
         return;
      }

      int y = this.height / 4 + 24;
      this.buttonList.add(new LegacyButton(0, this.width / 2 - 100, y + 72 + 12, "Login"));
      this.buttonList.add(new LegacyButton(1, this.width / 2 - 100, y + 72 + 12 + 24, "Back"));
      this.username = new LegacyTextField(y, Minecraft.getInstance().font, this.width / 2 - 100, 60, 200, 20);
      this.password = new PasswordField(20, Minecraft.getInstance().font, this.width / 2 - 100, 100, 200, 20);
      this.username.setFocused(true);
      Keyboard.enableRepeatEvents(true);
   }

   @Override
   protected void keyTyped(char character, int key) {
      try {
         super.keyTyped(character, key);
      } catch (IOException var4) {
      }

      if (character == '\t') {
         if (!this.username.isFocused() && !this.password.isFocused()) {
            this.username.setFocused(true);
         } else {
            this.username.setFocused(this.password.isFocused());
            this.password.setFocused(!this.username.isFocused());
         }
      }

      if (character == '\r') {
         this.actionPerformed(this.buttonList.get(0));
      }

      this.username.textboxKeyTyped(character, key);
      this.password.textboxKeyTyped(character, key);
   }

   @Override
   public void mouseClicked(int x2, int y2, int button) {
      try {
         super.mouseClicked(x2, y2, button);
      } catch (IOException var5) {
      }

      this.username.mouseClicked(x2, y2, button);
      this.password.mouseClicked(x2, y2, button);
   }

   @Override
   public void onGuiClosed() {
      Keyboard.enableRepeatEvents(false);
   }

   @Override
   public void updateScreen() {
      this.username.updateCursorCounter();
      this.password.updateCursorCounter();
   }
}
