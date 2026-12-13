package wtf.moonlight.gui.main.vanilla;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.LanguageInfo;
import net.minecraft.network.chat.Component;
import wtf.moonlight.gui.main.MenuStyle;

/**
 * 1.8 GuiLanguage out of world: every language on the orbit (name left, region right as a column), the current one
 * highlighted, the accuracy warning under the title, the search field at the top right, Done bottom left and
 * Font Settings bottom right. 1.21 applies the language on Done (or a double click), like the vanilla screen.
 */
public final class LanguagePage extends OrbitWidgetPage {
   private static final String WARNING = Component.translatable("options.languageAccuracyWarning").getString();
   private final LanguageSelectScreen language;
   private EditBox search;
   private boolean scrolledToCurrent;

   public LanguagePage(LanguageSelectScreen screen) {
      super(screen);
      this.language = screen;
   }

   private AbstractSelectionList<?> list() {
      return wtf.moonlight.gui.ext.LanguageScreenExt.of(this.language).ed$list();
   }

   private List<?> entries() {
      AbstractSelectionList<?> list = this.list();
      return list == null ? List.of() : list.children();
   }

   @Override
   protected void sort(List<AbstractWidget> listWidgets, List<AbstractWidget> direct) {
      this.rows.clear();
      this.barLeft.clear();
      this.barRight.clear();
      this.search = null;
      for (AbstractWidget w : direct) {
         if (w instanceof StringWidget) {
            continue;
         }

         if (w instanceof EditBox box) {
            this.search = box;
         } else if (isBack(w)) {
            this.barLeft.add(w);
         } else {
            this.barRight.add(w);
         }
      }
   }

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
      AbstractSelectionList<?> list = this.list();
      return list == null ? -1 : this.entries().indexOf(list.getSelected());
   }

   @Override
   protected void drawOrbit(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      MenuStyle.text(WARNING, MenuStyle.columnX(this.screen.width), MenuStyle.headerCy() + 16.0F * MenuStyle.scale(), MenuStyle.metaSize(), false, 0.45F);
      if (!this.scrolledToCurrent) {
  // first frame: turn the current language into view
         this.scrolledToCurrent = true;
         this.orbit.ensureVisible(this.selectedRow());
      }

      super.drawOrbit(g, mouseX, mouseY, partialTick);
   }

   @Override
   protected void paintRow(GuiGraphicsExtractor g, int i, float x, float cy, float maxW, float emph, float alpha, int mouseX, int mouseY, float partialTick) {
      List<?> entries = this.entries();
      if (i >= entries.size()) {
         return;
      }

      LanguageInfo info = Minecraft.getInstance().getLanguageManager().getLanguage(wtf.moonlight.gui.ext.LanguageScreenExt.code(entries.get(i)));
      String name = info == null ? wtf.moonlight.gui.ext.LanguageScreenExt.code(entries.get(i)) : info.name();
      String region = info == null ? "" : info.region();
      float a = (0.55F + 0.45F * emph) * alpha;
  // one line: language name on the left, region on the right (a column like the options' values)
      float right = x + maxW - 2.0F;
      float rw = MenuStyle.textWidth(region, MenuStyle.metaSize(), false);
      MenuStyle.text(region, right - rw, cy, MenuStyle.metaSize(), false, (0.35F + 0.3F * emph) * alpha);
      MenuStyle.text(MenuStyle.trim(name, MenuStyle.valueSize(), true, Math.max(20.0F, maxW - rw - 14.0F)), x, cy, MenuStyle.valueSize(), true, a);
   }

   @Override
   protected void drawExtra(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      if (this.search == null) {
         return;
      }

      if (this.search.getValue().isEmpty()) {
         this.search.setHint(Component.translatable("gui.language.search"));
      }

      float x = this.screen.width - 16.0F - 130.0F;
      this.place(this.search, x, MenuStyle.cornerY(), 130.0F, 16.0F, 1.0F);
      this.drawWidget(g, this.search, x, MenuStyle.cornerY(), 130.0F, 16.0F, MenuStyle.STYLE_NORMAL, 1.0F, mouseX, mouseY, partialTick);
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      int i = this.orbit.hovered();
      List<?> entries = this.entries();
      if (event.button() == 0 && this.orbit.interactive(i) && i < entries.size()) {
         wtf.moonlight.gui.ext.LanguageScreenExt.of(this.language).ed$select(entries.get(i));
         this.orbit.ensureVisible(i);
         if (doubleClick) {
            wtf.moonlight.gui.ext.LanguageScreenExt.of(this.language).ed$done();
         }

         return true;
      }

      return super.mouseClicked(event, doubleClick);
   }
}
