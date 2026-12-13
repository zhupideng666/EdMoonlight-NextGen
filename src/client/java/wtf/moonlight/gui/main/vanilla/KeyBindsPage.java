package wtf.moonlight.gui.main.vanilla;

import wtf.moonlight.util.render.MoonDraw;
import java.awt.Color;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 1.8 GuiControls out of world: every key binding on the orbit (action left, key right; categories as accent
 * captions). The value breathes in the accent colour while waiting for a key, conflicts are red, and a changed key
 * shows "Reset" left of its value on hover. Done bottom left, Reset Keys bottom right.
 */
public final class KeyBindsPage extends OrbitWidgetPage {
   private static final String RESET = Component.translatable("controls.reset").getString();
   private final KeyBindsScreen keys;

   public KeyBindsPage(KeyBindsScreen screen) {
      super(screen);
      this.keys = screen;
   }

   private List<KeyBindsList.Entry> entries() {
      return wtf.moonlight.gui.ext.KeyBindsExt.of(this.keys).ed$list().children();
   }

   @Override
   protected void sort(List<AbstractWidget> listWidgets, List<AbstractWidget> direct) {
      this.rows.clear();
      this.barLeft.clear();
      this.barRight.clear();
      for (AbstractWidget w : direct) {
         if (w instanceof StringWidget) {
            continue;
         }

         (isBack(w) ? this.barLeft : this.barRight).add(w);
      }
   }

   @Override
   protected int count() {
      return this.entries().size();
   }

   @Override
   protected boolean isHeader(int i) {
      List<KeyBindsList.Entry> entries = this.entries();
      return i >= 0 && i < entries.size() && entries.get(i) instanceof KeyBindsList.CategoryEntry;
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
  // KeyBindsScreen.render: "Reset Keys" only when something changed
      boolean changed = false;
      for (KeyMapping k : Minecraft.getInstance().options.keyMappings) {
         if (!k.isDefault()) {
            changed = true;
            break;
         }
      }

      wtf.moonlight.gui.ext.KeyBindsExt.of(this.keys).ed$resetAll().active = changed;
      super.extractRenderState(g, mouseX, mouseY, partialTick);
   }

   @Override
   protected void paintRow(GuiGraphicsExtractor g, int i, float x, float cy, float maxW, float emph, float alpha, int mouseX, int mouseY, float partialTick) {
      List<KeyBindsList.Entry> entries = this.entries();
      if (i >= entries.size()) {
         return;
      }

      KeyBindsList.Entry e = entries.get(i);
      if (e instanceof KeyBindsList.CategoryEntry cat) {
         Color accent = MenuStyle.accent();
         RenderUtil.drawRect(x, cy, 8.0F, 0.5F, new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), (int)(200.0F * alpha)));
         MenuStyle.text(wtf.moonlight.gui.ext.KeyBindsExt.Category.of(cat).ed$label().getString().toUpperCase(), x + 13.0F, cy, MenuStyle.indexSize() + 1.0F, true, 0.7F * alpha);
         return;
      }

      if (!(e instanceof KeyBindsList.KeyEntry key)) {
         return;
      }

      KeyMapping kb = wtf.moonlight.gui.ext.KeyBindsExt.Key.of(key).ed$key();
      boolean waiting = this.keys.selectedKey == kb;
      float right = x + maxW - 2.0F;
      String keyName = kb.getTranslatedKeyMessage().getString();
      String value = waiting ? "> " + keyName + " <" : keyName;
      float vw = MenuStyle.textWidth(value, MenuStyle.valueSize(), true);
      float va = waiting ? 0.6F + 0.4F * (float)(0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 160.0)) : 0.85F + 0.15F * emph;
      if (wtf.moonlight.gui.ext.KeyBindsExt.Key.of(key).ed$collision() && !waiting) {
         Fonts.interMedium.get(MenuStyle.valueSize()).drawString(value, right - vw, cy + MoonDraw.textOffset(MenuStyle.valueSize()), new Color(235, 95, 95, (int)(255.0F * va * alpha)).getRGB());
      } else if (waiting) {
         Color accent = MenuStyle.accent();
         Fonts.interMedium.get(MenuStyle.valueSize()).drawString(value, right - vw, cy + MoonDraw.textOffset(MenuStyle.valueSize()), new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), (int)(255.0F * va * alpha)).getRGB());
      } else {
         MenuStyle.text(value, right - vw, cy, MenuStyle.valueSize(), true, va * alpha);
      }

  // the whole row starts a key change (vanilla change button)
      this.place(wtf.moonlight.gui.ext.KeyBindsExt.Key.of(key).ed$change(), x - 14.0F, cy - MenuStyle.rowH() / 2.0F, maxW + 14.0F, MenuStyle.rowH(), alpha);
      float valueLeft = right - vw;
      if (!kb.isDefault() && emph > 0.05F && !waiting) {
         float rw = MenuStyle.textWidth(RESET, MenuStyle.metaSize(), false);
         float rx = valueLeft - 12.0F - rw;
         boolean over = mouseX >= rx - 3.0F && mouseX <= rx + rw + 3.0F && mouseY >= cy - 7.0F && mouseY <= cy + 7.0F;
         MenuStyle.text(RESET, rx, cy, MenuStyle.metaSize(), false, (over ? 0.9F : 0.45F) * emph * alpha);
  // added after the change button: clicks reach it first
         this.place(wtf.moonlight.gui.ext.KeyBindsExt.Key.of(key).ed$reset(), rx - 3.0F, cy - 7.0F, rw + 6.0F, 14.0F, alpha);
         valueLeft = rx - 4.0F;
      } else {
         wtf.moonlight.gui.ext.KeyBindsExt.Key.of(key).ed$reset().setX(-10000);
      }

      MenuStyle.text(MenuStyle.trim(wtf.moonlight.gui.ext.KeyBindsExt.Key.of(key).ed$name().getString(), MenuStyle.valueSize(), false, Math.max(20.0F, valueLeft - 10.0F - x)), x, cy, MenuStyle.valueSize(), false, (0.55F + 0.4F * emph) * alpha);
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
  // waiting for a key: the vanilla screen binds the mouse button
      return this.keys.selectedKey == null && super.mouseClicked(event, doubleClick);
   }
}
