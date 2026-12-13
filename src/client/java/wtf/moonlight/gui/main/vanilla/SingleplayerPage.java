package wtf.moonlight.gui.main.vanilla;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.storage.LevelSummary;
import wtf.moonlight.gui.main.MenuSky;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.gui.main.OrbitList;

/**
 * 1.8 GuiSelectWorld out of world: the worlds on the moon's orbit (name, and a faint line with game mode · last
 * played), "Select World" at the top left, the search field at the top right, Back at the bottom left and
 * Play / Create / Re-Create / Delete / Edit from the bottom right. Click selects (the vanilla buttons follow the
 * selection), double click plays, the wheel turns the orbit.
 */
public final class SingleplayerPage extends OrbitWidgetPage {
   private final SelectWorldScreen select;
  /** Search field (and the debug button in dev builds): top right */
   private final List<AbstractWidget> corner = new ArrayList<>();
   private Object lastSelected;
   private int preloaded = -1;
   private int lastClicked = -1;

   public SingleplayerPage(SelectWorldScreen screen) {
      super(screen, new OrbitList("single"));
      this.select = screen;
   }

   private List<WorldSelectionList.Entry> entries() {
      WorldSelectionList list = wtf.moonlight.gui.ext.SelectWorldScreenExt.of(this.select).ed$list();
      return list == null ? List.of() : list.children();
   }

  // ---------------------------------------------------------------- widgets

   @Override
   protected void sort(List<AbstractWidget> listWidgets, List<AbstractWidget> direct) {
      this.rows.clear();
      this.barLeft.clear();
      this.barRight.clear();
      this.corner.clear();
  // 1.8 order from the right: play, create, re-create, delete, rename (1.21: edit)
      String[] keys = {null, "selectWorld.create", "selectWorld.recreate", "selectWorld.delete", "selectWorld.edit"};
      AbstractWidget[] right = new AbstractWidget[keys.length];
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
            if (right[i] == null && (i == 0 ? w == wtf.moonlight.gui.ext.SelectWorldScreenExt.of(this.select).ed$selectButton() : text.equals(Component.translatable(keys[i]).getString()))) {
               k = i;
               break;
            }
         }

         if (k >= 0) {
            right[k] = w;
         } else {
            this.corner.add(w);
         }
      }

      for (AbstractWidget w : right) {
         if (w != null) {
            this.barRight.add(w);
         }
      }
   }

  // ---------------------------------------------------------------- orbit

   @Override
   protected int count() {
      return this.entries().size();
   }

   @Override
   protected boolean isHeader(int i) {
      return false;
   }

   @Override
   protected int selectedRow() {
      WorldSelectionList list = wtf.moonlight.gui.ext.SelectWorldScreenExt.of(this.select).ed$list();
      return list == null ? -1 : this.entries().indexOf(list.getSelected());
   }

   @Override
   protected void drawOrbit(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      WorldSelectionList list = wtf.moonlight.gui.ext.SelectWorldScreenExt.of(this.select).ed$list();
      if (list != null) {
  // vanilla renderWidget polls the level summaries that load in the background
         wtf.moonlight.gui.ext.WorldListExt.of(list).ed$poll();
      }

      List<WorldSelectionList.Entry> entries = this.entries();
      if (this.preloaded != entries.size()) {
         this.preloaded = entries.size();
         List<String> texts = new ArrayList<>();
         texts.add(this.screen.getTitle().getString());
         for (WorldSelectionList.Entry e : entries) {
            LevelSummary summary = e.getLevelSummary();
            if (summary != null) {
               texts.add(summary.getLevelName());
               texts.add(meta(summary));
            }
         }

         MenuStyle.preload(texts.toArray(new String[0]));
      }

  // keyboard up / down: turn the selection into view
      Object selected = list == null ? null : list.getSelected();
      if (selected != this.lastSelected) {
         this.lastSelected = selected;
         this.orbit.ensureVisible(this.selectedRow());
      }

      super.drawOrbit(g, mouseX, mouseY, partialTick);
   }

  /** 1.8 worldMeta: game mode (cheats, version) · last played. */
   private static String meta(LevelSummary summary) {
      String info = MultiplayerPage.legacy(summary.getInfo());
      long last = summary.getLastPlayed();
      if (last <= 0L) {
         return info;
      }

      return info + "  ·  " + WorldSelectionList.DATE_FORMAT.format(ZonedDateTime.ofInstant(Instant.ofEpochMilli(last), ZoneId.systemDefault()));
   }

   @Override
   protected void paintRow(GuiGraphicsExtractor g, int i, float x, float cy, float maxW, float emph, float alpha, int mouseX, int mouseY, float partialTick) {
      List<WorldSelectionList.Entry> entries = this.entries();
      if (i >= entries.size()) {
         return;
      }

      WorldSelectionList.Entry e = entries.get(i);
      LevelSummary summary = e.getLevelSummary();
      if (summary == null) {
  // loading line / "no worlds"
         String text = e instanceof WorldSelectionList.LoadingHeader ? Component.translatable("selectWorld.loading_list").getString() : e.getNarration().getString();
         MultiplayerPage.paintScanning(text, x, cy, alpha);
         return;
      }

  // 1.8 paintWorld: name, and a faint line with game mode · last played under it
      float a = (summary.primaryActionActive() ? 0.55F + 0.45F * emph : 0.3F + 0.2F * emph) * alpha;
      MenuStyle.text(MenuStyle.trim(summary.getLevelName(), MenuStyle.rowSize(), true, maxW), x, cy + MenuStyle.ROW_TITLE_DY * MenuStyle.scale(), MenuStyle.rowSize(), true, a);
      MenuStyle.text(MenuStyle.trim(meta(summary), MenuStyle.metaSize(), false, maxW), x, cy + MenuStyle.ROW_META_DY * MenuStyle.scale(), MenuStyle.metaSize(), false, (0.3F + 0.15F * emph) * alpha);
   }

   @Override
   protected void drawExtra(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
  // 原版搜索框没有提示文字：空的时候只剩一条线，看起来像坏了。补一句提示（每帧设一次，无副作用）
      for (AbstractWidget w : this.corner) {
         if (w instanceof net.minecraft.client.gui.components.EditBox box && box.getValue().isEmpty()) {
            box.setHint(Component.translatable("gui.selectWorld.search"));
         }
      }

      MultiplayerPage.drawCorner(this, this.corner, g, mouseX, mouseY, partialTick);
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

  /** The camera waits at the world list's position while the world loads (1.8 GuiSelectWorld). */
   private void join(Runnable action) {
      MenuSky.beginJoin(true);
      action.run();
      if (Minecraft.getInstance().gui.screen() == this.screen) {
         MenuSky.endJoin();
      }
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      AbstractWidget w = this.hit(event.x(), event.y());
      if (w != null) {
         if (event.button() == 0 && w == wtf.moonlight.gui.ext.SelectWorldScreenExt.of(this.select).ed$selectButton() && w.active) {
            boolean[] r = new boolean[1];
            this.join(() -> r[0] = super.mouseClicked(event, doubleClick));
            return r[0];
         }

         return super.mouseClicked(event, doubleClick);
      }

      int i = this.orbit.hovered();
      List<WorldSelectionList.Entry> entries = this.entries();
      WorldSelectionList list = wtf.moonlight.gui.ext.SelectWorldScreenExt.of(this.select).ed$list();
      if (event.button() == 0 && list != null && this.orbit.interactive(i) && i < entries.size()) {
         WorldSelectionList.Entry e = entries.get(i);
         if (!(e instanceof WorldSelectionList.WorldListEntry world)) {
            return true;
         }

         boolean dbl = doubleClick && i == this.lastClicked && list.getSelected() == e;
         this.lastClicked = i;
  // focus the list on the entry: selects it (vanilla buttons update), arrow keys continue from it
         this.screen.setFocused(list);
         list.setFocused(e);
         this.orbit.ensureVisible(i);
         if (dbl && world.canInteract()) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            this.join(world::joinWorld);
         }

         return true;
      }

      return super.mouseClicked(event, doubleClick);
   }
}
