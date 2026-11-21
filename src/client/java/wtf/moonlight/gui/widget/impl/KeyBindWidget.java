package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.display.KeyBindHud;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * Key Bind HUD。Modern = 与 PlayerList 雷达卡片同一视觉：标题行（键帽图标 + 标题 + 数量胶囊）+ 每行状态点、模块名、键帽。
 * 开着的模块键帽亮主题色（像按下的键），关着的灰；行的进出/重排/开关都有缓动。Classic = 旧 Type 1。
 */
public class KeyBindWidget extends Widget {
   private static final float PAD = HudCard.PAD;
   private static final float HEADER_H = HudCard.HEADER_H;
   private static final float ROW_H = HudCard.ROW_H;
   private static final float RADIUS = HudCard.RADIUS;
   private static final float MIN_W = 104.0F;
   private static final float SPEED = HudCard.SPEED;
   // Inter 字形度量（相对 drawString 的 y）：capTop = -3.01 + 0.131*size，baseline = -3.02 + 0.507*size
   private static final float OFF_14 = textOffset(14.0F);

   private final Map<Module, Row> rows = new IdentityHashMap<>();
   private final List<Row> ordered = new ArrayList<>();
   private final List<ClassicRow> classicRows = new ArrayList<>();
   private long lastFrame;
   private float panelW = MIN_W;
   private float panelH;
   private int activeCount;

   private static final class Row {
      final Module module;
      String key = "";
      float keyW;
      float nameW;
      float weight;
      float slot = -1.0F;
      float on;
      int target;
      boolean visible;

      Row(Module module) {
         this.module = module;
      }
   }

   private record ClassicRow(String name, String bind, float bindWidth, float alpha) {
   }

   public KeyBindWidget() {
      super("Key Bind");
      this.x = 0.0F;
      this.y = 0.0F;
      this.width = 80.0F;
      this.height = 20.0F;
   }

   private KeyBindHud hud() {
      return INSTANCE.getModuleManager().getModule(KeyBindHud.class);
   }

   private boolean classic() {
      return this.hud().mode.is("Classic");
   }

   private static float textOffset(float size) {
      float capTop = -3.01F + 0.131F * size;
      float baseline = -3.02F + 0.507F * size;
      return -(baseline - capTop) / 2.0F - capTop;
   }

   private static float approach(float current, float target, float k) {
      float next = current + (target - current) * k;
      return Math.abs(target - next) < 0.01F ? target : next;
   }

   /** LWJGL 风格键名（RSHIFT / LCONTROL / GRAVE）转成键帽上好看的短名。 */
   static String prettyKey(int code) {
      String raw = Keyboard.getKeyName(code);
      if (raw == null || raw.isEmpty()) {
         return "?";
      }

      String upper = raw.toUpperCase(Locale.ROOT);
      String side = "";
      String base = upper;
      if (upper.length() > 1 && (upper.startsWith("L") || upper.startsWith("R"))
         && (upper.endsWith("SHIFT") || upper.endsWith("CONTROL") || upper.endsWith("MENU") || upper.endsWith("ALT")
            || upper.endsWith("METADATA") || upper.endsWith("WIN") || upper.endsWith("SUPER"))) {
         side = upper.substring(0, 1);
         base = upper.substring(1);
      } else if (upper.startsWith("LEFT ") || upper.startsWith("RIGHT ")) {
         side = upper.substring(0, 1);
         base = upper.substring(upper.indexOf(' ') + 1);
      }

      String pretty = switch (base) {
         case "SHIFT" -> "Shift";
         case "CONTROL", "CTRL" -> "Ctrl";
         case "MENU", "ALT" -> "Alt";
         case "METADATA", "WIN", "SUPER" -> "Win";
         case "GRAVE", "`" -> "~";
         case "RETURN", "ENTER" -> "Enter";
         case "BACK", "BACKSPACE" -> "Bksp";
         case "CAPITAL", "CAPS LOCK" -> "Caps";
         case "ESCAPE" -> "Esc";
         case "PRIOR", "PAGE UP" -> "PgUp";
         case "NEXT", "PAGE DOWN" -> "PgDn";
         case "INSERT" -> "Ins";
         case "DELETE" -> "Del";
         case "SPACE" -> "Space";
         case "TAB" -> "Tab";
         case "HOME" -> "Home";
         case "END" -> "End";
         case "UP" -> "Up";
         case "DOWN" -> "Down";
         case "LEFT" -> "Left";
         case "RIGHT" -> "Right";
         default -> {
            if (base.startsWith("NUMPAD") && base.length() > 6) {
               yield "Num " + base.substring(6);
            }
            if (base.length() <= 3) {
               yield base;
            }
            yield base.charAt(0) + base.substring(1).toLowerCase(Locale.ROOT);
         }
      };
      return side.isEmpty() ? pretty : side + pretty;
   }

   @Override
   protected void updateSize() {
      if (wtf.moonlight.script.HudStyles.active("keybind")) {
         return;
      }

      if (this.classic()) {
         this.classicLayout();
      } else {
         this.layout();
      }
   }

   private float frameFactor() {
      long now = System.nanoTime();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1.0E9F);
      this.lastFrame = now;
      return this.hud().animations.get() ? 1.0F - (float)Math.exp(-SPEED * dt) : 1.0F;
   }

   private void layout() {
      float k = this.frameFactor();
      KeyBindHud hud = this.hud();
      boolean showDisabled = hud.showDisabled.get();
      FontRenderer nameFont = Fonts.interMedium.get(14.0F);
      FontRenderer keyFont = Fonts.interSemiBold.get(12.0F);

      for (Row row : this.rows.values()) {
         row.visible = false;
      }

      List<Row> wanted = new ArrayList<>();
      this.activeCount = 0;
      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         int bind = module.getKeyBind();
         if (bind == 0) {
            continue;
         }

         boolean enabled = module.isEnabled();
         if (!enabled && !showDisabled) {
            continue;
         }

         Row row = this.rows.computeIfAbsent(module, Row::new);
         String key = prettyKey(bind);
         if (!key.equals(row.key)) {
            row.key = key;
            row.keyW = keyFont.getStringWidth(key);
         }
         if (row.nameW == 0.0F) {
            row.nameW = nameFont.getStringWidth(module.getName());
         }
         row.visible = true;
         wanted.add(row);
         if (enabled) {
            this.activeCount++;
         }
      }

      // 顺序固定（按名字），开着的可选排前面；同一模块切换开关时靠槽位缓动挪过去
      boolean enabledFirst = showDisabled && hud.enabledFirst.get();
      wanted.sort((a, b) -> {
         if (enabledFirst && a.module.isEnabled() != b.module.isEnabled()) {
            return a.module.isEnabled() ? -1 : 1;
         }
         return a.module.getName().compareToIgnoreCase(b.module.getName());
      });
      for (int i = 0; i < wanted.size(); i++) {
         wanted.get(i).target = i;
      }

      // 消失的行留在原槽位淡出，不占新行的位置
      float maxRight = 0.0F;
      float extent = 0.0F;
      this.ordered.clear();
      for (Iterator<Row> it = this.rows.values().iterator(); it.hasNext(); ) {
         Row row = it.next();
         if (row.visible) {
            if (row.slot < 0.0F) {
               row.slot = row.target;
               row.on = row.module.isEnabled() ? 1.0F : 0.0F;
            }
            row.weight = approach(row.weight, 1.0F, k);
            row.slot = approach(row.slot, row.target, k);
         } else {
            row.weight = approach(row.weight, 0.0F, k);
            if (row.weight <= 0.0F) {
               it.remove();
               continue;
            }
         }

         row.on = approach(row.on, row.module.isEnabled() ? 1.0F : 0.0F, k);
         this.ordered.add(row);
         maxRight = Math.max(maxRight, row.nameW + 12.0F + HudCard.chipWidth(row.keyW));
         if (row.visible) {
            extent = Math.max(extent, row.target + 1.0F);
         }
      }

      this.panelH = approach(this.panelH, HudCard.listHeight(extent), k);
      float headerW = HudCard.headerWidth("Keybinds", this.countText());
      float rowW = HudCard.TEXT_X + maxRight + PAD;
      float targetW = Math.max(MIN_W, Math.max(headerW, rowW));
      this.panelW = approach(this.panelW, targetW, k);
      this.width = this.panelW;
      this.height = HEADER_H + this.panelH;
   }

   private String countText() {
      return String.valueOf(this.activeCount);
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (wtf.moonlight.script.HudStyles.active("keybind")) {
         return;
      }

      if (this.classic()) {
         RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, 4.0F, new Color(this.setting.bgColor(), true));
      } else {
         RoundedUtil.drawRound(this.renderX, this.renderY, this.panelW, HEADER_H + this.panelH, RADIUS, Color.BLACK);
      }
   }

   @Override
   public void render() {
      // JS 脚本样式（hud.style("keybind", ...)）
      if (wtf.moonlight.script.HudStyles.drawWidget("keybind", this, wtf.moonlight.script.HudStyleData::keybind)) {
         return;
      }

      if (this.classic()) {
         this.drawClassic();
      } else {
         this.drawModern();
      }
   }

   private void drawModern() {
      float x = this.renderX;
      float y = this.renderY;
      RoundedUtil.drawRound(x, y, this.panelW, HEADER_H + this.panelH, RADIUS, HudCard.base(this.setting.bgColor()));

      int accent = ColorUtil.swapAlpha(this.setting.color(), 255.0F);
      int accentLight = HudCard.light(accent);
      // 标题带 0..HEADER_H 自成一段，图标/文字/胶囊居中在它的正中
      this.drawKeyIcon(HudCard.iconCenterX(x) - 5.0F, y + HEADER_H / 2.0F, accent);
      HudCard.header(x, y, this.panelW, this.panelH, "Keybinds", this.countText(), accent);
      if (this.panelH <= 0.5F) {
         return;
      }

      float top = y + HEADER_H;
      float bottom = top + this.panelH;
      int factor = this.sr != null ? this.sr.getScaleFactor() : 1;
      HudCard.scissor(this, x, top, this.panelW, bottom, factor, this.getScale(), mc.getWindow().getHeight());

      try {
         FontRenderer nameFont = Fonts.interMedium.get(14.0F);
         for (Row row : this.ordered) {
            float a = row.weight;
            if (a < 0.05F) {
               continue;
            }

            float on = row.on;
            // 行内容居中在行中线上；状态点与标题图标同一列，名字与标题文字同一起点
            float cy = HudCard.rowCenter(y, row.slot);
            float slide = (1.0F - a) * 6.0F;
            float dotX = HudCard.iconCenterX(x) + slide;

            if (on > 0.02F) {
               RoundedUtil.drawRound(dotX - 3.0F, cy - 3.0F, 6.0F, 6.0F, 3.0F, new Color(ColorUtil.swapAlpha(accent, 55.0F * on * a), true));
            }
            int dotColor = ColorUtil.interpolateColor2(new Color(255, 255, 255, 60), new Color(accent), on);
            RoundedUtil.drawRound(dotX - 1.6F, cy - 1.6F, 3.2F, 3.2F, 1.6F, new Color(ColorUtil.swapAlpha(dotColor, (60.0F + 195.0F * on) * a), true));

            nameFont.drawString(row.module.getName(), x + HudCard.TEXT_X + slide, cy + OFF_14, ColorUtil.swapAlpha(-1, (130.0F + 125.0F * on) * a));

            int keyColor = ColorUtil.interpolateColor2(new Color(180, 180, 185), new Color(accentLight), on);
            HudCard.chip(x + this.panelW - PAD + slide, cy, row.key, row.keyW, on, accent, keyColor, a);
         }
      } finally {
         RenderUtil.stopGlScissor();
      }
   }

   /** 标题图标：描边键帽 + 底部空格条。 */
   private void drawKeyIcon(float x, float cy, int accent) {
      float w = 10.0F;
      float h = 8.0F;
      float top = cy - h / 2.0F;
      RoundedUtil.drawRoundOutline(x + 0.6F, top + 0.6F, w - 1.2F, h - 1.2F, 1.8F, 1.0F, new Color(0, 0, 0, 0), new Color(accent));
      RoundedUtil.drawRound(x + 2.4F, top + 2.0F, 1.2F, 1.2F, 0.3F, new Color(accent));
      RoundedUtil.drawRound(x + 4.4F, top + 2.0F, 1.2F, 1.2F, 0.3F, new Color(accent));
      RoundedUtil.drawRound(x + 6.4F, top + 2.0F, 1.2F, 1.2F, 0.3F, new Color(accent));
      RoundedUtil.drawRound(x + 3.0F, top + 4.6F, 4.0F, 1.0F, 0.5F, new Color(accent));
   }

   // ---------------- Classic（旧 Type 1） ----------------

   private void classicLayout() {
      this.classicRows.clear();
      var font = Fonts.interMedium.get(13.0F);
      this.width = Math.max(80.0F, font.getStringWidth("HotKeys") + 25.0F);
      this.height = font.getHeight() + 15.0F;
      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         module.getAnimation().setDirection(module.isEnabled()
            ? wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS
            : wtf.moonlight.util.render.animations.advanced.Direction.BACKWARDS);
         float alpha = (float)module.getAnimation().getOutput();
         if (alpha <= 0.0F || module.getKeyBind() == 0) {
            continue;
         }
         String bind = "[" + Keyboard.getKeyName(module.getKeyBind()) + "]";
         float bindWidth = font.getStringWidth(bind);
         this.classicRows.add(new ClassicRow(module.getName(), bind, bindWidth, alpha));
         this.width = Math.max(this.width, font.getStringWidth(module.getName()) + bindWidth + 15.0F);
         this.height += (font.getHeight() + 5.0F) * alpha;
      }
   }

   private void drawClassic() {
      float posX = this.renderX;
      float posY = this.renderY;
      float fontSize = 13.0F;
      float padding = 5.0F;
      float iconSizeX = 10.0F;
      RoundedUtil.drawRound(posX, posY, this.width, this.height, 4.0F, new Color(this.setting.bgColor(), true));
      Fonts.interMedium.get(fontSize).drawString("HotKeys", posX + padding, posY + padding + 0.5F + 2.0F, -1);
      float imagePosX = posX + this.width - iconSizeX - padding;
      Fonts.nursultan.get(fontSize).drawString("C", imagePosX + 2.0F, posY + 7.0F + 2.0F, this.setting.color());
      posY += Fonts.interMedium.get(fontSize).getHeight() + padding * 2.0F;
      RoundedUtil.drawRound(posX + 0.5F, posY, this.width - 1.0F, 1.25F, 3.0F, new Color(ColorUtil.darker(this.setting.color(), 0.4F)));
      posY += 3.0F;

      RenderUtil.startGlScissor((int)posX, (int)this.renderY, (int)Math.ceil(this.width), (int)Math.ceil(this.height));
      try {
         for (ClassicRow row : this.classicRows) {
            double rowAlpha = row.alpha();
            if (rowAlpha > 0.05) {
               Fonts.interMedium.get(fontSize)
                  .drawString(row.name(), posX + padding, posY + 0.5F + 2.0F, new Color(255, 255, 255, (int)(255.0 * rowAlpha)).getRGB());
               Fonts.interMedium.get(fontSize)
                  .drawString(row.bind(), posX + this.width - padding - row.bindWidth(), posY + 0.5F + 2.0F, new Color(255, 255, 255, (int)(150.0 * rowAlpha)).getRGB());
            }
            posY += (float)((Fonts.interMedium.get(fontSize).getHeight() + padding) * rowAlpha);
         }
      } finally {
         RenderUtil.stopGlScissor();
      }
   }

   @Override
   public boolean shouldRender() {
      return this.hud().isEnabled();
   }
}
