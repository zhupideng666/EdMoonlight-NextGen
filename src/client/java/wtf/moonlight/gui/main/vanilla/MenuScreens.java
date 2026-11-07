package wtf.moonlight.gui.main.vanilla;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.LockIconButton;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.util.FormattedCharSequence;
import wtf.moonlight.gui.main.JoinView;
import wtf.moonlight.gui.main.MainMenu;
import wtf.moonlight.gui.main.MenuSky;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.util.render.engine.RenderContext;
import wtf.moonlight.util.render.legacy.LegacyScreen;

/**
 * EdMoonlight 1.21: the 1.8 client restyled every vanilla screen out of world (GuiScreen / GuiButton / GuiSlot /
 * GuiTextField / Gui.drawString edits): menu sky instead of the dirt / panorama, MenuStyle buttons, sliders and text
 * fields, Inter text with the page title at the top left, lists without background. The settings pages put their
 * options on the moon's orbit ({@link OrbitWidgetPage}, {@link OptionsHomePage}). Here the same rules run on the 1.21
 * classes through the hooks in Screen, AbstractWidget, GuiGraphicsExtractor, AbstractSelectionList and MouseHandler.
 */
public final class MenuScreens {
   private static final Map<Screen, MenuPage> PAGES = new WeakHashMap<>();
   private static final Map<AbstractWidget, float[]> ANIM = new WeakHashMap<>();
   private static Screen textScreen;
   private static int quietText;

   private MenuScreens() {
   }

   /** Vanilla (and mod) screens out of world; the client's own screens draw themselves. */
   public static boolean managed(Screen screen) {
      return screen != null && MenuSky.active() && !(screen instanceof MainMenu) && !(screen instanceof LegacyScreen)
         && !screen.getClass().getName().startsWith("wtf.moonlight.");
   }

   private static MenuPage page(Screen screen) {
      if (PAGES.containsKey(screen)) {
         return PAGES.get(screen);
      }

      MenuPage page = create(screen);
      PAGES.put(screen, page);
      return page;
   }

   private static MenuPage create(Screen screen) {
      if (screen instanceof OptionsScreen options) {
         return new OptionsHomePage(options);
      }

      if (screen instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen multi) return new MultiplayerPage(multi);
      if (screen instanceof net.minecraft.client.gui.screens.worldselection.SelectWorldScreen select) return new SingleplayerPage(select);

      if (screen instanceof net.minecraft.client.gui.screens.options.LanguageSelectScreen language) {
         return new LanguagePage(language);
      }

      if (screen instanceof net.minecraft.client.gui.screens.options.controls.KeyBindsScreen keys) {
         return new KeyBindsPage(keys);
      }

      if (screen instanceof OptionsSubScreen) {
         return new OrbitWidgetPage(screen);
      }

      return null;
   }

   private static MenuPage activePage(Screen screen) {
      return managed(screen) ? page(screen) : null;
   }

   // ---------------------------------------------------------------- screen

   public static boolean render(Screen screen, GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      if (managed(screen) && loadingView(screen, g)) {
         return true;
      }

      MenuPage page = activePage(screen);
      if (page == null) {
         return false;
      }

      GuiGraphicsExtractor prev = RenderContext.push(g);
      quietText++;
      try {
         g.nextStratum();
         MenuSky.drawScene(screen.width, screen.height);
         g.nextStratum();
         page.extractRenderState(g, mouseX, mouseY, partialTick);
      } finally {
         quietText--;
         RenderContext.pop(prev);
      }

      return true;
   }

   /**
    * 1.8 LoadingScreenRenderer out of world: saving / quitting and progress messages sit on the orbit (JoinView), the
    * current step in the middle; the heading is the line below when it differs from the step.
    */
   private static boolean loadingView(Screen screen, GuiGraphicsExtractor g) {
      String main;
      String sub = "";
      int progress = -1;
      if (screen instanceof net.minecraft.client.gui.screens.GenericMessageScreen) {
         main = screen.getTitle().getString();
      } else if (screen instanceof net.minecraft.client.gui.screens.ProgressScreen) {
         wtf.moonlight.mixin.gui.ProgressScreenAccessor p = (wtf.moonlight.mixin.gui.ProgressScreenAccessor) screen;
         String header = p.ed$header() == null ? "" : p.ed$header().getString();
         String stage = p.ed$stage() == null ? "" : p.ed$stage().getString();
         boolean hasStep = !stage.isEmpty();
         main = hasStep ? stage : header;
         sub = hasStep && !header.equals(stage) ? header : "";
         progress = p.ed$progress() > 0 ? p.ed$progress() : -1;
      } else {
         return false;
      }

      GuiGraphicsExtractor prev = RenderContext.push(g);
      quietText++;
      try {
         g.nextStratum();
         JoinView.idle();
         JoinView.status(main, sub, progress);
         JoinView.draw(screen.width, screen.height);
      } finally {
         quietText--;
         RenderContext.pop(prev);
      }

      return true;
   }

   public static boolean background(Screen screen, GuiGraphicsExtractor g) {
      if (!managed(screen)) {
         return false;
      }

      GuiGraphicsExtractor prev = RenderContext.push(g);
      try {
         MenuSky.drawScene(screen.width, screen.height);
      } finally {
         RenderContext.pop(prev);
      }

      return true;
   }

   public static void screenText(Screen screen, boolean begin) {
      textScreen = begin && managed(screen) ? screen : null;
   }

   /** 1.8 MenuStyle.screenText for text the screen draws itself (titles, status lines, labels). */
   public static boolean text(GuiGraphicsExtractor g, Font font, FormattedCharSequence text, int x, int y, int color) {
      Screen screen = textScreen;
      Minecraft mc = Minecraft.getInstance();
      if (screen == null || quietText > 0 || font != mc.font || mc.gui.screen() != screen) {
         return false;
      }

      String s = plain(text);
      if (s.isBlank()) {
         return false;
      }

      float vw = font.width(text);
      boolean centered = Math.abs(x + vw / 2.0F - screen.width / 2.0F) < 2.0F;
      GuiGraphicsExtractor prev = RenderContext.push(g);
      try {
         return MenuStyle.screenText(screen, font, s, centered ? x + vw / 2.0F : x, y, color, centered);
      } finally {
         RenderContext.pop(prev);
      }
   }

   static String plain(FormattedCharSequence text) {
      StringBuilder sb = new StringBuilder();
      text.accept((index, style, codePoint) -> {
         sb.appendCodePoint(codePoint);
         return true;
      });
      return sb.toString();
   }

   // ---------------------------------------------------------------- lists

   public static boolean menuList(AbstractSelectionList<?> list) {
      return managed(Minecraft.getInstance().gui.screen());
   }

   public static void listItems(boolean begin) {
      quietText += begin ? 1 : -1;
   }

   public static void listSelection(GuiGraphicsExtractor g, int x, int y, int w, int h) {
      GuiGraphicsExtractor prev = RenderContext.push(g);
      try {
         MenuStyle.selection(x, y, w, h);
      } finally {
         RenderContext.pop(prev);
      }
   }

   // ---------------------------------------------------------------- widgets

   /** Widgets that get the MenuStyle look; icon buttons, tabs and custom widgets stay vanilla. */
   public static boolean styled(AbstractWidget w) {
      if (w instanceof EditBox box) {
         return box.isBordered();
      }

      if (w instanceof AbstractSliderButton || w instanceof Checkbox || w instanceof CycleButton) {
         return true;
      }

      return w instanceof Button b && !(b instanceof SpriteIconButton) && !(b instanceof ImageButton) && !(b instanceof PlainTextButton)
         && !(b instanceof LockIconButton) && !b.getMessage().getString().isEmpty();
   }

   public static boolean widget(AbstractWidget w, GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
      if (!managed(Minecraft.getInstance().gui.screen()) || !styled(w)) {
         return false;
      }

      int style = wtf.moonlight.gui.ext.OrbitWidgetExt.of(w).ed$orbitStyle() < 0 ? MenuStyle.STYLE_NORMAL : wtf.moonlight.gui.ext.OrbitWidgetExt.of(w).ed$orbitStyle();
      GuiGraphicsExtractor prev = RenderContext.push(g);
      quietText++;
      try {
         draw(w, w.getX(), w.getY(), w.getWidth(), w.getHeight(), style, wtf.moonlight.gui.ext.OrbitWidgetExt.of(w).ed$orbitAlpha(), w.isHovered() || w.isFocused() && !(w instanceof EditBox));
      } finally {
         quietText--;
         RenderContext.pop(prev);
      }

      return true;
   }

   private static final Map<AbstractWidget, long[]> TIME = new WeakHashMap<>();

   /** Draws a styled widget at float coordinates (orbit rows move by fractions of a pixel). */
   static void draw(AbstractWidget w, float x, float y, float width, float height, int style, float alpha, boolean hovered) {
      long[] t = TIME.computeIfAbsent(w, k -> new long[1]);
      // [0] hover, [1] focus: eased per frame like 1.8 GuiButton.hoverAnim / GuiTextField.focusAnim
      float[] a = ANIM.computeIfAbsent(w, k -> new float[2]);
      long now = System.nanoTime();
      long last = t[0];
      float dt = last == 0L ? 1.0F : Math.min(0.1F, (now - last) / 1.0E9F);
      t[0] = now;
      float k = 1.0F - (float)Math.exp(-14.0F * dt);
      a[0] += ((hovered && w.active ? 1.0F : 0.0F) - a[0]) * k;
      a[1] += ((w.isFocused() ? 1.0F : 0.0F) - a[1]) * k;
      float hover = a[0];
      if (w instanceof EditBox box) {
         EditBoxStyle.draw(box, x, y, width, height, a[1], alpha);
         return;
      }

      String text;
      if (w instanceof Checkbox box) {
         text = box.getMessage().getString() + ": " + (box.selected() ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF).getString();
      } else {
         text = w.getMessage().getString();
      }

      boolean slider = w instanceof AbstractSliderButton;
      MenuStyle.button(x, y, width, height, hover, w.active, text, slider, style, alpha);
      if (slider) {
         MenuStyle.sliderKnob(x, y, width, height, (float)wtf.moonlight.gui.ext.SliderExt.of((AbstractSliderButton)w).ed$value());
      }
   }

   // ---------------------------------------------------------------- mouse

   public static boolean mouseClicked(Screen screen, MouseButtonEvent event, boolean doubleClick) {
      MenuPage page = activePage(screen);
      return page != null && page.mouseClicked(event, doubleClick);
   }

   public static boolean mouseReleased(Screen screen, MouseButtonEvent event) {
      MenuPage page = activePage(screen);
      return page != null && page.mouseReleased(event);
   }

   public static boolean mouseDragged(Screen screen, MouseButtonEvent event, double dx, double dy) {
      MenuPage page = activePage(screen);
      return page != null && page.mouseDragged(event, dx, dy);
   }

   public static boolean mouseScrolled(Screen screen, double x, double y, double h, double v) {
      MenuPage page = activePage(screen);
      return page != null && page.mouseScrolled(x, y, h, v);
   }
}
