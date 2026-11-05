// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;
import wtf.moonlight.Client;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import wtf.moonlight.util.render.legacy.GlStateManager;

import java.awt.Color;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.visual.TargetESP;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;

/**
 * TargetESP：把玩家自己当成目标，按 Mark Mode 画游戏里同样的标记——
 * Points（三层绕身体转的发光点弧）/ Ghost（三条螺旋光尾）/ Image（HUD 上旋转的贴图框）/ Exhi（受击变色的透视方框）/ Circle（上下扫的光环）。
 * 公式、贴图、颜色（Interface color(0/90/180/270)）与模块一致，只是把世界坐标换成预览的模型空间。
 */
final class TargetEspPreview extends PlayerPreview {
   private static final Identifier GLOW = Client.id("texture/targetesp/glow_circle.png");
   private static final Identifier RECTANGLE = Client.id("texture/targetesp/rectangle.png");
   private static final Identifier QUAD_STAPPLE = Client.id("texture/targetesp/quadstapple.png");
   private static final Identifier TRIANGLE_STAPPLE = Client.id("texture/targetesp/trianglestapple.png");
   private static final Identifier TRIANGLE_STIPPLE = Client.id("texture/targetesp/trianglestipple.png");
   private final TargetESP esp;
   /** Circle 模式的相位：按真实时间 × 当前 Circle Speed 累加（改速度不会跳相位）。 */
   private double circleStep;
   private float lastSeconds = -1.0F;

   TargetEspPreview(TargetESP esp) {
      super(esp, 16.0F);
      this.esp = esp;
   }

   private String mode() {
      ListValue v = FxQuad.setting(this.esp, "Mark Mode", ListValue.class);
      return v == null ? "Points" : v.getValue();
   }

   private String imageMode() {
      ListValue v = FxQuad.setting(this.esp, "Image Mode", ListValue.class);
      return v == null ? "Rectangle" : v.getValue();
   }

   private float circleSpeed() {
      SliderValue v = FxQuad.setting(this.esp, "Circle Speed", SliderValue.class);
      return v == null ? 2.0F : v.getValue();
   }

   private static Interface ui() {
      return PreviewUtil.module(Interface.class);
   }

   @Override
   public String subtitle() {
      String mode = this.mode();
      return mode.equals("Image") ? mode + " · " + this.imageMode() : mode;
   }

   @Override
   protected void fx3d(Stage s) {
      float now = this.scene.seconds();
      float dt = this.lastSeconds < 0.0F ? 0.0F : Math.min(0.1F, now - this.lastSeconds);
      this.lastSeconds = now;
      this.circleStep += this.circleSpeed() * dt;
      switch (this.mode()) {
         case "Points" -> this.points(now);
         case "Ghost" -> this.ghost(now);
         case "Exhi" -> this.exhi(now);
         case "Circle" -> this.circle();
         default -> {
         }
      }
   }

   @Override
   protected void overlay(Stage s) {
      if (this.mode().equals("Image")) {
         this.scene.overlay(s, this::image);
      }
   }

   /**
    * Points：与模块 points() 相同——三层（每层高 0.45 格）沿 90° 弧排开的发光点，层间反向旋转、大小渐变；
    * 每个点在“正对镜头”的平面里偏移 (cos·0.6, plY - 0.7, sin·0.6)，所以看起来是一圈绕身体转、前后被身体遮挡的光点。
    * 游戏里朝向矩阵的 x、z 与预览的公告板相反（x 镜像、z 朝镜头），这里换算过来。
    */
   private void points(float now) {
      double ms = now * 1000.0;
      float time = (float)(ms / 1500.0 + Math.sin(ms / 1500.0) / 10.0);
      float alpha = 0.5F;
      int c1 = ui().color(0);
      int c2 = ui().color(90);
      float markerY = Minecraft.getInstance().player.getBbHeight() / 1.6F;
      float pl = 0.0F;
      boolean fa = false;
      FxQuad.beginGlow();
      try {
         for (int iteration = 0; iteration < 3; iteration++) {
            final float t = time;
            final float layer = pl;
            final boolean far = fa;
            Fx3D.billboard(0.0F, markerY, 0.0F);
            FxQuad.withTexture(GLOW, () -> {
               for (float i = t * 360.0F; i < t * 360.0F + 90.0F; i += 2.0F) {
                  float dc = MathUtil.normalize(i, t * 360.0F - 45.0F, t * 360.0F + 90.0F);
                  double radians = Math.toRadians(i);
                  float plY = layer + (float)(Math.sin(radians * 1.2F) * 0.1F);
                  float q = (!far ? 0.25F : 0.15F) * (Math.max(far ? 0.25F : 0.15F, far ? dc : (1.0F + (0.4F - dc)) / 2.0F) + 0.45F);
                  float size = q * (2.0F + (0.5F - alpha) * 2.0F);
                  // 游戏里的点：左上角 (cos·rf - size/2, plY - 0.7)，深度 sin·rf
                  float gx = (float)Math.cos(radians) * 0.6F;
                  float gz = (float)Math.sin(radians) * 0.6F;
                  GlStateManager.pushMatrix();
                  GlStateManager.translate(0.0F, 0.0F, -gz);
                  FxQuad.quad(-gx, plY - 0.7F + size / 2.0F, size, 0.0F, c2, c2, c1, c1);
                  GlStateManager.popMatrix();
               }
            });
            Fx3D.endBillboard();
            time *= -1.025F;
            fa = !fa;
            pl += 0.45F;
         }
      } finally {
         FxQuad.endGlow();
      }
   }

   /** Ghost：腰上方 1.25 格处正对镜头的平面里，三条按时间错开 19ms 的 20 点光尾，各自沿不同的 (sin, cos) 组合绕转。 */
   private void ghost(float now) {
      double radius = 0.67;
      float size = 0.4F;
      int color = ui().color(0);
      double ms = now * 1000.0;
      FxQuad.beginGlow();
      try {
         Fx3D.billboard(0.0F, 1.25F, 0.0F);
         FxQuad.withTexture(GLOW, () -> {
            for (int arm = 0; arm < 3; arm++) {
               for (int i = 0; i < 20; i++) {
                  double angle = 0.15F * (ms - i * 19.0) / 45.0F;
                  double sn = Math.sin(angle) * radius;
                  double cs = Math.cos(angle) * radius;
                  // 模块里三条光尾的偏移：(s, c, -c) / (-s, s, -c) / (-s, -s, c)；这里同样换算 x 镜像、z 反向
                  double[] o = switch (arm) {
                     case 0 -> new double[]{sn, cs, -cs};
                     case 1 -> new double[]{-sn, sn, -cs};
                     default -> new double[]{-sn, -sn, cs};
                  };
                  GlStateManager.pushMatrix();
                  GlStateManager.translate(-o[0], o[1], -o[2]);
                  FxQuad.quad(size / 2.0F, -size / 2.0F, size, 0.0F, color, color, color, color);
                  GlStateManager.popMatrix();
               }
            }
         });
         Fx3D.endBillboard();
      } finally {
         FxQuad.endGlow();
      }
   }

   /**
    * Exhi：碰撞箱外扩 0.1（顶 +0.2）的透视方框，填充 + 描边同色 alpha 75，颜色随目标 hurtTime 变（>3 黄绿、=3 白、<3 红）。
    * 预览里每 1.2 秒“挨一下”，hurtTime 10 → 0 按 tick 走完，能看到三种颜色的切换。
    */
   private void exhi(float now) {
      float cycle = now % 1.2F;
      int hurt = Math.max(0, 10 - (int)(cycle * 20.0F));
      int color = hurt > 3 ? new Color(200, 255, 100, 75).getRGB() : (hurt < 3 ? new Color(235, 40, 40, 75).getRGB() : new Color(255, 255, 255, 75).getRGB());
      float hw = Minecraft.getInstance().player.getBbWidth() / 2.0F + 0.1F;
      float h = Minecraft.getInstance().player.getBbHeight();
      Fx3D.depth(false);
      try {
         Fx3D.box(-hw, -0.1F, -hw, hw, h + 0.2F, hw, color, color, 2.0F);
      } finally {
         Fx3D.depth(true);
      }
   }

   /** Circle：宽 = 身宽 × 0.8 的光环在脚底与眼高之间按 |1 + sin| / 2 上下扫，身后拖一段渐隐的光幕（透视，主色）。 */
   private void circle() {
      float eye = Minecraft.getInstance().player.getEyeHeight();
      float r = Minecraft.getInstance().player.getBbWidth() * 0.8F;
      float prevY = (float)(Math.abs(1.0 + Math.sin(this.circleStep - 0.5)) / 2.0 * eye);
      float y = (float)(Math.abs(1.0 + Math.sin(this.circleStep)) / 2.0 * eye);
      Color c = ui().getMainColor();
      int rgb = c.getRGB() & 0xFFFFFF;
      Fx3D.depth(false);
      try {
         GL11.glBegin(GL11.GL_QUAD_STRIP);
         for (int i = 0; i <= 360; i += 4) {
            float cos = (float)Math.cos(Math.toRadians(i)) * r;
            float sin = (float)Math.sin(Math.toRadians(i)) * r;
            Fx3D.color(153 << 24 | rgb);
            GL11.glVertex3f(cos, y, sin);
            Fx3D.color(3 << 24 | rgb);
            GL11.glVertex3f(cos, prevY, sin);
         }

         GL11.glEnd();
         Fx3D.lineWidth(1.0F);
         GL11.glEnable(GL11.GL_LINE_SMOOTH);
         GL11.glBegin(GL11.GL_LINE_LOOP);
         Fx3D.color(204 << 24 | rgb);
         for (int i = 0; i < 360; i += 4) {
            GL11.glVertex3f((float)Math.cos(Math.toRadians(i)) * r, y, (float)Math.sin(Math.toRadians(i)) * r);
         }

         GL11.glEnd();
         GL11.glDisable(GL11.GL_LINE_SMOOTH);
      } finally {
         Fx3D.depth(true);
      }
   }

   /**
    * Image：游戏里是 HUD 层、画在目标腰部投影点上的旋转贴图（四角 color 0/90/180/270，加色），所以这里直接画在屏幕上、盖在身体前面。
    * 角度 / 缩放 / 旋转公式与 drawTargetESP2D 相同；大小按“6 格外看目标”时贴图约比身体略宽来定。
    */
   private void image() {
      long millis = System.currentTimeMillis() + 3 * 400L;
      String im = this.imageMode();
      double angle = Math.max(0.0, Math.min(30.0, (Math.sin(millis / 150.0) + 1.0) / 2.0 * 30.0));
      double scaled = Math.max(0.8, Math.min(1.0, (Math.sin(millis / 500.0) + 1.0) / 2.0));
      double rotate = Math.max(0.0, Math.min(360.0, (Math.sin(millis / 1000.0) + 1.0) / 2.0 * 360.0));
      rotate = (im.equals("QuadStapple") ? 45 : 0) - (angle - 15.0) + rotate;
      final float rot = (float)(45.0 - (angle - 15.0) + rotate);
      Interface ui = ui();
      int c1 = ui.color(0);
      int c2 = ui.color(90);
      int c3 = ui.color(180);
      int c4 = ui.color(270);
      float size = 1.5F * (float)scaled;
      Identifier tex = switch (im) {
         case "QuadStapple" -> QUAD_STAPPLE;
         case "TriangleStapple" -> TRIANGLE_STAPPLE;
         case "TriangleStipple" -> TRIANGLE_STIPPLE;
         default -> RECTANGLE;
      };
      float y = Minecraft.getInstance().player.getBbHeight() / 2.0F;
      FxQuad.beginGlow();
      try {
         Fx3D.billboard(0.0F, y, 0.0F);
         // HUD 里 y 向下、顺时针为正；公告板 y 向上，角度取反。四角色与 RenderUtil.drawImage 的顶点顺序一致
         FxQuad.withTexture(tex, () -> FxQuad.quad(0.0F, 0.0F, size, -rot, c4, c1, c2, c3));
         Fx3D.endBillboard();
      } finally {
         FxQuad.endGlow();
      }
   }
}
