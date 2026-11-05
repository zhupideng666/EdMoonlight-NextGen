package wtf.moonlight.events.render;

import com.cubk.impl.CancellableEvent;
import net.minecraft.world.entity.Entity;

public class RenderNameTagEvent extends CancellableEvent {
   final Entity entity;

   public RenderNameTagEvent(Entity entity) {
      this.entity = entity;
   }

   public Entity getEntity() {
      return this.entity;
   }
}
