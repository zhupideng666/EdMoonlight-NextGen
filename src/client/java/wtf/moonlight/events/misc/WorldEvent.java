package wtf.moonlight.events.misc;

import com.cubk.impl.Event;
import net.minecraft.world.level.Level;

public record WorldEvent(Level oldWorld, Level newWorld) implements Event {
}
