package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.click.dropdown.HudEditor;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.hud.HudManager;
import wtf.moonlight.gui.hud.HudTransform;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.MoonDraw;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.Draw2D;
import static wtf.moonlight.util.render.animations.Ease.easeOutCubic;

/**
 * AutoPlay 胜利动画：CS2 回合 MVP 条的版式。
 * 一条两端渐隐的横带；左边大方形像素头像，右边三行：[MVP] 小标签 / 名字（大字）/ Victory · Win #n（小字）。
 * 时间轴：横带从中间向两侧展开并白闪 → 内容滑入 → 约 4.4s 后上移淡出。
 * 纯渲染组件：自己监听 Render2DEvent（AutoPlay 关着 .victory 也能预览）。
 *
 * <p><b>大小与位置：</b>由 {@link HudManager#victory} 这份 {@link HudTransform} 控制——
 * Scale 是整条横带的等比缩放（100% = 默认大小，50%–300%），偏移是 HUD 编辑器里拖动得到的位置。
 * 横带按“屏幕水平居中、高度 TOP_RATIO”这个基准版式布局，变换以横带中心为锚点先缩放后平移，
 * 因此编辑器里的选中框、吸附线和实际绘制完全一致。</p>
 */
public final class VictoryBanner implements InstanceAccess {
   public static final VictoryBanner INSTANCE = new VictoryBanner();

  // ---- 布局（GUI 单位） ----
   static final float TOP_RATIO = 0.15F;
   static final float H = 28.0F;
   static final float AVATAR = 24.0F;
  /** 横带两端各留出的渐隐长度。 */
   static final float EDGE = 80.0F;
   static final float TEXT_GAP = 5.0F;
   static final float TAG_H = 8.0F;

  // ---- 时间轴（秒） ----
   static final float OPEN = 0.3F;
   static final float FLASH_DELAY = 0.2F;
   static final float FLASH_FADE = 0.3F;
   static final float CONTENT_DELAY = 0.25F;
   static final float CONTENT_TIME = 0.3F;
   static final float OUT_START = 4.4F;
   static final float OUT_TIME = 0.5F;
   static final float DURATION = OUT_START + OUT_TIME;

  /** HUD 编辑器里的静态预览时间点：横带完全展开、内容已就位、没有白闪。 */
   static final float PREVIEW_T = 1.0F;

  // ---- 配色（金 / 深棕） ----
   static final int GOLD = 0xEABE54;
   static final int TAG_BG = 0xFFE3A0;
   static final int INK = 0x2A1E08;
   static final int BAND_LEFT = 0x3A2A0C;
   static final int BAND_RIGHT = 0x1E1506;
   static final float BAND_A = 0.9F;

   private boolean registered;
   private long startAt;
   private String name = "";
   private int wins;
   private boolean errorLogged;

   private VictoryBanner() {
   }

   public void play(String name, int wins) {
      if (!this.registered) {
         Client.INSTANCE.getEventManager().register(this);
         this.registered = true;
      }

      this.name = name == null ? "" : name;
      this.wins = Math.max(1, wins);
      this.errorLogged = false;
      try {
         float s = scale();
         nameFont(s).preload(this.name);
         subFont(s).preload(this.subText());
         tagFont(s).preload("MVP");
      } catch (Throwable ignored) {
      }

      this.startAt = System.currentTimeMillis();
   }

   public void stop() {
      this.startAt = 0L;
   }

   public boolean isPlaying() {
      return this.startAt > 0L;
   }

   private float elapsed() {
      return (System.currentTimeMillis() - this.startAt) / 1000.0F;
   }

   private static FontRenderer nameFont(float s) {
      return Fonts.interSemiBold.get(15.0F * s);
   }

   private static FontRenderer subFont(float s) {
      return Fonts.interMedium.get(9.0F * s);
   }

   private static FontRenderer tagFont(float s) {
      return Fonts.interBold.get(9.0F * s);
   }

   private String subText() {
      return "Victory  ·  Win #" + Math.max(1, this.wins);
   }

  /** 正在播放时是真实玩家名；编辑器预览时用玩家名占位，保证选中框就是真实宽度。 */
   private String displayName() {
      if (!this.name.isEmpty()) {
         return this.name;
      }

      return mc.player == null ? "Player" : mc.player.getName().getString();
   }

  /** HUD 编辑器里的 Scale：横带按这个倍数重排版式（尺寸和字号一起变），不是把位图拉伸。 */
   private static float scale() {
      return transform().scale.getValue();
   }

   private static float tagWidth(float s) {
      return tagFont(s).getStringWidth("MVP") + 5.0F * s;
   }

  /** 头像右侧文字列宽度：三行里最宽的一行。 */
   private float textWidth(String name, float s) {
      return Math.max(tagWidth(s), Math.max(nameFont(s).getStringWidth(name), subFont(s).getStringWidth(this.subText())));
   }

   private float textWidth() {
      return this.textWidth(this.displayName(), scale());
   }

   private static HudTransform transform() {
      return HudManager.get().victory;
   }

   @EventTarget
   private void onRender2D(Render2DEvent event) {
      boolean editing = HudEditor.isEditing();
      if ((this.startAt <= 0L && !editing) || mc.player == null || mc.level == null) {
         return;
      }

      float t;
      if (this.startAt > 0L) {
         t = this.elapsed();
         if (t >= DURATION) {
            this.stop();
            return;
         }
      } else {
  // HUD 编辑器：画一帧“完全展开”的静态预览，方便拖动定位与看缩放效果
         t = PREVIEW_T;
      }

      try {
         this.render(event.scaledResolution(), t);
      } catch (Throwable throwable) {
         this.fail(throwable);
      }
   }

  /** PostProcessing 开了 Blur / Shadow 时，横带实色部分底下垫毛玻璃和阴影。 */
   @EventTarget
   private void onShader2D(Shader2DEvent event) {
      boolean editing = HudEditor.isEditing();
      if ((this.startAt <= 0L && !editing) || event.getShaderType() == Shader2DEvent.ShaderType.GLOW || mc.player == null) {
         return;
      }

      try {
         ScaledResolution sr = new ScaledResolution(mc);
         HudTransform transform = transform();
         float s = scale();
         Layout l = layout(
            sr.getScaledWidth(),
            sr.getScaledHeight(),
            this.startAt > 0L ? this.elapsed() : PREVIEW_T,
            this.textWidth(),
            s,
            transform.dx(sr.getScaledWidth()),
            transform.dy(sr.getScaledHeight())
         );
  // 遮罩没有半透明：退场过半就撤掉
         float solid = l.w - EDGE * 2.0F * s * l.open;
         if (l.fade < 0.5F || solid < 1.0F) {
            return;
         }

         Draw2D.rect(l.cx - solid / 2.0F, l.top, solid, H * s, 0xFF000000);
      } catch (Throwable throwable) {
         this.fail(throwable);
      }
   }

   private void fail(Throwable throwable) {
      this.stop();
      if (!this.errorLogged) {
         this.errorLogged = true;
         Client.LOGGER.warn("[AutoPlay] Victory animation render failed", throwable);
      }
   }

  // ==== HUD 编辑器 ====

  /**
  * 完全展开时的横带区域（已含缩放与偏移）：{x, y, w, h}。
  * 缩放是重排而不是拉伸——长度和字号一起乘 s，所以在任何倍数下都是清晰渲染。
  */
   private static float[] baseRect(ScaledResolution sr, float textW, float s, float dx, float dy) {
      float full = (EDGE * 2.0F + AVATAR + TEXT_GAP) * s + textW + 40.0F * s;
      return new float[]{sr.getScaledWidth() / 2.0F + dx - full / 2.0F, sr.getScaledHeight() * TOP_RATIO + dy, full, H * s};
   }

  /** HUD 编辑器：横带当前占用的屏幕区域（已含缩放与偏移）。 */
   public float[] editorBounds() {
      ScaledResolution sr = new ScaledResolution(mc);
      HudTransform t = transform();
      return baseRect(sr, this.textWidth(), scale(), t.dx(sr.getScaledWidth()), t.dy(sr.getScaledHeight()));
   }

  /** HUD 编辑器：把横带左上角移到 (x, y)；偏移按屏幕比例存回，换分辨率后相对位置不变。 */
   public void editorMoveTo(float x, float y) {
      ScaledResolution sr = new ScaledResolution(mc);
      float s = scale();
      float textW = this.textWidth();
      float full = (EDGE * 2.0F + AVATAR + TEXT_GAP) * s + textW + 40.0F * s;
      float w = full;
      float h = H * s;
  // 夹在屏幕内：拖出去之后还能点回来
      x = Math.max(0.0F, Math.min(Math.max(0.0F, sr.getScaledWidth() - w), x));
      y = Math.max(0.0F, Math.min(Math.max(0.0F, sr.getScaledHeight() - h), y));
      HudTransform t = transform();
      t.offsetX = (x - (sr.getScaledWidth() / 2.0F - w / 2.0F)) / sr.getScaledWidth();
      t.offsetY = (y - sr.getScaledHeight() * TOP_RATIO) / sr.getScaledHeight();
   }

  // ==== 布局 ====

   static final class Layout {
      float cx;
      float top;
      float fade;
      float open;
  /** 当前横带宽度（含两端渐隐）；full = 完全展开时。 */
      float w;
      float full;
      float flash;
      float content;
  /** 三行文字里最宽的一行（绘制内容区时复用）。 */
      float textW;
  /** 本帧的缩放倍数：所有长度与字号都乘它。 */
      float s;
   }

   static Layout layout(float screenW, float screenH, float t, float textW, float s, float dx, float dy) {
      Layout l = new Layout();
      l.s = s;
      float out = easeOutCubic(clamp((t - OUT_START) / OUT_TIME));
      l.fade = 1.0F - out;
      l.cx = screenW / 2.0F + dx;
      l.top = screenH * TOP_RATIO + dy - 8.0F * s * out;
      l.full = (EDGE * 2.0F + AVATAR + TEXT_GAP) * s + textW + 40.0F * s;
      l.textW = textW;
      l.open = easeOutCubic(clamp(t / OPEN));
      l.w = l.full * l.open;
      l.flash = l.open * (1.0F - clamp((t - FLASH_DELAY) / FLASH_FADE));
      l.content = clamp((t - CONTENT_DELAY) / CONTENT_TIME) * l.fade;
      return l;
   }

  // ==== 绘制 ====

   private void render(ScaledResolution sr, float t) {
      float screenW = sr.getScaledWidth();
      float screenH = sr.getScaledHeight();
      HudTransform transform = transform();
      Layout l = layout(screenW, screenH, t, this.textWidth(), scale(), transform.dx(screenW), transform.dy(screenH));
      float a = l.fade * clamp(t / 0.1F);
      if (a <= 0.01F || l.w < 1.0F) {
         return;
      }

      this.draw(l, a);
   }

   private void draw(Layout l, float a) {
      float s = l.s;
      float h = H * s;
      float avatar = AVATAR * s;
      float gap = TEXT_GAP * s;
      float x = l.cx - l.w / 2.0F;
      float y = l.top;
      float edge = EDGE * s * l.open;
      band(x, y, l.w, h, edge, BAND_LEFT, BAND_RIGHT, BAND_A * a);
      band(x, y, l.w, 0.5F, edge, GOLD, GOLD, 0.45F * a);
      band(x, y + h - 0.5F, l.w, 0.5F, edge, GOLD, GOLD, 0.2F * a);

      if (l.content > 0.0F) {
         float c = l.content;
         float slide = (1.0F - easeOutCubic(c)) * 10.0F * s;
         float total = avatar + gap + l.textW;
         float ax = l.cx - total / 2.0F;
         float cy = y + h / 2.0F;
         float ay = cy - avatar / 2.0F;
         if (mc.player instanceof Player player) {
            MoonDraw.roundedFace(player, ax, ay, avatar, 0.0F, 0.0F, c, 1.0F / (float)mc.getWindow().getGuiScale());
         }

         float tx = ax + avatar + gap + slide;
  // [MVP] 标签：顶边对齐头像顶边
         float tagH = TAG_H * s;
         float tagW = tagWidth(s);
         Draw2D.rect(tx, ay, tagW, tagH, argb(TAG_BG, 0.92F * c));
         FontRenderer tag = tagFont(s);
         tag.drawString("MVP", tx + (tagW - tag.getStringWidth("MVP")) / 2.0F, ay + tagH / 2.0F + MoonDraw.textOffset(9.0F * s), argb(INK, c));
  // 名字（大字）居中偏下，副标题贴着头像底边
         nameFont(s).drawString(this.displayName(), tx, cy + s + MoonDraw.textOffset(15.0F * s), argb(0xFFFFFF, c));
         subFont(s).drawString(this.subText(), tx, ay + avatar - 2.5F * s + MoonDraw.textOffset(9.0F * s), argb(GOLD, 0.9F * c));
      }

      if (l.flash > 0.0F) {
         band(x, y, l.w, h, edge, 0xFFFFFF, 0xFFFFFF, 0.6F * l.flash * l.fade);
      }
   }

  /** 两端各 edge 长度渐隐到透明、中间从 left 色过渡到 right 色的横带。 */
   private static void band(float x, float y, float w, float h, float edge, int left, int right, float alpha) {
      if (w <= 0.0F || alpha <= 0.0F) {
         return;
      }

      edge = Math.min(edge, w / 2.0F);
      Draw2D.gradientHorizontal(x, y, edge, h, argb(left, 0.0F), argb(left, alpha));
      Draw2D.gradientHorizontal(x + edge, y, w - edge * 2.0F, h, argb(left, alpha), argb(right, alpha));
      Draw2D.gradientHorizontal(x + w - edge, y, edge, h, argb(right, alpha), argb(right, 0.0F));
   }

   private static int argb(int rgb, float alpha) {
      return Math.round(clamp(alpha) * 255.0F) << 24 | rgb & 0xFFFFFF;
   }

   static float clamp(float v) {
      return v < 0.0F ? 0.0F : Math.min(v, 1.0F);
   }
}
