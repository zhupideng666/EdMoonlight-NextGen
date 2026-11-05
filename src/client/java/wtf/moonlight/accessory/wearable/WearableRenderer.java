package wtf.moonlight.accessory.wearable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;
import wtf.moonlight.accessory.AccessoryAssets;
import wtf.moonlight.accessory.StripTexture;
import wtf.moonlight.accessory.TextureCache;

/** 头饰 / 翅膀模型的缓存与绘制（GL 立即模式，物品空间 0..1）。 */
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
   public static void drawHead(WearableModel m) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(m.translation[0], m.translation[1], m.translation[2]);
      // 原版 ItemTransform：Quaternion.rotationXYZ，等价于依次绕 X、Y、Z 旋转矩阵
      GlStateManager.rotate(m.rotation[0], 1.0F, 0.0F, 0.0F);
      GlStateManager.rotate(m.rotation[1], 0.0F, 1.0F, 0.0F);
      GlStateManager.rotate(m.rotation[2], 0.0F, 0.0F, 1.0F);
      GlStateManager.scale(m.scale[0], m.scale[1], m.scale[2]);
      GlStateManager.translate(-0.5F, -0.5F, -0.5F);
      draw(m);
      GlStateManager.popMatrix();
   }

   /**
    * 画全部四边形（不做 display 变换）。开背面剔除：薄片元素正反两面共面，不剔除会互相 z-fight。
    * 调用方负责光照；shade=false 的组临时关光照。
    */
   public static void draw(WearableModel m) {
      // 剔除 / 光照只用裸 GL 查询并原样恢复（不经 GlStateManager 的缓存，避免缓存失步）
      boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
      boolean lighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
      boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
      GL11.glEnable(GL11.GL_CULL_FACE);
      GlStateManager.enableRescaleNormal();
      GlStateManager.enableAlpha();
      GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
      GlStateManager.enableBlend();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.enableTexture2D();
      Tessellator tess = Tessellator.getInstance();
      WorldRenderer wr = tess.getWorldRenderer();
      for (WearableModel.Group g : m.groups) {
         StripTexture tex = TEXTURES.get("wearable/textures/" + g.texture + ".png");
         if (tex == null) {
            continue;
         }

         tex.bind();
         if (!g.shade && lighting) {
            GL11.glDisable(GL11.GL_LIGHTING);
         }

         float[] d = g.data();
         wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_NORMAL);
         for (int i = 0, n = g.vertices() * 8; i < n; i += 8) {
            wr.pos(d[i], d[i + 1], d[i + 2]).tex(d[i + 3], d[i + 4]).normal(d[i + 5], d[i + 6], d[i + 7]).endVertex();
         }

         tess.draw();
         if (!g.shade && lighting) {
            GL11.glEnable(GL11.GL_LIGHTING);
         }
      }

      if (!blend) {
         GlStateManager.disableBlend();
      }

      if (!cull) {
         GL11.glDisable(GL11.GL_CULL_FACE);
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
