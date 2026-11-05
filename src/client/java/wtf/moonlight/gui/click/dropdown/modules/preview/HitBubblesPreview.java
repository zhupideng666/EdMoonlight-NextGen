// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;
import wtf.moonlight.Client;

import net.minecraft.resources.Identifier;

import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.HitBubbles;

/**
 * HitBubbles：每 1.5 秒在受击点（脚上 height / 1.6）冒一个泡泡，寿命 1 秒（模块固定 1000ms）。与模块 drawBubble 相同：
 * 边长 50 × t × (1 − t) × 0.1 格（中途最大），正对生成那一刻的镜头、一边向镜头方向（水平 /3、竖直 /2）飘出，
 * 一边按 1.2 秒一圈旋转；同一张 bubble.png，四角 Interface color(0/90/180/270)，加色。
 */
final class HitBubblesPreview extends PlayerPreview {
   private static final Identifier BUBBLE = Client.id("texture/hitbubble/bubble.png");
   private static final float INTERVAL = 1.5F;
   private static final float LIFE = 1.0F;
   private int spawned = -1;
   /** 生成那一刻的镜头朝向（游戏里 Bubble 记下 playerViewX / −playerViewY，之后不再跟随镜头）。 */
   private float bubbleYaw;
   private float bubblePitch;

   HitBubblesPreview(HitBubbles bubbles) {
      super(bubbles, 0.0F);
   }

   @Override
   protected void fx3d(Stage s) {
      float now = this.scene.seconds();
      int k = (int)Math.floor(now / INTERVAL);
      float t = (now - k * INTERVAL) / LIFE;
      if (k != this.spawned) {
         this.spawned = k;
         this.bubbleYaw = Fx3D.viewYaw;
         this.bubblePitch = Fx3D.viewPitch;
      }

      if (t >= 1.0F) {
         return;
      }

      float y0 = net.minecraft.client.Minecraft.getInstance().player.getBbHeight() / 1.6F;
      double yaw = Math.toRadians(this.bubbleYaw);
      double pitch = Math.toRadians(this.bubblePitch);
      // 朝镜头方向飘：模型空间里镜头方向 = (−sin yaw, sin pitch, cos yaw)
      float x = (float)(-Math.sin(yaw) * t / 3.0);
      float y = y0 + (float)(Math.sin(pitch) * t / 2.0);
      float z = (float)(Math.cos(yaw) * t / 3.0);
      float size = 50.0F * t * (1.0F - t) * 0.1F;
      float spin = (float)(now * 1000.0 % 1200.0) / 1200.0F * 360.0F;
      Interface ui = PreviewUtil.module(Interface.class);
      int c0 = ui.color(0);
      int c90 = ui.color(90);
      int c180 = ui.color(180);
      int c270 = ui.color(270);
      float yawNow = Fx3D.viewYaw;
      float pitchNow = Fx3D.viewPitch;
      FxQuad.beginGlow();
      try {
         // 泡泡朝向固定为生成时的镜头：临时换掉公告板角度
         Fx3D.viewYaw = this.bubbleYaw;
         Fx3D.viewPitch = this.bubblePitch;
         Fx3D.billboard(x, y, z);
         // 游戏里的四个顶点：(0,0) 屏幕左上 = color 0；(0,r) 左下 = 90；(r,r) 右下 = 180；(r,0) 右上 = 270
         FxQuad.withTexture(BUBBLE, () -> FxQuad.quad(0.0F, 0.0F, size, spin, c0, c90, c180, c270));
         Fx3D.endBillboard();
      } finally {
         Fx3D.viewYaw = yawNow;
         Fx3D.viewPitch = pitchNow;
         FxQuad.endGlow();
      }
   }
}
