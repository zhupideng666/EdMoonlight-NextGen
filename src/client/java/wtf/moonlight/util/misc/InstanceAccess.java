package wtf.moonlight.util.misc;

import net.minecraft.client.Minecraft;
import wtf.moonlight.Client;

public interface InstanceAccess {
   Minecraft mc = Minecraft.getInstance();
   Client INSTANCE = Client.INSTANCE;
}
