package wtf.moonlight.module.impl.visual;

import net.minecraft.client.CameraType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.legacy.GlStateManager;

import com.cubk.EventTarget;
import java.awt.Color;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.Client;
import wtf.moonlight.config.impl.friend.Friend;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.GLUtil;

@ModuleInfo(
   name = "ChinaHat",
   category = Categor.Visual
)
public class ChinaHat extends Module {
   public final ListValue mode = new ListValue(
      "Mode",
      new String[]{
         "Astolfo",
         "Sexy",
         "Fade",
         "Dynamic",
         "Astolfo (Xylitol)",
         "Rainbow (Xylitol)",
         "Cherry (Xylitol)",
         "Custom (Xylitol)",
         "Purple (Xylitol)",
         "Blend (Xylitol)",
         "Matrix (Xylitol)"
      },
      "Sexy",
      this
   );
   public final SliderValue points = new SliderValue("Points", 30.0F, 3.0F, 180.0F, this);
   public final SliderValue size = new SliderValue("Size", 0.5F, 0.1F, 3.0F, 0.1F, this);
   public final SliderValue offSetValue = new SliderValue("Off Set", 2000.0F, 0.0F, 5000.0F, 100.0F, this);
   public final ColorValue colorValue = new ColorValue(
      "Color",
      new Color(255, 255, 255),
      this,
      () -> this.mode.is("Fade") || this.mode.is("Dynamic") || this.mode.is("Custom (Xylitol)") || this.mode.is("Blend (Xylitol)")
   );
   public final ColorValue secondColorValue = new ColorValue("Second Color", new Color(0, 0, 0), this, () -> this.mode.is("Fade") || this.mode.is("Blend (Xylitol)"));
   // Xylitol Blend 的第三个颜色
   public final ColorValue thirdColorValue = new ColorValue("Third Color", new Color(0, 0, 0), this, () -> this.mode.is("Blend (Xylitol)"));
   public final BoolValue target = new BoolValue("Target", true, this);
   private final double[][] positions = new double[(int)this.points.getMax() + 1][2];
   private int lastPoints;
   private double lastSize;
   // Xylitol：自己的帽子按 EventMotion 发出去的 yaw/pitch 转（prev = 上一次的值）
   private float xyYaw;
   private float xyPrevYaw;
   private float xyPitch;
   private float xyPrevPitch;
   // Xylitol Matrix：构造时随机 12 个颜色
   private final Color[] xyMatrix = new Color[12];

   {
      java.util.Random r = new java.util.Random();
      for (int i = 0; i < this.xyMatrix.length; i++) {
         this.xyMatrix[i] = new Color(r.nextInt(255), r.nextInt(255), r.nextInt(255));
      }
   }

   private boolean isXylitol() {
      return this.mode.getValue().endsWith("(Xylitol)");
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre()) {
         this.xyPrevYaw = this.xyYaw;
         this.xyPrevPitch = this.xyPitch;
         this.xyYaw = event.getYaw();
         this.xyPitch = event.getPitch();
      }
   }

   private void computeChineseHatPoints(int points, double radius) {
      for (int i = 0; i <= points; i++) {
         double circleX = radius * StrictMath.cos(i * Math.PI * 2.0 / points);
         double circleZ = radius * StrictMath.sin(i * Math.PI * 2.0 / points);
         this.positions[i][0] = circleX;
         this.positions[i][1] = circleZ;
      }
   }

   private void addCircleVertices(int points, Color[] colors, int alpha) {
      for (int i = 0; i <= points; i++) {
         double[] pos = this.positions[i];
         Color clr = colors[i];
         GL11.glColor4f(clr.getRed() / 255.0F, clr.getGreen() / 255.0F, clr.getBlue() / 255.0F, alpha / 255.0F);
         GL11.glVertex3d(pos[0], 0.0, pos[1]);
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (this.lastSize != this.size.getValue().floatValue() || this.lastPoints != this.points.getValue()) {
         this.lastSize = this.size.getValue().floatValue();
         this.computeChineseHatPoints(this.lastPoints = this.points.getValue().intValue(), this.lastSize);
      }

      this.drawHat(event, mc.player);
      if (!Client.INSTANCE.getFriendManager().getFriends().isEmpty()) {
         for (Friend friend : Client.INSTANCE.getFriendManager().getFriends()) {
            for (Player player : mc.level.players()) {
               if (player.getGameProfile().name().equals(friend.getUsername())) {
                  this.drawHat(event, player);
               }
            }
         }
      }

      if (this.target.get() && !this.getModule(KillAura.class).targets.isEmpty()) {
         for (LivingEntity target : this.getModule(KillAura.class).targets) {
            if (target instanceof Player) {
               this.drawHat(event, (Player)target);
            }
         }
      }
   }

   public void drawHat(Render3DEvent event, Player player) {
      if (player != mc.player || mc.options.getCameraType() != CameraType.FIRST_PERSON) {
         GL11.glDisable(3553);
         GL11.glDisable(2884);
         GL11.glDepthMask(false);
         GL11.glDisable(2929);
         GL11.glShadeModel(7425);
         GLUtil.startBlend();
         float partialTicks = event.partialTicks();
         double rx = Draw3D.cameraPos().x;
         double ry = Draw3D.cameraPos().y;
         double rz = Draw3D.cameraPos().z;
         GlStateManager.translate(-rx, -ry, -rz);
         double x = player.xOld + (player.getX() - player.xOld) * event.partialTicks();
         double y = player.yOld + (player.getY() - player.yOld) * event.partialTicks();
         double z = player.zOld + (player.getZ() - player.zOld) * event.partialTicks();
         int points = this.points.getValue().intValue();
         double radius = this.size.getValue().floatValue();
         Color[] colors = new Color[181];
         Color[] colorMode = this.palette();

         boolean xylitol = this.isXylitol();

         for (int i = 0; i < colors.length; i++) {
            if (this.mode.is("Rainbow (Xylitol)")) {
               // Xylitol Rainbow：固定 6000ms 一圈
               colors[i] = this.fadeBetween(colorMode, 6000.0, i * (6000.0 / this.points.getValue().floatValue()));
            } else {
               colors[i] = this.fadeBetween(
                  colorMode,
                  this.offSetValue.getValue().floatValue(),
                  i * ((double)this.offSetValue.getValue().floatValue() / this.points.getValue().floatValue())
               );
            }
         }

         GlStateManager.pushMatrix();
         // 戴着头饰 / 肩宠时抬到饰品上方，不插进帽子里
         GlStateManager.translate(x, y + 1.9 + wtf.moonlight.accessory.AccessoryHooks.extraTop(player), z);
         if (player.isShiftKeyDown()) {
            GlStateManager.translate(0.0, -0.2, 0.0);
         }

         boolean motionRot = xylitol && player == mc.player;
         // Xylitol：自己用 EventMotion 的服务端朝向（静默转头也跟着）；别人仍用其头部朝向
         GlStateManager.rotate(
            motionRot ? MathUtil.interpolate(this.xyPrevYaw, this.xyYaw, partialTicks) : MathUtil.interpolate(player.yHeadRotO, player.yHeadRot, partialTicks),
            0.0F,
            -1.0F,
            0.0F
         );
         float pitch = motionRot
            ? MathUtil.interpolate(this.xyPrevPitch, this.xyPitch, partialTicks)
            : MathUtil.interpolate(player.ed().prevRotationPitchHead, player.ed().rotationPitchHead, partialTicks);
         GlStateManager.rotate(pitch / 3.0F, 1.0F, 0.0F, 0.0F);
         GlStateManager.translate(0.0, 0.0, pitch / 270.0F);
         GL11.glEnable(2848);
         GL11.glHint(3154, 4354);
         GL11.glLineWidth(2.0F);
         GL11.glBegin(2);
         this.addCircleVertices(points - 1, colors, 255);
         GL11.glEnd();
         GL11.glDisable(2848);
         GL11.glHint(3154, 4352);
         GL11.glBegin(6);
         GL11.glVertex3d(0.0, radius / 2.0, 0.0);
         // Xylitol 锥面 alpha 85
         this.addCircleVertices(points, colors, xylitol ? 85 : 128);
         GL11.glEnd();
         GlStateManager.popMatrix();
         GlStateManager.translate(rx, ry, rz);
         GLUtil.endBlend();
         GL11.glDepthMask(true);
         GL11.glShadeModel(7424);
         GL11.glEnable(2929);
         GL11.glEnable(2884);
         GL11.glEnable(3553);
      }
   }

   /** 当前模式的颜色表（帽子沿圆周按 Off Set 在表里渐变循环）；ClickGUI 预览也用它。 */
   public Color[] palette() {
      return switch (this.mode.getValue()) {
            case "Astolfo" -> new Color[]{
               new Color(252, 106, 140),
               new Color(252, 106, 213),
               new Color(218, 106, 252),
               new Color(145, 106, 252),
               new Color(106, 140, 252),
               new Color(106, 213, 252),
               new Color(106, 213, 252),
               new Color(106, 140, 252),
               new Color(145, 106, 252),
               new Color(218, 106, 252),
               new Color(252, 106, 213),
               new Color(252, 106, 140)
            };
            case "Sexy" -> new Color[]{
               new Color(255, 150, 255),
               new Color(255, 132, 199),
               new Color(211, 101, 187),
               new Color(160, 80, 158),
               new Color(120, 63, 160),
               new Color(123, 65, 168),
               new Color(104, 52, 152),
               new Color(142, 74, 175),
               new Color(160, 83, 179),
               new Color(255, 110, 189),
               new Color(255, 150, 255)
            };
            case "Fade" -> new Color[]{this.colorValue.getValue(), this.secondColorValue.getValue(), this.colorValue.getValue()};
            case "Dynamic" -> new Color[]{
               this.colorValue.getValue(), new Color(ColorUtil.darker(this.colorValue.getValue().getRGB(), 0.25F)), this.colorValue.getValue()
            };
            case "Astolfo (Xylitol)" -> new Color[]{
               new Color(252, 106, 140),
               new Color(252, 106, 213),
               new Color(218, 106, 252),
               new Color(145, 106, 252),
               new Color(106, 140, 252),
               new Color(106, 213, 252),
               new Color(106, 213, 252),
               new Color(106, 140, 252),
               new Color(145, 106, 252),
               new Color(218, 106, 252),
               new Color(252, 106, 213),
               new Color(252, 106, 140)
            };
            case "Rainbow (Xylitol)" -> new Color[]{
               new Color(30, 250, 215),
               new Color(0, 200, 255),
               new Color(50, 100, 255),
               new Color(100, 50, 255),
               new Color(255, 50, 240),
               new Color(255, 0, 0),
               new Color(255, 150, 0),
               new Color(255, 255, 0),
               new Color(0, 255, 0),
               new Color(80, 240, 155)
            };
            case "Cherry (Xylitol)" -> new Color[]{
               new Color(35, 255, 145),
               new Color(35, 255, 145),
               new Color(35, 255, 145),
               new Color(35, 255, 145),
               new Color(35, 255, 145),
               new Color(155, 155, 155),
               new Color(255, 50, 130),
               new Color(255, 50, 130),
               new Color(255, 50, 130),
               new Color(255, 50, 130),
               new Color(255, 50, 130),
               new Color(200, 200, 200)
            };
            case "Custom (Xylitol)" -> {
               Color c = this.colorValue.getValue();
               yield new Color[]{c, c, c.darker(), c.darker().darker(), c, c.darker(), c.darker().darker(), c, c.darker(), c.darker().darker(), c, c};
            }
            case "Purple (Xylitol)" -> new Color[]{
               new Color(255, 150, 255),
               new Color(255, 132, 199),
               new Color(211, 101, 187),
               new Color(160, 80, 158),
               new Color(120, 63, 160),
               new Color(123, 65, 168),
               new Color(104, 52, 152),
               new Color(142, 74, 175),
               new Color(160, 83, 179),
               new Color(255, 110, 189),
               new Color(255, 150, 255)
            };
            case "Blend (Xylitol)" -> {
               Color c1 = this.colorValue.getValue();
               Color c2 = this.secondColorValue.getValue();
               Color c3 = this.thirdColorValue.getValue();
               yield new Color[]{
                  c1.darker().darker(), c1, c1, c1, c1.darker().darker(),
                  c2.darker().darker(), c2, c2, c2, c2.darker().darker(),
                  c3.darker().darker(), c3, c3, c3, c3.darker().darker()
               };
            }
            case "Matrix (Xylitol)" -> this.xyMatrix;
            default -> new Color[]{Color.WHITE, Color.WHITE};
         };
   }

   public Color fadeBetween(Color[] table, double speed, double offset) {
      return this.fadeBetween(table, (System.currentTimeMillis() + offset) % speed / speed);
   }

   public Color fadeBetween(Color[] table, double progress) {
      int i = table.length;
      if (progress == 1.0) {
         return table[0];
      } else if (progress == 0.0) {
         return table[i - 1];
      } else {
         double max = Math.max(0.0, (1.0 - progress) * (i - 1));
         int min = (int)max;
         return this.fadeBetween(table[min], table[min + 1], max - min);
      }
   }

   public Color fadeBetween(Color start, Color end, double progress) {
      if (progress > 1.0) {
         progress = 1.0 - progress % 1.0;
      }

      return this.gradient(start, end, progress);
   }

   public Color gradient(Color start, Color end, double progress) {
      double invert = 1.0 - progress;
      return new Color(
         (int)(start.getRed() * invert + end.getRed() * progress),
         (int)(start.getGreen() * invert + end.getGreen() * progress),
         (int)(start.getBlue() * invert + end.getBlue() * progress),
         (int)(start.getAlpha() * invert + end.getAlpha() * progress)
      );
   }
}
