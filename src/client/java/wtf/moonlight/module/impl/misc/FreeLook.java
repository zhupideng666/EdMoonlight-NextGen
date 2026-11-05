package wtf.moonlight.module.impl.misc;



import com.cubk.EventTarget;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.component.FreeLookComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;

@ModuleInfo(
   name = "FreeLook",
   category = Categor.Misc
)
public class FreeLook extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Mouse", "Keyboard"}, "Mouse", this);
   private boolean loackActivate;
   private int prevThirdPersonView;

   @Override
   public void onDisable() {
      this.loackActivate = false;
      FreeLookComponent.setFreelooking(false);
      if (mc.options != null) {
         mc.options.setCameraType(net.minecraft.client.CameraType.values()[this.prevThirdPersonView]);
      }
      super.onDisable();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (mc == null || mc.player == null) {
         this.stop();
      } else if (mc.player.tickCount < 10) {
         this.stop();
      } else {
         try {
            boolean activate = false;
            if (this.mode.is("Mouse")) {
               activate = Mouse.isButtonDown(2);
            } else {
               int key = this.getKeyBind();
               if (key >= 0 && key < 32767) {
                  activate = Keyboard.isKeyDown(key);
               }
            }

            if (activate) {
               if (!this.loackActivate) {
                  this.loackActivate = true;
                  this.prevThirdPersonView = mc.options.getCameraType().ordinal();
                  FreeLookComponent.enable(wtf.moonlight.component.CameraAnimationComponent.INSTANCE.isFreeLookTransitioning());
                  if (this.prevThirdPersonView == 2) {
                     FreeLookComponent.cameraYaw = mc.player.yRot + 180.0F;
                     FreeLookComponent.cameraPitch = -mc.player.xRot;
                     FreeLookComponent.swingOnActivation = true;
                  }
                  mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
               }
            } else if (this.loackActivate) {
               this.stop();
            }
         } catch (Exception var4) {
            var4.printStackTrace();
            this.stop();
         }
      }
   }

   private void stop() {
      if (this.mode.is("Keyboard")) {
         this.toggle();
      }

      FreeLookComponent.setFreelooking(false);
      this.loackActivate = false;
      if (mc.options != null) {
         mc.options.setCameraType(net.minecraft.client.CameraType.values()[this.prevThirdPersonView]);
      }
   }
}
