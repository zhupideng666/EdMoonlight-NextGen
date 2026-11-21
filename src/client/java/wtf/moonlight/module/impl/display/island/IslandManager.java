// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.display.island;



import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
// EdMoonlight-PORT: 1.8 import org.lwjglx.opengl.Display
import wtf.moonlight.Client;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.module.impl.display.island.impl.InfoIsland;
import wtf.moonlight.util.misc.InstanceAccess;

public class IslandManager {
   private final List<Island> islandList = new ArrayList<>();

   public IslandManager() {
      Client.INSTANCE.getEventManager().register(this);
      this.register(new InfoIsland());
   }

   private void register(Island island) {
      this.islandList.add(island);
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (InstanceAccess.mc.player == null || InstanceAccess.mc.level == null) {
         return;
      }

      if (!InstanceAccess.mc.debugEntries.isOverlayVisible()) {
         if (!net.minecraft.client.Minecraft.getInstance().getWindow().isIconified()) {
            for (Island island : this.islandList) {
               if (island.shouldRender()) {
                  island.render();
               }
            }
         }
      }
   }

   @EventTarget
   public void onShader(Shader2DEvent event) {
      if (InstanceAccess.mc.player == null || InstanceAccess.mc.level == null) {
         return;
      }

      if (!InstanceAccess.mc.debugEntries.isOverlayVisible()) {
         if (!net.minecraft.client.Minecraft.getInstance().getWindow().isIconified()) {
            for (Island island : this.islandList) {
               if (island.shouldRender()) {
                  island.onShader(event);
               }
            }
         }
      }
   }
}
