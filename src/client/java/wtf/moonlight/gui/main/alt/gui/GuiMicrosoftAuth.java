// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.gui;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import net.minecraft.client.Minecraft;

import wtf.moonlight.util.render.legacy.LegacyButton;
import net.minecraft.client.gui.screens.Screen;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.config.impl.AccountConfig;
import wtf.moonlight.gui.main.alt.GuiAccountManager;
import wtf.moonlight.gui.main.alt.auth.Account;
import wtf.moonlight.gui.main.alt.auth.MicrosoftAuth;
import wtf.moonlight.gui.main.alt.auth.SessionManager;
import wtf.moonlight.gui.main.alt.utils.Notification;

public class GuiMicrosoftAuth extends LegacyScreen {
   private String cause = null;
   private String status = null;
   private LegacyButton cancelButton = null;
   private final Screen previousScreen;
   private ExecutorService executor = null;
   private CompletableFuture<Void> task = null;
   /** 世界外：当前步骤排在月亮右侧的轨道上 */
   private final wtf.moonlight.gui.main.OrbitList orbit = new wtf.moonlight.gui.main.OrbitList("altForm");

   public GuiMicrosoftAuth(Screen previousScreen) {
      this.previousScreen = previousScreen;
   }

   @Override
   public void initGui() {
      this.buttonList.clear();
      if (wtf.moonlight.gui.main.MenuSky.active()) {
         wtf.moonlight.gui.main.MenuStyle.OrbitAction cancel = new wtf.moonlight.gui.main.MenuStyle.OrbitAction(0, "Cancel");
         this.buttonList.add(this.cancelButton = cancel);
         wtf.moonlight.gui.main.MenuStyle.layoutActions(cancel, new wtf.moonlight.gui.main.MenuStyle.OrbitAction[0], this.width, this.height);
      } else {
         this.buttonList
         .add(
            this.cancelButton = new LegacyButton(
               0, this.width / 2 - 100, this.height / 2 + this.font.lineHeight / 2 + this.font.lineHeight, "Cancel"
            )
         );
      }

      if (this.task == null) {
         if (this.executor == null) {
            this.executor = Executors.newSingleThreadExecutor();
         }

         AtomicReference<String> refreshToken = new AtomicReference<>("");
         AtomicReference<String> accessToken = new AtomicReference<>("");
         this.status = "§fCheck your browser to continue...§r";
         this.task = MicrosoftAuth.acquireMSAuthCode(this.executor)
            .thenComposeAsync(msAuthCode -> {
               this.status = "§fAcquiring Microsoft access tokens§r";
               return MicrosoftAuth.acquireMSAccessTokens(msAuthCode, this.executor);
            })
            .thenComposeAsync(msAccessTokens -> {
               this.status = "§fAcquiring Xbox access token§r";
               refreshToken.set(msAccessTokens.get("refresh_token"));
               return MicrosoftAuth.acquireXboxAccessToken(msAccessTokens.get("access_token"), this.executor);
            })
            .thenComposeAsync(xboxAccessToken -> {
               this.status = "§fAcquiring Xbox XSTS token§r";
               return MicrosoftAuth.acquireXboxXstsToken(xboxAccessToken, this.executor);
            })
            .thenComposeAsync(xboxXstsData -> {
               this.status = "§fAcquiring Minecraft access token§r";
               return MicrosoftAuth.acquireMCAccessToken(xboxXstsData.get("Token"), xboxXstsData.get("uhs"), this.executor);
            })
            .thenComposeAsync(mcToken -> {
               this.status = "§fFetching your Minecraft profile§r";
               accessToken.set(mcToken);
               return MicrosoftAuth.login(mcToken, this.executor);
            })
            .thenAccept(
               session -> {
                  this.status = null;
                  AccountConfig.add(
                     new Account(
                        refreshToken.get(), accessToken.get(), session.getName(), System.currentTimeMillis(), session.getProfileId().toString()
                     )
                  );
                  SessionManager.setSession(session);
                  this.mc
                     .gui
                     .setScreen(
                        new GuiAccountManager(this.previousScreen, new Notification(String.format("§aSuccessful login! (%s)§r", session.getName()), 5000L))
                     );
               }
            )
            .exceptionally(error -> {
               this.status = String.format("§c%s§r", error.getMessage());
               this.cause = String.format("§c%s§r", error.getCause().getMessage());
               return null;
            });
      }
   }

   @Override
   public void onGuiClosed() {
      if (this.task != null && !this.task.isDone()) {
         this.task.cancel(true);
         this.executor.shutdownNow();
      }
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      if (wtf.moonlight.gui.main.MenuSky.active()) {
         // 世界外：左上角标题；当前步骤是月亮轨道上唯一的一项，进行中时后面三颗依次亮起的小点，出错时下面一行原因
         wtf.moonlight.gui.main.MenuSky.drawScene(this.width, this.height);
         wtf.moonlight.gui.main.MenuStyle.formHeader("Microsoft Login", null);
         this.orbit.layout(1, this.width, this.height, 52.0F, this.height - 40.0F, mouseX, mouseY);
         this.orbit.draw(0, (i, x, cy, maxW, emph, selected, alpha) -> {
            String st = this.status != null ? this.status : "";
            boolean running = this.task != null && !this.task.isDone();
            float w = wtf.moonlight.gui.main.MenuStyle.text(wtf.moonlight.gui.main.MenuStyle.trim(st, 15.0F, true, maxW - 26.0F), x, this.cause != null ? cy - 5.5F : cy, 15.0F, true, 0.9F * alpha);
            if (running) {
               long phase = net.minecraft.util.Util.getMillis() / 300L % 3L;
               for (int d = 0; d < 3; d++) {
                  wtf.moonlight.gui.main.MenuStyle.dot(x + w + 8.0F + d * 6.0F, cy, 1.3F, java.awt.Color.WHITE, (d == phase ? 0.7F : 0.2F) * alpha);
               }

               wtf.moonlight.util.render.legacy.GlStateManager.enableTexture2D();
            }

            if (this.cause != null) {
               wtf.moonlight.gui.main.MenuStyle.text(wtf.moonlight.gui.main.MenuStyle.trim(this.cause, 11.0F, false, maxW), x, cy + 7.5F, 11.0F, false, 0.6F * alpha);
            }
         });
         super.drawScreen(mouseX, mouseY, partialTicks);
         return;
      }

      this.drawDefaultBackground();
      this.drawCenteredString(
         this.font,
         "Microsoft Authentication",
         this.width / 2,
         this.height / 2 - this.font.lineHeight / 2 - this.font.lineHeight * 2,
         11184810
      );
      if (this.status != null) {
         this.drawCenteredString(this.font, this.status, this.width / 2, this.height / 2 - this.font.lineHeight / 2, -1);
      }

      if (this.cause != null) {
         String causeText = this.cause;
         Gui.drawRect(
            0, this.height - 2 - this.font.lineHeight - 3, 3 + this.font.width(causeText) + 3, this.height, 1677721600
         );
         this.drawString(this.font, this.cause, 3, this.height - 2 - this.font.lineHeight, -1);
      }

      super.drawScreen(mouseX, mouseY, partialTicks);
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) {
      if (keyCode == wtf.moonlight.util.input.Keyboard.KEY_ESCAPE) {
         this.actionPerformed(this.cancelButton);
      }
   }

   @Override
   protected void actionPerformed(LegacyButton button) {
      if (button != null && button.id == 0) {
         Minecraft.getInstance().gui.setScreen(new GuiAccountManager(this.previousScreen));
      }
   }
}
