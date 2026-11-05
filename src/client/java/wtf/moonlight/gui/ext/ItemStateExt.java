package wtf.moonlight.gui.ext;

import net.minecraft.client.renderer.block.model.ItemTransform;

/** ItemStackRenderState: display transform of the first layer (NextGen's ItemStackRenderState.edTransform()). */
public interface ItemStateExt {
   ItemTransform ed$transform();

   static ItemTransform transform(net.minecraft.client.renderer.item.ItemStackRenderState state) {
      return ((ItemStateExt)state).ed$transform();
   }
}
