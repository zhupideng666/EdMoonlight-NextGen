package wtf.moonlight.module.impl.visual;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.world.entity.Entity;

/**
 * 26.2 renders from extracted render states, the 1.8 renderers had the entity itself. Visual modules that need the
 * live entity (Chams team colour, ItemPhysic spin) read it back here.
 * NextGen added {@code EntityRenderState.edEntity} in the game source; on Fabric the entity is attached as render-state
 * data ({@link #ENTITY}) by the {@code EntityRenderer.extractRenderState} hook (worker render).
 */
public final class RenderStates {
   /** Set by the EntityRenderer.extractRenderState hook: the entity the state was extracted from. */
   public static final RenderStateDataKey<Entity> ENTITY = RenderStateDataKey.create(() -> "edmoonlight:entity");

   private RenderStates() {
   }

   /** The entity {@code state} was extracted from, or null. */
   public static Entity entity(EntityRenderState state) {
      Entity entity = state.getData(ENTITY);
      if (entity == null && state instanceof AvatarRenderState avatar && Minecraft.getInstance().level != null) {
         // players carry their id in the vanilla state
         entity = Minecraft.getInstance().level.getEntity(avatar.id);
      }

      return entity;
   }

   /** Display transform of the first model layer (NextGen ItemStackRenderState.edTransform()). */
   public static ItemTransform firstTransform(ItemStackRenderState state) {
      return state.activeLayerCount > 0 ? state.layers[0].itemTransform : ItemTransform.NO_TRANSFORM;
   }
}
