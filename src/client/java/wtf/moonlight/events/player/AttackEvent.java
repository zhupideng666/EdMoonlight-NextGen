package wtf.moonlight.events.player;

import com.cubk.impl.CancellableEvent;
import net.minecraft.world.entity.Entity;

public final class AttackEvent extends CancellableEvent {
   private final Entity targetEntity;

   public Entity getTargetEntity() {
      return this.targetEntity;
   }

   public AttackEvent(Entity targetEntity) {
      this.targetEntity = targetEntity;
   }
}
