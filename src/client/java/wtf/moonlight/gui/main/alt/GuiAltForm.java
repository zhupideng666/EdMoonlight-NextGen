package wtf.moonlight.gui.main.alt;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.gui.main.OrbitList;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.LegacyButton;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import wtf.moonlight.util.render.legacy.LegacyTextField;

/**
 * LiquidBounce's Add Account / Direct Login modals as an orbit form page: tabs (Cracked / Microsoft / Session) are
 * dot + text under the title, the fields sit on the orbit, the actions on the bottom row.
 */
public class GuiAltForm extends LegacyScreen {
   private static final int SUBMIT = 0;
   private static final int CANCEL = 1;
   private static final int RANDOM = 2;
   private static final int COPY_URL = 3;

   private final GuiAccountManager parent;
   private final boolean direct;
   private final String[] tabs;
   private int tab;
   private final OrbitList orbit = new OrbitList("altForm");
   private LegacyTextField username;
   private LegacyTextField token;
   private boolean online;
   private boolean busy;
   private int mouseX;
   private int mouseY;
   private final List<float[]> tabHits = new ArrayList<>();

   public GuiAltForm(GuiAccountManager parent, boolean direct) {
      this.parent = parent;
      this.direct = direct;
      this.tabs = direct ? new String[]{"Cracked", "Session"} : new String[]{"Cracked", "Microsoft", "Session"};
   }

   private String current() {
      return this.tabs[this.tab];
   }

   @Override
   public void initGui() {
      Keyboard.enableRepeatEvents(true);
      if (this.username == null) {
         // positions come from the orbit every frame (MenuStyle.orbitField); off screen until then
         this.username = new LegacyTextField(0, this.font, -10000, 0, 220, 18);
         this.username.setMaxStringLength(16);
         this.token = new LegacyTextField(1, this.font, -10000, 0, 280, 18);
         this.token.setMaxStringLength(32767);
      }
      this.orbit.reset();
      this.buildActions();
      this.focusTab();
      MenuStyle.preload("Add Account", "Direct Login", "Cracked Microsoft Session Username Use online UUID Random Link Account Copy URL Reopen Browser");
   }

   private void focusTab() {
      this.username.setFocused("Cracked".equals(this.current()));
      this.token.setFocused("Session".equals(this.current()));
   }

   private void buildActions() {
      this.buttonList.clear();
      String label = switch (this.current()) {
         case "Microsoft" -> AltManager.microsoftRunning() ? "Reopen Browser" : "Link Account";
         default -> this.direct ? "Login" : "Add Account";
      };
      MenuStyle.OrbitAction submit = new MenuStyle.OrbitAction(SUBMIT, label);
      submit.primary = true;
      MenuStyle.OrbitAction cancel = new MenuStyle.OrbitAction(CANCEL, "Cancel");
      List<MenuStyle.OrbitAction> right = new ArrayList<>();
      right.add(submit);
      if ("Cracked".equals(this.current())) {
         right.add(new MenuStyle.OrbitAction(RANDOM, "Random Name"));
      } else if ("Microsoft".equals(this.current())) {
         right.add(new MenuStyle.OrbitAction(COPY_URL, "Copy URL"));
      }
      // submit first: it is also what Enter does
      this.buttonList.addAll(right);
      this.buttonList.add(cancel);
      MenuStyle.layoutActions(cancel, right.toArray(new MenuStyle.OrbitAction[0]), this.width, this.height);
   }

   private void switchTab(int tab) {
      if (tab == this.tab) {
         return;
      }
      this.tab = tab;
      this.orbit.replay();
      this.buildActions();
      this.focusTab();
   }

   @Override
   public void updateScreen() {
      this.username.updateCursorCounter();
      this.token.updateCursorCounter();
      for (LegacyButton b : this.buttonList) {
         if (b.id == SUBMIT) {
            b.enabled = !this.busy && switch (this.current()) {
               case "Cracked" -> !this.username.getText().trim().isEmpty();
               case "Session" -> !this.token.getText().trim().isEmpty();
               default -> true;
            };
            if ("Microsoft".equals(this.current())) {
               b.displayString = AltManager.microsoftRunning() ? "Reopen Browser" : "Link Account";
            }
         }
      }
   }

   @Override
   public void onGuiClosed() {
      Keyboard.enableRepeatEvents(false);
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      this.mouseX = mouseX;
      this.mouseY = mouseY;
      this.drawDefaultBackground();
      MenuStyle.formHeader(this.direct ? "Direct Login" : "Add Account", GuiAccountManager.statusLine());

      // tabs: dot + text, the open one lit
      this.tabHits.clear();
      float tx = 16.0F;
      float tcy = 57.0F;
      for (int i = 0; i < this.tabs.length; i++) {
         float w = MenuStyle.textWidth(this.tabs[i], 12.0F, true) + 12.0F;
         boolean hover = mouseX >= tx - 2.0F && mouseX < tx + w + 2.0F && mouseY >= tcy - 8.0F && mouseY < tcy + 8.0F;
         GuiAccountManager.toggle(this.tabs[i], tx, tcy, i == this.tab, hover, 1.0F);
         this.tabHits.add(new float[]{tx - 2.0F, tcy - 8.0F, w + 4.0F, 16.0F, i});
         tx += w + 16.0F;
      }

      int rows = switch (this.current()) {
         case "Cracked" -> 2;
         default -> 1;
      };
      this.orbit.layout(rows, this.width, this.height, 72.0F, this.height - 40.0F, mouseX, mouseY);
      int focused = this.username.isFocused() ? 0 : -1;
      this.orbit.draw(focused, (i, x, cy, maxW, emph, selected, alpha) -> {
         switch (this.current()) {
            case "Cracked" -> {
               if (i == 0) {
                  MenuStyle.orbitField(this.username, "Username", x, cy, maxW, emph, alpha, 220.0F);
               } else {
                  float lw = MenuStyle.text("Use online UUID", x, cy - 5.5F, 14.0F, true, (0.6F + 0.4F * emph) * alpha);
                  if (this.online) {
                     java.awt.Color c = MenuStyle.accent();
                     MenuStyle.dot(x + lw + 10.0F, cy - 5.5F, 2.2F, c, alpha);
                     GlStateManager.enableTexture2D();
                  }
                  MenuStyle.text(this.online ? "On" : "Off", x + lw + (this.online ? 17.0F : 8.0F), cy - 5.5F, 14.0F, true, (this.online ? 0.95F : 0.4F) * alpha);
                  MenuStyle.text("Real UUID and skin of that name  ·  click to switch", x, cy + 7.5F, 11.0F, false, 0.35F * alpha);
               }
            }
            case "Microsoft" -> {
               boolean running = AltManager.microsoftRunning();
               String st = running ? "Finish the login in your browser" : "Link Account opens the Microsoft login page";
               float w = MenuStyle.text(MenuStyle.trim(st, 15.0F, true, maxW - 26.0F), x, cy - 5.5F, 15.0F, true, 0.9F * alpha);
               if (running) {
                  long phase = net.minecraft.util.Util.getMillis() / 300L % 3L;
                  for (int d = 0; d < 3; d++) {
                     MenuStyle.dot(x + w + 8.0F + d * 6.0F, cy - 5.5F, 1.3F, java.awt.Color.WHITE, (d == phase ? 0.7F : 0.2F) * alpha);
                  }
                  GlStateManager.enableTexture2D();
               }
               MenuStyle.text("Copy URL to log in from another browser", x, cy + 7.5F, 11.0F, false, 0.4F * alpha);
            }
            default -> MenuStyle.orbitField(this.token, "Session ID  ·  access token or Microsoft refresh token (M.C…)", x, cy, maxW, emph, alpha, 280.0F);
         }
      });
      super.drawScreen(mouseX, mouseY, partialTicks);
   }

   @Override
   protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
      if (mouseButton == 0) {
         for (float[] h : this.tabHits) {
            if (mouseX >= h[0] && mouseX < h[0] + h[2] && mouseY >= h[1] && mouseY < h[1] + h[3]) {
               this.switchTab((int)h[4]);
               return;
            }
         }
      }
      this.username.mouseClicked(mouseX, mouseY, mouseButton);
      this.token.mouseClicked(mouseX, mouseY, mouseButton);
      if (mouseButton == 0 && "Cracked".equals(this.current())) {
         int i = this.orbit.hovered();
         if (i == 1 && this.orbit.interactive(1)) {
            this.online = !this.online;
            return;
         }
      }
      super.mouseClicked(mouseX, mouseY, mouseButton);
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) {
      if (keyCode == Keyboard.KEY_ESCAPE) {
         this.close();
         return;
      }
      if (keyCode == Keyboard.KEY_TAB) {
         this.switchTab((this.tab + (isShiftKeyDown() ? this.tabs.length - 1 : 1)) % this.tabs.length);
         return;
      }
      if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
         this.updateScreen();
         LegacyButton submit = this.buttonList.get(0);
         if (submit.enabled) {
            this.actionPerformed(submit);
         }
         return;
      }
      if (this.username.isFocused()) {
         this.username.textboxKeyTyped(typedChar, keyCode);
      } else if (this.token.isFocused()) {
         this.token.textboxKeyTyped(typedChar, keyCode);
      }
   }

   private void close() {
      Minecraft.getInstance().gui.setScreen(this.parent);
   }

   /** Called from the login / add result: back to the list on success (if this page is still open). */
   private void done(boolean ok) {
      this.busy = false;
      if (ok && Minecraft.getInstance().gui.screen() == this) {
         this.close();
      }
   }

   @Override
   protected void actionPerformed(LegacyButton button) {
      if (button == null || !button.enabled) {
         return;
      }
      switch (button.id) {
         case CANCEL -> this.close();
         case RANDOM -> {
            this.username.setText(AltManager.randomUsername());
            this.username.setFocused(true);
         }
         case COPY_URL -> AltManager.addMicrosoft(false, this::done);
         case SUBMIT -> {
            switch (this.current()) {
               case "Cracked" -> {
                  String name = this.username.getText().trim();
                  if (this.direct) {
                     AltManager.loginCracked(name, this.online);
                     if (!name.isEmpty() && name.length() <= 16) {
                        this.close();
                     }
                  } else {
                     this.busy = true;
                     AltManager.addCracked(name, this.online, this::done);
                  }
               }
               case "Microsoft" -> AltManager.addMicrosoft(true, this::done);
               default -> {
                  String t = this.token.getText().trim();
                  if (this.direct) {
                     AltManager.loginSession(t);
                     this.close();
                  } else {
                     this.busy = true;
                     AltManager.addSession(t, this::done);
                  }
               }
            }
         }
         default -> {
         }
      }
   }

   /** GameTest hook. */
   public void testTab(int tab) {
      this.switchTab(tab);
   }
}
