package wtf.moonlight.module.impl.visual;

import net.minecraft.client.CameraType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.util.render.engine.Draw3D;

import com.cubk.EventTarget;
import java.awt.Color;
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
         "Astolfo (Classic)",
         "Rainbow (Classic)",
         "Cherry (Classic)",
         "Custom (Classic)",
         "Purple (Classic)",
         "Blend (Classic)",
         "Matrix (Classic)"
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
      () -> this.mode.is("Fade") || this.mode.is("Dynamic") || this.mode.is("Custom (Classic)") || this.mode.is("Blend (Classic)")
   );
   public final ColorValue secondColorValue = new ColorValue("Second Color", new Color(0, 0, 0), this, () -> this.mode.is("Fade") || this.mode.is("Blend (Classic)"));
  // Classic Blend 的第三个颜色
   public final ColorValue thirdColorValue = new ColorValue("Third Color", new Color(0, 0, 0), this, () -> this.mode.is("Blend (Classic)"));
   public final BoolValue target = new BoolValue("Target", true, this);
   private final double[][] positions = new double[(int)this.points.getMax() + 1][2];
   private final double[][] transformedPositions = new double[(int)this.points.getMax() + 1][3];
   private final Matrix4f hatTransform = new Matrix4f();
   private final Vector3f transformScratch = new Vector3f();
   private final double[] transformedCenter = new double[3];
   private int lastPoints;
   private double lastSize;
  // Classic：自己的帽子按 EventMotion 发出去的 yaw/pitch 转（prev = 上一次的值）
   private float xyYaw;
   private float xyPrevYaw;
   private float xyPitch;
   private float xyPrevPitch;
  // Classic Matrix：构造时随机 12 个颜色
   private final Color[] xyMatrix = new Color[12];

   {
      java.util.Random r = new java.util.Random();
      for (int i = 0; i < this.xyMatrix.length; i++) {
         this.xyMatrix[i] = new Color(r.nextInt(255), r.nextInt(255), r.nextInt(255));
      }
   }

   private boolean isClassic() {
      return ModeNames.hasTag(this.mode.getValue(), ModeNames.TAG_CLASSIC);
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

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (this.lastSize != this.size.getValue().floatValue() || this.lastPoints != this.points.getValue()) {
         this.lastSize = this.size.getValue().floatValue();
         this.computeChineseHatPoints(this.lastPoints = this.points.getValue().intValue(), this.lastSize);
      }

      int points = this.points.getValue().intValue();
      boolean classic = this.isClassic();
      Color[] colors = this.frameColors(points);
      this.drawHat(event, mc.player, colors, classic);
      if (!Client.INSTANCE.getFriendManager().getFriends().isEmpty()) {
         for (Friend friend : Client.INSTANCE.getFriendManager().getFriends()) {
            for (Player player : mc.level.players()) {
               if (player.getGameProfile().name().equals(friend.getUsername())) {
                  this.drawHat(event, player, colors, classic);
               }
            }
         }
      }

      if (this.target.get() && !this.getModule(KillAura.class).targets.isEmpty()) {
         for (LivingEntity target : this.getModule(KillAura.class).targets) {
            if (target instanceof Player) {
               this.drawHat(event, (Player)target, colors, classic);
            }
         }
      }
   }

   public void drawHat(Render3DEvent event, Player player) {
      this.drawHat(event, player, this.frameColors(this.points.getValue().intValue()), this.isClassic());
   }

   private Color[] frameColors(int points) {
      Color[] colors = new Color[points + 1];
      Color[] colorMode = this.palette();
      double speed = this.offSetValue.getValue().floatValue();
      double step = speed / points;
      boolean rainbow = this.mode.is("Rainbow (Classic)");
      if (rainbow) {
         speed = 6000.0;
         step = speed / points;
      }

      for (int i = 0; i <= points; i++) {
         colors[i] = this.fadeBetween(colorMode, speed, i * step);
      }
      return colors;
   }

   private void drawHat(Render3DEvent event, Player player, Color[] colors, boolean classic) {
      if (player == null || player.isRemoved()) {
         return;
      }
      if (player != mc.player || mc.options.getCameraType() != CameraType.FIRST_PERSON) {
         boolean previousDepth = Draw3D.isDepthTest();
         Draw3D.depthTest(false);
         try {
         float partialTicks = event.partialTicks();
         double x = player.xOld + (player.getX() - player.xOld) * event.partialTicks();
         double y = player.yOld + (player.getY() - player.yOld) * event.partialTicks();
         double z = player.zOld + (player.getZ() - player.zOld) * event.partialTicks();
         int points = this.points.getValue().intValue();
         double radius = this.size.getValue().floatValue();
         double hatY = y + 1.9 + wtf.moonlight.accessory.AccessoryHooks.extraTop(player);
         if (player.isShiftKeyDown()) {
            hatY -= 0.2;
         }

         boolean motionRot = classic && player == mc.player;
         float yaw = motionRot
            ? MathUtil.interpolate(this.xyPrevYaw, this.xyYaw, partialTicks)
            : MathUtil.interpolate(player.yHeadRotO, player.yHeadRot, partialTicks);
         float pitch = motionRot
            ? MathUtil.interpolate(this.xyPrevPitch, this.xyPitch, partialTicks)
            : MathUtil.interpolate(player.ed().prevRotationPitchHead, player.ed().rotationPitchHead, partialTicks);

         this.hatTransform.identity()
            .translate((float)x, (float)hatY, (float)z)
            .rotateY((float)Math.toRadians(-yaw))
            .rotateX((float)Math.toRadians(pitch / 3.0F))
            .translate(0.0F, 0.0F, pitch / 270.0F);
         this.hatTransform.transformPosition(0.0F, (float)(radius / 2.0), 0.0F, this.transformScratch);
         this.transformedCenter[0] = this.transformScratch.x;
         this.transformedCenter[1] = this.transformScratch.y;
         this.transformedCenter[2] = this.transformScratch.z;

         for (int i = 0; i < points; i++) {
            double[] pos = this.positions[i];
            this.hatTransform.transformPosition((float)pos[0], 0.0F, (float)pos[1], this.transformScratch);
            double[] out = this.transformedPositions[i];
            out[0] = this.transformScratch.x;
            out[1] = this.transformScratch.y;
            out[2] = this.transformScratch.z;
         }

         for (int i = 0; i < points; i++) {
            int next = (i + 1) % points;
            double[] from = this.transformedPositions[i];
            double[] to = this.transformedPositions[next];
            Draw3D.line(from[0], from[1], from[2], to[0], to[1], to[2], 2.0F,
               withAlpha(colors[i].getRGB(), 255), withAlpha(colors[next].getRGB(), 255));
         }

  // Submit the cone directly to the shared Vulkan world batch instead of converting legacy immediate-mode vertices.
         int centerColor = withAlpha(colors[points - 1].getRGB(), 255);
         int alpha = classic ? 85 : 128;
         for (int i = 0; i < points; i++) {
            int next = (i + 1) % points;
            double[] from = this.transformedPositions[i];
            double[] to = this.transformedPositions[next];
            Draw3D.vertex(this.transformedCenter[0], this.transformedCenter[1], this.transformedCenter[2], centerColor);
            Draw3D.vertex(from[0], from[1], from[2], withAlpha(colors[i].getRGB(), alpha));
            Draw3D.vertex(to[0], to[1], to[2], withAlpha(colors[next].getRGB(), alpha));
            Draw3D.vertex(to[0], to[1], to[2], withAlpha(colors[next].getRGB(), alpha));
         }
         } finally {
            Draw3D.depthTest(previousDepth);
         }
      }
   }

   private static int withAlpha(int color, int alpha) {
      return color & 0x00FFFFFF | alpha << 24;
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
            case "Astolfo (Classic)" -> new Color[]{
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
            case "Rainbow (Classic)" -> new Color[]{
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
            case "Cherry (Classic)" -> new Color[]{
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
            case "Custom (Classic)" -> {
               Color c = this.colorValue.getValue();
               yield new Color[]{c, c, c.darker(), c.darker().darker(), c, c.darker(), c.darker().darker(), c, c.darker(), c.darker().darker(), c, c};
            }
            case "Purple (Classic)" -> new Color[]{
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
            case "Blend (Classic)" -> {
               Color c1 = this.colorValue.getValue();
               Color c2 = this.secondColorValue.getValue();
               Color c3 = this.thirdColorValue.getValue();
               yield new Color[]{
                  c1.darker().darker(), c1, c1, c1, c1.darker().darker(),
                  c2.darker().darker(), c2, c2, c2, c2.darker().darker(),
                  c3.darker().darker(), c3, c3, c3, c3.darker().darker()
               };
            }
            case "Matrix (Classic)" -> this.xyMatrix;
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
