package wtf.moonlight.gui.main.vanilla;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.gui.main.OrbitList;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 1.8 OrbitPage on a 1.21 options screen: every option of the screen's OptionsList is one row on the moon's orbit
 * ("name … value", sliders with the track under the row, sub pages as "name ›"), list headers are small accent
 * captions, "Done / Back / Cancel" sit at the bottom left, the screen's other buttons at the bottom right.
 * Widgets keep their vanilla logic; the page only moves them each frame and draws them in the MenuStyle look.
 */
public class OrbitWidgetPage implements MenuPage {
  /** Row height on the orbit */
   protected static final float ROW_H = 20.0F;
   protected final Screen screen;
   protected final OrbitList orbit;
   protected final List<AbstractWidget> rows = new ArrayList<>();
   protected final List<AbstractWidget> barLeft = new ArrayList<>();
   protected final List<AbstractWidget> barRight = new ArrayList<>();
  /** Widgets that can be clicked this frame */
   protected final List<AbstractWidget> targets = new ArrayList<>();
   private final List<AbstractWidget> snapshot = new ArrayList<>();
   private AbstractWidget pressed;

   public OrbitWidgetPage(Screen screen) {
      this(screen, new OrbitList("settings").compact(MenuStyle.SPACING_ONE, 240.0F));
   }

   protected OrbitWidgetPage(Screen screen, OrbitList orbit) {
      this.screen = screen;
      this.orbit = orbit.headers(this::isHeader);
   }

  /** Row i is a caption (no dot, not clickable). */
   protected boolean isHeader(int i) {
      return i >= 0 && i < this.rows.size() && this.rows.get(i) instanceof StringWidget;
   }

  /** Highlighted row (selected language / server / world), -1 = none. */
   protected int selectedRow() {
      return -1;
   }

  // ---------------------------------------------------------------- widgets

  /** The list's widgets (rows) and the screen's own widgets (header / footer), in screen order. */
   protected void collect(List<AbstractWidget> listWidgets, List<AbstractWidget> direct) {
      collect(this.screen, listWidgets, direct);
   }

   private static void collect(ContainerEventHandler parent, List<AbstractWidget> listWidgets, List<AbstractWidget> direct) {
      for (GuiEventListener l : parent.children()) {
         if (l instanceof OptionsList list) {
            for (Object entry : ((AbstractSelectionList<?>)list).children()) {
               if (entry instanceof ContainerEventHandler c) {
                  for (GuiEventListener child : c.children()) {
                     if (child instanceof AbstractWidget w) {
                        listWidgets.add(w);
                     }
                  }
               }
            }
         } else if (l instanceof AbstractSelectionList) {
  // other lists belong to the page subclass (servers, worlds, languages, key binds)
         } else if (l instanceof AbstractWidget w) {
            direct.add(w);
         } else if (l instanceof ContainerEventHandler c) {
            collect(c, listWidgets, direct);
         }
      }
   }

   protected static boolean isBack(AbstractWidget w) {
      String t = w.getMessage().getString();
      return t.equals(CommonComponents.GUI_DONE.getString()) || t.equals(CommonComponents.GUI_BACK.getString()) || t.equals(CommonComponents.GUI_CANCEL.getString());
   }

  /** Done / Back / Cancel at the bottom left, the other screen buttons at the bottom right, list options on the orbit. */
   protected void sort(List<AbstractWidget> listWidgets, List<AbstractWidget> direct) {
      this.rows.clear();
      this.barLeft.clear();
      this.barRight.clear();
      this.rows.addAll(listWidgets);
      for (AbstractWidget w : direct) {
         if (w instanceof StringWidget) {
            continue; // the title is drawn at the top left
         }

         if (isBack(w)) {
            this.barLeft.add(w);
         } else {
            this.barRight.add(w);
         }
      }
   }

   private void refresh() {
      List<AbstractWidget> listWidgets = new ArrayList<>();
      List<AbstractWidget> direct = new ArrayList<>();
      this.collect(listWidgets, direct);
      List<AbstractWidget> all = new ArrayList<>(listWidgets);
      all.addAll(direct);
      if (!all.equals(this.snapshot)) {
         this.snapshot.clear();
         this.snapshot.addAll(all);
         this.sort(listWidgets, direct);
         this.orbit.reset();
      }
   }

  // ---------------------------------------------------------------- drawing

   @Override
   public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      this.refresh();
      this.targets.clear();
      if (this.drawsTitle()) {
         MenuStyle.title(this.screen.getTitle().getString(), 16.0F, MenuStyle.headerCy());
      }
      this.drawOrbit(g, mouseX, mouseY, partialTick);
      this.drawBars(g, mouseX, mouseY, partialTick);
      this.drawExtra(g, mouseX, mouseY, partialTick);
   }

  /** Page title at the top left (the join view has its own). */
   protected boolean drawsTitle() {
      return true;
   }

   protected int count() {
      return this.rows.size();
   }

   protected void drawOrbit(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      int w = this.screen.width;
      int h = this.screen.height;
      this.orbit.layout(this.count(), w, h, MenuStyle.LIST_TOP, h - MenuStyle.LIST_BOTTOM_PAD, mouseX, mouseY);
      for (AbstractWidget b : this.rows) {
  // rows that are not on the visible part of the orbit can not be clicked
         b.setX(-10000);
      }

      this.orbit.draw(this.selectedRow(), (i, x, cy, maxW, emph, selected, alpha) -> this.paintRow(g, i, x, cy, maxW, emph, alpha, mouseX, mouseY, partialTick));
   }

  /** Row i: the button starts a little left of the dot (the whole row incl. the dot is clickable), text right of it. */
   protected void paintRow(GuiGraphicsExtractor g, int i, float x, float cy, float maxW, float emph, float alpha, int mouseX, int mouseY, float partialTick) {
      AbstractWidget b = this.rows.get(i);
      if (b instanceof StringWidget header) {
  // list header: a short accent line and the caption in small caps (1.8 key bind categories)
         Color accent = MenuStyle.accent();
         RenderUtil.drawRect(x, cy, 8.0F, 0.5F, new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), (int)(200.0F * alpha)));
         MenuStyle.text(header.getMessage().getString().toUpperCase(), x + 13.0F, cy, MenuStyle.indexSize() + 1.0F, true, 0.7F * alpha);
         return;
      }

      float bx = x - 14.0F;
      float rh = MenuStyle.rowH();
      float by = cy - rh / 2.0F;
      float bw = maxW + 14.0F;
      this.place(b, bx, by, bw, rh, alpha);
      this.drawWidget(g, b, bx, by, bw, rh, MenuStyle.STYLE_ROW, alpha, mouseX, mouseY, partialTick);
   }

  /** Moves the widget (for clicks) and marks it clickable once it is visible enough. */
   protected void place(AbstractWidget b, float x, float y, float w, float h, float alpha) {
      b.setX(Math.round(x));
      b.setY(Math.round(y));
      b.setWidth(Math.max(1, Math.round(w)));
      b.setHeight(Math.max(1, Math.round(h)));
      wtf.moonlight.gui.ext.OrbitWidgetExt.of(b).ed$setOrbitAlpha(alpha);
      if (alpha > 0.3F) {
         this.targets.add(b);
      }
   }

   protected void drawWidget(GuiGraphicsExtractor g, AbstractWidget b, float x, float y, float w, float h, int style, float alpha, int mouseX, int mouseY, float partialTick) {
      if (MenuScreens.styled(b)) {
         boolean over = mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
         MenuScreens.draw(b, x, y, w, h, style, alpha, over || b.isFocused());
      } else {
         wtf.moonlight.gui.ext.OrbitWidgetExt.of(b).ed$setOrbitStyle(style);
         b.extractRenderState(g, mouseX, mouseY, partialTick);
         wtf.moonlight.gui.ext.OrbitWidgetExt.of(b).ed$setOrbitStyle(-1);
      }
   }

  /** 1.8 OrbitPage: bottom actions, left group from the left edge, right group from the right edge. */
   protected void drawBars(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
  // one row: step the font down until it fits (1.8 MenuStyle.layoutActions)
      float base = MenuStyle.barBaseSize();
      for (float size : new float[]{base, base - 1.0F, base - 2.0F, base - 3.0F}) {
         MenuStyle.barSize = size;
         float total = 32.0F;
         for (AbstractWidget b : this.barLeft) {
            total += barWidth(b) + 18.0F;
         }

         for (AbstractWidget b : this.barRight) {
            total += (MenuScreens.styled(b) ? barWidth(b) : b.getWidth()) + 18.0F;
         }

         if (total <= this.screen.width) {
            break;
         }
      }

      try {
         this.drawBarRow(g, mouseX, mouseY, partialTick);
      } finally {
         MenuStyle.barSize = base;
      }
   }

   private void drawBarRow(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      float y = MenuStyle.barY(this.screen.height);
      float lx = MenuStyle.columnX(this.screen.width) - 3.0F;
      for (AbstractWidget b : this.barLeft) {
         float bw = barWidth(b);
         this.place(b, lx, y, bw, 16.0F, 1.0F);
         this.drawWidget(g, b, lx, y, bw, 16.0F, MenuStyle.STYLE_BAR, 1.0F, mouseX, mouseY, partialTick);
         lx += bw + 18.0F;
      }

      float rx = this.screen.width - 16.0F;
      for (AbstractWidget b : this.barRight) {
         float bw = MenuScreens.styled(b) ? barWidth(b) : b.getWidth();
         rx -= bw;
         this.place(b, rx, y, bw, MenuScreens.styled(b) ? 16.0F : b.getHeight(), 1.0F);
         this.drawWidget(g, b, rx, y, bw, MenuScreens.styled(b) ? 16.0F : b.getHeight(), MenuStyle.STYLE_BAR, 1.0F, mouseX, mouseY, partialTick);
         rx -= 18.0F;
      }
   }

   protected static float barWidth(AbstractWidget b) {
      return 12.0F + MenuStyle.textWidth(b.getMessage().getString(), MenuStyle.barSize, true) + 4.0F;
   }

  /** Anything a page adds on top (sliders in the corner, status text). */
   protected void drawExtra(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
   }

  // ---------------------------------------------------------------- input

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      for (int i = this.targets.size() - 1; i >= 0; i--) {
         AbstractWidget w = this.targets.get(i);
         if (w.visible && w.isMouseOver(event.x(), event.y())) {
            if (w.mouseClicked(event, doubleClick)) {
               this.screen.setFocused(w);
               if (event.button() == 0) {
                  this.pressed = w;
                  this.screen.setDragging(true);
               }
            }

            return true;
         }
      }

      this.screen.setFocused(null);
      return true;
   }

   @Override
   public boolean mouseReleased(MouseButtonEvent event) {
      if (this.pressed != null && event.button() == 0) {
         this.pressed.mouseReleased(event);
         this.pressed = null;
      }

      this.screen.setDragging(false);
      return true;
   }

   @Override
   public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
      if (this.pressed != null) {
         this.pressed.mouseDragged(event, dx, dy);
      }

      return true;
   }

   @Override
   public boolean mouseScrolled(double x, double y, double h, double v) {
      if (v != 0.0) {
         this.orbit.scroll(v > 0.0 ? -1 : 1);
      }

      return true;
   }
}
