package wtf.moonlight.gui.widget.impl;

import wtf.moonlight.util.render.MoonDraw;
import java.util.ArrayDeque;
import net.minecraft.client.KeyMapping;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.display.KeystrokesHud;
import wtf.moonlight.util.input.Keys;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * 普通按键显示：W / A S D、LMB RMB（可带 CPS）、空格。
 * 半透明黑块，按下渐变成白块黑字。
 */
public class KeystrokesWidget extends Widget {
   private static final float KEY = 22.0F;
   private static final float GAP = 2.0F;
   private static final float RADIUS = 3.0F;
   private static final float SPACE_H = 12.0F;
   private static final float FULL = KEY * 3.0F + GAP * 2.0F;

   private static final ArrayDeque<Long> LEFT = new ArrayDeque<>();
   private static final ArrayDeque<Long> RIGHT = new ArrayDeque<>();
  /** GameTest 用：非 0 时按位强制按下（0=W 1=A 2=S 3=D 4=LMB 5=RMB 6=Space）。 */
   public static int forcedMask;

   private final float[] press = new float[7];
   private final boolean[] wasDown = new boolean[7];
   private long lastNanos;
  // ---- Jello（Sigma 5 KeyStrokes）：48px 方块、3px 间距，L 74px / R 73px；几何 × 0.5 ----
   private static final float J_KEY = 24.0F;
   private static final float J_PAD = 1.5F;
   private static final float J_FULL = J_KEY * 3.0F + J_PAD * 2.0F;
  /** 键位在 Sigma 网格里的位置 {列, 行, 宽}：W A S D L R。 */
   private static final float[][] J_LAYOUT = {
      {1.0F, 0.0F, 24.0F}, {0.0F, 1.0F, 24.0F}, {1.0F, 1.0F, 24.0F}, {2.0F, 1.0F, 24.0F}, {0.0F, 2.0F, 37.0F}, {1.02F, 2.0F, 36.5F}
   };
  /** 松开时的波纹：{键位, 开始时间}；Sigma Animation(300, 0)。 */
   private final java.util.List<long[]> ripples = new java.util.ArrayList<>();

   public KeystrokesWidget() {
      super("Keystrokes");
      this.x = 0.01F;
      this.y = 0.4F;
      this.width = FULL;
      this.height = FULL;
   }

  /** MouseHandler.onButton（游戏内、没开界面时）按下时调用。 */
   public static void recordClick(int button) {
      ArrayDeque<Long> list = button == 0 ? LEFT : button == 1 ? RIGHT : null;
      if (list != null) {
         synchronized (list) {
            list.addLast(System.currentTimeMillis());
         }
      }
   }

   private static int cps(ArrayDeque<Long> list) {
      long now = System.currentTimeMillis();
      synchronized (list) {
         while (!list.isEmpty() && now - list.peekFirst() > 1000L) {
            list.pollFirst();
         }
         return list.size();
      }
   }

   private KeystrokesHud hud() {
      return INSTANCE.getModuleManager().getModule(KeystrokesHud.class);
   }

   private static boolean down(KeyMapping mapping, int bit) {
      if (forcedMask != 0) {
         return (forcedMask & 1 << bit) != 0;
      }
  // 没开界面时看物理按键（模块改 KeyMapping 状态不影响显示）；开着界面时看映射（InvMove 之类）
      return mc.gui.screen() == null ? Keys.isPhysicallyDown(mapping) : mapping.isDown();
   }

   @Override
   protected void updateSize() {
      KeystrokesHud hud = this.hud();
      if (hud.mode.is("Jello")) {
         this.width = J_FULL;
         this.height = J_FULL;
         return;
      }

      float h = KEY * 2.0F + GAP;
      if (hud.mouse.get()) {
         h += GAP + KEY;
      }
      if (hud.space.get()) {
         h += GAP + SPACE_H;
      }
      this.width = FULL;
      this.height = h;
   }

   @Override
   public void onShader(Shader2DEvent event) {
   }

   private void tick() {
      long nanos = System.nanoTime();
      float dt = this.lastNanos == 0L ? 0.0F : Math.min(0.1F, (nanos - this.lastNanos) / 1.0E9F);
      this.lastNanos = nanos;
      var o = mc.options;
      boolean[] state = {
         down(o.keyUp, 0), down(o.keyLeft, 1), down(o.keyDown, 2), down(o.keyRight, 3),
         down(o.keyAttack, 4), down(o.keyUse, 5), down(o.keyJump, 6)
      };
  // 按下/松开都约 80ms 淡过去
      float step = dt / 0.08F;
      for (int i = 0; i < state.length; i++) {
         this.press[i] = state[i] ? Math.min(1.0F, this.press[i] + step) : Math.max(0.0F, this.press[i] - step);
  // 波纹只有 Jello 样式会画；原版只在键盘键松开时加（不含左右键），其它样式下也别攒
         if (this.wasDown[i] && !state[i] && i < 4 && this.hud().mode.is("Jello")) {
            this.ripples.add(new long[]{jelloIndex(i), System.currentTimeMillis()});
         }

         this.wasDown[i] = state[i];
      }
   }

   /** press[] 的顺序（W A S D LMB RMB）与 J_LAYOUT 一致。 */
   private static int jelloIndex(int i) {
      return i;
   }

   private void renderJello(KeystrokesHud hud) {
      float bx = this.renderX;
      float by = this.renderY;
      boolean blur = hud.jelloBlur.get();
      float mul = blur ? 0.5F : 1.0F;
      String[] labels = {keyName(mc.options.keyUp), keyName(mc.options.keyLeft), keyName(mc.options.keyDown), keyName(mc.options.keyRight), "L", "R"};
      FontRenderer font = wtf.moonlight.gui.jello.JelloTheme.light(18.0F);
  // 原版键帽是方角（不是圆角）；字按 cap 高在键的正中，和普通按键显示同一套 textOffset
      float labelY = J_KEY / 2.0F + MoonDraw.textOffset(18.0F);
      for (int i = 0; i < J_LAYOUT.length; i++) {
         float kx = bx + (int)(J_LAYOUT[i][0] * (J_LAYOUT[i][2] * 2.0F + 3.0F)) / 2.0F;
         float ky = by + (int)(J_LAYOUT[i][1] * (48.0F + 3.0F)) / 2.0F;
         float kw = J_LAYOUT[i][2];
         if (blur) {
            Draw2D.blur(kx, ky, kw, J_KEY, 0.0F, 1.0F);
         }
  // 原版键帽是方角；外面那层是黑色 shadow 贴图（纯黑 + alpha 渐变，白色只是 tint），压在键下面
         Draw2D.shadow(kx, ky, kw, J_KEY, 0.0F, 5.0F,
            wtf.moonlight.gui.jello.JelloTheme.alpha(0xFF000000, 0.3F * mul));
         int fill = this.wasDown[i] ? 0xFFFEFEFE : 0xFF010101;
         Draw2D.rect(kx, ky, kw, J_KEY, wtf.moonlight.gui.jello.JelloTheme.alpha(fill, 0.5F * mul));
         String label = labels[i];
         wtf.moonlight.gui.jello.JelloDraw.text(font, label, kx + (kw - font.getStringWidth(label)) / 2.0F, ky + labelY, 0xFFFEFEFE);
      }

      long now = System.currentTimeMillis();
      java.util.Iterator<long[]> it = this.ripples.iterator();
      while (it.hasNext()) {
         long[] r = it.next();
         int i = (int)r[0];
         float p = Math.min(1.0F, (now - r[1]) / 300.0F);
         float kx = bx + (int)(J_LAYOUT[i][0] * (J_LAYOUT[i][2] * 2.0F + 3.0F)) / 2.0F;
         float ky = by + (int)(J_LAYOUT[i][1] * (48.0F + 3.0F)) / 2.0F;
         float kw = J_LAYOUT[i][2];
         float alpha = (1.0F - p * (0.5F + p * 0.5F)) * 0.8F;
         int color = wtf.moonlight.gui.jello.JelloTheme.alpha(blur ? 0xFFFFFFFF : 0xFFA9A9A9, alpha);
         Draw2D.pushClip(kx, ky, kw, J_KEY, 0.0F);
         try {
            Draw2D.circle(kx + kw / 2.0F, ky + J_KEY / 2.0F, ((kw * 2.0F - 4.0F) * p + 4.0F) / 2.0F, color);
         } finally {
            Draw2D.popClip();
         }

         if (p >= 1.0F) {
            it.remove();
         }
      }
   }

   private static String keyName(KeyMapping mapping) {
      String s = mapping.getTranslatedKeyMessage().getString();
      return s.length() > 3 ? s.substring(0, 1).toUpperCase(java.util.Locale.ROOT) : s.toUpperCase(java.util.Locale.ROOT);
   }

   @Override
   public void render() {
      this.tick();
      KeystrokesHud hud = this.hud();
      if (hud.mode.is("Jello")) {
         this.renderJello(hud);
         return;
      }

      float x = this.renderX;
      float y = this.renderY;
      float step = KEY + GAP;
      this.key(x + step, y, KEY, KEY, 0, "W", null);
      y += step;
      this.key(x, y, KEY, KEY, 1, "A", null);
      this.key(x + step, y, KEY, KEY, 2, "S", null);
      this.key(x + step * 2.0F, y, KEY, KEY, 3, "D", null);
      y += KEY;
      if (hud.mouse.get()) {
         y += GAP;
         float half = (FULL - GAP) / 2.0F;
         boolean showCps = hud.cps.get();
         this.key(x, y, half, KEY, 4, "LMB", showCps ? cps(LEFT) + " CPS" : null);
         this.key(x + half + GAP, y, half, KEY, 5, "RMB", showCps ? cps(RIGHT) + " CPS" : null);
         y += KEY;
      }
      if (hud.space.get()) {
         y += GAP;
         this.key(x, y, FULL, SPACE_H, 6, null, null);
      }
   }

   private void key(float x, float y, float w, float h, int i, String label, String sub) {
      float p = this.press[i];
      int bg = mix(0x78000000, 0xC8FFFFFF, p);
      int fg = mix(0xFFFFFFFF, 0xFF000000, p);
      Draw2D.round(x, y, w, h, RADIUS, bg);
      float cx = x + w / 2.0F;
      float cy = y + h / 2.0F;
      if (label == null) {
         float bw = w * 0.35F;
         Draw2D.rect(cx - bw / 2.0F, cy - 0.5F, bw, 1.0F, fg);
      } else if (sub == null) {
         float size = label.length() > 1 ? 13.0F : 15.0F;
         centered(Fonts.interMedium.get(size), size, label, cx, cy, fg);
      } else {
         centered(Fonts.interMedium.get(12.0F), 12.0F, label, cx, cy - 3.8F, fg);
         centered(Fonts.interMedium.get(9.0F), 9.0F, sub, cx, cy + 4.6F, fg);
      }
   }

   private static void centered(FontRenderer font, float size, String s, float cx, float cy, int color) {
      font.drawString(s, cx - font.getStringWidth(s) / 2.0F, cy + MoonDraw.textOffset(size), color);
   }

   private static int mix(int a, int b, float t) {
      return ColorUtil.interpolateColor2(new java.awt.Color(a, true), new java.awt.Color(b, true), t);
   }

   @Override
   public boolean shouldRender() {
      return this.hud().isEnabled();
   }
}
