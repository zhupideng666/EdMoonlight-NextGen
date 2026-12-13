package wtf.moonlight.module.impl.visual;

import com.cubk.EventTarget;
import com.mojang.blaze3d.platform.NativeImage;
import java.awt.Color;
import java.io.InputStream;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;

/**
 * 1.8 RenderItem.renderEffect drew the glint with this colour as vertex colour (default 0x8040CC).
 * EdMoonlight 1.21: the glint shader only samples its texture, so the glint textures themselves are replaced by
 * tinted copies (brightness of the original, hue of the chosen colour) while the module is on.
 */
@ModuleInfo(
   name = "EnchantGlint",
   category = Categor.Visual
)
public class EnchantGlint extends Module {
  /** 1.8 default glint colour -8372020 */
   private static final int VANILLA = 0x8040CC;
   private static final Identifier[] GLINTS = {ItemFeatureRenderer.ENCHANTED_GLINT_ITEM, ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR};
   public final BoolValue syncColor = new BoolValue("Sync Color", false, this);
   public final ColorValue color = new ColorValue("Color", new Color(0, 255, 255), this, () -> !this.syncColor.get());
   private int applied = -1;

   public int glintColor() {
      return this.syncColor.get() ? this.getModule(Interface.class).color(0) : this.color.getValue().getRGB();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      int rgb = this.glintColor() & 0xFFFFFF;
      if (rgb != this.applied) {
         this.apply(rgb);
      }
   }

   @Override
   public void onDisable() {
      if (this.applied != -1) {
         for (Identifier id : GLINTS) {
            mc.getTextureManager().release(id);
         }

         this.applied = -1;
      }
   }

   private void apply(int rgb) {
      float vanillaLuma = luma(VANILLA);
      for (Identifier id : GLINTS) {
         try (InputStream in = mc.getResourceManager().open(id)) {
            NativeImage image = NativeImage.read(in);
            for (int y = 0; y < image.getHeight(); y++) {
               for (int x = 0; x < image.getWidth(); x++) {
                  int argb = image.getPixel(x, y);
                  float k = luma(argb) / vanillaLuma;
                  int r = Math.min(255, Math.round((rgb >> 16 & 255) * k));
                  int g = Math.min(255, Math.round((rgb >> 8 & 255) * k));
                  int b = Math.min(255, Math.round((rgb & 255) * k));
                  image.setPixel(x, y, argb & 0xFF000000 | r << 16 | g << 8 | b);
               }
            }

            mc.getTextureManager().register(id, new DynamicTexture(() -> "EdMoonlight " + id, image));
         } catch (Exception exception) {
            return;
         }
      }

      this.applied = rgb;
   }

   private static float luma(int rgb) {
      return Math.max(1.0F, 0.299F * (rgb >> 16 & 255) + 0.587F * (rgb >> 8 & 255) + 0.114F * (rgb & 255));
   }
}
