package wtf.moonlight.util.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

public class SoundUtil {
   public static void playSound(Identifier location, float volume) {
      String path = location.getPath();
      if (path.startsWith("moonlight/")) {
         path = path.substring("moonlight/".length());
      }
      if (path.startsWith("sound/")) {
         path = path.substring("sound/".length());
      }
      if (path.endsWith(".wav") || path.endsWith(".ogg")) {
         path = path.substring(0, path.lastIndexOf('.'));
      }
      Identifier event = Identifier.fromNamespaceAndPath("moonlight", path);
      Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(event), volume));
   }
}
