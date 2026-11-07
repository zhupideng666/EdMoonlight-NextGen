package wtf.moonlight.gui.main.vanilla;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.FormattedText;
import wtf.moonlight.gui.main.JoinView;

/**
 * 1.8 join / leave screens out of world (GuiConnecting, GuiDownloadTerrain, GuiDisconnected, LoadingScreenRenderer):
 * the status sits on the orbit of the world / server list ({@link JoinView}), the screen's buttons (Cancel, Back to
 * server list) at the bottom left. Vanilla's centred text is not drawn.
 */
final class JoinPage extends OrbitWidgetPage {
   private boolean errorShown;

   JoinPage(Screen screen) {
      super(screen);
   }

   static boolean handles(Screen screen) {
      return screen instanceof ConnectScreen || screen instanceof LevelLoadingScreen || screen instanceof DisconnectedScreen
         || screen instanceof GenericMessageScreen || screen instanceof ProgressScreen;
   }

   /** Buttons only (text widgets are replaced by the join view), all at the bottom left like 1.8. */
   @Override
   protected void sort(List<AbstractWidget> listWidgets, List<AbstractWidget> direct) {
      this.rows.clear();
      this.barLeft.clear();
      this.barRight.clear();
      for (AbstractWidget w : direct) {
         if (w instanceof AbstractButton) {
            this.barLeft.add(w);
         }
      }
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      this.status();
      JoinView.draw(this.screen.width, this.screen.height);
      super.extractRenderState(g, mouseX, mouseY, partialTick);
   }

   /** No page title / orbit rows: the join view is the page. */
   @Override
   protected void drawOrbit(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
   }

   @Override
   protected boolean drawsTitle() {
      return false;
   }

   private void status() {
      Screen s = this.screen;
      if (s instanceof ConnectScreen) {
         // 1.8 GuiConnecting: "Connecting to the server..." / "Logging in..."
         var status = ((wtf.moonlight.mixin.gui.ConnectScreenAccessor) s).ed$status();
         JoinView.status(status == null ? I18n.get("connect.connecting") : status.getString(), "", -1);
      } else if (s instanceof LevelLoadingScreen) {
         // 1.8 LoadingScreenRenderer (singleplayer: preparing the spawn area) then GuiDownloadTerrain
         var tracker = ((wtf.moonlight.mixin.gui.LevelLoadingScreenAccessor) s).ed$tracker();
         int progress = tracker != null && tracker.hasProgress() ? Math.round(tracker.serverProgress() * 100.0F) : -1;
         JoinView.status(I18n.get("multiplayer.downloadingTerrain"), "", progress);
      } else if (s instanceof DisconnectedScreen) {
         if (!this.errorShown) {
            // 1.8 GuiDisconnected: the reason is the title, the first line the status, the others below
            this.errorShown = true;
            var details = ((wtf.moonlight.mixin.gui.DisconnectedScreenAccessor) s).ed$details();
            List<String> lines = new ArrayList<>();
            if (details != null && details.reason() != null) {
               for (FormattedText line : Minecraft.getInstance().font.getSplitter().splitLines(details.reason(), 300, net.minecraft.network.chat.Style.EMPTY)) {
                  lines.add(line.getString());
               }
            }
            JoinView.error(s.getTitle().getString(), lines.isEmpty() ? "" : lines.get(0), lines.size() > 1 ? lines.subList(1, lines.size()) : null);
         }
      } else if (s instanceof GenericMessageScreen) {
         // 1.8 LoadingScreenRenderer.displaySavingString ("Saving world")
         JoinView.idle();
         JoinView.status(s.getTitle().getString(), "", -1);
      } else if (s instanceof ProgressScreen) {
         var p = (wtf.moonlight.mixin.gui.ProgressScreenAccessor) s;
         String header = p.ed$header() == null ? "" : p.ed$header().getString();
         String stage = p.ed$stage() == null ? "" : p.ed$stage().getString();
         boolean hasStep = !stage.isEmpty();
         JoinView.idle();
         JoinView.status(hasStep ? stage : header, hasStep && !header.equals(stage) ? header : "", p.ed$progress() > 0 ? p.ed$progress() : -1);
      }
   }
}
