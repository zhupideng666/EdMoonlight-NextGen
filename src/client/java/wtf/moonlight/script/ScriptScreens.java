package wtf.moonlight.script;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.legacy.LegacyScreen;

/**
 * gui.screen({...})：脚本自己的界面。回调（this = 界面句柄，坐标是 GUI 像素）：
 * init(w, h) draw(mouseX, mouseY, partialTicks) click(x, y, button) release(x, y, button) drag(x, y, button)
 * scroll(x, y, amount) key(keyCode, char) tick() close()。返回 false 的 key 回调可以拦下 ESC。
 * 自带控件 s.button / slider / toggle / input / label：位置和值都是对象字段，脚本随时改。
 */
final class ScriptScreens {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final List<JsScreen> OPEN = new ArrayList<>();

   private ScriptScreens() {
   }

   /** 脚本卸载：关掉它打开的界面。 */
   static void release(Script s) {
      if (mc.gui != null && mc.gui.screen() instanceof JsScreen js && js.script == s) {
         Runnable close = () -> mc.gui.setScreen(null);
         if (mc.isSameThread()) {
            close.run();
         } else {
            mc.execute(close);
         }
      }

      OPEN.removeIf(x -> x.script == s);
   }

   static final class Widget {
      final String kind;
      final Scriptable h;
      boolean dragging;
      boolean focused;

      Widget(String kind, Scriptable h) {
         this.kind = kind;
         this.h = h;
      }

      float x() {
         return Js.f(this.h, "x", 0);
      }

      float y() {
         return Js.f(this.h, "y", 0);
      }

      float w() {
         return Js.f(this.h, "width", 100);
      }

      float hh() {
         return Js.f(this.h, "height", 20);
      }

      boolean visible() {
         return Js.b(this.h, "visible", true);
      }

      boolean hover(double mx, double my) {
         return mx >= this.x() && mx < this.x() + this.w() && my >= this.y() && my < this.y() + this.hh();
      }
   }

   static final class JsScreen extends LegacyScreen {
      final Script script;
      final Scriptable handle;
      final List<Widget> widgets = new ArrayList<>();

      JsScreen(Script script, Scriptable handle) {
         super(net.minecraft.network.chat.Component.literal(Js.s(handle, "title", "Script")));
         this.script = script;
         this.handle = handle;
      }

      private Object call(String name, Object... args) {
         Object fn = Js.get(this.handle, name);
         if (!(fn instanceof Function) || !this.script.active()) {
            return null;
         }

         return this.script.invoke("screen " + name, fn, this.handle, args, Script.FRAME_BUDGET);
      }

      private void fire(Widget w, String name, Object... args) {
         Object fn = Js.get(w.h, name);
         if (fn instanceof Function && this.script.active()) {
            this.script.invoke("widget " + name, fn, w.h, args, Script.FRAME_BUDGET);
         }
      }

      @Override
      public void initGui() {
         Js.set(this.handle, "width", this.width);
         Js.set(this.handle, "height", this.height);
         this.call("init", this.width, this.height);
      }

      @Override
      public void drawScreen(int mouseX, int mouseY, float partialTicks) {
         if (Js.b(this.handle, "background", true)) {
            this.drawDefaultBackground();
         }

         ScriptDraw.beginFrame(new ScaledResolution(mc));
         ScriptDraw.beginLocal(0.0F, 0.0F, 1.0F);
         try {
            this.call("draw", mouseX, mouseY, partialTicks);
            for (Widget w : this.widgets.toArray(new Widget[0])) {
               if (w.visible()) {
                  this.drawWidget(w, mouseX, mouseY);
               }
            }

            this.call("drawOver", mouseX, mouseY, partialTicks);
         } finally {
            ScriptDraw.endLocal();
         }
      }

      private void drawWidget(Widget w, int mx, int my) {
         float x = w.x();
         float y = w.y();
         float ww = w.w();
         float h = w.hh();
         int accent = Js.color(Js.get(w.h, "color"), ScriptDraw.ui().color(0));
         boolean hover = w.hover(mx, my) && Js.b(w.h, "enabled", true);
         ScriptFonts.Style st = ScriptFonts.Style.of(Js.get(w.h, "font"), null);
         st.valign = "middle";
         String text = Js.s(w.h, "text", "");
         switch (w.kind) {
            case "button" -> {
               int bg = hover ? 0xCC2A2A30 : 0xB0202026;
               RoundedUtil.drawRound(x, y, ww, h, Math.min(6.0F, h / 2.0F), new Color(bg, true));
               st.align = "center";
               ScriptFonts.draw(text, x + ww / 2.0F, y + h / 2.0F, Js.b(w.h, "enabled", true) ? -1 : 0xFF808080, st);
            }
            case "toggle" -> {
               boolean on = Js.b(w.h, "value", false);
               float sw = Math.min(26.0F, h * 1.6F);
               float sh = Math.min(14.0F, h - 4.0F);
               float sx = x + ww - sw;
               float sy = y + (h - sh) / 2.0F;
               RoundedUtil.drawRound(sx, sy, sw, sh, sh / 2.0F, new Color(on ? accent : 0xFF3A3A40, true));
               float k = sh - 4.0F;
               RoundedUtil.drawRound(on ? sx + sw - k - 2.0F : sx + 2.0F, sy + 2.0F, k, k, k / 2.0F, Color.WHITE);
               ScriptFonts.draw(text, x, y + h / 2.0F, -1, st);
            }
            case "slider" -> {
               double min = Js.d(w.h, "min", 0);
               double max = Js.d(w.h, "max", 1);
               double v = Js.d(w.h, "value", min);
               float p = (float)Math.max(0.0, Math.min(1.0, (v - min) / Math.max(1.0E-9, max - min)));
               float barY = y + h - 6.0F;
               RoundedUtil.drawRound(x, barY, ww, 4.0F, 2.0F, new Color(0xFF3A3A40, true));
               RoundedUtil.drawRound(x, barY, Math.max(4.0F, ww * p), 4.0F, 2.0F, new Color(accent, true));
               RoundedUtil.drawRound(x + ww * p - 4.0F, barY - 2.0F, 8.0F, 8.0F, 4.0F, Color.WHITE);
               st.valign = "top";
               double step = Js.d(w.h, "step", 0);
               String val = step >= 1.0 || step == 0 && v == Math.rint(v) ? String.valueOf((long)Math.rint(v)) : String.format("%.2f", v);
               ScriptFonts.draw(text, x, y, -1, st);
               st.align = "right";
               ScriptFonts.draw(val, x + ww, y, 0xFFB0B0B8, st);
            }
            case "input" -> {
               RoundedUtil.drawRound(x, y, ww, h, 4.0F, new Color(w.focused ? 0xD0303038 : 0xB0202026, true));
               if (w.focused) {
                  RoundedUtil.drawRound(x, y + h - 1.5F, ww, 1.5F, 0.75F, new Color(accent, true));
               }

               String value = Js.s(w.h, "value", "");
               boolean empty = value.isEmpty();
               String shown = empty ? Js.s(w.h, "placeholder", "") : Js.b(w.h, "password", false) ? "*".repeat(value.length()) : value;
               boolean caret = w.focused && System.currentTimeMillis() / 500L % 2L == 0L;
               ScriptFonts.draw(shown + (caret ? "_" : ""), x + 5.0F, y + h / 2.0F, empty ? 0xFF808088 : -1, st);
            }
            default -> {
               st.align = Js.s(w.h, "align", "left");
               ScriptFonts.draw(text, x, y + h / 2.0F, Js.color(Js.get(w.h, "textColor"), -1), st);
            }
         }
      }

      @Override
      protected void keyTyped(char typedChar, int keyCode) {
         Widget focus = null;
         for (Widget w : this.widgets) {
            if (w.focused && w.kind.equals("input")) {
               focus = w;
            }
         }

         int lwjgl = keyCode == 0 ? 0 : Legacy18.toLwjgl(keyCode);
         if (focus != null) {
            String v = Js.s(focus.h, "value", "");
            if (typedChar >= ' ' && typedChar != 127) {
               int max = Js.i(focus.h, "maxLength", 256);
               if (v.length() < max) {
                  v = v + typedChar;
               }
            } else if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE && !v.isEmpty()) {
               v = v.substring(0, v.length() - 1);
            } else if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_V && isCtrlKeyDown()) {
               v = v + getClipboardString();
            } else if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
               this.fire(focus, "onSubmit", v);
               return;
            } else if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
               focus.focused = false;
               return;
            }

            if (!v.equals(Js.s(focus.h, "value", ""))) {
               Js.set(focus.h, "value", v);
               this.fire(focus, "onChange", v);
            }

            return;
         }

         Object r = this.call("key", lwjgl, typedChar == 0 ? "" : String.valueOf(typedChar));
         if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && !Js.isFalse(r) && Js.b(this.handle, "closeOnEsc", true)) {
            mc.gui.setScreen(null);
         }
      }

      @Override
      protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
         for (Widget w : this.widgets) {
            w.focused = false;
         }

         for (int i = this.widgets.size() - 1; i >= 0; i--) {
            Widget w = this.widgets.get(i);
            if (!w.visible() || !Js.b(w.h, "enabled", true) || !w.hover(mouseX, mouseY) || mouseButton != 0) {
               continue;
            }

            switch (w.kind) {
               case "button" -> {
                  mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
                  this.fire(w, "onClick", mouseX, mouseY);
               }
               case "toggle" -> {
                  boolean v = !Js.b(w.h, "value", false);
                  Js.set(w.h, "value", v);
                  this.fire(w, "onChange", v);
               }
               case "slider" -> {
                  w.dragging = true;
                  this.slide(w, mouseX);
               }
               case "input" -> w.focused = true;
               default -> this.fire(w, "onClick", mouseX, mouseY);
            }

            return;
         }

         this.call("click", mouseX, mouseY, mouseButton);
      }

      private void slide(Widget w, double mx) {
         double min = Js.d(w.h, "min", 0);
         double max = Js.d(w.h, "max", 1);
         double step = Js.d(w.h, "step", 0);
         double p = Math.max(0.0, Math.min(1.0, (mx - w.x()) / Math.max(1.0F, w.w())));
         double v = min + (max - min) * p;
         if (step > 0) {
            v = Math.round(v / step) * step;
         }

         v = Math.max(min, Math.min(max, v));
         if (v != Js.d(w.h, "value", min)) {
            Js.set(w.h, "value", v);
            this.fire(w, "onChange", v);
         }
      }

      @Override
      protected void mouseReleased(int mouseX, int mouseY, int state) {
         for (Widget w : this.widgets) {
            w.dragging = false;
         }

         this.call("release", mouseX, mouseY, state);
      }

      @Override
      protected void mouseClickMove(int mouseX, int mouseY, int button, long time) {
         for (Widget w : this.widgets) {
            if (w.dragging) {
               this.slide(w, mouseX);
               return;
            }
         }

         this.call("drag", mouseX, mouseY, button);
      }

      @Override
      public void handleMouseInput() {
         int wheel = Mouse.getEventDWheel();
         if (wheel != 0) {
            float[] m = ScriptDraw.mouseScreen();
            this.call("scroll", m[0], m[1], wheel > 0 ? 1 : -1);
         }
      }

      @Override
      public void updateScreen() {
         this.call("tick");
      }

      @Override
      public void onGuiClosed() {
         OPEN.remove(this);
         this.call("close");
      }

      @Override
      public boolean doesGuiPauseGame() {
         return Js.b(this.handle, "pause", false);
      }

      @Override
      public boolean GuiInvMove() {
         return !Js.b(this.handle, "allowMove", false);
      }
   }

   private static Scriptable widget(JsScreen s, String kind, Args a) {
      Scriptable h = a.isObj(1) ? a.obj(1) : Js.obj();
      if (!a.isObj(1)) {
         // 位置参数：(text, x, y, width, height, onX)
         Js.set(h, "text", a.s(1, ""));
         Js.set(h, "x", a.d(2, 0));
         Js.set(h, "y", a.d(3, 0));
         Js.set(h, "width", a.d(4, 100));
         Js.set(h, "height", a.d(5, 20));
         if (a.isFn(6)) {
            Js.set(h, kind.equals("button") || kind.equals("label") ? "onClick" : "onChange", a.arg(6));
         }
      }

      if (kind.equals("slider") && Js.isNil(Js.get(h, "value"))) {
         Js.set(h, "value", Js.d(h, "min", 0));
      }

      Widget w = new Widget(kind, h);
      s.widgets.add(w);
      Js.defProc(h, "remove", b -> s.widgets.remove(w));
      Js.def(h, "focused", b -> w.focused);
      Js.defProc(h, "focus", b -> {
         for (Widget o : s.widgets) {
            o.focused = false;
         }

         w.focused = kind.equals("input");
      });
      return h;
   }

   static Scriptable create(Script script) {
      Scriptable gui = Js.obj();
      // gui.screen({title, pause=false, background=true, closeOnEsc=true, allowMove=false, init, draw, click, ...}) -> 界面句柄
      Js.def(gui, "screen", a -> {
         Scriptable h = a.isObj(1) ? a.obj(1) : Js.obj();
         if (a.isStr(1)) {
            Js.set(h, "title", a.str(1));
         }

         JsScreen s = new JsScreen(script, h);
         for (String k : new String[]{"button", "slider", "toggle", "input", "label"}) {
            Js.def(h, k, b -> widget(s, k, b));
         }

         Js.defProc(h, "clear", b -> s.widgets.clear());
         Js.defProc(h, "open", b -> {
            OPEN.add(s);
            // 下一轮主线程循环再打开：不在别的界面的回调中间换界面
            mc.execute(() -> mc.gui.setScreen(s));
         });
         Js.defProc(h, "close", b -> mc.execute(() -> {
            if (mc.gui.screen() == s) {
               mc.gui.setScreen(null);
            }
         }));
         Js.def(h, "isOpen", b -> mc.gui.screen() == s);
         Js.def(h, "mouse", b -> {
            float[] m = ScriptDraw.mouseScreen();
            Scriptable p = Js.obj();
            Js.set(p, "x", (double)m[0]);
            Js.set(p, "y", (double)m[1]);
            return p;
         });
         return h;
      });
      // gui.current() -> 当前界面的类名（1.8 名字，和 client.screen() 一样）；gui.isScript() 当前是不是脚本界面
      Js.def(gui, "isScriptScreen", a -> mc.gui.screen() instanceof JsScreen);
      Js.defProc(gui, "close", a -> mc.execute(() -> mc.gui.setScreen(null)));
      return gui;
   }
}
