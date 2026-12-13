package wtf.moonlight.hook;

import com.cubk.EventManager;
import com.cubk.impl.Event;
import org.jspecify.annotations.Nullable;

/**
 * Entry point for every client hook placed in the game source (each call site is marked {@code // EdMoonlight}).
 * The game only talks to this class; the client installs its event bus and {@link HookHandler} at startup.
 * Before that (and in builds without the client) events are simply not delivered.
 */
public final class Hooks {
    private static @Nullable EventManager bus;
    private static HookHandler handler = new HookHandler() {
    };

    private Hooks() {
    }

    public static void install(EventManager eventBus, HookHandler hookHandler) {
        bus = eventBus;
        handler = hookHandler;
    }

  /** Delivers {@code event} to the client and returns it (so call sites can read results/cancel state). */
    public static <T extends Event> T call(T event) {
        EventManager b = bus;
        if (b != null) {
            b.call(event);
        }
        return event;
    }

  /**
  * Starts the client if it is part of this build (it is absent with -PnoClient): loads
  * {@code wtf.moonlight.Client} reflectively and calls its {@code bootstrap()}, which installs the bus and handler.
  */
    public static void bootClient() {
        try {
            Class<?> client = Class.forName("wtf.moonlight.Client");
            Object instance = client.getField("INSTANCE").get(null);
            client.getMethod("bootstrap").invoke(instance);
        } catch (ClassNotFoundException e) {
  // build without the client
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to start EdMoonlight", e);
        }
    }

    public static boolean active() {
        return bus != null;
    }

    public static HookHandler handler() {
        return handler;
    }
}
