package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.render.RenderUtil;

/**
 * EdLumen 3.3 BackTrack 对齐（Module_BackTrack，CFR 反编译还原）。
 * 打过的玩家在 Valid Time 内、客户端距离 ≤ Max Range、真实位置比客户端位置更远且 ≤ Max Real Range 时，
 * 把入站包扣 Delay 毫秒再按原顺序放出；自己吃击退、被拉回、扣血到 0、目标死亡/消失时立即全放。
 */
@ModuleInfo(
   name = "BackTrack",
   category = Categor.Combat
)
public class BackTrack extends Module {
   private final BoolValue flushOnDamage = new BoolValue("Flush On Damage", false, this);
   private final SliderValue delay = new SliderValue("Delay", 200.0F, 50.0F, 1000.0F, 1.0F, this);
   private final SliderValue maxRange = new SliderValue("Max Range", 3.2F, 2.0F, 6.0F, 0.1F, this);
   private final SliderValue maxRealRange = new SliderValue("Max Real Range", 5.0F, 3.0F, 12.0F, 0.1F, this);
   private final SliderValue validTime = new SliderValue("Valid Time", 1000.0F, 50.0F, 3000.0F, 50.0F, this);
   private final BoolValue esp = new BoolValue("ESP", true, this);
   private final ColorValue espColor = new ColorValue("ESP Color", new Color(51, 127, 255, 76), this, this.esp::get);

  /** 最近一次打到的玩家（BriskBridge / ArmorBreakerTrace 读）。 */
   public volatile Player target;
  /** 目标的服务端真实位置；没在扣包时就是目标当前位置（ArmorBreakerTrace 读）。 */
   public volatile Vec3 realPosition = Vec3.ZERO;
   private volatile long lastAttack;
   private final Map<Entity, Vec3> realPositions = new ConcurrentHashMap<>();
   private final ConcurrentLinkedQueue<Held> packets = new ConcurrentLinkedQueue<>();

   private record Held(Packet<?> packet, PacketListener listener, long millis) {
   }

  /** 本 tick 是否在扣包（ArmorBreakerTrace 记录用）。 */
   public boolean isOn() {
      return !this.packets.isEmpty();
   }

   @Override
   public void onEnable() {
      this.clear();
   }

   @Override
   public void onDisable() {
      this.flush();
   }

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (event.getTargetEntity() instanceof Player player && this.isValidTarget(player)) {
         this.target = player;
         this.lastAttack = System.currentTimeMillis();
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
  // 原版只在下一个入站包到达时检查到期；这里每 tick 也放一次，服务器安静时不会多扣
      this.release(false);
      Player t = this.target;
      if (t != null && !this.realPositions.containsKey(t)) {
         this.realPosition = t.position();
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.clear();
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.INCOMING || event.isCancelled()) {
         return;
      }

      if (mc.player == null || mc.getConnection() == null || mc.player.tickCount < 20) {
         this.clear();
         return;
      }

      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == mc.player.getId()) {
         this.flush();
         return;
      }

      if (!this.shouldBacktrack()) {
         this.flush();
         return;
      }

      synchronized (this.packets) {
         this.release(false);
         if (packet instanceof ClientboundSetTimePacket
            || packet instanceof ClientboundLevelEventPacket
            || packet instanceof ClientboundCustomPayloadPacket
            || packet instanceof ClientboundLevelChunkWithLightPacket
            || packet instanceof ClientboundLightUpdatePacket
            || packet instanceof ClientboundSystemChatPacket
            || packet instanceof ClientboundSoundPacket sound && sound.getSound().value() == SoundEvents.PLAYER_HURT) {
            return;
         }

         Player t = this.target;
         if (packet instanceof ClientboundDisconnectPacket
            || packet instanceof ClientboundPlayerPositionPacket
            || isConnectionStatePacket(packet)
            || packet instanceof ClientboundSetHealthPacket health && health.getHealth() <= 0.0F
            || packet instanceof ClientboundDamageEventPacket damage && damage.entityId() == mc.player.getId() && this.flushOnDamage.get()) {
            this.flush();
            return;
         }

         if (t == null
            || packet instanceof ClientboundEntityEventPacket status && status.getEntity(mc.level) == t && status.getEventId() == 3
            || packet instanceof ClientboundRemoveEntitiesPacket remove && remove.getEntityIds().contains(t.getId())) {
            this.flush();
            return;
         }

         if (packet instanceof ClientboundMoveEntityPacket move && move.getEntity(mc.level) == t) {
            Vec3 base = this.realPositions.getOrDefault(t, t.position());
            this.putReal(t, base.add(move.getXa() / 4096.0, move.getYa() / 4096.0, move.getZa() / 4096.0));
         }

         if (packet instanceof ClientboundTeleportEntityPacket teleport && teleport.id() == t.getId()) {
            Vec3 base = this.realPositions.getOrDefault(t, t.position());
            PositionMoveRotation from = new PositionMoveRotation(base, t.getDeltaMovement(), t.getYRot(), t.getXRot());
            this.putReal(t, PositionMoveRotation.calculateAbsolute(from, teleport.change(), teleport.relatives()).position());
         }

  // 1.21.2+ 的绝对位置同步，对应 1.20.6 的 EntityPositionS2CPacket
         if (packet instanceof ClientboundEntityPositionSyncPacket sync && sync.id() == t.getId()) {
            this.putReal(t, sync.values().position());
         }

         event.setCancelled(true);
         this.packets.add(new Held(packet, event.getNetHandler(), System.currentTimeMillis()));
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      Player t = this.target;
      if (!this.esp.get() || t == null) {
         return;
      }

      Vec3 pos = this.realPositions.get(t);
      if (pos == null) {
         return;
      }

      AABB box = new AABB(pos.x - 0.4, pos.y, pos.z - 0.4, pos.x + 0.4, pos.y + 1.9, pos.z + 0.4);
      RenderUtil.drawAxisAlignedBB(box, true, false, this.espColor.get().getRGB());
   }

   private boolean shouldBacktrack() {
      Player t = this.target;
      if (t == null || mc.player == null) {
         return false;
      }

      if (this.lastAttack != 0L && System.currentTimeMillis() - this.lastAttack > this.validTime.getValue()) {
         return false;
      }

      if (t.getHealth() <= 0.0F) {
         return false;
      }

      Vec3 eye = mc.player.getEyePosition();
      double clientDist = t.getBoundingBox().distanceToSqr(eye);
      float range = this.maxRange.getValue();
      if (clientDist > range * range) {
         return false;
      }

      Vec3 real = this.realPositions.get(t);
      if (real == null) {
         return true;
      }

      float half = t.getBbWidth() / 2.0F;
      AABB realBox = new AABB(real.x - half, real.y, real.z - half, real.x + half, real.y + t.getBbHeight(), real.z + half);
      double realDist = realBox.distanceToSqr(eye);
      if (realDist < clientDist) {
         return false;
      }

      float realRange = this.maxRealRange.getValue();
      return realDist <= realRange * realRange;
   }

   private boolean isValidTarget(Player player) {
      return mc.player != null
         && player != mc.player
         && !wtf.moonlight.util.ClientVisualEntities.isVisual(player)
         && !(this.isEnabled(AntiBot.class) && this.getModule(AntiBot.class).isBot(player))
         && !PlayerUtil.isInTeam(player)
         && player.isAlive()
         && !player.isSpectator()
         && mc.player.hasLineOfSight(player);
   }

   private void putReal(Player t, Vec3 pos) {
      this.realPositions.put(t, pos);
      this.realPosition = pos;
   }

  /** 到期（或 all=true 时全部）的包按原顺序交给 PacketProcessor，和之后正常到达的包保持先后。 */
   @SuppressWarnings({"unchecked", "rawtypes"})
   private void release(boolean all) {
      synchronized (this.packets) {
         long now = System.currentTimeMillis();
         float wait = this.delay.getValue();
         Held head;
         while ((head = this.packets.peek()) != null && (all || now - head.millis() >= wait)) {
            this.packets.poll();
            PacketListener listener = head.listener() != null ? head.listener()
               : mc.getConnection() != null ? mc.getConnection().getConnection().getPacketListener() : null;
            if (listener == null) {
               continue;
            }

            try {
               mc.packetProcessor().scheduleIfPossible(listener, (Packet) head.packet());
            } catch (RejectedExecutionException ignored) {
            }
         }
      }
   }

   private void flush() {
      this.release(true);
      this.realPositions.clear();
      this.target = null;
   }

   private void clear() {
      synchronized (this.packets) {
         this.packets.clear();
      }

      this.realPositions.clear();
      this.target = null;
      this.lastAttack = 0L;
   }

   private static boolean isConnectionStatePacket(Packet<?> packet) {
      return packet instanceof ClientboundStartConfigurationPacket
         || packet instanceof ClientboundRespawnPacket
         || packet instanceof ClientboundLoginPacket
         || packet instanceof ClientboundTransferPacket
         || packet instanceof ClientboundFinishConfigurationPacket;
   }
}
