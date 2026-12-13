package wtf.moonlight.gui.widget.impl;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.AbstractClientPlayer;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import wtf.moonlight.component.TargetBlockRate;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.StencilUtil;

/**
 * Edge（dev.diona.edge.gui.hud.TargetHud.TargetHUDComponent）的 TargetHUD，按同样的绘制顺序实现绘制。
 * 黑底（alpha 120，宽度至少 110，名字/小字更长时跟着变宽——原版固定 110，长名字会出框）、左侧 1px 竖条（KillAura 当前目标为白色+光晕）、圆形头像（30×0.7）、名字 WQY 10、
 * "Health: x Block Rate: y%" WQY 4、血量白色覆盖（alpha 30，BezierUtil(3) 平滑）。
 * NanoVG 字号 = 像素，Moonlight 字号 = 2 × GUI 像素；drawTextWithFormatting 是 ALIGN_MIDDLE，y 为字形中线。
 * Block Rate：原版按 40 tick 内举剑 tick 数 × 2.5 统计，这里用 TargetBlockRate（攻击结算样本），没有样本时为 0。
 * 原版多目标往下排、丢失目标 1s 后上滑消失；这里由 TargetHUD 的开关动画控制淡出。
 */
final class EdgeTargets implements InstanceAccess {
   static final String MODE = "Edge";
   static final float WIDTH = 110.0F;
   static final float HEIGHT = 30.0F;
   private static final Map<Player, State> STATES = new HashMap<>();

   private EdgeTargets() {
   }

   private static String extra(Player t) {
      float block = TargetBlockRate.rate(t);
      return "Health: " + Math.round(t.getHealth() * 10.0F) / 10.0F + " Block Rate: " + (block < 0.0F ? 0.0F : Math.round(block * 1000.0F) / 10.0F) + "%";
   }

  /** 头像占 30，文字右边留 8。 */
   static float width(Player t) {
      float text = Math.max(wqy(10.0F).getStringWidth(RenderUtil.legacyText(t.getDisplayName())), wqy(4.0F).getStringWidth(extra(t)) + 0.5F);
      return Math.max(WIDTH, 30.0F + text + 8.0F);
   }

   static boolean is(String mode) {
      return MODE.equals(mode);
   }

   static void cleanup(Set<Player> active) {
      STATES.keySet().removeIf(p -> !active.contains(p));
   }

   private static FontRenderer wqy(float px) {
      return Fonts.wqy.get(px * 2.0F);
   }

  /** BezierUtil.ease：1 - (1-t)^3 的近似（p1 = 0.01），speed 3 → 333ms 走完。 */
   private static float ease(float t) {
      t = 1.0F - Math.max(0.0F, Math.min(1.0F, t));
      float tt = t * t;
      float ttt = tt * t;
      float q1 = 3.0F * 0.01F * ttt - 6.0F * 0.01F * tt + 3.0F * 0.01F * t;
      return 1.0F - (q1 + ttt);
   }

  /** BezierUtil：update(target) 从当前值重新起步，get() 按 ease 插值。 */
   private static final class Bezier {
      final float speed;
      float from;
      float to;
      long start;

      Bezier(float speed, float value) {
         this.speed = speed;
         this.from = this.to = value;
      }

      void update(float target) {
         if (this.to != target) {
            this.from = this.get();
            this.to = target;
            this.start = System.currentTimeMillis();
         }
      }

      void set(float value) {
         this.from = this.to = value;
      }

      float get() {
         return this.from + (this.to - this.from) * ease((System.currentTimeMillis() - this.start) / 1000.0F * this.speed);
      }
   }

   private static final class State {
      final Bezier health;
      final Bezier color = new Bezier(10.0F, 0.0F);

      State(float rate) {
         this.health = new Bezier(3.0F, rate);
      }
   }

   static void render(float x, float y, Player t, float open, boolean shader) {
      float rate = TargetHealth.ratio(t);
      State s = STATES.computeIfAbsent(t, k -> new State(rate));
      KillAura aura = INSTANCE.getModuleManager().getModule(KillAura.class);
      boolean current = aura != null && aura.target == t;
      s.health.update(rate);
      float health = s.health.get();
  // color = BezierUtil(10, 0)：当前目标立刻置 1，否则 100ms 退回 0
      if (current) {
         s.color.update(1.0F);
         s.color.set(1.0F);
      } else {
         s.color.update(0.0F);
      }

      float highlight = s.color.get();

      float a = Math.max(0.0F, Math.min(1.0F, open));
      float w = width(t);
      GlStateManager.pushMatrix();
  // 收起时往上滑一点（原版 y.update(-50) 被裁掉）
      GlStateManager.translate(x, y - (1.0F - a) * 10.0F, 0.0F);
      if (shader) {
         RenderUtil.drawRect(0.0F, 0.0F, w, HEIGHT, Color.BLACK.getRGB());
         GlStateManager.popMatrix();
         return;
      }

      int alpha = 120;
      RenderUtil.drawRect(0.0F, 0.0F, w, HEIGHT, new Color(0, 0, 0, (int)(alpha * a)).getRGB());
  // drawDropShadow(1×25, blur 8)：几层逐渐变淡的外扩矩形
      int glow = (int)((current ? 150 : 150.0F * highlight) * a);
      if (glow > 0) {
         for (int i = 1; i <= 4; i++) {
            float g = i * 2.0F;
            RenderUtil.drawRect(-g / 2.0F, 2.5F - g / 2.0F, 1.0F + g, 25.0F + g, new Color(255, 255, 255, glow / (i * 3)).getRGB());
         }
      }

      int barAlpha = current ? 255 : (int)(alpha + (255 - alpha) * highlight);
      RenderUtil.drawRect(0.0F, 2.5F, 1.0F, 25.0F, new Color(255, 255, 255, (int)(barAlpha * a)).getRGB());
      if (a >= 0.05F) {
         FontRenderer name = wqy(10.0F);
         FontRenderer small = wqy(4.0F);
         String extra = extra(t);
         name.drawString(RenderUtil.legacyText(t.getDisplayName()), 30.0F, 11.0F - name.getHeight() / 2.0F, ColorUtil.applyOpacity(-1, a));
         small.drawString(extra, 30.5F, 22.0F - small.getHeight() / 2.0F, ColorUtil.applyOpacity(-1, a));
      }

      RenderUtil.drawRect(0.0F, 0.0F, w * Math.max(0.0F, health), HEIGHT, new Color(255, 255, 255, (int)(30 * a)).getRGB());
  // drawBigHead：scale 0.7 下 (7, 6) 处 30×30 的圆形头像
      if (t instanceof AbstractClientPlayer acp) {
         float hx = 7.0F * 0.7F;
         float hy = 6.0F * 0.7F;
         float hs = 30.0F * 0.7F;
         StencilUtil.initStencilToWrite();
  // drawRoundedRect 的半径是半单位（内部先缩放 0.5），整圆 = 边长
         RenderUtil.drawRoundedRect(hx, hy, hs, hs, hs, -1);
         StencilUtil.readStencilBuffer(1);
         GlStateManager.enableBlend();
         GlStateManager.blendFunc(770, 771);
         GlStateManager.color(1.0F, 1.0F, 1.0F, a);
         RenderUtil.bindHeadTexture(acp.getSkin().body().texturePath());
         Gui.drawScaledCustomSizeModalRect(hx, hy, 8.0F, 8.0F, 8, 8, hs, hs, 64.0F, 64.0F);
         if (t.isModelPartShown(PlayerModelPart.HAT)) {
            Gui.drawScaledCustomSizeModalRect(hx, hy, 40.0F, 8.0F, 8, 8, hs, hs, 64.0F, 64.0F);
         }

         StencilUtil.uninitStencilBuffer();
         GlStateManager.resetColor();
      }

      GlStateManager.popMatrix();
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }
}
