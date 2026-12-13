package wtf.moonlight.util.render;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.legacy.LegacyTextures;

/**
 * Modern (NTE) AnimatedImageTexture 对齐：后台线程用 ImageIO 解码 GIF / PNG / JPG（按 GIF 的偏移与 disposal 合成整帧），
 * 主线程按帧时长把当前帧写进一张 DynamicTexture。限制 500 帧、单帧 16M 像素、总计 64M 像素。
 */
public final class AnimatedImageTexture implements InstanceAccess, AutoCloseable {
   private static final Logger LOGGER = LogManager.getLogger("EdMoonlight AnimatedImage");
   private static final int MAX_FRAMES = 500;
   private static final long MAX_CANVAS_PIXELS = 16777216L;
   private static final long MAX_TOTAL_PIXELS = 67108864L;
   private List<Frame> frames = List.of();
   private DynamicTexture texture;
   private TextureSetup setup;
   private String sourceKey;
   private String error;
   private int loadGeneration;
   private int imageWidth;
   private int imageHeight;
   private int currentFrame = -1;
   private long totalDuration;
   private long startedAt;
   private boolean loading;

   public void loadResource(Class<?> owner, String resourcePath) {
      this.request("resource:" + resourcePath, () -> {
         InputStream stream = owner.getResourceAsStream(resourcePath);
         if (stream == null) {
            throw new IOException("Missing image resource: " + resourcePath);
         }

         return stream;
      });
   }

   public void loadFile(Path path) {
      Path normalized = path.toAbsolutePath().normalize();
      this.request("file:" + normalized, () -> Files.newInputStream(normalized));
   }

   public void update() {
      if (this.texture == null || this.frames.isEmpty()) {
         return;
      }

      long elapsed = Math.floorMod(System.currentTimeMillis() - this.startedAt, this.totalDuration);
      long frameEnd = 0L;
      int frameIndex = this.frames.size() - 1;
      for (int i = 0; i < this.frames.size(); i++) {
         frameEnd += this.frames.get(i).delayMillis();
         if (elapsed < frameEnd) {
            frameIndex = i;
            break;
         }
      }

      if (frameIndex != this.currentFrame) {
         this.uploadFrame(frameIndex);
      }
   }

   public boolean isReady() {
      return this.texture != null && !this.frames.isEmpty();
   }

   public boolean isLoading() {
      return this.loading;
   }

   public TextureSetup getSetup() {
      return this.setup;
   }

   public String getSourceKey() {
      return this.sourceKey;
   }

   public String getError() {
      return this.error;
   }

   public int getImageWidth() {
      return this.imageWidth;
   }

   public int getImageHeight() {
      return this.imageHeight;
   }

   @Override
   public void close() {
      this.loadGeneration++;
      this.loading = false;
      this.sourceKey = null;
      this.error = null;
      this.frames = List.of();
      this.imageWidth = 0;
      this.imageHeight = 0;
      this.currentFrame = -1;
      this.totalDuration = 0L;
      this.destroyTexture();
   }

   private void request(String key, InputSupplier supplier) {
      if (key.equals(this.sourceKey) && (this.loading || this.isReady() || this.error != null)) {
         return;
      }

      int generation = ++this.loadGeneration;
      this.sourceKey = key;
      this.loading = true;
      this.error = null;
      this.frames = List.of();
      this.imageWidth = 0;
      this.imageHeight = 0;
      this.currentFrame = -1;
      this.totalDuration = 0L;
      this.destroyTexture();
      CompletableFuture.supplyAsync(() -> {
         try (InputStream input = supplier.open()) {
            return decode(input);
         } catch (IOException e) {
            throw new CompletionException(e);
         }
      }).whenComplete((decoded, throwable) -> mc.execute(() -> {
         if (generation != this.loadGeneration) {
            return;
         }

         this.loading = false;
         if (throwable != null) {
            this.error = rootMessage(throwable);
            LOGGER.error("Failed to load animated image {}: {}", key, this.error);
         } else {
            try {
               this.install(decoded);
            } catch (Exception e) {
               this.error = e.getMessage();
               LOGGER.error("Failed to upload animated image {}", key, e);
            }
         }
      }));
   }

   private void install(Decoded decoded) {
      this.destroyTexture();
      this.imageWidth = decoded.width();
      this.imageHeight = decoded.height();
      this.frames = decoded.frames();
      this.totalDuration = decoded.totalDuration();
      this.currentFrame = -1;
      this.startedAt = System.currentTimeMillis();
      this.texture = new DynamicTexture(() -> "EdMoonlight animated image", new NativeImage(this.imageWidth, this.imageHeight, false));
      this.setup = LegacyTextures.setup(this.texture);
      this.uploadFrame(0);
   }

   private void uploadFrame(int index) {
      if (this.texture == null || index < 0 || index >= this.frames.size()) {
         return;
      }

      NativeImage image = this.texture.getPixels();
      int[] pixels = this.frames.get(index).argb();
      for (int y = 0; y < this.imageHeight; y++) {
         int row = y * this.imageWidth;
         for (int x = 0; x < this.imageWidth; x++) {
            image.setPixel(x, y, pixels[row + x]);
         }
      }

      this.texture.upload();
      this.currentFrame = index;
   }

   private void destroyTexture() {
      if (this.texture != null) {
         this.texture.close();
         this.texture = null;
         this.setup = null;
      }
   }

   private static Decoded decode(InputStream input) throws IOException {
      try (ImageInputStream imageInput = ImageIO.createImageInputStream(input)) {
         if (imageInput == null) {
            throw new IOException("Unsupported or unreadable image");
         }

         Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInput);
         if (!readers.hasNext()) {
            throw new IOException("Unsupported image format");
         }

         ImageReader reader = readers.next();
         try {
            reader.setInput(imageInput, false, false);
            int frameCount = reader.getNumImages(true);
            if (frameCount < 1 || frameCount > MAX_FRAMES) {
               throw new IOException("Image frame count must be between 1 and " + MAX_FRAMES);
            }

            int[] canvasSize = canvasSize(reader);
            int width = canvasSize[0];
            int height = canvasSize[1];
            long canvasPixels = (long)width * height;
            if (width < 1 || height < 1 || canvasPixels > MAX_CANVAS_PIXELS || canvasPixels * frameCount > MAX_TOTAL_PIXELS) {
               throw new IOException("Image is too large to render safely");
            }

            BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            List<Frame> frames = new ArrayList<>(frameCount);
            long totalDuration = 0L;
            for (int i = 0; i < frameCount; i++) {
               BufferedImage raw = reader.read(i);
               FrameMeta meta = frameMeta(reader.getImageMetadata(i));
               BufferedImage previous = meta.restorePrevious() ? copy(canvas) : null;
               int drawX = raw.getWidth() == width ? 0 : meta.left();
               int drawY = raw.getHeight() == height ? 0 : meta.top();
               Graphics2D g = canvas.createGraphics();
               g.setComposite(AlphaComposite.SrcOver);
               g.drawImage(raw, drawX, drawY, null);
               g.dispose();
               int delay = frameCount == 1 ? 1000 : meta.delayMillis();
               frames.add(new Frame(canvas.getRGB(0, 0, width, height, null, 0, width), delay));
               totalDuration += delay;
               if (meta.restoreBackground()) {
                  Graphics2D clear = canvas.createGraphics();
                  clear.setComposite(AlphaComposite.Clear);
                  clear.fillRect(meta.left(), meta.top(), raw.getWidth(), raw.getHeight());
                  clear.dispose();
               } else if (previous != null) {
                  canvas = previous;
               }
            }

            return new Decoded(width, height, List.copyOf(frames), Math.max(1L, totalDuration));
         } finally {
            reader.dispose();
         }
      }
   }

   private static int[] canvasSize(ImageReader reader) throws IOException {
      int width = reader.getWidth(0);
      int height = reader.getHeight(0);
      IIOMetadata metadata = reader.getStreamMetadata();
      if (metadata != null && metadata.getNativeMetadataFormatName() != null) {
         Node descriptor = findNode(metadata.getAsTree(metadata.getNativeMetadataFormatName()), "LogicalScreenDescriptor");
         if (descriptor != null) {
            width = intAttr(descriptor, "logicalScreenWidth", width);
            height = intAttr(descriptor, "logicalScreenHeight", height);
         }
      }

      return new int[]{width, height};
   }

   private static FrameMeta frameMeta(IIOMetadata metadata) {
      int left = 0;
      int top = 0;
      int delay = 100;
      String disposal = "none";
      if (metadata != null && metadata.getNativeMetadataFormatName() != null) {
         Node root = metadata.getAsTree(metadata.getNativeMetadataFormatName());
         Node descriptor = findNode(root, "ImageDescriptor");
         if (descriptor != null) {
            left = intAttr(descriptor, "imageLeftPosition", 0);
            top = intAttr(descriptor, "imageTopPosition", 0);
         }

         Node control = findNode(root, "GraphicControlExtension");
         if (control != null) {
            delay = (int)Math.clamp((long)intAttr(control, "delayTime", 10) * 10L, 20L, 10000L);
            disposal = attr(control, "disposalMethod", "none");
         }
      }

      return new FrameMeta(left, top, delay, "restoreToBackgroundColor".equals(disposal), "restoreToPrevious".equals(disposal));
   }

   private static BufferedImage copy(BufferedImage source) {
      BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = copy.createGraphics();
      g.setComposite(AlphaComposite.Src);
      g.drawImage(source, 0, 0, null);
      g.dispose();
      return copy;
   }

   private static Node findNode(Node node, String name) {
      if (node == null) {
         return null;
      }

      if (name.equals(node.getNodeName())) {
         return node;
      }

      for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
         Node found = findNode(child, name);
         if (found != null) {
            return found;
         }
      }

      return null;
   }

   private static int intAttr(Node node, String name, int fallback) {
      try {
         return Integer.parseInt(attr(node, name, String.valueOf(fallback)));
      } catch (NumberFormatException e) {
         return fallback;
      }
   }

   private static String attr(Node node, String name, String fallback) {
      NamedNodeMap attributes = node.getAttributes();
      if (attributes == null) {
         return fallback;
      }

      Node attribute = attributes.getNamedItem(name);
      return attribute == null ? fallback : attribute.getNodeValue();
   }

   private static String rootMessage(Throwable throwable) {
      Throwable current = throwable;
      while (current.getCause() != null) {
         current = current.getCause();
      }

      String message = current.getMessage();
      return message != null && !message.isBlank() ? message : current.getClass().getSimpleName();
   }

   private record Decoded(int width, int height, List<Frame> frames, long totalDuration) {
   }

   private record Frame(int[] argb, int delayMillis) {
   }

   private record FrameMeta(int left, int top, int delayMillis, boolean restoreBackground, boolean restorePrevious) {
   }

   @FunctionalInterface
   private interface InputSupplier {
      InputStream open() throws IOException;
   }
}
