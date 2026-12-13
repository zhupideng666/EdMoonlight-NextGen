// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget.impl;

import net.minecraft.client.gui.screens.ChatScreen;

import java.awt.Color;
import wtf.moonlight.component.BlockRateComponent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.util.render.RoundedUtil;
import static wtf.moonlight.util.render.ColorUtil.applyOpacity;

/**
 * KillAura → Block Rate Display：防砍率面板（打开聊天栏可拖动）。
 *
 * <pre>
 *  ● Block Rate  87%
 *  Blocked · 7/9
 *  ▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬░░░░░
 *  ▪ ▪ ▪ ▪ ▪ ▪ ▪ ▪ ▪ ▪
 * </pre>
 *
 * 大号百分比 + 进度条 = 最近 5 秒格挡覆盖率（Uptime）；圆点 = 服务端当前是否在格挡（格挡时主题色呼吸）；
 * 底部小格 = 最近 10 次受击，主题色 = 格挡中受击，红色 = 漏防。外观跟随 Interface 的背景色与主题色，
 * 模糊/阴影由 PostProcessing 统一控制，与 Progress Bar 等控件一致，无描边。
 */
public class BlockRateWidget extends Widget {
   private static final float WIDTH = 118.0F;
   private static final float HEIGHT = 47.0F;
   private static final float RADIUS = 6.0F;
   private static final float PAD = 7.0F;
   private static final float BAR_HEIGHT = 4.0F;
   private static final float PIP_HEIGHT = 3.0F;
   private static final float PIP_GAP = 2.0F;
   private static final Color MISS_COLOR = new Color(235, 87, 87);

  /** 淡入/淡出时长（毫秒）。 */
   private static final float FADE_MS = 140.0F;
  /** 百分比/进度条的平滑时间常数（毫秒）。 */
   private static final float RATE_TAU_MS = 90.0F;

  // 不用 ContinualAnimation：它每帧 animate() 都会以当前值重新起一条曲线，实际收敛时间远超标称时长。
  // 这里按真实帧间隔推进：appearLinear 线性走 0..1，渲染时套 easeOutCubic；rateValue 指数平滑。
   private float appearLinear;
   private float rateValue = -1.0F;
   private long lastFrame;

   public BlockRateWidget() {
      super("Block Rate");
      this.x = 0.42F;
      this.y = 0.62F;
      this.width = WIDTH;
      this.height = HEIGHT;
   }

   private boolean enabledInKillAura() {
      KillAura ka = INSTANCE.getModuleManager().getModule(KillAura.class);
      return ka.isEnabled() && ka.blockRateDisplay.get() && !ka.autoBlock.is("None");
   }

   private boolean wantVisible() {
      return this.enabledInKillAura() && (BlockRateComponent.inCombat() || wtf.moonlight.gui.click.dropdown.HudEditor.isEditing());
   }

   @Override
   public boolean shouldRender() {
  // 关掉后继续渲染到淡出动画播完
      return this.wantVisible() || this.appearLinear > 0.0F;
   }

   private float alpha() {
      float t = this.appearLinear;
      float f = 1.0F - t;
      return 1.0F - f * f * f;
   }

   @Override
   public void render() {
      long now = System.currentTimeMillis();
  // 帧间隔上限 100ms：切回窗口等长停顿后不会一帧跳满
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(100.0F, now - this.lastFrame);
      this.lastFrame = now;

      float step = dt / FADE_MS;
      this.appearLinear = this.wantVisible() ? Math.min(1.0F, this.appearLinear + step) : Math.max(0.0F, this.appearLinear - step);
      float a = this.alpha();
      if (a <= 0.02F) {
         this.rateValue = -1.0F;
  // 只在“确实要隐藏且已完全隐藏”时清；淡入第一帧 dt=0、appearLinear 仍为 0，这时清掉会让计时永远起不来
         if (this.appearLinear <= 0.0F && !this.wantVisible()) {
  // 完全隐藏后 render 不再被调用；清掉时间戳，下次淡入从第一帧开始计时而不是一帧跳 100ms
            this.lastFrame = 0L;
         }

         return;
      }

      boolean fakeBlock = INSTANCE.getModuleManager().getModule(KillAura.class).autoBlock.is("Fake");
      float uptime = fakeBlock ? 1.0F : BlockRateComponent.uptime();
      if (fakeBlock) {
  // Fake always displays full coverage, including the first frame after a mode switch.
         this.rateValue = 1.0F;
      } else if (uptime >= 0.0F) {
         this.rateValue = this.rateValue < 0.0F ? uptime : this.rateValue + (uptime - this.rateValue) * (1.0F - (float)Math.exp(-dt / RATE_TAU_MS));
      }

      float shown = Math.max(0.0F, Math.min(1.0F, this.rateValue));

      float x = this.renderX;
      float y = this.renderY;
      Color accent = new Color(this.setting.color(0));
      Color accent2 = new Color(this.setting.color(90));

      RoundedUtil.drawRound(x, y, WIDTH, HEIGHT, RADIUS, applyOpacity(new Color(this.setting.bgColor(), true), a));

  // 文字在透明度很低时跳过（字体渲染器 alpha 接近 0 会被当成不透明）
      boolean text = a > 0.1F;

  // 状态圆点：服务端正在格挡 → 主题色 + 呼吸光晕；否则灰色
      boolean blocking = BlockRateComponent.isServerBlocking();
      float dotX = x + PAD + 2.5F;
      float dotY = y + PAD + 4.0F;
      if (blocking) {
         float pulse = 0.5F + 0.5F * (float)Math.sin(System.currentTimeMillis() / 220.0);
         float halo = 4.5F;
         RoundedUtil.drawRound(dotX - halo, dotY - halo, halo * 2.0F, halo * 2.0F, halo, applyOpacity(accent, a * (0.18F + 0.17F * pulse)));
      }

      RoundedUtil.drawRound(dotX - 2.5F, dotY - 2.5F, 5.0F, 5.0F, 2.5F, blocking ? applyOpacity(accent, a) : applyOpacity(new Color(255, 255, 255), a * 0.3F));

      if (text) {
         FontRenderer title = Fonts.interMedium.get(14.0F);
         FontRenderer sub = Fonts.interRegular.get(11.0F);
         FontRenderer big = Fonts.interBold.get(20.0F);

         title.drawString("Block Rate", x + PAD + 9.0F, y + PAD, applyOpacity(Color.WHITE, a).getRGB());

         int total = BlockRateComponent.hitsTotal();
         byte lastHit = BlockRateComponent.hitAt(0);
         String hits = total == 0
            ? "No hits taken"
            : (lastHit == 1 ? "Blocked · " : "Not blocked · ") + BlockRateComponent.hitsBlocked() + "/" + total;
         Color hitColor = total == 0 ? Color.WHITE : lastHit == 1 ? accent : MISS_COLOR;
         sub.drawString(hits, x + PAD + 9.0F, y + PAD + 11.0F, applyOpacity(hitColor, a * 0.75F).getRGB());

         String pct = uptime < 0.0F ? "--" : Math.round(shown * 100.0F) + "%";
         big.drawString(pct, x + WIDTH - PAD - big.getStringWidth(pct), y + PAD + 1.0F, applyOpacity(Color.WHITE, a).getRGB());
      }

  // 覆盖率进度条
      float barX = x + PAD;
      float barY = y + 28.0F;
      float barW = WIDTH - PAD * 2.0F;
      RoundedUtil.drawRound(barX, barY, barW, BAR_HEIGHT, BAR_HEIGHT / 2.0F, applyOpacity(Color.WHITE, a * 0.12F));
      float fillW = uptime < 0.0F ? 0.0F : shown * barW;
      if (fillW > BAR_HEIGHT) {
         RoundedUtil.drawGradientHorizontal(barX, barY, fillW, BAR_HEIGHT, BAR_HEIGHT / 2.0F, applyOpacity(accent, a), applyOpacity(accent2, a));
      }

  // 最近受击记录：左边最新
      float pipW = (barW - PIP_GAP * (BlockRateComponent.HIT_HISTORY - 1)) / BlockRateComponent.HIT_HISTORY;
      float pipY = barY + BAR_HEIGHT + 5.0F;
      for (int i = 0; i < BlockRateComponent.HIT_HISTORY; i++) {
         byte hit = BlockRateComponent.hitAt(i);
         Color c = hit == 1 ? applyOpacity(accent, a) : hit == 2 ? applyOpacity(MISS_COLOR, a * 0.9F) : applyOpacity(Color.WHITE, a * 0.08F);
         RoundedUtil.drawRound(barX + i * (pipW + PIP_GAP), pipY, pipW, PIP_HEIGHT, PIP_HEIGHT / 2.0F, c);
      }
   }

   @Override
   public void onShader(Shader2DEvent event) {
      float a = this.alpha();
      if (a <= 0.02F) {
         return;
      }

      if (event.getShaderType() == Shader2DEvent.ShaderType.BLUR) {
         if (a > 0.5F) {
            RoundedUtil.drawRound(this.renderX, this.renderY, WIDTH, HEIGHT, RADIUS, Color.WHITE);
         }
      } else if (event.getShaderType() == Shader2DEvent.ShaderType.SHADOW) {
         RoundedUtil.drawRound(this.renderX, this.renderY, WIDTH, HEIGHT, RADIUS, applyOpacity(new Color(this.setting.bgColor(), true), a));
      }
   }

}
