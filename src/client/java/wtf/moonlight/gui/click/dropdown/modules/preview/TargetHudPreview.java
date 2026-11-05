// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.widget.impl.TargetHudPreviewBridge;
import wtf.moonlight.module.impl.visual.TargetHUD;

/** TargetHUD：以自己为目标画一张当前模式的卡片（与游戏内同一套绘制），按 Scale 缩放，放不下时整体缩小居中。 */
final class TargetHudPreview extends Preview {
   private final TargetHUD hud;

   TargetHudPreview(TargetHUD hud) {
      super(hud);
      this.hud = hud;
   }

   @Override
   public float height() {
      return 112.0F;
   }

   @Override
   public String subtitle() {
      return this.hud.targetHudMode.getValue();
   }

   @Override
   public void draw(Stage s) {
      LocalPlayer p = Minecraft.getInstance().player;
      if (p == null) {
         DropdownFont label = DropdownStyle.label();
         String t = "Join a world to preview";
         label.drawString(t, s.cx() - label.getStringWidth(t) / 2.0F, DropdownStyle.textY(label, s.cy()), DropdownStyle.TEXT_FAINT.getRGB());
         return;
      }

      // 原生 HUD 绘制不吃卡片透明度：淡入基本完成后再画
      if (!s.solid()) {
         return;
      }

      float k = PreviewUtil.hudScale(s.gui);
      float[] size = TargetHudPreviewBridge.size(p);
      float scale = this.hud.hudScale.getValue();
      // 卡片在虚拟坐标里的尺寸（HUD 坐标 / k），留边距后放不下就缩小
      float vw = size[0] * scale / k;
      float vh = size[1] * scale / k;
      float fit = Math.min(1.0F, Math.min((s.w - 24.0F) / Math.max(1.0F, vw), (s.h - 36.0F) / Math.max(1.0F, vh)));
      float drawW = vw * fit;
      float drawH = vh * fit;
      float vx = s.cx() - drawW / 2.0F;
      float vy = s.y + 18.0F + (s.h - 18.0F - drawH) / 2.0F;
      PreviewUtil.inHud(s.gui, vx, vy, scale * fit, () -> TargetHudPreviewBridge.draw(0.0F, 0.0F, p));
   }
}
