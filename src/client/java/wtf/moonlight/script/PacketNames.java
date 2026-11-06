package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import org.luaj.vm2.LuaError;

/**
 * 1.8 包名 ↔ 26.2 包类。脚本（EdMoonlight 自己的 packet.* 和 Raven B4）按 1.8 名字认包："C03"、"S12PacketEntityVelocity"。
 * 一个 1.8 名字可以对应几个 26.2 包（S02 = 系统 / 玩家 / 伪装聊天，C02 = 攻击 + 交互，C08 = 对方块用 + 对空气用）；
 * 1.8 的父子关系保留（C04/C05/C06 也算 C03，S15/S16/S17 也算 S14）。没有 1.8 对应的包用 26.2 的简单类名。
 */
public final class PacketNames {
   /** 1.8 名字 → 26.2 类（第一个是 packet.class(name) 返回的那个）。 */
   private static final Map<String, List<Class<?>>> BY_NAME = new LinkedHashMap<>();
   /** 26.2 类 → 1.8 名字（精确类）。 */
   private static final Map<Class<?>, String> BY_CLASS = new LinkedHashMap<>();
   private static final Map<Class<?>, String> CACHE = new ConcurrentHashMap<>();
   private static final String[] PACKAGES = {
      "net.minecraft.network.protocol.game.", "net.minecraft.network.protocol.common.", "net.minecraft.network.protocol.ping.",
      "net.minecraft.network.protocol.login.", "net.minecraft.network.protocol.status.", "net.minecraft.network.protocol.handshake.",
      "net.minecraft.network.protocol.configuration.", "net.minecraft.network.protocol.cookie."
   };

   static {
      add("C00PacketKeepAlive", ServerboundKeepAlivePacket.class);
      add("C01PacketChatMessage", ServerboundChatPacket.class);
      add("C01PacketChatMessage", ServerboundChatCommandPacket.class);
      add("C02PacketUseEntity", ServerboundAttackPacket.class);
      add("C02PacketUseEntity", ServerboundInteractPacket.class);
      add("C03PacketPlayer", ServerboundMovePlayerPacket.StatusOnly.class);
      add("C03PacketPlayer", ServerboundMovePlayerPacket.class);
      add("C04PacketPlayerPosition", ServerboundMovePlayerPacket.Pos.class);
      add("C05PacketPlayerLook", ServerboundMovePlayerPacket.Rot.class);
      add("C06PacketPlayerPosLook", ServerboundMovePlayerPacket.PosRot.class);
      add("C07PacketPlayerDigging", ServerboundPlayerActionPacket.class);
      add("C08PacketPlayerBlockPlacement", ServerboundUseItemOnPacket.class);
      add("C08PacketPlayerBlockPlacement", ServerboundUseItemPacket.class);
      add("C09PacketHeldItemChange", ServerboundSetCarriedItemPacket.class);
      add("C0APacketAnimation", ServerboundSwingPacket.class);
      add("C0BPacketEntityAction", ServerboundPlayerCommandPacket.class);
      add("C0CPacketInput", ServerboundPlayerInputPacket.class);
      add("C0DPacketCloseWindow", ServerboundContainerClosePacket.class);
      add("C0EPacketClickWindow", ServerboundContainerClickPacket.class);
      add("C0FPacketConfirmTransaction", ServerboundPongPacket.class);
      add("C10PacketCreativeInventoryAction", ServerboundSetCreativeModeSlotPacket.class);
      add("C11PacketEnchantItem", ServerboundContainerButtonClickPacket.class);
      add("C12PacketUpdateSign", ServerboundSignUpdatePacket.class);
      add("C13PacketPlayerAbilities", ServerboundPlayerAbilitiesPacket.class);
      add("C14PacketTabComplete", ServerboundCommandSuggestionPacket.class);
      add("C15PacketClientSettings", ServerboundClientInformationPacket.class);
      add("C16PacketClientStatus", ServerboundClientCommandPacket.class);
      add("C17PacketCustomPayload", ServerboundCustomPayloadPacket.class);
      add("C18PacketSpectate", ServerboundTeleportToEntityPacket.class);
      add("C19PacketResourcePackStatus", ServerboundResourcePackPacket.class);
      add("S00PacketKeepAlive", ClientboundKeepAlivePacket.class);
      add("S01PacketJoinGame", ClientboundLoginPacket.class);
      add("S02PacketChat", ClientboundSystemChatPacket.class);
      add("S02PacketChat", ClientboundPlayerChatPacket.class);
      add("S02PacketChat", ClientboundDisguisedChatPacket.class);
      add("S03PacketTimeUpdate", ClientboundSetTimePacket.class);
      add("S04PacketEntityEquipment", ClientboundSetEquipmentPacket.class);
      add("S05PacketSpawnPosition", ClientboundSetDefaultSpawnPositionPacket.class);
      add("S06PacketUpdateHealth", ClientboundSetHealthPacket.class);
      add("S07PacketRespawn", ClientboundRespawnPacket.class);
      add("S08PacketPlayerPosLook", ClientboundPlayerPositionPacket.class);
      add("S09PacketHeldItemChange", ClientboundSetHeldSlotPacket.class);
      add("S0BPacketAnimation", ClientboundAnimatePacket.class);
      add("S0DPacketCollectItem", ClientboundTakeItemEntityPacket.class);
      add("S0EPacketSpawnObject", ClientboundAddEntityPacket.class);
      add("S12PacketEntityVelocity", ClientboundSetEntityMotionPacket.class);
      add("S13PacketDestroyEntities", ClientboundRemoveEntitiesPacket.class);
      add("S14PacketEntity", ClientboundMoveEntityPacket.class);
      add("S15PacketEntityRelMove", ClientboundMoveEntityPacket.Pos.class);
      add("S16PacketEntityLook", ClientboundMoveEntityPacket.Rot.class);
      add("S17PacketEntityLookMove", ClientboundMoveEntityPacket.PosRot.class);
      add("S18PacketEntityTeleport", ClientboundTeleportEntityPacket.class);
      add("S18PacketEntityTeleport", ClientboundEntityPositionSyncPacket.class);
      add("S19PacketEntityHeadLook", ClientboundRotateHeadPacket.class);
      add("S19PacketEntityStatus", ClientboundEntityEventPacket.class);
      add("S1BPacketEntityAttach", ClientboundSetEntityLinkPacket.class);
      add("S1CPacketEntityMetadata", ClientboundSetEntityDataPacket.class);
      add("S1DPacketEntityEffect", ClientboundUpdateMobEffectPacket.class);
      add("S1EPacketRemoveEntityEffect", ClientboundRemoveMobEffectPacket.class);
      add("S1FPacketSetExperience", ClientboundSetExperiencePacket.class);
      add("S20PacketEntityProperties", ClientboundUpdateAttributesPacket.class);
      add("S21PacketChunkData", ClientboundLevelChunkWithLightPacket.class);
      add("S22PacketMultiBlockChange", ClientboundSectionBlocksUpdatePacket.class);
      add("S23PacketBlockChange", ClientboundBlockUpdatePacket.class);
      add("S24PacketBlockAction", ClientboundBlockEventPacket.class);
      add("S25PacketBlockBreakAnim", ClientboundBlockDestructionPacket.class);
      add("S27PacketExplosion", ClientboundExplodePacket.class);
      add("S28PacketEffect", ClientboundLevelEventPacket.class);
      add("S29PacketSoundEffect", ClientboundSoundPacket.class);
      add("S29PacketSoundEffect", ClientboundSoundEntityPacket.class);
      add("S2APacketParticles", ClientboundLevelParticlesPacket.class);
      add("S2BPacketChangeGameState", ClientboundGameEventPacket.class);
      add("S2DPacketOpenWindow", ClientboundOpenScreenPacket.class);
      add("S2EPacketCloseWindow", ClientboundContainerClosePacket.class);
      add("S2FPacketSetSlot", ClientboundContainerSetSlotPacket.class);
      add("S30PacketWindowItems", ClientboundContainerSetContentPacket.class);
      add("S31PacketWindowProperty", ClientboundContainerSetDataPacket.class);
      add("S32PacketConfirmTransaction", ClientboundPingPacket.class);
      add("S35PacketUpdateTileEntity", ClientboundBlockEntityDataPacket.class);
      add("S38PacketPlayerListItem", ClientboundPlayerInfoUpdatePacket.class);
      add("S39PacketPlayerAbilities", ClientboundPlayerAbilitiesPacket.class);
      add("S3APacketTabComplete", ClientboundCommandSuggestionsPacket.class);
      add("S3BPacketScoreboardObjective", ClientboundSetObjectivePacket.class);
      add("S3CPacketUpdateScore", ClientboundSetScorePacket.class);
      add("S3DPacketDisplayScoreboard", ClientboundSetDisplayObjectivePacket.class);
      add("S3EPacketTeams", ClientboundSetPlayerTeamPacket.class);
      add("S3FPacketCustomPayload", ClientboundCustomPayloadPacket.class);
      add("S40PacketDisconnect", ClientboundDisconnectPacket.class);
      add("S44PacketWorldBorder", ClientboundInitializeBorderPacket.class);
      add("S45PacketTitle", ClientboundSetTitleTextPacket.class);
      add("S45PacketTitle", ClientboundSetSubtitleTextPacket.class);
      add("S45PacketTitle", ClientboundSetTitlesAnimationPacket.class);
      add("S45PacketTitle", ClientboundClearTitlesPacket.class);
      add("S47PacketPlayerListHeaderFooter", ClientboundTabListPacket.class);
      add("S48PacketResourcePackSend", ClientboundResourcePackPushPacket.class);
   }

   private PacketNames() {
   }

   private static void add(String name, Class<?> c) {
      BY_NAME.computeIfAbsent(name, k -> new ArrayList<>()).add(c);
      BY_CLASS.putIfAbsent(c, name);
   }

   /** 包的 1.8 名字（"C04PacketPlayerPosition"）；没有对应的返回 26.2 简单类名。 */
   public static String name(Object packet) {
      return packet == null ? "null" : name(packet.getClass());
   }

   public static String name(Class<?> c) {
      return CACHE.computeIfAbsent(c, k -> {
         for (Class<?> x = k; x != null && x != Object.class; x = x.getSuperclass()) {
            String n = BY_CLASS.get(x);
            if (n != null) {
               return n;
            }
         }

         return k.getSimpleName();
      });
   }

   /** 这个包的全部名字：1.8 名字（含 1.8 父类：C04 → C03，S15 → S14）和 26.2 类名（含父类）。 */
   public static List<String> names(Object packet) {
      List<String> out = new ArrayList<>();
      for (Class<?> x = packet.getClass(); x != null && x != Object.class; x = x.getSuperclass()) {
         String n = BY_CLASS.get(x);
         if (n != null && !out.contains(n)) {
            out.add(n);
         }

         out.add(x.getSimpleName());
      }

      return out;
   }

   /** 名字匹配：完整名字（"C03PacketPlayer"、"ServerboundSwingPacket"）或前缀（"C03"、"S12"）；前缀后面不能紧跟数字（"S1" 不匹配 "S12"）。 */
   public static boolean matches(Object packet, String q) {
      for (String n : names(packet)) {
         if (n.equalsIgnoreCase(q) || n.length() > q.length() && n.regionMatches(true, 0, q, 0, q.length()) && !Character.isDigit(n.charAt(q.length()))) {
            return true;
         }
      }

      return false;
   }

   /** 是不是客户端发出的包（Serverbound = 1.8 的 C 包）。 */
   public static boolean outgoing(Object packet) {
      return packet.getClass().getSimpleName().startsWith("Serverbound");
   }

   /** 1.8 名字 / 1.8 前缀 / 26.2 简单类名 / 完整类名 → 26.2 类。 */
   public static Class<?> forName(String name) {
      if (name.contains(".")) {
         try {
            return Class.forName(name);
         } catch (ClassNotFoundException e) {
            throw new LuaError("no class " + name);
         }
      }

      for (Map.Entry<String, List<Class<?>>> e : BY_NAME.entrySet()) {
         if (e.getKey().equalsIgnoreCase(name)) {
            return e.getValue().get(0);
         }
      }

      for (Map.Entry<String, List<Class<?>>> e : BY_NAME.entrySet()) {
         String n = e.getKey();
         if (n.length() > name.length() && n.regionMatches(true, 0, name, 0, name.length()) && !Character.isDigit(n.charAt(name.length()))) {
            return e.getValue().get(0);
         }
      }

      for (String pkg : PACKAGES) {
         try {
            return Class.forName(pkg + name);
         } catch (ClassNotFoundException ignored) {
         }
      }

      for (String outer : new String[]{"ServerboundMovePlayerPacket", "ClientboundMoveEntityPacket"}) {
         try {
            return Class.forName("net.minecraft.network.protocol.game." + outer + "$" + name);
         } catch (ClassNotFoundException ignored) {
         }
      }

      throw new LuaError("unknown packet '" + name + "'");
   }

   /** 一个 1.8 名字对应的全部 26.2 类（未知名字 → 空）。 */
   public static List<Class<?>> classes(String name) {
      return BY_NAME.getOrDefault(name, List.of());
   }
}
