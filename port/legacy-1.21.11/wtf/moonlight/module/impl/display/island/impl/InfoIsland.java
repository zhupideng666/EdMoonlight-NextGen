// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.display.island.impl;

import net.minecraft.client.Minecraft;

import wtf.moonlight.Client;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.module.impl.display.island.Island;
import wtf.moonlight.module.impl.display.island.IslandType;
import wtf.moonlight.util.misc.InstanceAccess;

public class InfoIsland extends Island {
   public InfoIsland() {
      super("Info", IslandType.INFO, 1000L, getMiddleX() - 100.0F, 20.0F, 200.0F, 20.0F);
   }

   @Override
   public boolean shouldRender() {
      return this.setting.elements.isEnabled("Island");
   }

   @Override
   public void render() {
      this.render(false);
   }

   @Override
   public void onShader(Shader2DEvent event) {
      this.render(true);
   }

   public void render(boolean shadow) {
      String text = Client.getCustomClientName() + " · " + InstanceAccess.mc.player.getName().getString() + " · " + InstanceAccess.mc.getFps() + "fps";
   }
}
