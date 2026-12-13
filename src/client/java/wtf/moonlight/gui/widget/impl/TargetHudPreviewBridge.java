// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget.impl;

import net.minecraft.world.entity.player.Player;

import wtf.moonlight.Client;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;

/**
 * ClickGUI 预览用：TargetDisplay 是包内类，这里提供在任意位置画一张 TargetHUD 卡片的入口（与游戏内同一套绘制）。
 */
public final class TargetHudPreviewBridge {
   private static final DecelerateAnimation SHOWN = new DecelerateAnimation(1, 1.0, Direction.FORWARDS);

   private TargetHudPreviewBridge() {
   }

   private static TargetHUDWidget widget() {
      return Client.INSTANCE.getWidgetManager().get(TargetHUDWidget.class);
   }

  /** 当前模式下这张卡片的 {宽, 高}（HUD 坐标，未乘 TargetHUD 的 Scale）。 */
   public static float[] size(Player target) {
      TargetHUDWidget w = widget();
      return new float[]{w.getTHUDWidth(target), w.getTHUDHeight()};
   }

  /** 在 HUD 坐标 (x, y) 画 target 的卡片（完全展开状态）。 */
   public static void draw(float x, float y, Player target) {
      TargetHUD hud = Client.INSTANCE.getModuleManager().getModule(TargetHUD.class);
      SHOWN.setDirection(Direction.FORWARDS);
      new TargetDisplay(x, y, target, SHOWN, false, hud.targetHudMode).render();
   }
}
