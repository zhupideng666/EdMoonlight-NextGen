package wtf.moonlight.gui.main.vanilla;

import com.google.common.collect.Lists;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.LanServer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import wtf.moonlight.gui.main.MenuSky;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.gui.main.OrbitList;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 1.8 GuiMultiplayer out of world: the servers on the moon's orbit (icon, name, MOTD, player count and a ping dot,
 * LAN worlds and the LAN scan line after them), "Multiplayer" at the top left, the protocol button (ViaFabricPlus) at
 * the top right, Back at the bottom left and Join / Add / Direct / Refresh / Delete / Edit from the bottom right.
 * Click selects (the vanilla buttons follow the selection), double click joins, the wheel turns the orbit.
 */
public final class MultiplayerPage extends OrbitWidgetPage {
   private static final float ICON = 22.0F;
   private final JoinMultiplayerScreen multi;
  /** Widgets that are not part of the vanilla footer (ViaFabricPlus button): top right */
   private final List<AbstractWidget> corner = new ArrayList<>();
   private Object lastSelected;
   private int preloaded = -1;
   private int lastClicked = -1;

   public MultiplayerPage(JoinMultiplayerScreen screen) {
      super(screen, new OrbitList("multi"));
      this.multi = screen;
   }

   private List<ServerSelectionList.Entry> entries() {
      ServerSelectionList list = wtf.moonlight.gui.ext.MultiplayerScreenExt.of(this.multi).ed$list();
      return list == null ? List.of() : list.children();
   }

  // ---------------------------------------------------------------- widgets

   @Override
   protected void sort(List<AbstractWidget> listWidgets, List<AbstractWidget> direct) {
      this.rows.clear();
      this.barLeft.clear();
      this.barRight.clear();
      this.corner.clear();
  // 1.8 order from the right: join, add, direct, refresh, delete, edit
      String[] keys = {"selectServer.select", "selectServer.add", "selectServer.direct", "selectServer.refresh", "selectServer.delete", "selectServer.edit"};
      AbstractWidget[] right = new AbstractWidget[keys.length];
      List<AbstractWidget> other = new ArrayList<>();
      for (AbstractWidget w : direct) {
         if (w instanceof StringWidget) {
            continue;
         }

         if (isBack(w)) {
            this.barLeft.add(w);
            continue;
         }

         int k = -1;
         String text = w.getMessage().getString();
         for (int i = 0; i < keys.length; i++) {
            if (right[i] == null && (i == 0 ? w == wtf.moonlight.gui.ext.MultiplayerScreenExt.of(this.multi).ed$selectButton() : text.equals(Component.translatable(keys[i]).getString()))) {
               k = i;
               break;
            }
         }

         if (k >= 0) {
            right[k] = w;
         } else {
            other.add(w);
         }
      }

      for (AbstractWidget w : right) {
         if (w != null) {
            this.barRight.add(w);
         }
      }

      this.corner.addAll(other);
   }

  // ---------------------------------------------------------------- orbit

   @Override
   protected int count() {
      return this.entries().size();
   }

   @Override
   protected boolean isHeader(int i) {
  // 「正在扫描局域网」与局域网标题是分组行，不是条目：不编号、不可点
      List<ServerSelectionList.Entry> entries = this.entries();
      return i >= 0 && i < entries.size() && entries.get(i) instanceof ServerSelectionList.LANHeader;
   }

   @Override
   protected int selectedRow() {
      ServerSelectionList list = wtf.moonlight.gui.ext.MultiplayerScreenExt.of(this.multi).ed$list();
      return list == null ? -1 : this.entries().indexOf(list.getSelected());
   }

   @Override
   protected void drawOrbit(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      List<ServerSelectionList.Entry> entries = this.entries();
  // 1.8 prepareEntries: every server pings and uploads its icon, not only the ones on the visible part of the orbit
      for (ServerSelectionList.Entry e : entries) {
         if (e instanceof ServerSelectionList.OnlineServerEntry online) {
            wtf.moonlight.gui.ext.OnlineServerEntryExt.of(online).ed$prepare();
         }
      }

      if (this.preloaded != entries.size()) {
         this.preloaded = entries.size();
         List<String> texts = new ArrayList<>();
         texts.add(this.screen.getTitle().getString());
         texts.add(Component.translatable("lanServer.scanning").getString());
         texts.add(Component.translatable("lanServer.title").getString());
         for (ServerSelectionList.Entry e : entries) {
            if (e instanceof ServerSelectionList.OnlineServerEntry online) {
               texts.add(online.getServerData().name);
            }
         }

         MenuStyle.preload(texts.toArray(new String[0]));
      }

  // keyboard up / down: turn the selection into view
      ServerSelectionList list = wtf.moonlight.gui.ext.MultiplayerScreenExt.of(this.multi).ed$list();
      Object selected = list == null ? null : list.getSelected();
      if (selected != this.lastSelected) {
         this.lastSelected = selected;
         this.orbit.ensureVisible(this.selectedRow());
      }

      super.drawOrbit(g, mouseX, mouseY, partialTick);
   }

   @Override
   protected void paintRow(GuiGraphicsExtractor g, int i, float x, float cy, float maxW, float emph, float alpha, int mouseX, int mouseY, float partialTick) {
      List<ServerSelectionList.Entry> entries = this.entries();
      if (i >= entries.size()) {
         return;
      }

      ServerSelectionList.Entry e = entries.get(i);
      if (e instanceof ServerSelectionList.OnlineServerEntry online) {
         this.paintServer(g, online, x, cy, maxW, emph, alpha, mouseX, mouseY);
      } else if (e instanceof ServerSelectionList.NetworkServerEntry lan) {
         paintLan(wtf.moonlight.gui.ext.LanServerEntryExt.of(lan).ed$lanServer(), x, cy, maxW, emph, alpha);
      } else if (e instanceof ServerSelectionList.LANHeader) {
         paintScanning(Component.translatable("lanServer.scanning").getString(), x, cy, alpha);
      }
   }

  /** 1.8 ServerListEntryNormal.drawOrbit: icon, name, MOTD under it, player count and ping dot at the right end. */
   private void paintServer(GuiGraphicsExtractor g, ServerSelectionList.OnlineServerEntry entry, float x, float cy, float maxW, float emph, float alpha, int mouseX, int mouseY) {
      Minecraft mc = Minecraft.getInstance();
      ServerData server = entry.getServerData();
      ServerData.State state = server.state();
      boolean incompatible = state == ServerData.State.INCOMPATIBLE;
      int ia = (int)(255.0F * alpha * (0.6F + 0.4F * emph));
      if (ia > 0) {
         RenderUtil.drawImage(wtf.moonlight.gui.ext.OnlineServerEntryExt.of(entry).ed$icon(), x, cy - ICON / 2.0F, x + ICON, cy + ICON / 2.0F, ia << 24 | 0xFFFFFF);
      }

      float tx = x + ICON + 8.0F;
      float right = x + maxW;
      float rs = MenuStyle.scale();
      String pop = incompatible ? ChatFormatting.DARK_RED + server.version.getString() : legacy(server.status);
      float pw = MenuStyle.textWidth(pop, MenuStyle.metaSize(), false);
  // ping dot: green < 150 ms, yellow < 600, red slower / unreachable; a breathing grey dot while pinging
      Color c;
      float da = 0.9F;
      Component tip;
      if (incompatible) {
         c = new Color(235, 95, 95);
         tip = Component.translatable("multiplayer.status.incompatible");
      } else if (state == ServerData.State.INITIAL || state == ServerData.State.PINGING) {
         c = new Color(160, 165, 180);
         da = 0.35F + 0.4F * (float)(0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 160.0));
         tip = Component.translatable("multiplayer.status.pinging");
      } else if (state == ServerData.State.UNREACHABLE) {
         c = new Color(235, 95, 95);
         tip = Component.translatable("multiplayer.status.no_connection");
      } else {
         long ping = server.ping;
         c = ping < 150L ? new Color(110, 220, 150) : (ping < 600L ? new Color(235, 205, 105) : new Color(235, 95, 95));
         tip = Component.translatable("multiplayer.status.ping", ping);
      }

      float dotX = right - 3.0F;
      float nameY = cy + MenuStyle.ROW_TITLE_DY * rs;
      MenuStyle.dot(dotX, nameY, 2.0F, c, da * alpha);
      MenuStyle.text(pop, dotX - 8.0F - pw, nameY, MenuStyle.metaSize(), false, 0.4F * alpha);
      float nameMax = dotX - 8.0F - pw - 10.0F - tx;
      float a = (0.55F + 0.45F * emph) * alpha;
      MenuStyle.text(MenuStyle.trim(server.name, MenuStyle.rowSize(), true, Math.max(20.0F, nameMax)), tx, nameY, MenuStyle.rowSize(), true, a);
  // MOTD in the vanilla font with its colours, first line only
      List<FormattedCharSequence> lines = mc.font.split(server.motd, (int)Math.max(40.0F, right - tx));
      int ma = (int)(255.0F * alpha * (0.55F + 0.35F * emph));
      if (!lines.isEmpty() && ma >= 3) {
         g.text(mc.font, lines.get(0), (int)tx, (int)(cy + 3.0F), ma << 24 | 0x9A9EAE, false);
      }

  // tooltips: ping dot -> status, player count -> player list
      if (alpha > 0.6F && mouseY >= nameY - 5.0F && mouseY <= nameY + 5.0F) {
         if (mouseX >= dotX - 5.0F && mouseX <= dotX + 5.0F) {
            g.setTooltipForNextFrame(tip, mouseX, mouseY);
         } else if (mouseX >= dotX - 8.0F - pw && mouseX <= dotX - 8.0F && !server.playerList.isEmpty()) {
            g.setTooltipForNextFrame(Lists.transform(server.playerList, Component::getVisualOrderText), mouseX, mouseY);
         }
      }
   }

  /** 1.8 ServerListEntryLanDetected.drawOrbit: title, then MOTD · address. */
   private static void paintLan(LanServer lan, float x, float cy, float maxW, float emph, float alpha) {
      Minecraft mc = Minecraft.getInstance();
      String addr = mc.options.hideServerAddress ? Component.translatable("selectServer.hiddenAddress").getString() : lan.getAddress();
      MenuStyle.text(Component.translatable("lanServer.title").getString(), x, cy + MenuStyle.ROW_TITLE_DY * MenuStyle.scale(), MenuStyle.rowSize(), true, (0.55F + 0.45F * emph) * alpha);
      String meta = lan.getMotd() + "  ·  " + addr;
      MenuStyle.text(MenuStyle.trim(meta, MenuStyle.metaSize(), false, maxW), x, cy + MenuStyle.ROW_META_DY * MenuStyle.scale(), MenuStyle.metaSize(), false, (0.3F + 0.15F * emph) * alpha);
   }

  /** 1.8 ServerListEntryLanScan.drawOrbit: a faint line and three dots lighting up in turn. */
   static void paintScanning(String text, float x, float cy, float alpha) {
      float w = MenuStyle.text(text, x, cy, MenuStyle.metaSize(), false, 0.32F * alpha);
      long phase = System.currentTimeMillis() / 300L % 3L;
      for (int d = 0; d < 3; d++) {
         MenuStyle.dot(x + w + 8.0F + d * 6.0F, cy, 1.3F, Color.WHITE, (d == phase ? 0.7F : 0.2F) * alpha);
      }
   }

  /** The component as a §-coded string for the Inter font (colours only). */
   static String legacy(Component c) {
      StringBuilder sb = new StringBuilder();
      c.visit((style, text) -> {
         TextColor color = style.getColor();
         if (color != null) {
            ChatFormatting f = nearest(color.getValue());
            sb.append(f);
         }

         sb.append(text);
         if (color != null) {
            sb.append(ChatFormatting.RESET);
         }

         return Optional.empty();
      }, Style.EMPTY);
      return sb.toString();
   }

   private static ChatFormatting nearest(int rgb) {
      ChatFormatting best = ChatFormatting.WHITE;
      long bestD = Long.MAX_VALUE;
      for (ChatFormatting f : ChatFormatting.values()) {
         TextColor legacy = TextColor.fromLegacyFormat(f);
         if (legacy == null) {
            continue;
         }

         int v = legacy.getValue();

         long dr = (v >> 16 & 255) - (rgb >> 16 & 255);
         long dg = (v >> 8 & 255) - (rgb >> 8 & 255);
         long db = (v & 255) - (rgb & 255);
         long d = dr * dr + dg * dg + db * db;
         if (d < bestD) {
            bestD = d;
            best = f;
         }
      }

      return best;
   }

  // ---------------------------------------------------------------- corner

   @Override
   protected void drawExtra(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      drawCorner(this, this.corner, g, mouseX, mouseY, partialTick);
   }

  /** Extra header widgets (protocol button, search field) at the top right, on the title's line, right to left. */
   static void drawCorner(OrbitWidgetPage page, List<AbstractWidget> widgets, GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      float rx = page.screen.width - 16.0F;
      for (AbstractWidget w : widgets) {
         if (!w.visible) {
            continue;
         }

         float bw = w instanceof EditBox ? 130.0F : Math.max(w.getWidth(), barWidth(w) + 16.0F);
         if (!MenuScreens.styled(w)) {
            bw = w.getWidth();
         }

         rx -= bw;
         float h = MenuScreens.styled(w) ? 16.0F : w.getHeight();
         float cy = MenuStyle.cornerY();
         page.place(w, rx, cy, bw, h, 1.0F);
         page.drawWidget(g, w, rx, cy, bw, h, MenuStyle.STYLE_NORMAL, 1.0F, mouseX, mouseY, partialTick);
         rx -= 10.0F;
      }
   }

  // ---------------------------------------------------------------- input

   private AbstractWidget hit(double x, double y) {
      for (int i = this.targets.size() - 1; i >= 0; i--) {
         AbstractWidget w = this.targets.get(i);
         if (w.visible && w.isMouseOver(x, y)) {
            return w;
         }
      }

      return null;
   }

  /** The camera waits at the server list's position until the world is entered (1.8 GuiMultiplayer.connectToServer). */
   private void join(Runnable action) {
      MenuSky.beginJoin(false);
      action.run();
      if (Minecraft.getInstance().gui.screen() == this.screen) {
  // nothing happened (no selection, refused): not joining after all
         MenuSky.endJoin();
      }
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      AbstractWidget w = this.hit(event.x(), event.y());
      if (w != null) {
         if (event.button() == 0 && w == wtf.moonlight.gui.ext.MultiplayerScreenExt.of(this.multi).ed$selectButton() && w.active) {
            boolean[] r = new boolean[1];
            this.join(() -> r[0] = super.mouseClicked(event, doubleClick));
            return r[0];
         }

         return super.mouseClicked(event, doubleClick);
      }

      int i = this.orbit.hovered();
      List<ServerSelectionList.Entry> entries = this.entries();
      ServerSelectionList list = wtf.moonlight.gui.ext.MultiplayerScreenExt.of(this.multi).ed$list();
      if (event.button() == 0 && list != null && this.orbit.interactive(i) && i < entries.size()) {
         ServerSelectionList.Entry e = entries.get(i);
         if (e instanceof ServerSelectionList.LANHeader) {
            return true;
         }

         boolean dbl = doubleClick && i == this.lastClicked && list.getSelected() == e;
         this.lastClicked = i;
  // focus the list on the entry: selects it (vanilla buttons update), arrow keys continue from it
         this.screen.setFocused(list);
         list.setFocused(e);
         this.orbit.ensureVisible(i);
         if (dbl) {
            this.join(e::join);
         }

         return true;
      }

      return super.mouseClicked(event, doubleClick);
   }
}
