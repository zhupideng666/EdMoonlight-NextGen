package wtf.moonlight.util.render.entity;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Client data attached to 26.2 entity render states (NextGen added an {@code edEntity} field to EntityRenderState;
 * here it is a Fabric render-state data key, set by {@code mixin.render.EntityRendererMixin}).
 */
public final class RenderStates {
    /** Same key as {@link wtf.moonlight.module.impl.visual.RenderStates#ENTITY} (one key, set by the hook). */
    public static final RenderStateDataKey<Entity> ENTITY = wtf.moonlight.module.impl.visual.RenderStates.ENTITY;

    private RenderStates() {
    }

    /** The entity this state was extracted from this frame (null for states not extracted from an entity). */
    public static @Nullable Entity entity(EntityRenderState state) {
        return state.getData(ENTITY);
    }
}
