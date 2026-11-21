package wtf.moonlight.gui.main.alt;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import java.awt.Color;
import java.awt.Component;
import java.awt.HeadlessException;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.apache.commons.lang3.StringUtils;
import wtf.moonlight.Client;
import wtf.moonlight.config.impl.AccountConfig;
import wtf.moonlight.gui.main.MainMenu;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.gui.main.OrbitList;
import wtf.moonlight.gui.main.alt.auth.Account;
import wtf.moonlight.gui.main.alt.auth.SessionManager;
import wtf.moonlight.gui.main.alt.utils.Notification;
import wtf.moonlight.util.SkinUtil;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.LegacyButton;
import wtf.moonlight.util.render.legacy.LegacyScreen;
import wtf.moonlight.util.render.legacy.LegacyTextField;

/**
 * Account manager in the out-of-world orbit language (accounts on the orbit right of the moon, no frames, dot + text),
 * with LiquidBounce's AltManager features: search, Premium Only / Favorites Only, favourites, drag to reorder,
 * Add / Direct (Cracked / Microsoft / Session, see {@link GuiAltForm}), Random and Restore.
 */
public class GuiAccountManager extends LegacyScreen {
   private static final SimpleDateFormat DATE = new SimpleDateFormat("dd.MM.yyyy HH:mm");
   private static final int LOGIN = 0;
   private static final int ADD = 1;
   private static final int DIRECT = 2;
   private static final int RANDOM = 3;
   private static final int RESTORE = 4;
   private static final int SKIN = 5;
   private static final int BACK = 6;

   private final Screen previousScreen;
   private final OrbitList orbit = new OrbitList("alt");
   private LegacyTextField search;
   private static boolean premiumOnly;
   private static boolean favoritesOnly;
   private List<Account> rendered = new ArrayList<>();
   private Account selected;
   private MenuStyle.OrbitAction loginButton;
   private MenuStyle.OrbitAction randomButton;

   // drag to reorder (LB: only while nothing is filtered out)
   private Account pressed;
   private int pressY;
   private boolean dragging;
   private long lastClick;

   /** Click areas of this frame that are not buttons: filter toggles and the row links (Favorite / Delete). */
   private final List<Hit> hits = new ArrayList<>();
   private int mouseX;
   private int mouseY;

   private record Hit(float x, float y, float w, float h, Runnable action) {
   }

   public GuiAccountManager(Screen previousScreen) {
      this.previousScreen = previousScreen;
   }

   public GuiAccountManager(Screen previousScreen, Notification notification) {
      this(previousScreen);
   }

   @Override
   public void initGui() {
      Keyboard.enableRepeatEvents(true);
      AltManager.saveInitial();
      String query = this.search == null ? "" : this.search.getText();
      this.search = new LegacyTextField(0, this.font, 16, 49, 130, 16);
      this.search.setMaxStringLength(32);
      this.search.setText(query);

      MenuStyle.OrbitAction back = new MenuStyle.OrbitAction(BACK, "Back");
      this.loginButton = new MenuStyle.OrbitAction(LOGIN, "Login");
      this.loginButton.primary = true;
      MenuStyle.OrbitAction add = new MenuStyle.OrbitAction(ADD, "Add");
      MenuStyle.OrbitAction direct = new MenuStyle.OrbitAction(DIRECT, "Direct");
      this.randomButton = new MenuStyle.OrbitAction(RANDOM, "Random");
      MenuStyle.OrbitAction restore = new MenuStyle.OrbitAction(RESTORE, "Restore");
      MenuStyle.OrbitAction skin = new MenuStyle.OrbitAction(SKIN, "Change Skin");
      for (LegacyButton b : new LegacyButton[]{back, this.loginButton, add, direct, this.randomButton, restore, skin}) {
         this.buttonList.add(b);
      }
      MenuStyle.layoutActions(back, new MenuStyle.OrbitAction[]{this.loginButton, add, direct, this.randomButton, restore, skin}, this.width, this.height);
      this.orbit.reset();
      this.updateScreen();

      // glyphs and avatars ahead of the fade-in
      List<String> texts = new ArrayList<>();
      texts.add("Account Manager");
      texts.add("Premium Only  Favorites Only  Search  Favorite  Unfavorite  Delete  Microsoft  Session  Cracked  Logged in as");
      for (Account account : AccountConfig.list()) {
         texts.add(name(account));
         if (premiumUuid(account.getUUID())) {
            SkinUtil.getResourceLocation(account.getUUID());
         }
      }
      MenuStyle.preload(texts.toArray(new String[0]));
   }

   @Override
   public void onGuiClosed() {
      Keyboard.enableRepeatEvents(false);
   }

   @Override
   public void updateScreen() {
      this.search.updateCursorCounter();
      boolean busy = AltManager.isLoggingIn();
      this.loginButton.enabled = this.selected != null && !busy;
      this.randomButton.enabled = !this.rendered.isEmpty() && !busy;
   }

   // ================================================================ helpers

   static String name(Account account) {
      return StringUtils.isBlank(account.getUsername()) ? "???" : account.getUsername();
   }

   /** Version-4 UUIDs are real Minecraft profiles; offline names get a version-3 UUID with no avatar. */
   static boolean premiumUuid(String uuid) {
      if (uuid == null) {
         return false;
      }
      String u = uuid.replace("-", "");
      return u.length() == 32 && u.charAt(12) == '4';
   }

   /** Rounded avatar; offline names and avatars still downloading show the initial on a muted tint. */
   static void head(float x, float y, float size, String uuid, String name, float alpha) {
      if (premiumUuid(uuid)) {
         SkinUtil.getResourceLocation(uuid);
         if (SkinUtil.isLoaded(uuid)) {
            RenderUtil.bindHeadTexture(SkinUtil.getResourceLocation(uuid));
            RoundedUtil.drawRoundTextured(x, y, size, size, size * 0.22F, alpha);
            return;
         }
      }
      int h = name == null ? 0 : name.hashCode();
      Color c = Color.getHSBColor((h & 0xFF) / 255.0F, 0.35F, 0.5F);
      RoundedUtil.drawRound(x, y, size, size, size * 0.22F, new Color(c.getRed(), c.getGreen(), c.getBlue(), (int)(255 * Math.max(0.0F, Math.min(1.0F, alpha)))));
      String initial = name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
      float fs = size * 0.55F;
      MenuStyle.text(initial, x + (size - MenuStyle.textWidth(initial, fs, true)) / 2.0F, y + size / 2.0F, fs, true, alpha);
   }

   /** Five-pointed star (favourite marker). */
   static void star(float cx, float cy, float r, float alpha) {
      int color = (int)(255 * Math.max(0.0F, Math.min(1.0F, alpha))) << 24 | 0xFFC428;
      float[] px = new float[10];
      float[] py = new float[10];
      for (int i = 0; i < 10; i++) {
         double a = Math.toRadians(-90 + i * 36);
         float rr = i % 2 == 0 ? r : r * 0.45F;
         px[i] = cx + (float)Math.cos(a) * rr;
         py[i] = cy + (float)Math.sin(a) * rr;
      }
      for (int i = 0; i < 10; i++) {
         int j = (i + 1) % 10;
         Draw2D.triangle(cx, cy, px[i], py[i], px[j], py[j], color);
      }
   }

   private boolean over(float x, float y, float w, float h) {
      return this.mouseX >= x && this.mouseX < x + w && this.mouseY >= y && this.mouseY < y + h;
   }

   /** A dot + text switch (filters / online UUID): the dot is lit in the accent colour while on. Returns the width. */
   static float toggle(String label, float x, float cy, boolean on, boolean hover, float alpha) {
      Color dot = on ? MenuStyle.accent() : new Color(150, 150, 160);
      MenuStyle.dot(x + 3.0F, cy, on || hover ? 2.4F : 1.6F, dot, (on ? 1.0F : hover ? 0.8F : 0.5F) * alpha);
      GlStateManager.enableTexture2D();
      return 12.0F + MenuStyle.text(label, x + 12.0F, cy, 12.0F, true, (on ? 0.95F : hover ? 0.75F : 0.5F) * alpha);
   }

   /** A small text link in a row (Favorite / Delete). */
   private float link(String label, float x, float cy, float alpha, boolean danger, Runnable action) {
      float w = MenuStyle.textWidth(label, 11.0F, true);
      boolean hover = this.over(x - 2.0F, cy - 7.0F, w + 4.0F, 14.0F);
      if (danger && hover) {
         MenuStyle.text("§c" + label, x, cy, 11.0F, true, alpha);
      } else {
         MenuStyle.text(label, x, cy, 11.0F, true, (hover ? 0.95F : 0.45F) * alpha);
      }
      if (alpha > 0.6F) {
         this.hits.add(new Hit(x - 2.0F, cy - 7.0F, w + 4.0F, 14.0F, action));
      }
      return w;
   }

   private void filter() {
      String q = this.search.getText().toLowerCase(Locale.ROOT);
      List<Account> out = new ArrayList<>();
      for (Account account : AccountConfig.list()) {
         if (premiumOnly && !account.isPremium() || favoritesOnly && !account.isFavorite()) {
            continue;
         }
         if (!q.isEmpty() && !name(account).toLowerCase(Locale.ROOT).contains(q)) {
            continue;
         }
         out.add(account);
      }
      this.rendered = out;
      if (this.selected != null && !out.contains(this.selected)) {
         this.selected = null;
      }
   }

   private boolean sortable() {
      return this.rendered.size() == AccountConfig.size();
   }

   /** Status line under the title: progress, results and errors, else the current session. */
   static String statusLine() {
      AltManager.Status status = AltManager.status();
      if (status != null && (status.progress() && AltManager.isLoggingIn() || System.currentTimeMillis() - status.time() < 5000L)) {
         return (status.error() ? "§c" : "") + status.message();
      }
      return "Logged in as " + SessionManager.getSession().getName() + "  ·  " + AltManager.currentType();
   }

   // ================================================================ drawing

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      this.mouseX = mouseX;
      this.mouseY = mouseY;
      this.hits.clear();
      this.filter();
      this.drawDefaultBackground();

      float tw = MenuStyle.textWidth("Account Manager", 20.0F, true);
      MenuStyle.title("Account Manager", 16.0F, 22.0F);
      String count = this.rendered.size() == AccountConfig.size() ? String.valueOf(AccountConfig.size()) : this.rendered.size() + " / " + AccountConfig.size();
      MenuStyle.text(count, 16.0F + tw + 10.0F, 23.0F, 13.0F, true, 0.32F);
      MenuStyle.text(statusLine(), 16.0F, 37.0F, 11.0F, false, 0.5F);

      // search + filters top right, on the title line (the orbit keeps the whole height)
      float fcy = 23.0F;
      float w2 = MenuStyle.textWidth("Favorites Only", 12.0F, true) + 12.0F;
      float w1 = MenuStyle.textWidth("Premium Only", 12.0F, true) + 12.0F;
      float fx2 = this.width - 16.0F - w2;
      float fx1 = fx2 - 14.0F - w1;
      toggle("Premium Only", fx1, fcy, premiumOnly, this.over(fx1 - 2.0F, fcy - 8.0F, w1 + 4.0F, 16.0F), 1.0F);
      this.hits.add(new Hit(fx1 - 2.0F, fcy - 8.0F, w1 + 4.0F, 16.0F, () -> premiumOnly = !premiumOnly));
      toggle("Favorites Only", fx2, fcy, favoritesOnly, this.over(fx2 - 2.0F, fcy - 8.0F, w2 + 4.0F, 16.0F), 1.0F);
      this.hits.add(new Hit(fx2 - 2.0F, fcy - 8.0F, w2 + 4.0F, 16.0F, () -> favoritesOnly = !favoritesOnly));
      this.search.width = 120;
      this.search.xPosition = (int)(fx1 - 18.0F - this.search.width);
      this.search.yPosition = (int)(fcy - 8.0F);
      this.search.drawTextBox();
      if (this.search.getText().isEmpty() && !this.search.isFocused()) {
         MenuStyle.text("Search", this.search.xPosition + 3.0F, fcy, 12.0F, false, 0.3F);
      }

      if (this.rendered.isEmpty()) {
         String empty = AccountConfig.size() == 0 ? "No accounts yet  ·  Add one below" : "No accounts match";
         MenuStyle.text(empty, this.width * 0.42F, this.height / 2.0F, 13.0F, false, 0.4F);
      }

      int sel = this.selected == null ? -1 : this.rendered.indexOf(this.selected);
      this.orbit.layout(this.rendered.size(), this.width, this.height, 52.0F, this.height - 40.0F, mouseX, mouseY);
      this.orbit.draw(sel, (i, x, cy, maxW, emph, isSelected, alpha) -> this.paintRow(this.rendered.get(i), x, cy, maxW, emph, isSelected, alpha));
      super.drawScreen(mouseX, mouseY, partialTicks);
   }

   private void paintRow(Account account, float x, float cy, float maxW, float emph, boolean isSelected, float alpha) {
      String name = name(account);
      boolean active = AltManager.isActive(account);
      boolean lifted = this.dragging && account == this.pressed;
      float head = 22.0F;
      head(x, cy - head / 2.0F, head, account.getUUID(), name, alpha * (0.65F + 0.35F * emph));
      float tx = x + head + 9.0F;
      float a = (0.55F + 0.45F * Math.max(emph, lifted ? 1.0F : 0.0F)) * alpha;
      float nw = MenuStyle.text(MenuStyle.trim(name, 15.0F, true, maxW - head - 60.0F), tx, cy - 5.5F, 15.0F, true, a);
      float after = tx + nw + 7.0F;
      if (account.isFavorite()) {
         star(after + 4.0F, cy - 6.0F, 4.2F, alpha);
         after += 12.0F;
      }
      if (active) {
         // the account in use: an accent dot after the name (as before)
         MenuStyle.dot(after + 2.0F, cy - 5.5F, 1.8F, MenuStyle.accent(), alpha);
         GlStateManager.enableTexture2D();
         after += 10.0F;
      }

      String raw = account.getUUID() == null ? "" : account.getUUID().replace("-", "");
      String uuid = raw.isEmpty() ? "" : "  ·  " + raw.substring(0, Math.min(8, raw.length())) + "…";
      String meta = account.getType() + uuid + "  ·  " + DATE.format(new Date(account.getTimestamp()));
      MenuStyle.text(MenuStyle.trim(meta, 11.0F, false, maxW - head - 8.0F), tx, cy + 7.5F, 11.0F, false, (0.3F + 0.15F * emph) * alpha);

      // hover / selected: LB's per-row Favorite and Delete as text links after the name
      if ((emph > 0.5F || isSelected) && !this.dragging) {
         float lx = after + 6.0F;
         float la = Math.min(1.0F, Math.max(emph, isSelected ? 1.0F : 0.0F)) * alpha;
         lx += this.link(account.isFavorite() ? "Unfavorite" : "Favorite", lx, cy - 5.5F, la, false, () -> AltManager.toggleFavorite(account)) + 10.0F;
         this.link("Delete", lx, cy - 5.5F, la, true, () -> {
            AltManager.remove(account);
            if (this.selected == account) {
               this.selected = null;
            }
         });
      }
   }

   // ================================================================ input

   @Override
   protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
      this.search.mouseClicked(mouseX, mouseY, mouseButton);
      if (mouseButton == 0) {
         for (int i = this.hits.size() - 1; i >= 0; i--) {
            Hit h = this.hits.get(i);
            if (mouseX >= h.x && mouseX < h.x + h.w && mouseY >= h.y && mouseY < h.y + h.h) {
               h.action.run();
               return;
            }
         }
      }
      super.mouseClicked(mouseX, mouseY, mouseButton);
      if (mouseButton != 0 || Minecraft.getInstance().gui.screen() != this) {
         return;
      }
      int i = this.orbit.hovered();
      if (this.orbit.interactive(i) && i < this.rendered.size()) {
         Account account = this.rendered.get(i);
         long now = net.minecraft.util.Util.getMillis();
         if (account == this.selected && now - this.lastClick < 250L && !AltManager.isLoggingIn()) {
            AltManager.login(account);
         }
         this.lastClick = now;
         this.selected = account;
         this.pressed = account;
         this.pressY = mouseY;
         this.dragging = false;
         this.orbit.ensureVisible(i);
      }
   }

   @Override
   protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
      if (this.pressed == null || clickedMouseButton != 0) {
         return;
      }
      if (!this.dragging && Math.abs(mouseY - this.pressY) > 5 && this.sortable()) {
         this.dragging = true;
      }
      if (this.dragging) {
         // the pressed account takes the place of the row under the mouse
         int target = this.orbit.hovered();
         int from = AccountConfig.indexOf(this.pressed);
         if (target >= 0 && target < AccountConfig.size() && target != from) {
            AccountConfig.move(from, target);
         }
      }
   }

   @Override
   protected void mouseReleased(int mouseX, int mouseY, int state) {
      super.mouseReleased(mouseX, mouseY, state);
      if (this.dragging) {
         AltManager.store();
      }
      this.pressed = null;
      this.dragging = false;
   }

   @Override
   public void handleMouseInput() {
      int wheel = Mouse.getEventDWheel();
      if (wheel != 0) {
         this.orbit.scroll(wheel > 0 ? -1 : 1);
      }
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) {
      if (keyCode == Keyboard.KEY_ESCAPE) {
         if (this.search.isFocused()) {
            this.search.setFocused(false);
         } else {
            this.actionPerformed(BACK);
         }
         return;
      }
      if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
         if (this.selected == null && this.rendered.size() == 1) {
            this.selected = this.rendered.get(0);
         }
         if (this.selected != null && !AltManager.isLoggingIn()) {
            AltManager.login(this.selected);
         }
         return;
      }
      if (keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_DOWN) {
         this.moveSelection(keyCode == Keyboard.KEY_UP ? -1 : 1);
         return;
      }
      if (!this.search.isFocused()) {
         if (keyCode == Keyboard.KEY_DELETE && this.selected != null) {
            AltManager.remove(this.selected);
            this.selected = null;
            return;
         }
         if (isKeyComboCtrlC(keyCode) && this.selected != null) {
            setClipboardString(name(this.selected));
            AltManager.post("Copied " + name(this.selected), false);
            return;
         }
         if (keyCode == Keyboard.KEY_F && isCtrlKeyDown()) {
            this.search.setFocused(true);
            return;
         }
         if (typedChar >= ' ' && typedChar != 127 && keyCode == 0) {
            // typing anywhere searches (LB Search)
            this.search.setFocused(true);
         } else {
            return;
         }
      }
      this.search.textboxKeyTyped(typedChar, keyCode);
   }

   /** Up / down select; with Ctrl the selected account moves (the old shortcut). */
   private void moveSelection(int dir) {
      if (this.rendered.isEmpty()) {
         return;
      }
      int i = this.selected == null ? (dir > 0 ? -1 : this.rendered.size()) : this.rendered.indexOf(this.selected);
      int next = Math.max(0, Math.min(this.rendered.size() - 1, i + dir));
      if (isCtrlKeyDown() && this.selected != null && this.sortable() && next != i) {
         AltManager.move(i, next);
         this.orbit.ensureVisible(next);
         return;
      }
      this.selected = this.rendered.get(next);
      this.orbit.ensureVisible(next);
   }

   @Override
   protected void actionPerformed(LegacyButton button) {
      if (button != null && button.enabled) {
         this.actionPerformed(button.id);
      }
   }

   private void actionPerformed(int id) {
      switch (id) {
         case LOGIN -> {
            if (this.selected != null) {
               AltManager.login(this.selected);
            }
         }
         case ADD -> Minecraft.getInstance().gui.setScreen(new GuiAltForm(this, false));
         case DIRECT -> Minecraft.getInstance().gui.setScreen(new GuiAltForm(this, true));
         case RANDOM -> {
            if (!this.rendered.isEmpty()) {
               Account account = this.rendered.get((int)(Math.random() * this.rendered.size()));
               this.selected = account;
               this.orbit.ensureVisible(this.rendered.indexOf(account));
               AltManager.login(account);
            }
         }
         case RESTORE -> AltManager.restoreInitial();
         case SKIN -> changeSkin();
         case BACK -> Minecraft.getInstance().gui.setScreen(this.previousScreen instanceof MainMenu ? this.previousScreen : new MainMenu());
         default -> {
         }
      }
   }

   private static void changeSkin() {
      Thread thread = new Thread(() -> {
         try {
            JFileChooser chooser = new JFileChooser() {
               @Override
               protected JDialog createDialog(Component parent) throws HeadlessException {
                  JDialog dialog = super.createDialog(parent);
                  dialog.setModal(true);
                  dialog.setAlwaysOnTop(true);
                  return dialog;
               }
            };
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) {
               return;
            }
            File skinFile = chooser.getSelectedFile();
            if (!skinFile.getName().toLowerCase(Locale.ROOT).endsWith(".png")) {
               AltManager.post("That file isn't a skin (.png)", true);
               return;
            }
            int result = JOptionPane.showConfirmDialog(null, "Is this a slim skin?", "Change Skin", JOptionPane.YES_NO_CANCEL_OPTION);
            if (result == JOptionPane.CANCEL_OPTION || result == JOptionPane.CLOSED_OPTION) {
               return;
            }
            HttpResponse response = HttpRequest.post("https://api.minecraftservices.com/minecraft/profile/skins")
               .header("Accept", "*/*")
               .header("Authorization", "Bearer " + Minecraft.getInstance().getUser().getAccessToken())
               .header("User-Agent", "MojangSharp/0.1")
               .form("variant", result == JOptionPane.YES_OPTION ? "slim" : "classic")
               .form("file", skinFile)
               .execute();
            if (response.getStatus() == 200 || response.getStatus() == 204) {
               AltManager.post("Skin changed!", false);
            } else {
               Client.LOGGER.error("[AltManager] Skin change failed: {}", response);
               AltManager.post("Failed to change skin (" + response.getStatus() + ")", true);
            }
         } catch (Exception e) {
            Client.LOGGER.error("[AltManager] Skin change failed", e);
            AltManager.post("Failed to change skin", true);
         }
      }, "EdMoonlight Skin Upload");
      thread.setDaemon(true);
      thread.start();
   }

   /** GameTest hook: select the i-th listed account (shows its Favorite / Delete links). */
   public void testSelect(int i) {
      this.filter();
      if (i >= 0 && i < this.rendered.size()) {
         this.selected = this.rendered.get(i);
      }
   }
}
