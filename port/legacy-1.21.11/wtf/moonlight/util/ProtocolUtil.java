package wtf.moonlight.util;

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import net.minecraft.client.Minecraft;

public final class ProtocolUtil {
    private ProtocolUtil() {
    }

    public static ProtocolVersion targetVersion() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hasSingleplayerServer() || mc.getConnection() == null) {
            return ProtocolVersion.v1_21_11;
        }
        try {
            Object impl = Class.forName("com.viaversion.viafabricplus.ViaFabricPlus").getMethod("getImpl").invoke(null);
            ProtocolVersion version = (ProtocolVersion)impl.getClass().getMethod("getTargetVersion").invoke(impl);
            return version == null ? ProtocolVersion.v1_21_11 : version;
        } catch (Throwable ignored) {
            return ProtocolVersion.v1_21_11;
        }
    }

    /**
     * Sends a packet in the server's own protocol (no translation), e.g. a 1.8-only packet to a 1.8 server.
     * The 1.8 client used ViaMCP/ViaRewind {@code PacketUtil.sendToServer} for the opposite direction.
     *
     * @return false when not connected through ViaFabricPlus
     */
    public static boolean sendRawToServer(com.viaversion.viaversion.api.protocol.packet.PacketType type,
                                          java.util.function.Consumer<com.viaversion.viaversion.api.protocol.packet.PacketWrapper> writer) {
        com.viaversion.viaversion.api.connection.UserConnection connection =
            com.viaversion.viafabricplus.protocoltranslator.ProtocolTranslator.getPlayNetworkUserConnection();
        if (connection == null) {
            return false;
        }
        try {
            com.viaversion.viaversion.api.protocol.packet.PacketWrapper wrapper =
                com.viaversion.viaversion.api.protocol.packet.PacketWrapper.create(type, connection);
            writer.accept(wrapper);
            wrapper.scheduleSendToServerRaw();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 1.8 C16PacketClientStatus(OPEN_INVENTORY_ACHIEVEMENT): 1.9+ clients never send it; only meaningful for ≤1.8 servers. */
    public static void sendLegacyOpenInventory() {
        if (isOlderThanOrEqual1_8()) {
            sendRawToServer(com.viaversion.viaversion.protocols.v1_8to1_9.packet.ServerboundPackets1_8.CLIENT_COMMAND,
                wrapper -> wrapper.write(com.viaversion.viaversion.api.type.Types.VAR_INT, 2));
        }
    }

    public static boolean isOlderThanOrEqual1_8() {
        return targetVersion().olderThanOrEqualTo(ProtocolVersion.v1_8);
    }

    public static boolean isEqual1_8() {
        return targetVersion().equalTo(ProtocolVersion.v1_8);
    }

    public static boolean isOlderThanOrEquals1_7_10() {
        return targetVersion().olderThanOrEqualTo(ProtocolVersion.v1_7_6);
    }

    public static boolean isNewerThanOrEqual1_9() {
        return targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_9);
    }

    public static boolean isNewerThanOrEquals1_16() {
        return targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_16);
    }

    public static boolean isOlderThanOrEqual1_12_2() {
        return targetVersion().olderThanOrEqualTo(ProtocolVersion.v1_12_2);
    }

    public static boolean isOlderThanOrEqual1_15_2() {
        return targetVersion().olderThanOrEqualTo(ProtocolVersion.v1_15_2);
    }

    public static boolean isOlderThan1_21() {
        return targetVersion().olderThan(ProtocolVersion.v1_21);
    }

    public static boolean isNewerThanOrEquals1_21_5() {
        return targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_21_5);
    }

    public static boolean isBlocksAttacksExisting() {
        return isOlderThanOrEqual1_8() || isNewerThanOrEquals1_21_5();
    }

    public static boolean isEqual1_21_4() {
        return targetVersion().equalTo(ProtocolVersion.v1_21_4);
    }

    public static boolean isNewerThanOrEquals1_21_6() {
        return targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_21_6);
    }

    public static boolean isNewerThanOrEquals1_21_9() {
        return targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_21_9);
    }

    public static boolean isOlderThanOrEquals1_21_11() {
        return targetVersion().olderThanOrEqualTo(ProtocolVersion.v1_21_11);
    }

    public static boolean isOlderThanOrEqual1_11_1() {
        return targetVersion().olderThanOrEqualTo(ProtocolVersion.v1_11_1);
    }
}
