package wtf.moonlight.component;

import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.LivingEntity;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * 移植自 OpenRise {@code com.alan.clients.component.impl.player.TargetComponent}。
 * 目标过滤沿用 Moonlight KillAura 的 {@link KillAura#isValid}（队伍 / 好友 / AntiBot / 实体类型）。
 */
public final class TargetComponent implements InstanceAccess {
   public static LivingEntity getTarget(double range) {
      return getTargets(range).stream().findFirst().orElse(null);
   }

   public static List<LivingEntity> getTargets(double range) {
      if (mc.level == null || mc.player == null) {
         return List.of();
      }

      AABB searchBox = mc.player.getBoundingBox().inflate(range);
      return mc.level.getEntities(mc.player, searchBox,
            entity -> entity instanceof LivingEntity living
                  && entity != mc.getCameraEntity()
                  && killAura().isValid(entity)
                  && mc.player.distanceTo(entity) <= range)
         .stream()
         .map(entity -> (LivingEntity)entity)
         .collect(Collectors.toList());
   }

   public static List<LivingEntity> getTargets() {
      if (mc.level == null || mc.player == null) {
         return List.of();
      }

      // Velocity only needs a nearby combat candidate. Query the level's spatial index instead of
      // walking every entity in the render list (which also contains distant item/projectile entities).
      AABB searchBox = mc.player.getBoundingBox().inflate(64.0);
      return mc.level.getEntities(mc.player, searchBox,
            entity -> entity instanceof LivingEntity
                  && entity != mc.getCameraEntity()
                  && killAura().isValid(entity))
         .stream()
         .map(entity -> (LivingEntity)entity)
         .collect(Collectors.toList());
   }

   private static KillAura killAura() {
      return Client.INSTANCE.getModuleManager().getModule(KillAura.class);
   }
}
