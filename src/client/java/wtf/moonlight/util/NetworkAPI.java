package wtf.moonlight.util;

import java.util.Arrays;
import javax.script.ScriptException;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.game.*;
import wtf.moonlight.util.misc.InstanceAccess;

public class NetworkAPI implements InstanceAccess {
   public static final Class<Packet<ServerGamePacketListener>>[] serverbound = new Class[]{
      ServerboundKeepAlivePacket.class,
      ServerboundChatPacket.class,
      ServerboundInteractPacket.class,
      ServerboundMovePlayerPacket.class,
      ServerboundMovePlayerPacket.Pos.class,
      ServerboundMovePlayerPacket.Rot.class,
      ServerboundMovePlayerPacket.PosRot.class,
      ServerboundPlayerActionPacket.class,
      ServerboundUseItemOnPacket.class,
      ServerboundSetCarriedItemPacket.class,
      ServerboundSwingPacket.class,
      ServerboundPlayerCommandPacket.class,
      ServerboundPlayerInputPacket.class,
      ServerboundContainerClosePacket.class,
      ServerboundContainerClickPacket.class,
      ServerboundPongPacket.class,
      ServerboundSetCreativeModeSlotPacket.class,
      ServerboundContainerButtonClickPacket.class,
      ServerboundSignUpdatePacket.class,
      ServerboundPlayerAbilitiesPacket.class,
      ServerboundCommandSuggestionPacket.class,
      ServerboundClientInformationPacket.class,
      ServerboundClientCommandPacket.class,
      ServerboundCustomPayloadPacket.class,
      ServerboundTeleportToEntityPacket.class,
      ServerboundResourcePackPacket.class
   };
   public static final Class<Packet<ClientGamePacketListener>>[] clientbound = new Class[]{
      ClientboundKeepAlivePacket.class,
      ClientboundLoginPacket.class,
      ClientboundSystemChatPacket.class,
      ClientboundSetTimePacket.class,
      ClientboundSetEquipmentPacket.class,
      ClientboundSetDefaultSpawnPositionPacket.class,
      ClientboundSetHealthPacket.class,
      ClientboundRespawnPacket.class,
      ClientboundPlayerPositionPacket.class,
      ClientboundSetHeldSlotPacket.class,
      ClientboundEntityEventPacket.class,
      ClientboundAnimatePacket.class,
      ClientboundAddEntityPacket.class,
      ClientboundTakeItemEntityPacket.class,
      ClientboundAddEntityPacket.class,
      ClientboundAddEntityPacket.class,
      ClientboundAddEntityPacket.class,
      ClientboundAddEntityPacket.class,
      ClientboundSetEntityMotionPacket.class,
      ClientboundRemoveEntitiesPacket.class,
      ClientboundMoveEntityPacket.class,
      ClientboundTeleportEntityPacket.class,
      ClientboundRotateHeadPacket.class,
      ClientboundEntityEventPacket.class,
      ClientboundSetEntityLinkPacket.class,
      ClientboundSetEntityDataPacket.class,
      ClientboundUpdateMobEffectPacket.class,
      ClientboundRemoveMobEffectPacket.class,
      ClientboundSetExperiencePacket.class,
      ClientboundUpdateAttributesPacket.class,
      ClientboundLevelChunkWithLightPacket.class,
      ClientboundSectionBlocksUpdatePacket.class,
      ClientboundBlockUpdatePacket.class,
      ClientboundBlockEventPacket.class,
      ClientboundBlockDestructionPacket.class,
      ClientboundChunksBiomesPacket.class,
      ClientboundExplodePacket.class,
      ClientboundLevelEventPacket.class,
      ClientboundSoundPacket.class,
      ClientboundLevelParticlesPacket.class,
      ClientboundGameEventPacket.class,
      ClientboundAddEntityPacket.class,
      ClientboundOpenScreenPacket.class,
      ClientboundContainerClosePacket.class,
      ClientboundContainerSetSlotPacket.class,
      ClientboundContainerSetContentPacket.class,
      ClientboundContainerSetDataPacket.class,
      ClientboundPingPacket.class,
      ClientboundBlockEntityDataPacket.class,
      ClientboundMapItemDataPacket.class,
      ClientboundBlockEntityDataPacket.class,
      ClientboundOpenSignEditorPacket.class,
      ClientboundAwardStatsPacket.class,
      ClientboundPlayerInfoUpdatePacket.class,
      ClientboundPlayerAbilitiesPacket.class,
      ClientboundCommandSuggestionsPacket.class,
      ClientboundSetObjectivePacket.class,
      ClientboundSetScorePacket.class,
      ClientboundSetDisplayObjectivePacket.class,
      ClientboundSetPlayerTeamPacket.class,
      ClientboundCustomPayloadPacket.class,
      ClientboundDisconnectPacket.class,
      ClientboundChangeDifficultyPacket.class,
      ClientboundPlayerCombatKillPacket.class,
      ClientboundSetCameraPacket.class,
      ClientboundInitializeBorderPacket.class,
      ClientboundSetTitleTextPacket.class,
      ClientboundStartConfigurationPacket.class,
      ClientboundTabListPacket.class,
      ClientboundResourcePackPushPacket.class,
      ClientboundTagQueryPacket.class
   };

   private static Packet<?> instantiatePacket(PacketFlow direction, int id, Object... params) {
      try {
         Packet<?> packet = null;

         try {
            if (direction == PacketFlow.CLIENTBOUND) {
               packet = (Packet<?>)Arrays.stream(clientbound[id].getConstructors())
                  .filter(x -> x.getParameterCount() == params.length)
                  .findFirst()
                  .get()
                  .newInstance(params);
            } else if (direction == PacketFlow.SERVERBOUND) {
               packet = (Packet<?>)Arrays.stream(serverbound[id].getConstructors())
                  .filter(x -> x.getParameterCount() == params.length)
                  .findFirst()
                  .get()
                  .newInstance(params);
            }
         } catch (Exception var5) {
            DebugUtil.sendMessage("Failed to instantiate packet!");
            throw new ScriptException(var5);
         }

         return packet;
      } catch (ScriptException var6) {
  // 1.8 rethrew it unchecked (decompiled sneaky throw)
         throw new RuntimeException(var6);
      }
   }
}
