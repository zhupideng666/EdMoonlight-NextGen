package wtf.moonlight.gui.main.video;

import java.nio.ByteBuffer;
import wtf.moonlight.util.render.legacy.LegacyTextures;

/** Video frame texture. Frames arrive on the decoder thread (setBuffer) and are uploaded on the render thread (bindTexture). */
public class TextureBinder {
   private int imageWidth;
   private int imageHeight;
   private int textureID;
   private volatile ByteBuffer imageBuffer;
   // javacv reuses one buffer for every frame, so new frames are detected by a counter
   private volatile int version;
   private int uploadedVersion;

   public void setBuffer(ByteBuffer buffer, int width, int height) {
      this.imageWidth = width;
      this.imageHeight = height;
      this.imageBuffer = buffer;
      this.version++;
   }

   /** 1.8 re-created the GL texture every frame; this binds one emulated texture and re-uploads only new frames (RGB24). */
   public void bindTexture() {
      if (this.textureID == 0) {
         this.textureID = LegacyTextures.gen();
      }

      LegacyTextures.bind(this.textureID);
      ByteBuffer buffer = this.imageBuffer;
      int current = this.version;
      if (buffer != null && current != this.uploadedVersion) {
         LegacyTextures.uploadRgb(this.imageWidth, this.imageHeight, buffer);
         this.uploadedVersion = current;
      }
   }
}
