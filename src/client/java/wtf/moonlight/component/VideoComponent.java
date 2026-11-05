package wtf.moonlight.component;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import org.apache.commons.io.IOUtils;
import wtf.moonlight.Client;
import wtf.moonlight.gui.main.video.VideoPlayer;

public final class VideoComponent {
   private static final String DEFAULT_VIDEO = "background.mp4";
   private static File currentVideoFile;

   public static void ensureVideoExists() {
      currentVideoFile = new File(Minecraft.getInstance().gameDirectory, "background.mp4");
      if (!currentVideoFile.exists()) {
         unpackFile(currentVideoFile);
      }
   }

   public static void startVideoPlayback() {
      try {
         if (currentVideoFile != null && currentVideoFile.exists()) {
            VideoPlayer.init(currentVideoFile);
         }
      } catch (Exception var1) {
         Client.LOGGER.error("Failed to start video playback", var1);
      }
   }

   private static void unpackFile(File file) {
      try {
         try (FileOutputStream fos = new FileOutputStream(file)) {
            IOUtils.copy(Objects.requireNonNull(VideoComponent.class.getClassLoader().getResourceAsStream("assets/moonlight/background.mp4")), fos);
         }
      } catch (java.io.IOException var6) {
         throw new java.io.UncheckedIOException(var6);
      }
   }
}
