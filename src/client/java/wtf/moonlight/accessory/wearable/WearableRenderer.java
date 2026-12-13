package wtf.moonlight.accessory.wearable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import wtf.moonlight.accessory.AccessoryAssets;
import wtf.moonlight.accessory.StripTexture;
import wtf.moonlight.accessory.TextureCache;

/** 头饰 / 翅膀模型的缓存与绘制（物品空间 0..1；26.2 经 SubmitNodeCollector 提交）。 */
public final class WearableRenderer {
   static final TextureCache TEXTURES = new TextureCache(512);
   private static final int MODEL_CAPACITY = 160;
   private static final Map<String, CompletableFuture<WearableModel>> MODELS = new LinkedHashMap<>(64, 0.75F, true);

   private WearableRenderer() {
   }

  /** 已加载返回模型，加载中 / 失败返回 null。path 相对 wearable/models/。只在渲染线程调用。 */
   public static WearableModel model(String path) {
      CompletableFuture<WearableModel> f = MODELS.get(path);
      if (f == null) {
         f = AccessoryAssets.async(() -> {
            try {
               return WearableModel.load(path);
            } catch (RuntimeException e) {
               AccessoryAssets.LOG.warn("[Accessories] model {} failed: {}", path, e.toString());
               return null;
            }
         });
         MODELS.put(path, f);
         Iterator<Map.Entry<String, CompletableFuture<WearableModel>>> it = MODELS.entrySet().iterator();
         while (MODELS.size() > MODEL_CAPACITY && it.hasNext()) {
            it.next();
            it.remove();
         }
      }

      return f.isDone() ? f.getNow(null) : null;
   }

   public static boolean failed(String path) {
      CompletableFuture<WearableModel> f = MODELS.get(path);
      return f != null && f.isDone() && f.getNow(null) == null;
   }

  /** 按 display.head 变换后绘制（调用方已处在“头部物品”坐标系，见 AccessoryLayer）。 */
   public static void drawHead(WearableModel m, PoseStack pose, SubmitNodeCollector collector, int light) {
      pose.pushPose();
      pose.translate(m.translation[0], m.translation[1], m.translation[2]);
  // 原版 ItemTransform：Quaternion.rotationXYZ，等价于依次绕 X、Y、Z 旋转矩阵
      pose.mulPose(Axis.XP.rotationDegrees(m.rotation[0]));
      pose.mulPose(Axis.YP.rotationDegrees(m.rotation[1]));
      pose.mulPose(Axis.ZP.rotationDegrees(m.rotation[2]));
      pose.scale(m.scale[0], m.scale[1], m.scale[2]);
      pose.translate(-0.5F, -0.5F, -0.5F);
      draw(m, pose, collector, light);
      pose.popPose();
   }

  /**
  * 画全部四边形（不做 display 变换）。开背面剔除：薄片元素正反两面共面，不剔除会互相 z-fight。
  * <p>
  * 26.2：每个纹理组一次 submitCustomGeometry，RenderType = entityTranslucentCullItemTarget（剔除 + 透明混合 + alpha &gt; 0.1，
  * 对应 1.8 的 GL_CULL_FACE + blend(770,771) + alphaFunc(GREATER, 0.1)）。
  * shade=false 的组：1.8 临时关 GL_LIGHTING（无方向光，仍受光照贴图影响）；26.2 实体着色器总是按法线算方向光，
  * 改为给这些顶点一个不经姿态变换的朝上法线（接近原版平光照），光照贴图照常。
  */
   public static void draw(WearableModel m, PoseStack pose, SubmitNodeCollector collector, int light) {
      for (WearableModel.Group g : m.groups) {
         StripTexture tex = TEXTURES.get("wearable/textures/" + g.texture + ".png");
         if (tex == null) {
            continue;
         }

         Identifier id = tex.bind();
         if (id == null) {
            continue;
         }

         float[] d = g.data();
         int n = g.vertices() * 8;
         boolean shade = g.shade;
         collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentCullItemTarget(id), (p, buffer) -> {
            for (int i = 0; i < n; i += 8) {
               buffer.addVertex(p, d[i], d[i + 1], d[i + 2]).setColor(-1).setUv(d[i + 3], d[i + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light);
               if (shade) {
                  buffer.setNormal(p, d[i + 5], d[i + 6], d[i + 7]);
               } else {
                  buffer.setNormal(0.0F, 1.0F, 0.0F);
               }
            }
         });
      }
   }

  /** 纹理都已就绪（缩略图用来决定是否显示加载占位）。 */
   public static boolean ready(WearableModel m) {
      for (WearableModel.Group g : m.groups) {
         if (TEXTURES.get("wearable/textures/" + g.texture + ".png") == null && !TEXTURES.failed("wearable/textures/" + g.texture + ".png")) {
            return false;
         }
      }

      return true;
   }
}
