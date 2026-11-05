package wtf.moonlight.module.impl.visual;



import net.minecraft.util.Mth;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.input.Keyboard;

@ModuleInfo(
   name = "Zoom",
   category = Categor.Visual
)
public class Zoom extends Module {
   public final BoolValue smooth = new BoolValue("Smooth", true, this);
   public final SliderValue zoomInDuration = new SliderValue("Zoom In Duration", 150.0F, 0.0F, 1000.0F, 10.0F, this, () -> this.smooth.get());
   public final SliderValue zoomOutDuration = new SliderValue("Zoom Out Duration", 150.0F, 0.0F, 1000.0F, 10.0F, this, () -> this.smooth.get());
   public final SliderValue animationEasing = new SliderValue("Animation Easing", 4.0F, 1.0F, 8.0F, 0.5F, this, () -> this.smooth.get());
   public final SliderValue zoomEasing = new SliderValue("Zoom Easing", 2.0F, 0.5F, 4.0F, 0.1F, this);
   public final SliderValue zoomFactor = new SliderValue("Zoom Factor", 4.0F, 2.0F, 10.0F, 0.5F, this);
   public final BoolValue scroll = new BoolValue("Scroll Zoom", true, this);
   public final SliderValue scrollStep = new SliderValue("Scroll Step", 0.5F, 0.1F, 2.0F, 0.1F, this, () -> this.scroll.get());
   public final BoolValue cinematic = new BoolValue("Cinematic Camera", true, this);
   public final SliderValue sensitivityFloor = new SliderValue("Sensitivity Floor", 0.4F, 0.1F, 1.0F, 0.05F, this, () -> !this.cinematic.get());

   public Zoom() {
      this.setEnabled(true);
   }

   // ------------------------------------------------------------------
   // 1.8 kept the zoom state in EntityRenderer (getFOVModifier, updateCameraAndRender) and OptiFine Config
   // (zoomMode, zoomSmoothCamera); Minecraft.runTick handled the scroll. In 1.21 the game hooks call these methods.

   /** 1.8 Config.zoomMode. */
   public static boolean zoomMode;
   private boolean zoomSmoothCamera;
   private double zoomScale = 1.0;
   private double zoomScaleFrom = 1.0;
   private double zoomScaleTo = 1.0;
   private long zoomAnimStart;
   private long zoomAnimDurationMs;
   private boolean zoomOutRefreshed;

   /**
    * 1.8 OptiFine zoom key (gameSettings.ofKeyBindZoom, default C).
    * EdMoonlight-TODO: 1.21 has no zoom key binding; fixed to C until a KeyMapping is registered in Options.
    */
   public boolean isZoomKeyDown() {
      return Keyboard.isKeyDown(Keyboard.KEY_C);
   }

   /** 1.8 EntityRenderer.getFOVModifier zoom part: {@code f} = fov setting * hand modifier, returns the zoomed fov. */
   public float getFOVModifier(float f) {
      boolean flag = false;
      if (mc.gui.screen() == null && this.isEnabled()) {
         flag = this.isZoomKeyDown();
      }

      boolean smoothZoom = this.isEnabled() && this.smooth.get();
      if (flag) {
         if (!zoomMode) {
            zoomMode = true;
            this.zoomSmoothCamera = mc.options.smoothCamera;
            if (this.cinematic.get()) {
               mc.options.smoothCamera = true;
            }
            // 1.8 renderGlobal.displayListEntitiesDirty = true: not needed in 1.21
         }

         this.zoomOutRefreshed = false;
      } else if (zoomMode) {
         if (smoothZoom && this.zoomScale < 1.0) {
            if (!this.zoomOutRefreshed) {
               this.zoomOutRefreshed = true;
            }
         } else {
            zoomMode = false;
            mc.options.smoothCamera = this.zoomSmoothCamera;
            // 1.8 reset mouseFilterX/YAxis: 1.21 MouseHandler resets its smooth turn filters when smoothCamera is off
         }
      }

      double scaleTarget = flag ? 1.0 / Math.sqrt(this.zoomFactor.getValue()) : 1.0;
      if (smoothZoom) {
         long now = System.currentTimeMillis();
         if (scaleTarget != this.zoomScaleTo) {
            this.zoomScaleFrom = this.zoomScale;
            this.zoomScaleTo = scaleTarget;
            this.zoomAnimStart = now;
            this.zoomAnimDurationMs = (long)(float)(scaleTarget < 1.0 ? this.zoomInDuration.getValue() : this.zoomOutDuration.getValue());
         }

         double t = this.zoomAnimDurationMs <= 0L ? 1.0 : Math.min(1.0, (double)(now - this.zoomAnimStart) / (double)this.zoomAnimDurationMs);
         double eased = 1.0 - Math.pow(1.0 - t, this.animationEasing.getValue());
         this.zoomScale = this.zoomScaleFrom + (this.zoomScaleTo - this.zoomScaleFrom) * eased;
      } else {
         this.zoomScaleTo = scaleTarget;
         this.zoomScaleFrom = scaleTarget;
         this.zoomScale = scaleTarget;
      }

      if (this.zoomScale != 1.0) {
         f = (float)(f * Math.pow(this.zoomScale, this.zoomEasing.getValue()));
      }

      return f;
   }

   /** 1.8 EntityRenderer.updateCameraAndRender: mouse delta multiplier while zoomed. */
   public float getSensitivityMultiplier() {
      if (this.zoomScale < 1.0 && this.isEnabled() && !this.cinematic.get()) {
         float floor = this.sensitivityFloor.getValue();
         return floor + (1.0F - floor) * (float)this.zoomScale;
      }

      return 1.0F;
   }

   public double getZoomScale() {
      return this.zoomScale;
   }

   /** 1.8 Minecraft.runTick mouse wheel: true = the scroll changed the zoom factor (vanilla hotbar scroll skipped). */
   public boolean handleScroll(int wheel) {
      if (wheel != 0 && this.isEnabled() && this.scroll.get() && zoomMode) {
         this.zoomFactor.setValue(Mth.clamp(this.zoomFactor.getValue() + (wheel > 0 ? 1.0F : -1.0F) * this.scrollStep.getValue(), this.zoomFactor.getMin(), this.zoomFactor.getMax()));
         return true;
      }

      return false;
   }
}
