package wtf.moonlight.util.render.legacy;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.IntBuffer;
import javax.imageio.ImageIO;

/** 1.8 {@code TextureUtil} on emulated GL texture names ({@link LegacyTextures}). */
public final class TextureUtil {
    private TextureUtil() {
    }

    public static int glGenTextures() {
        return LegacyTextures.gen();
    }

    public static void deleteTexture(int id) {
        LegacyTextures.delete(id);
    }

    public static void allocateTexture(int id, int width, int height) {
    }

    public static int uploadTextureImageAllocate(int id, BufferedImage image, boolean blur, boolean clamp) {
        LegacyTextures.bind(id);
        int w = image.getWidth(), h = image.getHeight();
        int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
        LegacyTextures.uploadArgb(w, h, IntBuffer.wrap(argb));
        return id;
    }

    public static int uploadTextureImage(int id, BufferedImage image) {
        return uploadTextureImageAllocate(id, image, false, false);
    }

    public static void uploadTexture(int id, int[] argb, int width, int height) {
        LegacyTextures.bind(id);
        LegacyTextures.uploadArgb(width, height, IntBuffer.wrap(argb));
    }

    public static BufferedImage readBufferedImage(InputStream in) throws IOException {
        try (in) {
            return ImageIO.read(in);
        }
    }
}
