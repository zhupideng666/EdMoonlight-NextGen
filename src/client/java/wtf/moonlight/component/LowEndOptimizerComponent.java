package wtf.moonlight.component;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.misc.Platform;

public final class LowEndOptimizerComponent {
   private static final String[] HEAVY_MODULES = {
      "PostProcessing",
      "Particles",
      "FireFlies",
      "DashTrail",
      "Breadcrumbs",
      "NeonAura",
      "NeonTrail",
      "NeonGrid",
      "NeonPuddles",
      "Dreamcore",
      "DreamMist",
      "JumpCircles",
      "DamageParticles",
      "HitParticles",
      "Atmosphere"
   };
   private boolean done;

   @EventTarget
   private void onUpdate(UpdateEvent event) {
      if (this.done) {
         return;
      }

      this.done = true;
      boolean translatedGL = Platform.isOpenGLContext() && Platform.isTranslatedGL();
      if (!Platform.isLowEnd() && !translatedGL) {
         return;
      }

      List<String> disabled = new ArrayList<>();
      for (String name : HEAVY_MODULES) {
         Module module = Client.INSTANCE.getModuleManager().getModule(name);
         if (module != null && module.isEnabled()) {
            module.setEnabled(false);
            disabled.add(name);
         }
      }

      if (!disabled.isEmpty()) {
         DebugUtil.sendMessage(
            "Low-end device detected! Automatically disabled performance-heavy visuals: "
               + String.join(", ", disabled)
               + ". You can re-enable them anytime in the ClickGUI."
         );
      }
   }
}
