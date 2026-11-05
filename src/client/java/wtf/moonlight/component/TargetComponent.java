package wtf.moonlight.component;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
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
      return getTargets().stream().filter(entity -> mc.player.distanceTo(entity) <= range).collect(Collectors.toList());
   }

   public static List<LivingEntity> getTargets() {
      KillAura killAura = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
      return StreamSupport.stream(mc.level.entitiesForRendering().spliterator(), false)
         .filter(entity -> entity instanceof LivingEntity && entity != mc.getCameraEntity() && killAura.isValid(entity))
         .map(entity -> (LivingEntity)entity)
         .collect(Collectors.toList());
   }
}
