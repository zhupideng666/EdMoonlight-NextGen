// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.gui;
import wtf.moonlight.gui.main.alt.auth.SessionManager;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.RenderUtil;

import wtf.moonlight.util.render.legacy.LegacyButton;
import wtf.moonlight.util.render.legacy.LegacyTextField;
import net.minecraft.client.gui.screens.Screen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.util.EntityUtils;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.config.impl.AccountConfig;
import wtf.moonlight.gui.main.alt.GuiAccountManager;
import wtf.moonlight.gui.main.alt.auth.Account;
import wtf.moonlight.gui.main.alt.elixir.account.MicrosoftAccount;
import wtf.moonlight.gui.main.alt.elixir.compat.Session;

public class GuiSessionLogin extends LegacyScreen {
   private String status = null;
   private LegacyButton cancelButton = null;
   private final Screen previousScreen;
   private LegacyTextField sessionField = null;
   /** 世界外：输入框排在月亮右侧的轨道上 */
   private final wtf.moonlight.gui.main.OrbitList orbit = new wtf.moonlight.gui.main.OrbitList("altForm");

   public GuiSessionLogin(Screen previousScreen) {
      this.previousScreen = previousScreen;
   }

   @Override
   public void initGui() {
      Keyboard.enableRepeatEvents(true);
      if (wtf.moonlight.gui.main.MenuSky.active()) {
         // 位置每帧由轨道给出（MenuStyle.orbitField），这里先放在屏幕外
         this.sessionField = new LegacyTextField(1, this.font, -10000, 0, 260, 18);
         this.orbit.reset();
         this.sessionField.setMaxStringLength(32767);
         this.sessionField.setFocused(true);
         this.buttonList.clear();
         wtf.moonlight.gui.main.MenuStyle.OrbitAction login = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(1, "Login");
         wtf.moonlight.gui.main.MenuStyle.OrbitAction cancel = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(0, "Cancel");
         login.primary = true;
         // Login 必须是第一个：回车键取的是 buttonList 的第一个
         this.buttonList.add(login);
         this.buttonList.add(this.cancelButton = cancel);
         wtf.moonlight.gui.main.MenuStyle.layoutActions(cancel, new wtf.moonlight.gui.main.MenuStyle.OrbitAction[]{login}, this.width, this.height);
         return;
      }

      this.sessionField = new LegacyTextField(1, this.font, this.width / 2 - 100, this.height / 2, 200, 20);
      this.sessionField.setMaxStringLength(32767);
      this.sessionField.setFocused(true);
      this.buttonList.clear();
      this.buttonList.add(new LegacyButton(1, this.width / 2 - 100, this.height / 2 + 35, "Login"));
      this.buttonList.add(this.cancelButton = new LegacyButton(0, this.width / 2 - 100, this.height / 2 + 65, "Cancel"));
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      if (wtf.moonlight.gui.main.MenuSky.active()) {
         wtf.moonlight.gui.main.MenuSky.drawScene(this.width, this.height);
         wtf.moonlight.gui.main.MenuStyle.formHeader("Token Login", this.status != null ? this.status : "Paste an access token or a Microsoft refresh token (M.C...)");
         this.orbit.layout(1, this.width, this.height, 52.0F, this.height - 40.0F, mouseX, mouseY);
         this.orbit.draw(0, (i, x, cy, maxW, emph, selected, alpha) -> wtf.moonlight.gui.main.MenuStyle.orbitField(this.sessionField, "Token", x, cy, maxW, emph, alpha, 280.0F));
         super.drawScreen(mouseX, mouseY, partialTicks);
         return;
      }

      this.drawDefaultBackground();
      super.drawScreen(mouseX, mouseY, partialTicks);
      this.sessionField.drawTextBox();
      if (this.status != null) {
         RenderUtil.drawVanillaShadow(this.font, this.status, this.width / 2.0F - 100.0F, this.height / 2.0F - 20.0F, -1);
      }
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) {
      this.sessionField.textboxKeyTyped(typedChar, keyCode);
      if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_RETURN && this.sessionField.isFocused()) {
         this.actionPerformed(this.buttonList.iterator().next());
      }

      if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_ESCAPE) {
         this.actionPerformed(this.cancelButton);
      }
   }

   @Override
   protected void actionPerformed(LegacyButton button) {
      if (button != null && button.id == 0) {
         Minecraft.getInstance().gui.setScreen(new GuiAccountManager(this.previousScreen));
      }

      if (button != null && button.id == 1) {
         String type = "";

         try {
            String token = this.sessionField.getText();
            if (token.startsWith("M.C")) {
               type = "Refresh Token";
               MicrosoftAccount microsoftAccount = MicrosoftAccount.buildFromRefreshToken(token, MicrosoftAccount.AuthMethod.TOKENLOGIN);
               Session customSession = microsoftAccount.getSession();
               net.minecraft.client.User mcSession = SessionManager.create(
                  customSession.getUsername(), customSession.getUuid(), customSession.getToken(), "mojang"
               );
               SessionManager.setSession(mcSession);
               if (customSession.getUsername() != null) {
                  this.status = "§2Logged in as " + customSession.getUsername();
               }

               Account sessionAccount = new Account(
                  token, customSession.getToken(), customSession.getUsername(), System.currentTimeMillis(), customSession.getUuid()
               );
               AccountConfig.add(sessionAccount);
            } else {
               type = "Access Token";
               String[] playerInfo = getProfileInfo(token);
               SessionManager.setSession(SessionManager.create(playerInfo[0], playerInfo[1], token, "mojang"));
               this.status = "§2Logged in as " + playerInfo[0];
               Account sessionAccount = new Account("", token, playerInfo[0], System.currentTimeMillis(), playerInfo[1]);
               AccountConfig.add(sessionAccount);
            }
         } catch (Exception var8) {
            this.status = "§4Invalid token (" + type + ")";
            var8.printStackTrace();
         }
      }
   }

   public static String[] getProfileInfo(String token) throws IOException {
      CloseableHttpClient client = HttpClients.createDefault();
      HttpGet request = new HttpGet("https://api.minecraftservices.com/minecraft/profile");
      request.setHeader("Authorization", "Bearer " + token);
      CloseableHttpResponse response = client.execute(request);
      String jsonString = EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8);
      JsonObject jsonObject = new JsonParser().parse(jsonString).getAsJsonObject();
      String IGN = jsonObject.get("name").getAsString();
      String UUID = jsonObject.get("id").getAsString();
      return new String[]{IGN, UUID};
   }
}
