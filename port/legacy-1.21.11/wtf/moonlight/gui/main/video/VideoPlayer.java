// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.video;



import wtf.moonlight.util.render.legacy.GlStateManager;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.Frame;
import org.bytedeco.javacv.FrameGrabber;
import wtf.moonlight.util.render.legacy.GL11;

public class VideoPlayer {
   private static FFmpegFrameGrabber frameGrabber;
   private static TextureBinder textureBinder;
   private static int frameLength;
   private static int count;
   private static ScheduledExecutorService scheduler;
   private static ScheduledFuture<?> scheduledFuture;
   public static final AtomicBoolean paused = new AtomicBoolean(false);
   private static final AtomicBoolean stopped = new AtomicBoolean(false);
   private static final Logger logger = Logger.getLogger("VideoPlayer");

   public static void init(File videoFile) throws FFmpegFrameGrabber.Exception {
      frameGrabber = FFmpegFrameGrabber.createDefault(videoFile);
      frameGrabber.setPixelFormat(2);
      avutil.av_log_set_level(-8);
      textureBinder = new TextureBinder();
      count = 0;
      stopped.set(false);
      frameGrabber.start();
      frameLength = frameGrabber.getLengthInFrames();
      double frameRate = frameGrabber.getFrameRate();
      scheduler = Executors.newSingleThreadScheduledExecutor();
      scheduledFuture = scheduler.scheduleAtFixedRate(VideoPlayer::doGetBuffer, 0L, (long)(1000.0 / frameRate), TimeUnit.MILLISECONDS);
   }

   private static void doGetBuffer() {
      if (!paused.get() && !stopped.get()) {
         try {
            if (count < frameLength - 1) {
               Frame frame = frameGrabber.grabImage();
               if (frame != null && frame.image != null) {
                  textureBinder.setBuffer((ByteBuffer)frame.image[0], frame.imageWidth, frame.imageHeight);
                  count++;
               }
            } else {
               count = 0;
               frameGrabber.setFrameNumber(0);
            }
         } catch (FFmpegFrameGrabber.Exception var1) {
            logger.log(Level.WARNING, var1.getMessage());
         }
      }
   }

   public static void render(int left, int top, int right, int bottom) throws FrameGrabber.Exception {
      if (!stopped.get() && !paused.get()) {
         textureBinder.bindTexture();
         GlStateManager.pushMatrix();
         GL11.glDisable(2929);
         GL11.glEnable(3042);
         GL11.glBlendFunc(770, 771);
         GL11.glDepthMask(false);
         GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
         GL11.glBegin(7);
         GL11.glTexCoord2f(0.0F, 1.0F);
         GL11.glVertex3f(left, bottom, 0.0F);
         GL11.glTexCoord2f(1.0F, 1.0F);
         GL11.glVertex3f(right, bottom, 0.0F);
         GL11.glTexCoord2f(1.0F, 0.0F);
         GL11.glVertex3f(right, top, 0.0F);
         GL11.glTexCoord2f(0.0F, 0.0F);
         GL11.glVertex3f(left, top, 0.0F);
         GL11.glEnd();
         GL11.glEnable(2929);
         GL11.glDepthMask(true);
         GlStateManager.popMatrix();
         GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      }
   }

   public static void stop() throws FFmpegFrameGrabber.Exception {
      if (!stopped.get()) {
         stopped.set(true);
         paused.set(false);
         if (scheduledFuture != null && !scheduledFuture.isCancelled()) {
            scheduledFuture.cancel(true);
         }

         if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdownNow();
         }

         textureBinder = null;
         count = 0;
         if (frameGrabber != null) {
            frameGrabber.stop();
            frameGrabber.release();
            frameGrabber = null;
         }
      }
   }
}
