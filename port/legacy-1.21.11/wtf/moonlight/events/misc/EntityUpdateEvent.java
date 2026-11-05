package wtf.moonlight.events.misc;

import com.cubk.impl.Event;
import net.minecraft.world.entity.LivingEntity;

public class EntityUpdateEvent implements Event {
   public final LivingEntity entity;

   public EntityUpdateEvent(LivingEntity entity) {
      this.entity = entity;
   }

   public LivingEntity getEntity() {
      return this.entity;
   }
}
