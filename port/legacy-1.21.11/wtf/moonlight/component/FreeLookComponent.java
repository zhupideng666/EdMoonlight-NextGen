package wtf.moonlight.component;

import wtf.moonlight.util.misc.InstanceAccess;

public class FreeLookComponent implements InstanceAccess {
   public static float cameraYaw;
   public static float cameraPitch;
   public static boolean freelooking;
   public static boolean swingOnActivation;

   public static void overrideMouse(float f3, float f4) {
      cameraYaw += f3 * 0.15F;
      cameraPitch -= f4 * 0.15F;
      cameraPitch = Math.max(-90.0F, Math.min(90.0F, cameraPitch));
   }

   public static float getYaw() {
      return freelooking ? cameraYaw : mc.player.getYRot();
   }

   public static float getPitch() {
      return freelooking ? cameraPitch : mc.player.getXRot();
   }

   public float getPrevYaw() {
      return freelooking ? cameraYaw : mc.player.yRotO;
   }

   public float getPrevPitch() {
      return freelooking ? cameraPitch : mc.player.xRotO;
   }

   public static void enable(boolean keepCamera) {
      setFreelooking(true);
      if (!keepCamera) {
         cameraYaw = mc.player.getYRot();
         cameraPitch = mc.player.getXRot();
      }
   }

   public static void disable() {
      setFreelooking(false);
      cameraYaw = mc.player.getYRot();
      cameraPitch = mc.player.getXRot();
   }

   public static void setFreelooking(boolean freelooking) {
      FreeLookComponent.freelooking = freelooking;
   }
}
