package wtf.moonlight.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** Marks render-only entities explicitly; a negative ID alone does not imply a visual effect. */
public final class ClientVisualEntities {
    private static int nextId = -1;

    private ClientVisualEntities() {
    }

    /** Called on the client thread, before the entity becomes visible to world queries. */
    public static <T extends Entity> T add(ClientLevel level, T entity) {
        entity.ed().clientVisual = true;
        while (level.getEntity(nextId) != null) {
            nextId--;
        }
        entity.setId(nextId--);
        level.addEntity(entity);
        return entity;
    }

    public static boolean isVisual(Entity entity) {
        return entity != null && entity.ed().clientVisual;
    }

    public static boolean isVisual(int entityId) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && isVisual(level.getEntity(entityId));
    }

    /** Remove only this instance, even if its ID was replaced or the client changed worlds. */
    public static void remove(Entity entity) {
        if (entity != null && entity.level() instanceof ClientLevel level
            && level.getEntity(entity.getId()) == entity) {
            level.removeEntity(entity.getId(), Entity.RemovalReason.DISCARDED);
        }
    }
}
