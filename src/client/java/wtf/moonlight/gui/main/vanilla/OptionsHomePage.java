package wtf.moonlight.gui.main.vanilla;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.resources.language.LanguageInfo;
import net.minecraft.network.chat.Component;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.gui.main.OrbitList;

/**
 * 1.8 GuiOptions out of world: the sub pages as large items on the orbit (language with the current language under
 * it), "Options" at the top left, the FOV slider at the top right on the title's line, "Done" at the bottom left.
 */
public final class OptionsHomePage extends OrbitWidgetPage {
   private AbstractWidget fov;
   private final String languageLabel = Component.translatable("options.language").getString();

   public OptionsHomePage(OptionsScreen screen) {
      super(screen, new OrbitList("settings").singleLine());
  // from a sub page (camera did not move): the orbit unfolds again
      this.orbit.replay();
   }

   @Override
   protected void sort(List<AbstractWidget> listWidgets, List<AbstractWidget> direct) {
      this.rows.clear();
      this.barLeft.clear();
      this.barRight.clear();
      this.fov = null;
      for (AbstractWidget w : direct) {
         if (w instanceof StringWidget) {
            continue;
         }

         if (isBack(w)) {
            this.barLeft.add(w);
         } else if (w instanceof AbstractSliderButton && this.fov == null) {
            this.fov = w;
         } else {
            this.rows.add(w);
         }
      }
   }

  /** The faint line under an item: the current language for Language…, nothing for the others. */
   private String meta(AbstractWidget b) {
      String t = label(b.getMessage().getString());
      if (t.equals(label(this.languageLabel))) {
         Minecraft mc = Minecraft.getInstance();
         LanguageInfo info = mc.getLanguageManager().getLanguage(mc.getLanguageManager().getSelected());
         return info == null ? "" : info.toComponent().getString();
      }

      return "";
   }

   private static String label(String s) {
      return s.endsWith("...") ? s.substring(0, s.length() - 3) : s.endsWith("…") ? s.substring(0, s.length() - 1) : s;
   }

   @Override
   protected void paintRow(GuiGraphicsExtractor g, int i, float x, float cy, float maxW, float emph, float alpha, int mouseX, int mouseY, float partialTick) {
      AbstractWidget b = this.rows.get(i);
      String text = b.getMessage().getString();
      String meta = this.meta(b);
      float a = (b.active ? 0.55F + 0.45F * emph : 0.25F) * alpha;
      float tw = Math.min(maxW, MenuStyle.textWidth(text, MenuStyle.rowSize(), true));
      if (meta.isEmpty()) {
         MenuStyle.text(MenuStyle.trim(text, MenuStyle.rowSize(), true, maxW), x, cy, MenuStyle.rowSize(), true, a);
      } else {
         MenuStyle.text(MenuStyle.trim(text, MenuStyle.rowSize(), true, maxW), x, cy + MenuStyle.ROW_TITLE_DY * MenuStyle.scale(), MenuStyle.rowSize(), true, a);
         MenuStyle.text(MenuStyle.trim(meta, MenuStyle.metaSize(), false, maxW), x, cy + MenuStyle.ROW_META_DY * MenuStyle.scale(), MenuStyle.metaSize(), false, (0.3F + 0.15F * emph) * alpha);
         tw = Math.max(tw, Math.min(maxW, MenuStyle.textWidth(meta, MenuStyle.metaSize(), false)));
      }

  // clicks: the dot and the text
      this.place(b, x - 18.0F, cy - 12.0F, tw + 22.0F, 24.0F, alpha);
   }

   @Override
   protected void drawExtra(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      if (this.fov == null) {
         return;
      }

      float x = this.screen.width - 16.0F - 130.0F;
      float y = MenuStyle.cornerY();
      this.place(this.fov, x, y, 130.0F, 16.0F, 1.0F);
      this.drawWidget(g, this.fov, x, y, 130.0F, 16.0F, MenuStyle.STYLE_NORMAL, 1.0F, mouseX, mouseY, partialTick);
   }
}
