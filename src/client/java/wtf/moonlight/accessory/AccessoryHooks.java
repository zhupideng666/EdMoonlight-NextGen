package wtf.moonlight.accessory;

import net.minecraft.world.entity.Entity;
import wtf.moonlight.Client;
import wtf.moonlight.accessory.wearable.WearableModel;
import wtf.moonlight.accessory.wearable.WearableRenderer;
import wtf.moonlight.module.impl.accessories.Cape;
import wtf.moonlight.module.impl.accessories.Headwear;
import wtf.moonlight.module.impl.accessories.Wings;

/** 原版渲染代码里调用的饰品钩子（披风纹理、隐藏头盔、是否在 ClickGUI 预览里）。 */
public final class AccessoryHooks {
  /** 原版视觉模块默认的头顶高度（脚底起算，格；NameTags / ESP 用 height + 0.1）。 */
   public static final double VANILLA_TOP = 1.9;
  /** 宠物最高点（脚底起算，格），由 AccessoryLayer 每帧写入。 */
   private static volatile double petTop = Double.NaN;
   private static volatile long petTopAt;

   private AccessoryHooks() {
   }

  /** GameTest: last reported pet top (NaN = none). */
   public static double debugPetTop() {
      return petTop;
   }

   static void reportPetTop(double top) {
      petTop = top;
      petTopAt = System.currentTimeMillis();
   }

  /**
  * 自己身上饰品的最高点超出原版头顶（{@link #VANILLA_TOP}）多少格，没有超出返回 0。
  * NameTags / Classic ESP / ChinaHat 用它把东西往上挪，免得挡住帽子 / 宠物。站姿计算，潜行由调用方原有逻辑处理。
  */
   public static double extraTop(Entity entity) {
      if (entity != net.minecraft.client.Minecraft.getInstance().player) {
         return 0.0;
      }

      double top = Double.NEGATIVE_INFINITY;
      try {
         Headwear headwear = Client.INSTANCE.getModuleManager().getModule(Headwear.class);
         String hat = headwear.modelPath();
         WearableModel m = hat == null ? null : WearableRenderer.model(hat);
         if (m != null) {
  // 头部 postRender 在站姿下就是原点（脖子），之后与 AccessoryLayer.headwear 相同
            top = Math.max(top, modelTop(m, 0.0, 1.0));
         }

         Wings wings = Client.INSTANCE.getModuleManager().getModule(Wings.class);
         String wing = wings.modelPath();
         WearableModel w = wing == null ? null : WearableRenderer.model(wing);
         if (w != null) {
            double s = wings.scale.getValue();
            top = Math.max(top, modelTop(w, -wings.offsetY.getValue() - 1.5 * s, s));
         }

  // 肩宠不算：它在肩上，最高点（漂浮的爱心等）随动画上下，NameTags / ChinaHat 会跟着一直升高回落
      } catch (RuntimeException e) {
         return 0.0;
      }

      return top == Double.NEGATIVE_INFINITY ? 0.0 : Math.max(0.0, top + 0.05 - VANILLA_TOP);
   }

  /** 身体局部 y（向下为正，格）→ 脚底起算的世界高度：玩家渲染器的 scale(0.9375) 与 translate(0, -1.5078125, 0) 反过来。 */
   static double bodyToWorld(double y) {
      return (1.5078125 - y) * 0.9375;
   }

  /**
  * 头部物品模型在身体局部坐标里的最小 y（最高点）→ 世界高度。base / scale：头部物品空间之前的平移与缩放（翅膀用）。
  * 链：translate(0, base) · scale(s) · translate(0, -0.25) · rotY(180) · scale(0.625, -0.625, -0.625) · display.head · translate(-0.5)。
  */
   private static double modelTop(WearableModel m, double base, double s) {
      double[] mat = Affine3.identity();
      mat = Affine3.mul(mat, Affine3.translate(0.0, base, 0.0));
      mat = Affine3.mul(mat, Affine3.scale(s, s, s));
      mat = Affine3.mul(mat, Affine3.translate(0.0, -0.25, 0.0));
      mat = Affine3.mul(mat, Affine3.rotate(180.0, 1));
      mat = Affine3.mul(mat, Affine3.scale(0.625, -0.625, -0.625));
      mat = Affine3.mul(mat, Affine3.translate(m.translation[0], m.translation[1], m.translation[2]));
      mat = Affine3.mul(mat, Affine3.rotate(m.rotation[0], 0));
      mat = Affine3.mul(mat, Affine3.rotate(m.rotation[1], 1));
      mat = Affine3.mul(mat, Affine3.rotate(m.rotation[2], 2));
      mat = Affine3.mul(mat, Affine3.scale(m.scale[0], m.scale[1], m.scale[2]));
      mat = Affine3.mul(mat, Affine3.translate(-0.5, -0.5, -0.5));
      float[] b = m.bounds;
      double minY = Double.POSITIVE_INFINITY;
      for (int i = 0; i < 8; i++) {
         double x = (i & 1) == 0 ? b[0] : b[3];
         double y = (i & 2) == 0 ? b[1] : b[4];
         double z = (i & 4) == 0 ? b[2] : b[5];
         minY = Math.min(minY, mat[4] * x + mat[5] * y + mat[6] * z + mat[7]);
      }

      return bodyToWorld(minY);
   }

  /** 4×4 仿射（行主序，只用前三行）的最小工具。 */
   private static final class Affine3 {
      static double[] identity() {
         return new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
      }

      static double[] translate(double x, double y, double z) {
         return new double[]{1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z};
      }

      static double[] scale(double x, double y, double z) {
         return new double[]{x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0};
      }

  /** axis 0 = X, 1 = Y, 2 = Z；右手系逆时针（与 glRotate 相同）。 */
      static double[] rotate(double deg, int axis) {
         double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg));
         return switch (axis) {
            case 0 -> new double[]{1, 0, 0, 0, 0, c, -s, 0, 0, s, c, 0};
            case 1 -> new double[]{c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0};
            default -> new double[]{c, -s, 0, 0, s, c, 0, 0, 0, 0, 1, 0};
         };
      }

      static double[] mul(double[] a, double[] b) {
         double[] o = new double[12];
         for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 4; c++) {
               double v = a[r * 4] * b[c] + a[r * 4 + 1] * b[4 + c] + a[r * 4 + 2] * b[8 + c];
               o[r * 4 + c] = c == 3 ? v + a[r * 4 + 3] : v;
            }
         }

         return o;
      }
   }

  /** 自己的 Lunar 披风已就绪时返回纹理（调用方 bind 后照常画披风），否则 null。26.2：在 AvatarRenderer 提取渲染状态时调用（mixin.visual）。 */
   public static StripTexture cape(Entity entity) {
      try {
         return Client.INSTANCE.getModuleManager().getModule(Cape.class).textureFor(entity);
      } catch (RuntimeException e) {
         return null;
      }
   }

  /** 戴着头饰时不画头盔 / 头部方块。 */
   public static boolean hideHelmet(Entity entity) {
      return Client.INSTANCE.getModuleManager().getModule(Headwear.class).hidesHelmet(entity);
   }

   public static boolean inPreview() {
      return wtf.moonlight.gui.click.dropdown.modules.preview.Previews.rendering();
   }
}
