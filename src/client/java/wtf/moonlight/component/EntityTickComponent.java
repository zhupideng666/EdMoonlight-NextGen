package wtf.moonlight.component;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * 移植自 OpenRise {@code com.alan.clients.component.impl.event.EntityTickComponent}。
 * <p>
 * 1.21 的实体没有 Moonlight 的自定义计数字段，这里用弱引用表按实体记录并在每 tick 递增；
 * 未被其他模块取消的 S12 / S08 仍在网络事件最后阶段清零。
 */
public final class EntityTickComponent implements InstanceAccess {
   public static int ticksSinceAttack;
   private static final Map<Entity, int[]> ENTITY_TICKS = new WeakHashMap<>();

   @EventTarget
   @EventPriority(-100)
   public void onPlayerTick(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE) {
         ticksSinceAttack++;
         if (mc.level != null) {
            synchronized (ENTITY_TICKS) {
               for (Entity entity : mc.level.entitiesForRendering()) {
                  int[] ticks = ENTITY_TICKS.computeIfAbsent(entity, ignored -> new int[3]);
                  ticks[0]++;
                  ticks[1]++;
                  ticks[2]++;
               }

               ENTITY_TICKS.keySet().removeIf(Entity::isRemoved);
            }
         }
      }
   }

   @EventTarget
   @EventPriority(100)
   public void onAttack(AttackEvent event) {
      ticksSinceAttack = 0;
   }

   @EventTarget
   @EventPriority(100)
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING && mc.level != null && mc.player != null && !event.isCancelled()) {
         Packet<?> packet = event.getPacket();
         if (packet instanceof ClientboundSetEntityMotionPacket wrapper) {
            Entity entity = mc.level.getEntity(wrapper.getId());
            if (entity == null) {
               return;
            }

            int[] ticks;
            synchronized (ENTITY_TICKS) {
               ticks = ENTITY_TICKS.computeIfAbsent(entity, ignored -> new int[3]);
            }

            ticks[0] = 0;
            if (wrapper.getMovement().y > 0.1 && Math.hypot(wrapper.getMovement().z, wrapper.getMovement().x) > 0.2) {
               ticks[1] = 0;
            }
         } else if (packet instanceof ClientboundPlayerPositionPacket) {
            synchronized (ENTITY_TICKS) {
               ENTITY_TICKS.computeIfAbsent(mc.player, ignored -> new int[3])[2] = 0;
            }
         }
      }
   }
}
