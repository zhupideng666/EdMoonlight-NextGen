package wtf.moonlight.command;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.EditBox;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * LiquidBounce-style suggestion list for client ('.') commands, drawn above the chat input field.
 * The highlighted selection follows the arrow keys and the mouse, and is mirrored into the input
 * field as light ghost text. Tab or a mouse click completes the selected candidate.
 */
public class CommandCompletion {
   private static final int MAX_VISIBLE = 10;
   private static final int ENTRY_HEIGHT = 13;
   private static final int PADDING = 4;
   private static final int BACKGROUND_COLOR = 0xAA0A0A0E;
   private static final int SELECTION_COLOR = 0x2EFFFFFF;
   private static final int SELECTED_TEXT_COLOR = 0xFFFFD75F;
   private static final int TEXT_COLOR = 0xFFBFBFBF;
   private static final int BORDER_COLOR = 0xFFAAAAAA;
   private static final int SCROLLBAR_TRACK_COLOR = 0x33FFFFFF;
   private static final int SCROLLBAR_THUMB_COLOR = 0xCCFFFFFF;

   private List<String> candidates = new ArrayList<>();
   private int selected;
   private int scrollOffset;
   private String lastInput = "";
   private int panelX;
   private int panelY;
   private int panelWidth;
   private int panelHeight;
   private int lastMouseX = -1;
   private int lastMouseY = -1;

   public boolean isActive() {
      return !this.candidates.isEmpty();
   }

   public void update(String input) {
      if (input == null || !input.startsWith(".") || Client.INSTANCE.getCommandManager() == null) {
         this.candidates = new ArrayList<>();
         this.selected = 0;
         this.scrollOffset = 0;
         this.lastInput = input == null ? "" : input;
         return;
      }

      if (input.equals(this.lastInput)) {
         return;
      }

      this.lastInput = input;
      this.candidates = Client.INSTANCE.getCommandManager().getCompletions(input.substring(1));
      if (this.candidates.size() == 1 && this.candidates.get(0).equalsIgnoreCase(currentToken(input))) {
         this.candidates.clear();
      }

      this.selected = 0;
      this.scrollOffset = 0;
   }

   /**
    * Remainder of the selected candidate beyond the typed token, rendered as ghost text.
    */
   public String getGhost(String input) {
      if (this.candidates.isEmpty() || this.selected >= this.candidates.size()) {
         return null;
      }

      String token = currentToken(input);
      String candidate = this.candidates.get(this.selected);
      return candidate.length() > token.length() && candidate.regionMatches(true, 0, token, 0, token.length())
         ? candidate.substring(token.length())
         : null;
   }

   public void tab(EditBox field, boolean reverse) {
      if (this.candidates.isEmpty()) {
         return;
      }

      String token = currentToken(field.getValue());
      if (token.equalsIgnoreCase(this.candidates.get(this.selected))) {
         this.selected = Math.floorMod(this.selected + (reverse ? -1 : 1), this.candidates.size());
      }

      this.completeTo(field, this.candidates.get(this.selected));
      this.ensureVisible();
   }

   public void move(int direction) {
      if (this.candidates.isEmpty()) {
         return;
      }

      this.selected = Math.floorMod(this.selected + direction, this.candidates.size());
      this.ensureVisible();
   }

   public void scroll(int direction) {
      int max = this.candidates.size() - MAX_VISIBLE;
      if (max > 0) {
         this.scrollOffset = Math.max(0, Math.min(this.scrollOffset + direction, max));
      }
   }

   /**
    * Completes the clicked candidate. Returns true when the click landed on the panel and was consumed.
    */
   public boolean click(int mouseX, int mouseY, EditBox field) {
      if (this.candidates.isEmpty() || mouseX < this.panelX || mouseX >= this.panelX + this.panelWidth || mouseY < this.panelY || mouseY >= this.panelY + this.panelHeight) {
         return false;
      }

      int index = this.entryAt(mouseY);
      if (index >= 0 && index < this.candidates.size()) {
         this.selected = index;
         this.completeTo(field, this.candidates.get(index));
      }

      return true;
   }

   public void render(int screenHeight, int mouseX, int mouseY) {
      if (this.candidates.isEmpty()) {
         this.panelWidth = 0;
         this.panelHeight = 0;
         return;
      }

      FontRenderer fr = Fonts.interRegular.get(18);
      int visible = Math.min(this.candidates.size(), MAX_VISIBLE);
      int contentWidth = 0;

      for (String candidate : this.candidates) {
         contentWidth = Math.max(contentWidth, fr.getStringWidth(candidate));
      }

      boolean scrollbar = this.candidates.size() > MAX_VISIBLE;
      int width = PADDING * 2 + contentWidth + (scrollbar ? 6 : 0);
      int height = visible * ENTRY_HEIGHT + PADDING;
      int x = 4;
      int bottom = screenHeight - 16;
      int top = bottom - height;
      Draw2D.rect(x, top, width, height, BACKGROUND_COLOR);
      this.scrollOffset = Math.min(this.scrollOffset, Math.max(0, this.candidates.size() - visible));
      boolean mouseMoved = mouseX != this.lastMouseX || mouseY != this.lastMouseY;
      this.lastMouseX = mouseX;
      this.lastMouseY = mouseY;

      for (int i = 0; i < visible; i++) {
         int index = this.scrollOffset + i;
         int entryY = top + PADDING / 2 + i * ENTRY_HEIGHT;
         if (mouseMoved && mouseX >= x && mouseX < x + width && mouseY >= entryY && mouseY < entryY + ENTRY_HEIGHT) {
            this.selected = index;
         }

         boolean highlighted = index == this.selected;
         if (highlighted) {
            Draw2D.rect(x + 1, entryY, width - 2, ENTRY_HEIGHT, SELECTION_COLOR);
         }

         fr.drawString(this.candidates.get(index), x + PADDING, entryY + 2, highlighted ? SELECTED_TEXT_COLOR : TEXT_COLOR);
      }

      for (int dot = x; dot < x + width; dot += 3) {
         Draw2D.rect(dot, top, Math.min(1, x + width - dot), 1, BORDER_COLOR);
         Draw2D.rect(dot, bottom - 1, Math.min(1, x + width - dot), 1, BORDER_COLOR);
      }

      if (scrollbar) {
         int trackX = x + width - 4;
         Draw2D.rect(trackX, top + 2, 2, height - 4, SCROLLBAR_TRACK_COLOR);
         int trackHeight = height - 4;
         int thumbHeight = Math.max(10, trackHeight * visible / this.candidates.size());
         int thumbY = top + 2 + (int)((trackHeight - thumbHeight) * ((float)this.scrollOffset / (this.candidates.size() - visible)));
         Draw2D.rect(trackX, thumbY, 2, thumbHeight, SCROLLBAR_THUMB_COLOR);
      }

      this.panelX = x;
      this.panelY = top;
      this.panelWidth = width;
      this.panelHeight = height;
   }

   private int entryAt(int mouseY) {
      int index = this.scrollOffset + (mouseY - this.panelY - PADDING / 2) / ENTRY_HEIGHT;
      int max = Math.min(this.scrollOffset + MAX_VISIBLE, this.candidates.size());
      return index >= this.scrollOffset && index < max ? index : -1;
   }

   private void completeTo(EditBox field, String candidate) {
      String input = field.getValue();
      int index = input.lastIndexOf(32);
      String text = (index < 0 ? "." : input.substring(0, index + 1)) + candidate;
      this.lastInput = text;
      field.setValue(text);
   }

   private static String currentToken(String input) {
      int index = input.lastIndexOf(32);
      return index < 0 ? input.substring(1) : input.substring(index + 1);
   }

   private void ensureVisible() {
      if (this.selected < this.scrollOffset) {
         this.scrollOffset = this.selected;
      } else if (this.selected >= this.scrollOffset + MAX_VISIBLE) {
         this.scrollOffset = this.selected - MAX_VISIBLE + 1;
      }
   }
}
