package wtf.moonlight.gui.bind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.lwjgl.glfw.GLFW;

/**
 * Full-size ANSI keyboard for {@link BindKeyboardScreen}, in key units (1u = one letter key).
 * x grows to the right, y grows toward the player (F row at the back, Ctrl / Space at the front).
 */
final class BindKeyLayout {
   static final float WIDTH = 23.0F;
   static final float DEPTH = 6.25F;
   /** Width without the number pad. */
   static final float TKL_WIDTH = 18.5F;

   /** One keycap: GLFW key code, legend and footprint in key units. */
   static final class Key {
      final int code;
      final String label;
      final float x;
      final float y;
      final float w;
      final float h;
      // animation state, owned by the screen
      float lift;
      float flash;
      float glow;
      float depth;
      /** Projected top face of the last frame (x0 y0 .. x3 y3), for mouse picking. */
      final float[] quad = new float[8];

      Key(int code, String label, float x, float y, float w, float h) {
         this.code = code;
         this.label = label;
         this.x = x;
         this.y = y;
         this.w = w;
         this.h = h;
      }

      float cx() {
         return this.x + this.w / 2.0F;
      }

      float cy() {
         return this.y + this.h / 2.0F;
      }
   }

   private BindKeyLayout() {
   }

   static List<Key> create() {
      List<Key> keys = new ArrayList<>();
      Row row = new Row(keys);

      // F row
      row.at(0, 0).k(GLFW.GLFW_KEY_ESCAPE, "Esc", 1);
      row.at(2, 0);
      for (int i = 0; i < 12; i++) {
         if (i == 4 || i == 8) {
            row.gap(0.5F);
         }
         row.k(GLFW.GLFW_KEY_F1 + i, "F" + (i + 1), 1);
      }
      row.at(15.5F, 0).k(GLFW.GLFW_KEY_PRINT_SCREEN, "PrtSc", 1).k(GLFW.GLFW_KEY_SCROLL_LOCK, "ScrLk", 1).k(GLFW.GLFW_KEY_PAUSE, "Pause", 1);

      // number row
      float r1 = 1.25F;
      row.at(0, r1).k(GLFW.GLFW_KEY_GRAVE_ACCENT, "`", 1);
      for (int i = 1; i <= 9; i++) {
         row.k(GLFW.GLFW_KEY_0 + i, String.valueOf(i), 1);
      }
      row.k(GLFW.GLFW_KEY_0, "0", 1).k(GLFW.GLFW_KEY_MINUS, "-", 1).k(GLFW.GLFW_KEY_EQUAL, "=", 1).k(GLFW.GLFW_KEY_BACKSPACE, "Backspace", 2);
      row.at(15.5F, r1).k(GLFW.GLFW_KEY_INSERT, "Ins", 1).k(GLFW.GLFW_KEY_HOME, "Home", 1).k(GLFW.GLFW_KEY_PAGE_UP, "PgUp", 1);
      row.at(19, r1).k(GLFW.GLFW_KEY_NUM_LOCK, "Num", 1).k(GLFW.GLFW_KEY_KP_DIVIDE, "/", 1).k(GLFW.GLFW_KEY_KP_MULTIPLY, "*", 1).k(GLFW.GLFW_KEY_KP_SUBTRACT, "-", 1);

      // QWERTY row
      float r2 = r1 + 1;
      row.at(0, r2).k(GLFW.GLFW_KEY_TAB, "Tab", 1.5F);
      letters(row, "QWERTYUIOP");
      row.k(GLFW.GLFW_KEY_LEFT_BRACKET, "[", 1).k(GLFW.GLFW_KEY_RIGHT_BRACKET, "]", 1).k(GLFW.GLFW_KEY_BACKSLASH, "\\", 1.5F);
      row.at(15.5F, r2).k(GLFW.GLFW_KEY_DELETE, "Del", 1).k(GLFW.GLFW_KEY_END, "End", 1).k(GLFW.GLFW_KEY_PAGE_DOWN, "PgDn", 1);
      row.at(19, r2).k(GLFW.GLFW_KEY_KP_7, "7", 1).k(GLFW.GLFW_KEY_KP_8, "8", 1).k(GLFW.GLFW_KEY_KP_9, "9", 1);
      keys.add(new Key(GLFW.GLFW_KEY_KP_ADD, "+", 22, r2, 1, 2));

      // home row
      float r3 = r2 + 1;
      row.at(0, r3).k(GLFW.GLFW_KEY_CAPS_LOCK, "Caps", 1.75F);
      letters(row, "ASDFGHJKL");
      row.k(GLFW.GLFW_KEY_SEMICOLON, ";", 1).k(GLFW.GLFW_KEY_APOSTROPHE, "'", 1).k(GLFW.GLFW_KEY_ENTER, "Enter", 2.25F);
      row.at(19, r3).k(GLFW.GLFW_KEY_KP_4, "4", 1).k(GLFW.GLFW_KEY_KP_5, "5", 1).k(GLFW.GLFW_KEY_KP_6, "6", 1);

      // shift row
      float r4 = r3 + 1;
      row.at(0, r4).k(GLFW.GLFW_KEY_LEFT_SHIFT, "Shift", 2.25F);
      letters(row, "ZXCVBNM");
      row.k(GLFW.GLFW_KEY_COMMA, ",", 1).k(GLFW.GLFW_KEY_PERIOD, ".", 1).k(GLFW.GLFW_KEY_SLASH, "/", 1).k(GLFW.GLFW_KEY_RIGHT_SHIFT, "Shift", 2.75F);
      row.at(16.5F, r4).k(GLFW.GLFW_KEY_UP, "↑", 1);
      row.at(19, r4).k(GLFW.GLFW_KEY_KP_1, "1", 1).k(GLFW.GLFW_KEY_KP_2, "2", 1).k(GLFW.GLFW_KEY_KP_3, "3", 1);
      keys.add(new Key(GLFW.GLFW_KEY_KP_ENTER, "Ent", 22, r4, 1, 2));

      // bottom row
      float r5 = r4 + 1;
      row.at(0, r5).k(GLFW.GLFW_KEY_LEFT_CONTROL, "Ctrl", 1.25F).k(GLFW.GLFW_KEY_LEFT_SUPER, "Win", 1.25F).k(GLFW.GLFW_KEY_LEFT_ALT, "Alt", 1.25F)
         .k(GLFW.GLFW_KEY_SPACE, "", 6.25F).k(GLFW.GLFW_KEY_RIGHT_ALT, "Alt", 1.25F).k(GLFW.GLFW_KEY_RIGHT_SUPER, "Win", 1.25F)
         .k(GLFW.GLFW_KEY_MENU, "Menu", 1.25F).k(GLFW.GLFW_KEY_RIGHT_CONTROL, "Ctrl", 1.25F);
      row.at(15.5F, r5).k(GLFW.GLFW_KEY_LEFT, "←", 1).k(GLFW.GLFW_KEY_DOWN, "↓", 1).k(GLFW.GLFW_KEY_RIGHT, "→", 1);
      row.at(19, r5).k(GLFW.GLFW_KEY_KP_0, "0", 2).k(GLFW.GLFW_KEY_KP_DECIMAL, ".", 1);
      return Collections.unmodifiableList(keys);
   }

   /** The keyboard without the number pad (the keys a client bind normally uses). */
   static List<Key> tenkeyless() {
      List<Key> keys = new ArrayList<>();
      for (Key key : create()) {
         if (key.x < 19.0F) {
            keys.add(new Key(key.code, key.label, key.x, key.y, key.w, key.h));
         }
      }
      return Collections.unmodifiableList(keys);
   }

   private static void letters(Row row, String letters) {
      for (char c : letters.toCharArray()) {
         row.k(GLFW.GLFW_KEY_A + (c - 'A'), String.valueOf(c), 1);
      }
   }

   private static final class Row {
      private final List<Key> keys;
      private float x;
      private float y;

      Row(List<Key> keys) {
         this.keys = keys;
      }

      Row at(float x, float y) {
         this.x = x;
         this.y = y;
         return this;
      }

      Row gap(float w) {
         this.x += w;
         return this;
      }

      Row k(int code, String label, float w) {
         this.keys.add(new Key(code, label, this.x, this.y, w, 1));
         this.x += w;
         return this;
      }
   }
}
