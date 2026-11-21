package wtf.moonlight.events.misc;

import com.cubk.impl.Event;

/** Delivered on the client thread before a respawn replaces the player, including same-dimension respawns. */
public record RespawnEvent() implements Event {
}
