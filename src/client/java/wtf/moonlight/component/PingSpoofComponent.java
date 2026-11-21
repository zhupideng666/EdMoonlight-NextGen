package wtf.moonlight.component;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityLinkPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.packet.TimedPacket;

public final class PingSpoofComponent implements InstanceAccess {
   public static ConcurrentLinkedQueue<TimedPacket> packets = new ConcurrentLinkedQueue<>();
   public static ArrayList<Double[]> positions = new ArrayList<>();
   static TimerUtil enabledTimer = new TimerUtil();
   public static boolean enabled;
   static long amount;
   private static boolean client = false;
   private static boolean server = false;
   static PacketGroup chatPackets = new PacketGroup(
      new Class[]{ServerboundChatPacket.class, ServerboundCommandSuggestionPacket.class, ClientboundSystemChatPacket.class, ClientboundPlayerChatPacket.class, ClientboundCommandSuggestionsPacket.class}, false
   );
   static PacketGroup playerMotionPackets = new PacketGroup(
      new Class[]{ClientboundPlayerPositionPacket.class, ClientboundSetEntityMotionPacket.class, ClientboundExplodePacket.class}, false
   );
   static PacketGroup playerStatusPackets = new PacketGroup(
      new Class[]{ClientboundKeepAlivePacket.class, ClientboundSetHealthPacket.class, ClientboundPlayerAbilitiesPacket.class}, false
   );
   static PacketGroup serverEntityMotionPackets = new PacketGroup(
      new Class[]{
         ClientboundRemoveEntitiesPacket.class,
         ClientboundMoveEntityPacket.Pos.class,
         ClientboundMoveEntityPacket.Rot.class,
         ClientboundMoveEntityPacket.PosRot.class,
         ClientboundTeleportEntityPacket.class,
         ClientboundEntityPositionSyncPacket.class,
         ClientboundRotateHeadPacket.class
      },
      false
   );
   static PacketGroup serverEntityStatusPackets = new PacketGroup(
      new Class[]{
         ClientboundSetEquipmentPacket.class,
         ClientboundEntityEventPacket.class,
         ClientboundUpdateAttributesPacket.class,
         ClientboundPlayerInfoUpdatePacket.class,
         ClientboundPlayerInfoRemovePacket.class,
         ClientboundPlayerAbilitiesPacket.class,
         ClientboundAnimatePacket.class,
         ClientboundAddEntityPacket.class,
         ClientboundSetEntityLinkPacket.class,
         ClientboundSetEntityDataPacket.class,
         ClientboundUpdateMobEffectPacket.class,
         ClientboundRemoveMobEffectPacket.class
      },
      false
   );
   static PacketGroup serverWorldPackets = new PacketGroup(
      new Class[]{
         ClientboundLevelChunkWithLightPacket.class,
         ClientboundChunkBatchFinishedPacket.class,
         ClientboundSectionBlocksUpdatePacket.class,
         ClientboundBlockUpdatePacket.class,
         ClientboundBlockEventPacket.class,
         ClientboundBlockDestructionPacket.class
      },
      false
   );
   public static PacketGroup[] types = new PacketGroup[]{
      chatPackets, playerStatusPackets, playerMotionPackets, serverEntityMotionPackets, serverEntityStatusPackets, serverWorldPackets
   };

   @EventTarget
   public void onPacket(PacketEvent event) {
      // A cancelled packet already belongs to another buffer (e.g. Blink). Owning it twice
      // replays the same Pong/KeepAlive twice when the two queues are released independently.
      if (event.isCancelled()) return;
      Packet<?> packet = event.getPacket();
      if ((client && event.getState() == PacketEvent.State.OUTGOING || server && event.getState() == PacketEvent.State.INCOMING)
         && enabled
         && mc.player != null) {
         if (isConnectionStatePacket(packet)) {
            // Login/respawn/configuration/disconnect tear down or replace the level. Replaying them later from
            // onMotion runs that teardown inside LocalPlayer.tick and crashes other mods mid-tick. Let them through
            // now; anything still queued belongs to the old world/protocol, so drop it.
            packets.clear();
            positions.clear();
            disable();
            return;
         }

         if (Arrays.stream(types)
            .anyMatch(tuple -> tuple.getB() && Arrays.stream(tuple.getA()).anyMatch(packetType -> packetType == packet.getClass()))) {
            return;
         }

         event.setCancelled(true);
         packets.add(new TimedPacket(packet));
         positions.add(new Double[]{mc.player.getX(), mc.player.getY(), mc.player.getZ()});
      }
   }

   private static boolean isConnectionStatePacket(Packet<?> packet) {
      return packet instanceof ClientboundStartConfigurationPacket
         || packet instanceof ClientboundRespawnPacket
         || packet instanceof ClientboundLoginPacket
         || packet instanceof ClientboundDisconnectPacket
         || packet instanceof ClientboundTransferPacket;
   }

   public static void dispatch() {
      if (!packets.isEmpty()) {
         boolean enabled = PingSpoofComponent.enabled;
         PingSpoofComponent.enabled = false;
         // Take the queue before replaying: a replayed ClientboundStartConfigurationPacket clears the level,
         // fires WorldEvent -> dispatch() again, and must not see (and replay) the same packets a second time.
         ArrayList<TimedPacket> pending = new ArrayList<>(packets);
         packets.clear();
         positions.clear();
         try {
            for (TimedPacket timedPacket : pending) {
               PacketUtils.queue(timedPacket.getPacket());
            }
         } finally {
            PingSpoofComponent.enabled = enabled;
         }
      }
   }

   public static void distanceToBlink(double limitDistance) {
      boolean enabled = PingSpoofComponent.enabled;
      PingSpoofComponent.enabled = false;

      while (!packets.isEmpty()) {
         double distance = limitDistance;

         for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof RemotePlayer player) {
               AABB box = mc.player
                  .getBoundingBox()
                  .move(positions.get(0)[0] - mc.player.getX(), positions.get(0)[1] - mc.player.getY(), positions.get(0)[2] - mc.player.getZ());
               double entityDistance = Math.sqrt(player.getBoundingBox().distanceToSqr(box));
               if (entityDistance < distance) {
                  distance = entityDistance;
               }
            }

            if ((entity instanceof ThrownEgg || entity instanceof Snowball || entity instanceof AbstractArrow || entity instanceof MinecartTNT)
               && getProjectileCollision(entity)) {
               distance = 0.0;
            }

            if (entity instanceof MinecartTNT && entity.distanceToSqr(positions.get(0)[0], positions.get(0)[1], positions.get(0)[2]) < 81.0) {
               distance = 0.0;
            }
         }

         if (distance == limitDistance) {
            break;
         }

         replayNext();
      }

      PingSpoofComponent.enabled = enabled;
   }

   public static void distanceToTargetBlink(double limitDistance, Player target) {
      boolean enabled = PingSpoofComponent.enabled;
      PingSpoofComponent.enabled = false;

      while (!packets.isEmpty() && !(target.distanceTo(mc.player) > limitDistance)) {
         replayNext();
      }

      PingSpoofComponent.enabled = enabled;
   }

   /** Removes the head packet before handling it, so a re-entrant dispatch() cannot replay it again. */
   private static void replayNext() {
      TimedPacket next = packets.poll();
      if (!positions.isEmpty()) {
         positions.remove(0);
      }
      if (next != null) {
         PacketUtils.queue(next.getPacket());
      }
   }

   public static void disable() {
      enabled = false;
      enabledTimer.setTime(enabledTimer.getTime() - 999999999L);
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      dispatch();
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPost()) {
         if (!(enabled = !enabledTimer.hasTimeElapsed(100L) && !(mc.gui.screen() instanceof LevelLoadingScreen))) {
            dispatch();
         } else {
            enabled = false;
            packets.forEach(packet -> {
               if (packet.getMillis() + amount < System.currentTimeMillis() && packets.remove(packet)) {
                  if (!positions.isEmpty()) {
                     positions.remove(0);
                  }
                  PacketUtils.queue(packet.getPacket());
               }
            });
            enabled = true;
         }
      }
   }

   public static void spoof(
      int amount,
      boolean client,
      boolean server,
      boolean chat,
      boolean playerMotion,
      boolean playerStatus,
      boolean serverEntityPos,
      boolean serverEntityStatus,
      boolean serverWorld
   ) {
      enabledTimer.reset();
      PingSpoofComponent.client = client;
      PingSpoofComponent.server = server;
      PingSpoofComponent.amount = amount;
      chatPackets.setB(chat);
      playerStatusPackets.setB(playerStatus);
      playerMotionPackets.setB(playerMotion);
      serverEntityMotionPackets.setB(serverEntityPos);
      serverEntityStatusPackets.setB(serverEntityStatus);
      serverWorldPackets.setB(serverWorld);
   }

   public static void spoof(int amount, boolean client, boolean server) {
      spoof(amount, client, server, false, false, false, false, false, false);
   }

   public static void blink() {
      spoof(9999999, true, false);
   }

   public static boolean getProjectileCollision(Entity entity) {
      double posX = entity.getX();
      double posY = entity.getY();
      double posZ = entity.getZ();
      double motionX = entity.getDeltaMovement().x;
      double motionY = entity.getDeltaMovement().y;
      double motionZ = entity.getDeltaMovement().z;

      for (int i = 0; i < 50; i++) {
         posX += motionX;
         posY += motionY;
         posZ += motionZ;
         double var17 = motionY - 0.03;
         motionX *= 0.99;
         motionY = var17 * 0.99;
         motionZ *= 0.99;
         Vec3 start = new Vec3(posX - motionX, posY - motionY, posZ - motionZ);
         Vec3 end = new Vec3(posX, posY, posZ);
         Entity entityHit = getEntityHit(start, end);
         if (entityHit != null) {
            return entityHit == mc.player;
         }

         if (Math.sqrt(motionX * motionX + motionY * motionY + motionZ * motionZ) < 0.1) {
            break;
         }
      }

      return false;
   }

   private static Entity getEntityHit(Vec3 vecOrig, Vec3 vecNew) {
      for (Entity e : mc.level.entitiesForRendering()) {
         if (e instanceof LivingEntity entity) {
            float expander = 0.8F;
            AABB bounding2 = entity.getBoundingBox().inflate(0.8F, 0.8F, 0.8F);
            bounding2.move(0.0, -0.4F, 0.0);
            if (entity == mc.player) {
               bounding2 = bounding2.move(positions.get(0)[0] - entity.getX(), positions.get(0)[1] - entity.getY(), positions.get(0)[2] - entity.getZ());
            }

            if (bounding2.clip(vecOrig, vecNew).isPresent()) {
               return entity;
            }
         }
      }

      return null;
   }

   /** 1.8 used net.minecraft.util.Tuple (removed in 26.2): packet classes of a group + whether the group is delayed. */
   static final class PacketGroup {
      private final Class[] a;
      private Boolean b;

      PacketGroup(Class[] a, Boolean b) {
         this.a = a;
         this.b = b;
      }

      Class[] getA() {
         return this.a;
      }

      Boolean getB() {
         return this.b;
      }

      void setB(Boolean b) {
         this.b = b;
      }
   }
}
