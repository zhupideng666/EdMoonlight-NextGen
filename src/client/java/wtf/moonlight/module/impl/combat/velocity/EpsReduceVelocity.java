package wtf.moonlight.module.impl.combat.velocity;

import com.cubk.EventPriority;
import com.cubk.EventTarget;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.RotationUtil;

/**
 * eps-plus（Epsilon）Velocity Reduce：击退包压住到落地（或距上次回弹 &lt;100ms / 超过 Max Delay）再放，
 * 放出后起跳，按服务端视角补 Attack Counts 刀，并朝攻击者方向疾跑 Sprint Ticks tick（击退速度方向的反向）。
 * 压包期间准星（服务端视角）对着玩家时强制前进。
 * <p>
 * 与 eps 的差别：eps 只压 S12/实体移动/传送/Ping/LookAt/S08 这几类，其余包先到；这里照 Grim Reduce 的教训
 * 压击退之后的所有包（KeepAlive / Respawn / Disconnect 除外），整体按原顺序释放，
 * 否则药水/属性等包先于它们的 transaction 到达，Grim 会判 BadPacketsN / Simulation。
 */
public class EpsReduceVelocity extends Mode<Velocity> {
   private final SliderValue attackCounts = this.number("Attack Counts", 1, 1, 5, 1);
   private final SliderValue sprintTicks = this.number("Sprint Ticks", 3, 1, 5, 1);
   private final SliderValue maxDelay = this.number("Max Delay", 1000, 0, 1000, 50);
   private final BoolValue swingHand = this.bool("Swing Hand", false);

   private final Object lock = new Object();
   private final Queue<Packet<?>> packets = new ArrayDeque<>();
   private volatile long lag;
   private volatile long startDelay;
   private volatile boolean delay;
   private volatile float yaw;
   private int attackQueue;
   private int sprintQueue;
   private boolean jump;
   private boolean flushing;

   public EpsReduceVelocity(String name, Velocity parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.flush();
      this.reset();
   }

   private void reset() {
      synchronized (this.lock) {
         this.delay = false;
         this.packets.clear();
         this.lag = 0L;
         this.startDelay = 0L;
         this.attackQueue = 0;
         this.sprintQueue = 0;
         this.jump = false;
         this.yaw = 0.0F;
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.reset();
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING || mc.player == null || this.flushing) {
         return;
      }

      Packet<?> packet = event.getPacket();
      synchronized (this.lock) {
         if (packet instanceof ClientboundDisconnectPacket) {
            this.delay = false;
            this.packets.clear();
            return;
         }

         if (packet instanceof ClientboundPlayerPositionPacket || packet instanceof ClientboundExplodePacket) {
            this.lag = System.currentTimeMillis();
         }

         if (this.delay) {
            if (!(packet instanceof ClientboundKeepAlivePacket) && !(packet instanceof ClientboundRespawnPacket)) {
               event.setCancelled(true);
               this.packets.add(packet);
            }
            return;
         }

         if (packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == mc.player.getId()) {
            Vec3 movement = motion.movement();
            if (System.currentTimeMillis() - this.lag >= 100L && movement.y > 0.0 && (movement.x != 0.0 || movement.z != 0.0)) {
               this.delay = true;
               event.setCancelled(true);
               this.packets.add(packet);
               this.startDelay = System.currentTimeMillis();
            }

            // 击退方向 + 180°：面向攻击者
            this.yaw = Mth.wrapDegrees((float)(Math.toDegrees(Math.atan2(movement.z, movement.x)) + 90.0));
         }
      }
   }

   /** eps ClientTickEvent.Pre。 */
   @EventTarget
   public void onTick(TickEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      long now = System.currentTimeMillis();
      if (this.delay && (mc.player.onGround() || now - this.lag < 100L || now - this.startDelay >= this.maxDelay.getValue().longValue()) && this.flush()) {
         if (now - this.lag >= 100L) {
            this.attackQueue = this.attackCounts.getValue().intValue();
            this.sprintQueue = this.sprintTicks.getValue().intValue();
         }
      }

      if (this.sprintQueue >= 1 && this.noAuraTarget() && !this.getModule(Scaffold.class).isEnabled()) {
         float pitch = RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2 ? RotationUtil.serverRotation[1] : mc.player.getXRot();
         RotationUtil.setRotation(new float[]{this.yaw, pitch}, MovementCorrection.SILENT);
      }
   }

   @EventTarget
   @EventPriority(12)
   public void onPlayerTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null || this.attackQueue < 1) {
         return;
      }

      Player target = this.serverRotationTarget();
      if (target != null && target.isAlive()) {
         this.attack(target);
      }

      this.attackQueue--;
   }

   @EventTarget
   @EventPriority(12)
   public void onMoveInput(MoveInputEvent event) {
      if (mc.player == null) {
         return;
      }

      boolean notLagged = System.currentTimeMillis() - this.lag >= 100L;
      if (this.delay && mc.player.fallDistance == 0.0 && notLagged && this.serverRotationTarget() != null) {
         event.setForward(1.0F);
         event.setStrafe(0.0F);
      }

      if (this.jump && mc.player.onGround()) {
         if (notLagged) {
            event.setJumping(true);
            event.setForward(1.0F);
            event.setStrafe(0.0F);
         }

         this.jump = false;
      }

      if (this.sprintQueue-- >= 1 && this.noAuraTarget() && !this.getModule(Scaffold.class).isEnabled() && notLagged) {
         event.setForward(1.0F);
         event.setStrafe(0.0F);
      }
   }

   private boolean noAuraTarget() {
      KillAura aura = this.getModule(KillAura.class);
      return !aura.isEnabled() || aura.target == null;
   }

   private boolean flush() {
      List<Packet<?>> pending;
      synchronized (this.lock) {
         if (!this.delay) {
            return false;
         }

         this.delay = false;
         pending = new ArrayList<>(this.packets);
         this.packets.clear();
      }

      this.flushing = true;
      try {
         BlinkComponent.dispatch();
         for (Packet<?> packet : pending) {
            PacketUtils.receive(packet);
         }
      } finally {
         this.flushing = false;
      }

      this.jump = true;
      return true;
   }

   /** eps RotationManager.getHitResult()：按服务端视角射线，3 格内第一个命中的玩家（被方块挡住不算）。 */
   private Player serverRotationTarget() {
      if (mc.player == null || mc.level == null) {
         return null;
      }

      float[] rot = RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation
         : new float[]{mc.player.getYRot(), mc.player.getXRot()};
      double reach = 3.0;
      Vec3 eye = mc.player.getEyePosition(1.0F);
      Vec3 end = eye.add(mc.player.getLookCustom(rot[0], rot[1]).scale(reach));
      HitResult block = RotationUtil.rayTrace(rot, reach, 1.0F);
      double limit = block instanceof BlockHitResult && block.getType() != HitResult.Type.MISS ? eye.distanceToSqr(block.getLocation()) : reach * reach;
      AntiBot antiBot = this.getModule(AntiBot.class);
      Player best = null;
      double bestDist = limit;

      for (Player player : mc.level.players()) {
         if (player == mc.player || !player.isAlive() || antiBot.isBot(player)) {
            continue;
         }

         AABB box = player.getBoundingBox().inflate(player.getPickRadius());
         Optional<Vec3> hit = box.contains(eye) ? Optional.of(eye) : box.clip(eye, end);
         if (hit.isPresent()) {
            double d = eye.distanceToSqr(hit.get());
            if (d <= bestDist) {
               bestDist = d;
               best = player;
            }
         }
      }

      return best;
   }

   private void attack(Player target) {
      KillAura aura = this.getModule(KillAura.class);
      if (aura.isEnabled() && !aura.canAttackTarget(target)) {
         return;
      }

      try (var ignored = wtf.moonlight.util.player.AuraAttackGuard.begin(target, aura)) {
         if (ProtocolUtil.isOlderThanOrEqual1_8()) {
            mc.gameMode.ensureHasSentCarriedItem();
            var attack = PacketUtils.attackPacket(target);
            if (!wtf.moonlight.util.player.AuraAttackGuard.allowReplay(attack)) {
               return;
            }

            PacketUtils.sendPacket(attack);
            if (!mc.gameMode.isSpectator()) {
               mc.player.attack(target);
               mc.player.resetAttackStrengthTicker();
            }
         } else {
            mc.gameMode.attack(mc.player, target);
         }

         if (this.swingHand.get()) {
            mc.player.swing(InteractionHand.MAIN_HAND);
         } else {
            PacketUtils.sendPacket(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
         }
      }
   }
}
