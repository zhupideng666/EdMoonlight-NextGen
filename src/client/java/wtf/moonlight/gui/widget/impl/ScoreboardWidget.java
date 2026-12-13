package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.click.dropdown.HudEditor;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.gui.widget.WidgetAlign;
import wtf.moonlight.module.impl.display.ScoreboardMod;
import wtf.moonlight.script.ScriptVanillaHud;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.engine.RenderContext;
import wtf.moonlight.util.render.legacy.Gui;

/**
 * 侧边栏记分板（取代原版 Hud.extractScoreboardSidebar）。默认锚点 = 原版位置（屏幕右侧、垂直居中），
 * HUD 编辑器里可以拖动/缩放；没有记分板时编辑器里画示例内容方便定位。
 */
public class ScoreboardWidget extends Widget {
  /** 与原版 Hud.SCORE_DISPLAY_ORDER 相同。 */
   private static final Comparator<PlayerScoreEntry> ORDER = Comparator.comparing(PlayerScoreEntry::value)
      .reversed()
      .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);
  /** 记分板里的服务器地址行：至少两段的域名（mc.example.net / play.server.com）。 */
   private static final Pattern DOMAIN = Pattern.compile("(?i)(?:^|\\s)(?:[a-z0-9-]+\\.)+[a-z]{2,}(?::\\d+)?(?:\\s|$)");
   private static final float MODERN_PAD = 6.0F;
   private static final float MODERN_RADIUS = 6.0F;

   private record Line(Component name, Component score, boolean ip) {
   }

   private final List<Line> lines = new ArrayList<>();
   private Component title = Component.empty();
   private Objective objective;
   private boolean preview;
   private final long[] lastFrame = new long[1];
   private float shownW = -1.0F;
   private float shownH = -1.0F;

  // 本帧布局（局部坐标，相对 renderX/renderY）
   private float lineH;
   private float titleH;
   private float padX;
   private float padY;
   private float contentW;

   public ScoreboardWidget() {
      super("Scoreboard", WidgetAlign.RIGHT | WidgetAlign.MIDDLE);
      this.x = 1.0F;
      this.y = 0.5F;
      this.width = 80.0F;
      this.height = 60.0F;
   }

   private static ScoreboardMod mod() {
      return INSTANCE.getModuleManager().getModule(ScoreboardMod.class);
   }

  /**
  * 锚点跟着所在半边屏幕走：放在右半边时右边缘固定（内容变宽往左长，和原版一样），左半边时左边缘固定。
  * 只存 x/y 也能还原：x < 0.5 一定是左锚点（左边缘在左半边），x >= 0.5 一定是右锚点。
  */
   private void syncAlign() {
      this.align = (this.x < 0.5F ? WidgetAlign.LEFT : WidgetAlign.RIGHT) | WidgetAlign.MIDDLE;
   }

   @Override
   public void updatePos() {
      this.syncAlign();
      super.updatePos();
   }

   @Override
   public void moveTo(float left, float top) {
      wtf.moonlight.util.render.ScaledResolution res = new wtf.moonlight.util.render.ScaledResolution(mc);
      float center = left + this.width * this.getScale() / 2.0F;
      this.align = (center < res.getScaledWidth() / 2.0F ? WidgetAlign.LEFT : WidgetAlign.RIGHT) | WidgetAlign.MIDDLE;
      super.moveTo(left, top);
   }

   @Override
   public boolean shouldRender() {
      ScoreboardMod m = mod();
      if (m == null || !m.isEnabled() || !ScriptVanillaHud.show(ScriptVanillaHud.SCOREBOARD)) {
         return false;
      }

      return ScoreboardMod.currentObjective() != null || HudEditor.isEditing();
   }

  /** HUD 编辑器：当前画的是示例内容（没有记分板）。 */
   public boolean isPreview() {
      return this.preview || ScoreboardMod.currentObjective() == null;
   }

  // ---------------------------------------------------------------- 数据

   private void collect(ScoreboardMod m) {
      this.lines.clear();
      this.objective = ScoreboardMod.currentObjective();
      this.preview = this.objective == null;
      int max = Math.max(1, Math.round(m.maxLines.getValue()));
      if (this.preview) {
         this.title = Component.literal("EDMOONLIGHT").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD);
         String[][] sample = {
            {"§7" + java.time.LocalDate.now(), "6"}, {"", "5"}, {"Kills: §a12", "4"}, {"Map: §aCastle", "3"}, {" ", "2"}, {"§eedmoonlight.store", "1"}
         };
         for (String[] s : sample) {
            if (this.lines.size() >= max) {
               break;
            }

            this.add(m, Component.literal(s[0]), Component.literal(s[1]).withStyle(ChatFormatting.RED), Integer.parseInt(s[1]));
         }

         return;
      }

      Scoreboard scoreboard = this.objective.getScoreboard();
      NumberFormat format = this.objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT);
      this.title = this.objective.getDisplayName();
      List<PlayerScoreEntry> scores = new ArrayList<>(scoreboard.listPlayerScores(this.objective));
      scores.removeIf(PlayerScoreEntry::isHidden);
      scores.sort(ORDER);
      for (PlayerScoreEntry score : scores) {
         if (this.lines.size() >= max) {
            break;
         }

         PlayerTeam team = scoreboard.getPlayersTeam(score.owner());
         this.add(m, PlayerTeam.formatNameForTeam(team, score.ownerName()), score.formatValue(format), score.value());
      }
   }

   private void add(ScoreboardMod m, Component name, Component serverScore, int value) {
      boolean ip = m.replaceIp.get() && DOMAIN.matcher(" " + name.getString().replaceAll("§.", "") + " ").find();
      if (ip) {
         name = Component.literal(m.ipText.getValue());
      }

      Component score = Component.empty();
      if (m.redNumbers.get()) {
         score = switch (m.scoreColor.getValue()) {
            case "Red" -> Component.literal(String.valueOf(value)).withStyle(ChatFormatting.RED);
            case "Theme", "White" -> Component.literal(String.valueOf(value));
            default -> serverScore;
         };
      }

      this.lines.add(new Line(name, score, ip));
   }

  // ---------------------------------------------------------------- 字体

   private static FontRenderer customFont(ScoreboardMod m) {
      float size = m.fontSize.getValue();
      return switch (m.font.getValue()) {
         case "Inter" -> Fonts.interMedium.get(size);
         case "Product Sans" -> Fonts.psRegular.get(size);
         default -> null;
      };
   }

   private static float textWidth(FontRenderer fr, Component c) {
      return fr == null ? mc.font.width(c) : fr.getStringWidth(c.getString());
   }

   private static float fontHeight(FontRenderer fr) {
      return fr == null ? 9.0F : Math.max(6.0F, fr.getHeight() + 1.0F);
   }

  /**
  * 画一段文字。base = 没有自带颜色的部分用的颜色；theme = 逐字主题色（忽略组件颜色）。
  * Minecraft 字体直接交给原版保留所有样式；自定义字体按片段取组件颜色。
  */
   private void text(FontRenderer fr, Component c, float x, float y, int base, boolean theme, boolean shadow) {
      if (theme) {
         String s = c.getString().replaceAll("§.", "");
         float off = 0.0F;
         for (int i = 0; i < s.length(); i++) {
            String ch = String.valueOf(s.charAt(i));
            int color = ColorUtil.swapAlpha(this.setting.color(i * 2), 255.0F);
            this.plain(fr, Component.literal(ch), x + off, y, color, shadow);
            off += textWidth(fr, Component.literal(ch));
         }

         return;
      }

      if (fr == null) {
         this.plain(null, c, x, y, base, shadow);
         return;
      }

      float[] off = {0.0F};
      c.visit((style, piece) -> {
         if (!piece.isEmpty()) {
            int color = style.getColor() != null ? style.getColor().getValue() | 0xFF000000 : base;
            this.plain(fr, Component.literal(piece), x + off[0], y, color, shadow);
            off[0] += fr.getStringWidth(piece);
         }

         return java.util.Optional.empty();
      }, Style.EMPTY);
   }

   private void plain(FontRenderer fr, Component c, float x, float y, int color, boolean shadow) {
      if (fr == null) {
         GuiGraphicsExtractor g = RenderContext.graphics();
         if (g == null) {
            return;
         }

         g.pose().pushMatrix();
         g.pose().translate(x, y);
         g.text(mc.font, c, 0, 0, color, shadow);
         g.pose().popMatrix();
         return;
      }

  // 自定义字体：drawString 的 y 是字形盒顶部偏上，按行高居中
      float ty = y + (this.lineH - fr.getHeight()) / 2.0F - 0.5F;
      String s = c.getString();
      if (shadow) {
         fr.drawStringWithShadow(s, x, ty, color);
      } else {
         fr.drawString(s, x, ty, color);
      }
   }

  // ---------------------------------------------------------------- 布局

   @Override
   protected void updateSize() {
      ScoreboardMod m = mod();
      if (m == null) {
         return;
      }

      this.collect(m);
      FontRenderer fr = customFont(m);
      boolean modern = m.style.is("Modern");
      this.lineH = fontHeight(fr) + m.lineSpacing.getValue();
      float spacer = textWidth(fr, Component.literal(": "));
      float titleW = m.hideTitle.get() ? 0.0F : textWidth(fr, this.title);
      float widest = titleW;
      for (Line line : this.lines) {
         float scoreW = textWidth(fr, line.score);
         widest = Math.max(widest, textWidth(fr, line.name) + (scoreW > 0.0F ? spacer + scoreW : 0.0F));
      }

      this.contentW = widest;
      this.padX = modern ? MODERN_PAD + m.padding.getValue() - 2.0F : m.padding.getValue();
      this.padY = modern ? Math.max(3.0F, m.padding.getValue()) : m.padding.getValue() / 2.0F;
      this.titleH = m.hideTitle.get() ? 0.0F : modern ? this.lineH + 6.0F : this.lineH + 1.0F;
      float targetW = Math.max(1.0F, this.contentW + this.padX * 2.0F);
      float targetH = Math.max(1.0F, this.titleH + this.lines.size() * this.lineH + this.padY * 2.0F + (modern && this.titleH > 0.0F ? 2.0F : 0.0F));
      float k = HudCard.factor(this.lastFrame, m.smoothResize.get());
      if (this.shownW < 0.0F || k >= 1.0F) {
         this.shownW = targetW;
         this.shownH = targetH;
      } else {
         this.shownW = HudCard.approach(this.shownW, targetW, k);
         this.shownH = HudCard.approach(this.shownH, targetH, k);
      }

      this.width = this.shownW;
      this.height = this.shownH;
   }

  // ---------------------------------------------------------------- 绘制

   @Override
   public void onShader(Shader2DEvent event) {
      ScoreboardMod m = mod();
      if (wtf.moonlight.script.HudStyles.active("scoreboard") || m == null || !m.background.get()) {
         return;
      }

      float radius = m.style.is("Modern") ? MODERN_RADIUS : m.cornerRadius.getValue();
      RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, radius, Color.BLACK);
   }

   @Override
   public void render() {
      if (wtf.moonlight.script.HudStyles.drawWidget("scoreboard", this, c -> {
         if (this.objective != null) {
            wtf.moonlight.script.HudStyleData.scoreboard(c, this.objective);
         }
      })) {
         return;
      }

      ScoreboardMod m = mod();
      FontRenderer fr = customFont(m);
      boolean modern = m.style.is("Modern");
      boolean shadow = m.textShadow.get();
      float x = this.renderX;
      float y = this.renderY;
      float w = this.width;
      float h = this.height;
      int accent = ColorUtil.swapAlpha(this.setting.color(), 255.0F);

      if (m.style.is("Jello")) {
  // Sigma ScoreboardHUD：整块先模糊，再画原版的 0.3 / 0.4 文字背景（标题带更深）
         if (m.jelloBlur.get()) {
            wtf.moonlight.util.render.engine.Draw2D.blur(x, y, w, h, 0.0F, 1.0F);
         }

         if (m.background.get()) {
            if (this.titleH > 0.0F) {
               float split = y + this.padY + this.titleH - 1.0F;
               Gui.drawRect(x, y, x + w, split, 0x66000000);
               Gui.drawRect(x, split, x + w, y + h, 0x4C000000);
            } else {
               Gui.drawRect(x, y, x + w, y + h, 0x4C000000);
            }
         }
      } else if (m.background.get()) {
         if (modern) {
            RoundedUtil.drawRound(x, y, w, h, MODERN_RADIUS, HudCard.base(this.setting.bgColor()));
         } else {
            this.defaultBackground(m, x, y, w, h);
         }
      }

      if (!modern && m.accentBar.get()) {
         RoundedUtil.drawRound(x, y, w, 1.0F, 0.0F, new Color(accent, true));
      }

      float left = x + this.padX;
      float right = x + w - this.padX;
      float top = y + this.padY;
      if (this.titleH > 0.0F) {
         float titleY = modern ? top + 3.0F : top;
         float tw = textWidth(fr, this.title);
         float tx = switch (m.titleAlign.getValue()) {
            case "Left" -> left;
            case "Right" -> right - tw;
            default -> (left + right) / 2.0F - tw / 2.0F;
         };
         Component t = m.titleColor.is("White") ? Component.literal(this.title.getString().replaceAll("§.", "")) : this.title;
         this.text(fr, t, tx, titleY, -1, m.titleColor.is("Theme"), shadow);
         top += this.titleH;
         if (modern) {
            RoundedUtil.drawRound(x + MODERN_PAD, top - 3.25F, w - MODERN_PAD * 2.0F, 0.5F, 0.0F, new Color(255, 255, 255, 22));
            top += 2.0F;
         }
      }

      float spacer = textWidth(fr, Component.literal(": "));
      for (int i = 0; i < this.lines.size(); i++) {
         Line line = this.lines.get(i);
         float ly = top + i * this.lineH;
         float scoreW = textWidth(fr, line.score);
         float reserve = scoreW > 0.0F ? spacer + scoreW : 0.0F;
         float nameW = textWidth(fr, line.name);
         float nx = switch (m.textAlign.getValue()) {
            case "Right" -> right - reserve - nameW;
            case "Center" -> (left + right - reserve) / 2.0F - nameW / 2.0F;
            default -> left;
         };
         this.text(fr, line.name, nx, ly, -1, line.ip, shadow);
         if (scoreW > 0.0F) {
            boolean theme = m.scoreColor.is("Theme");
            this.text(fr, line.score, right - scoreW, ly, -1, theme, shadow);
         }
      }
   }

  /** 原版版式：标题带比内容区更深（原版 0.4 / 0.3 的文字背景透明度）。 */
   private void defaultBackground(ScoreboardMod m, float x, float y, float w, float h) {
      Color bg = m.backgroundColor.get();
      float radius = m.cornerRadius.getValue();
      boolean band = m.titleBackground.get() && this.titleH > 0.0F;
      if (radius <= 0.01F) {
         if (band) {
            float split = y + this.padY + this.titleH - 1.0F;
            Gui.drawRect(x, y, x + w, split, darker(bg).getRGB());
            Gui.drawRect(x, split, x + w, y + h, bg.getRGB());
         } else {
            Gui.drawRect(x, y, x + w, y + h, bg.getRGB());
         }

         return;
      }

      RoundedUtil.drawRound(x, y, w, h, radius, bg);
      if (band) {
  // 圆角时标题带画成叠加的一层：只有上沿跟着圆角，下沿用裁剪切平
         Color over = new Color(0, 0, 0, Math.max(0, darker(bg).getAlpha() - bg.getAlpha()));
         float bandH = this.padY + this.titleH - 1.0F;
         int factor = this.sr != null ? this.sr.getScaleFactor() : 1;
         HudCard.scissor(this, x, y, w, y + bandH, factor, this.getScale(), mc.getWindow().getHeight());
         try {
            RoundedUtil.drawRound(x, y, w, bandH + radius, radius, over);
         } finally {
            wtf.moonlight.util.render.RenderUtil.stopGlScissor();
         }
      }
   }

   private static Color darker(Color c) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.min(255, Math.round(c.getAlpha() * 4.0F / 3.0F)));
   }
}
