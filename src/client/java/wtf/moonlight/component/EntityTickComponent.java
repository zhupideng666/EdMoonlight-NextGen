package wtf.moonlight.component;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * 移植自 OpenRise {@code com.alan.clients.component.impl.event.EntityTickComponent}。
 * <p>
 * 只维护战斗模块实际使用的本地攻击计时器，避免每 tick 为世界中的每个实体分配状态。
 */
public final class EntityTickComponent implements InstanceAccess {
   public static int ticksSinceAttack;

   @EventTarget
   @EventPriority(-100)
   public void onPlayerTick(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE) {
         ticksSinceAttack++;
      }
   }

   @EventTarget
   @EventPriority(100)
   public void onAttack(AttackEvent event) {
      ticksSinceAttack = 0;
   }
}
