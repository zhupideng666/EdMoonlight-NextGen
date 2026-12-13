package wtf.moonlight.util;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/**
 * Target server version (1.8 client: ViaMCP {@code ViaLoadingBase.getInstance().getTargetVersion()}).
 *
 * <p>26.2 Fabric: protocol translation is done by the optional ViaFabricPlus mod. It is detected at runtime by class
 * presence ({@code com.viaversion.viafabricplus.ViaFabricPlus}) and read through reflection (5.x {@code ViaFabricPlus.api()},
 * 4.x {@code ViaFabricPlus.getImpl()}). Without it the client talks the native 26.2 protocol and every check answers as for
 * the newest version. This class never links a ViaVersion type: those live in {@link Via}, which is only loaded after the
 * mod has been found.
 */
public final class ProtocolUtil {
    private static final boolean VFP_PRESENT = classPresent("com.viaversion.viafabricplus.ViaFabricPlus")
        && classPresent("com.viaversion.viaversion.api.protocol.version.ProtocolVersion");
    private static volatile Object vfpApi;
    private static volatile Method vfpTargetVersion;
    private static volatile boolean vfpBroken;

    private ProtocolUtil() {
    }

  /**
  * Protocol version, ordered like ViaVersion's ProtocolVersion for release versions
  * (type ordinal first, then protocol id). {@link #NATIVE} is this game's own protocol.
  */
    public static final class Version {
  /** VersionType ordinal of RELEASE in ViaVersion (CLASSIC, ALPHA_INITIAL, ALPHA_LATER, BETA_INITIAL, BETA_LATER, RELEASE_INITIAL, RELEASE, SPECIAL). */
        static final int RELEASE = 6;
        private final int type;
        private final int id;
        private final String name;

        Version(int type, int id, String name) {
            this.type = type;
            this.id = id;
            this.name = name;
        }

        public int getVersion() {
            return this.id;
        }

        public String getName() {
            return this.name;
        }

        private int compare(Version other) {
            if (this.type != other.type) {
                return Integer.compare(this.type, other.type);
            }
            return Integer.compare(this.id, other.id);
        }

        public boolean newerThanOrEqualTo(Version other) {
            return this.compare(other) >= 0;
        }

        public boolean newerThan(Version other) {
            return this.compare(other) > 0;
        }

        public boolean olderThanOrEqualTo(Version other) {
            return this.compare(other) <= 0;
        }

        public boolean olderThan(Version other) {
            return this.compare(other) < 0;
        }

        public boolean equalTo(Version other) {
            return this.compare(other) == 0;
        }

        public boolean betweenInclusive(Version min, Version max) {
            return this.newerThanOrEqualTo(min) && this.olderThanOrEqualTo(max);
        }

        @Override
        public String toString() {
            return this.name;
        }

        private static Version release(int id, String name) {
            return new Version(RELEASE, id, name);
        }

  // protocol ids as registered by ViaVersion 5.x (verified against viaversion-common 5.7.2)
        public static final Version v1_7_6 = release(5, "1.7.6-1.7.10");
        public static final Version v1_8 = release(47, "1.8.x");
        public static final Version v1_9 = release(107, "1.9");
        public static final Version v1_11_1 = release(316, "1.11.1-1.11.2");
        public static final Version v1_12_2 = release(340, "1.12.2");
        public static final Version v1_13 = release(393, "1.13");
        public static final Version v1_14 = release(477, "1.14");
        public static final Version v1_15 = release(573, "1.15");
        public static final Version v1_15_2 = release(578, "1.15.2");
        public static final Version v1_16 = release(735, "1.16");
        public static final Version v1_16_4 = release(754, "1.16.4-1.16.5");
        public static final Version v1_17 = release(755, "1.17");
        public static final Version v1_18_2 = release(758, "1.18.2");
        public static final Version v1_19 = release(759, "1.19");
        public static final Version v1_20_5 = release(766, "1.20.5-1.20.6");
        public static final Version v1_21 = release(767, "1.21-1.21.1");
        public static final Version v1_21_2 = release(768, "1.21.2-1.21.3");
        public static final Version v1_21_4 = release(769, "1.21.4");
        public static final Version v1_21_5 = release(770, "1.21.5");
        public static final Version v1_21_6 = release(771, "1.21.6");
        public static final Version v1_21_9 = release(773, "1.21.9-1.21.10");
        public static final Version v1_21_11 = release(774, "1.21.11");
  /** The game's own protocol (no translation). */
        public static final Version NATIVE = release(SharedConstants.RELEASE_NETWORK_PROTOCOL_VERSION, SharedConstants.getCurrentVersion().name());
    }

  /** True when ViaFabricPlus is installed (it may still be set to the native version). */
    public static boolean isViaFabricPlusPresent() {
        return VFP_PRESENT;
    }

  /** True when packets are actually translated to another protocol. */
    public static boolean isTranslating() {
        return !targetVersion().equalTo(Version.NATIVE);
    }

  /** Cached target version (connection it was read for, the raw ViaVersion object, the converted value, read time). */
    private record Cached(Object connection, Object raw, Version version, long readAt) {
    }

    private static volatile Cached cached;
  /** Re-read at most this often per connection: ViaFabricPlus auto-detect can settle the version after login. */
    private static final long REFRESH_MS = 1000L;

  /**
  * The server's protocol version. Called from dozens of places every tick and frame; the ViaFabricPlus reflection call
  * and the conversion run at most once per second per connection ( reads it the same way, but through a
  * compiled-in compatibility class).
  */
    public static Version targetVersion() {
        Minecraft mc = Minecraft.getInstance();
        Object connection = mc.getConnection();
        if (mc.hasSingleplayerServer() || connection == null || !VFP_PRESENT || vfpBroken) {
            return Version.NATIVE;
        }
        long now = System.currentTimeMillis();
        Cached c = cached;
        if (c != null && c.connection == connection && now - c.readAt < REFRESH_MS) {
            return c.version;
        }
        try {
            Object raw = readVfpTargetVersion();
            Version version;
            if (raw == null) {
                version = Version.NATIVE;
            } else if (c != null && c.raw == raw) {
                version = c.version;
            } else {
                version = Via.convert(raw);
            }
            cached = new Cached(connection, raw, version, now);
            return version;
        } catch (Throwable t) {
            vfpBroken = true;
            return Version.NATIVE;
        }
    }

    private static Object readVfpTargetVersion() throws ReflectiveOperationException {
        if (vfpApi == null || vfpTargetVersion == null) {
            Class<?> entry = Class.forName("com.viaversion.viafabricplus.ViaFabricPlus");
            Object api;
            try {
                api = entry.getMethod("api").invoke(null); // 5.x
            } catch (NoSuchMethodException e) {
                api = entry.getMethod("getImpl").invoke(null); // 4.x
            }
            Method target;
            try {
                target = api.getClass().getMethod("targetVersion");
            } catch (NoSuchMethodException e) {
                target = api.getClass().getMethod("getTargetVersion");
            }
            target.setAccessible(true);
            vfpTargetVersion = target;
            vfpApi = api;
        }
        return vfpTargetVersion.invoke(vfpApi);
    }

    private static Object vfpApi() {
        try {
            readVfpTargetVersion();
            return vfpApi;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean classPresent(String name) {
        try {
            Class.forName(name, false, ProtocolUtil.class.getClassLoader());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

  // ---- ViaFabricPlus container action ids (1.8 Container.transactionID); 0 without ViaFabricPlus ----

    private static final Map<Class<?>, Method[]> ACTION_ID_METHODS = new ConcurrentHashMap<>();

    private static Method[] actionIdMethods(AbstractContainerMenu container) {
        return ACTION_ID_METHODS.computeIfAbsent(container.getClass(), c -> {
            try {
                return new Method[]{c.getMethod("viaFabricPlus$getActionId"), c.getMethod("viaFabricPlus$incrementAndGetActionId")};
            } catch (NoSuchMethodException e) {
                return new Method[0];
            }
        });
    }

  /** ViaFabricPlus' last action number for this container (1.16.4- servers), 0 if unavailable. */
    public static short actionId(AbstractContainerMenu container) {
        return invokeActionId(container, 0);
    }

    public static short incrementAndGetActionId(AbstractContainerMenu container) {
        return invokeActionId(container, 1);
    }

    private static short invokeActionId(AbstractContainerMenu container, int which) {
        if (!VFP_PRESENT || container == null) {
            return 0;
        }
        Method[] methods = actionIdMethods(container);
        if (methods.length < 2) {
            return 0;
        }
        try {
            return (Short) methods[which].invoke(container);
        } catch (Throwable t) {
            return 0;
        }
    }

  /** 1.8 C16PacketClientStatus(OPEN_INVENTORY_ACHIEVEMENT): 1.9+ clients never send it; only meaningful for ≤1.8 servers. */
    public static void sendLegacyOpenInventory() {
        if (isOlderThanOrEqual1_8() && VFP_PRESENT) {
            try {
                Via.sendLegacyOpenInventory();
            } catch (Throwable ignored) {
            }
        }
    }

  /**
  * 1.21.5 及以下服务端的 PLAYER_COMMAND START/STOP_SNEAKING。
  * 1.21.6+ 客户端没有这个包（潜行随 PlayerInput 发），经 ViaFabricPlus 写成 1.21.5 的包再往下翻译；原生服务端不发。
  */
    public static void sendLegacySneak(boolean sneaking) {
        if (VFP_PRESENT && isTranslating() && targetVersion().olderThanOrEqualTo(Version.v1_21_5)) {
            try {
                Via.sendSneak1_21_5(sneaking);
            } catch (Throwable ignored) {
            }
        }
    }

  /**
  * ChestStealer window resync for translated servers (see ChestStealer.sendResyncClick).
  * @return true if sent through ViaFabricPlus, false if the caller must send the native packet
  */
    public static boolean sendLegacyResyncClick(AbstractContainerMenu container, ItemStack carried, short[] actionOut) {
        if (!VFP_PRESENT || !isTranslating()) {
            return false;
        }
        Version target = targetVersion();
        try {
            if (target.olderThanOrEqualTo(Version.v1_16_4)) {
                short id = incrementAndGetActionId(container);
                if (Via.sendClick1_16(container.containerId, id, carried)) {
                    actionOut[0] = id;
                    return true;
                }
            } else if (target.olderThanOrEqualTo(Version.v1_21_4)) {
                return Via.sendClick1_21_4(container.containerId, carried);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

  /** 1.17 – 1.21.4 via ViaFabricPlus: a click can be written straight into the 1.21.4 protocol (see {@link #sendLegacyCarriedClick}). */
    public static boolean canSendLegacyCarriedClick() {
        if (!VFP_PRESENT || !isTranslating()) {
            return false;
        }
        Version target = targetVersion();
        return target.newerThanOrEqualTo(Version.v1_17) && target.olderThanOrEqualTo(Version.v1_21_4);
    }

  /**
  * Sends an already predicted click whose carried item is the item that was in the clicked slot before the click,
  * the way a 1.8 client through ViaBackwards (ViaMCP) sends it. Server-side ViaVersion (1.17 client on a 1.16.4- server)
  * turns the carried item into the old "clicked item", and the old server compares that with the slot before the click:
  * the real carried item (what this client sends) mismatches on every merge into an existing stack, the server rejects
  * the click and drops all following clicks until the ping/pong round trip finishes. Native 1.17+ servers treat the
  * carried item as a hint and just send a cursor correction.
  *
  * @return true if sent, false if the caller must send the normal packet
  */
    public static boolean sendLegacyCarriedClick(int containerId, int stateId, int slot, int button, int mode,
                                                 Map<Integer, ItemStack> changed, ItemStack carried) {
        if (!canSendLegacyCarriedClick()) {
            return false;
        }
        try {
            return Via.sendFullClick1_21_4(containerId, stateId, slot, button, mode, changed, carried);
        } catch (Throwable t) {
            return false;
        }
    }

  /** Everything that links ViaVersion / ViaFabricPlus classes. Loaded only when ViaFabricPlus is present. */
    static final class Via {
        private Via() {
        }

        static Version convert(Object raw) {
            com.viaversion.viaversion.api.protocol.version.ProtocolVersion v = (com.viaversion.viaversion.api.protocol.version.ProtocolVersion) raw;
            if (v.getVersion() < 0) { // auto detect / unknown
                return Version.NATIVE;
            }
            return new Version(v.getVersionType().ordinal(), v.getVersion(), v.getName());
        }

        static com.viaversion.viaversion.api.connection.UserConnection userConnection() {
            Object api = vfpApi();
            if (api == null) {
                return null;
            }
            for (String name : new String[]{"userConnection", "getPlayNetworkUserConnection"}) {
                try {
                    Method m = api.getClass().getMethod(name);
                    return (com.viaversion.viaversion.api.connection.UserConnection) m.invoke(api);
                } catch (ReflectiveOperationException ignored) {
                }
            }
            return null;
        }

        static com.viaversion.viaversion.api.minecraft.item.Item translateItem(ItemStack stack, com.viaversion.viaversion.api.protocol.version.ProtocolVersion version) {
            Object api = vfpApi();
            if (api == null) {
                return null;
            }
            try {
                Object conversions = api.getClass().getMethod("conversions").invoke(api);
                Method m = conversions.getClass().getMethod("translateItem", ItemStack.class, com.viaversion.viaversion.api.protocol.version.ProtocolVersion.class);
                m.setAccessible(true);
                return (com.viaversion.viaversion.api.minecraft.item.Item) m.invoke(conversions, stack, version);
            } catch (ReflectiveOperationException e) {
                try {
                    Method m = api.getClass().getMethod("translateItem", ItemStack.class, com.viaversion.viaversion.api.protocol.version.ProtocolVersion.class);
                    return (com.viaversion.viaversion.api.minecraft.item.Item) m.invoke(api, stack, version);
                } catch (ReflectiveOperationException e2) {
                    return null;
                }
            }
        }

  /**
  * scheduleSendToServer(X) starts after protocol X of this connection's pipeline and throws NoSuchElementException
  * (asynchronously, on the event loop) when X is not in it. ViaFabricPlus' own click writer
  * (MixinMultiPlayerGameMode 1.21.4 / 1.16.4) uses these same ViaVersion classes.
  */
        static boolean inPipeline(com.viaversion.viaversion.api.connection.UserConnection connection,
                                  Class<? extends com.viaversion.viaversion.api.protocol.Protocol> protocol) {
            return connection.getProtocolInfo().getPipeline().contains(protocol);
        }

        static void sendLegacyOpenInventory() throws Exception {
            com.viaversion.viaversion.api.connection.UserConnection connection = userConnection();
            if (connection == null) {
                return;
            }
            com.viaversion.viaversion.api.protocol.packet.PacketWrapper wrapper = com.viaversion.viaversion.api.protocol.packet.PacketWrapper.create(
                com.viaversion.viaversion.protocols.v1_8to1_9.packet.ServerboundPackets1_8.CLIENT_COMMAND, connection);
            wrapper.write(com.viaversion.viaversion.api.type.Types.VAR_INT, 2);
            wrapper.scheduleSendToServerRaw();
        }

  /** Slot -1 performs no action, even with a nonempty cursor; -999 would drop the carried item. */
        static boolean sendClick1_16(int containerId, short actionId, ItemStack carried) throws Exception {
            com.viaversion.viaversion.api.connection.UserConnection connection = userConnection();
            com.viaversion.viaversion.api.minecraft.item.Item item = translateItem(carried, com.viaversion.viaversion.api.protocol.version.ProtocolVersion.v1_16_4);
            if (connection == null || !inPipeline(connection, com.viaversion.viaversion.protocols.v1_16_4to1_17.Protocol1_16_4To1_17.class)) {
                return false;
            }
            com.viaversion.viaversion.api.protocol.packet.PacketWrapper click = com.viaversion.viaversion.api.protocol.packet.PacketWrapper.create(
                com.viaversion.viaversion.protocols.v1_16_1to1_16_2.packet.ServerboundPackets1_16_2.CONTAINER_CLICK, connection);
            click.write(com.viaversion.viaversion.api.type.Types.BYTE, (byte) containerId);
            click.write(com.viaversion.viaversion.api.type.Types.SHORT, (short) -1);
            click.write(com.viaversion.viaversion.api.type.Types.BYTE, (byte) 0);
            click.write(com.viaversion.viaversion.api.type.Types.SHORT, actionId);
            click.write(com.viaversion.viaversion.api.type.Types.VAR_INT, 0); // PICKUP
            click.write(com.viaversion.viaversion.api.type.Types.ITEM1_13_2, item);
            click.scheduleSendToServer(com.viaversion.viaversion.protocols.v1_16_4to1_17.Protocol1_16_4To1_17.class);
            return true;
        }

  /** 1.21.4 click packet with stateId -1 (server answers with a full window resend). */
        static boolean sendClick1_21_4(int containerId, ItemStack carried) throws Exception {
            com.viaversion.viaversion.api.connection.UserConnection connection = userConnection();
            if (connection == null || !inPipeline(connection, com.viaversion.viaversion.protocols.v1_21_4to1_21_5.Protocol1_21_4To1_21_5.class)) {
                return false;
            }
            com.viaversion.viaversion.api.minecraft.item.Item item = translateItem(carried, com.viaversion.viaversion.api.protocol.version.ProtocolVersion.v1_21_4);
            com.viaversion.viaversion.api.protocol.packet.PacketWrapper click = com.viaversion.viaversion.api.protocol.packet.PacketWrapper.create(
                com.viaversion.viaversion.protocols.v1_21_2to1_21_4.packet.ServerboundPackets1_21_4.CONTAINER_CLICK, connection);
            click.write(com.viaversion.viaversion.api.type.Types.VAR_INT, containerId);
            click.write(com.viaversion.viaversion.api.type.Types.VAR_INT, -1);
            click.write(com.viaversion.viaversion.api.type.Types.SHORT, (short) -1);
            click.write(com.viaversion.viaversion.api.type.Types.BYTE, (byte) 0);
            click.write(com.viaversion.viaversion.api.type.Types.VAR_INT, 0); // PICKUP
            click.write(com.viaversion.viaversion.api.type.Types.VAR_INT, 0);
            click.write(com.viaversion.viaversion.api.type.types.version.VersionedTypes.V1_21_4.item, item);
            click.scheduleSendToServer(com.viaversion.viaversion.protocols.v1_21_4to1_21_5.Protocol1_21_4To1_21_5.class);
            return true;
        }

        static boolean sendFullClick1_21_4(int containerId, int stateId, int slot, int button, int mode,
                                           Map<Integer, ItemStack> changed, ItemStack carried) throws Exception {
            com.viaversion.viaversion.api.connection.UserConnection connection = userConnection();
            if (connection == null || !inPipeline(connection, com.viaversion.viaversion.protocols.v1_21_4to1_21_5.Protocol1_21_4To1_21_5.class)) {
                return false;
            }
            com.viaversion.viaversion.api.protocol.version.ProtocolVersion v = com.viaversion.viaversion.api.protocol.version.ProtocolVersion.v1_21_4;
  // Empty stacks must be translated too (ViaFabricPlus gives an empty Item): the 1.21.4 item handler NPEs on null,
  // on the event loop, and the click is silently lost.
            com.viaversion.viaversion.api.minecraft.item.Item carriedItem = translateItem(carried, v);
            if (carriedItem == null) {
                return false;
            }
            java.util.List<Map.Entry<Integer, com.viaversion.viaversion.api.minecraft.item.Item>> items = new java.util.ArrayList<>();
            for (Map.Entry<Integer, ItemStack> entry : changed.entrySet()) {
                com.viaversion.viaversion.api.minecraft.item.Item item = translateItem(entry.getValue(), v);
                if (item == null) {
                    return false;
                }
                items.add(new java.util.AbstractMap.SimpleEntry<>(entry.getKey(), item));
            }
            com.viaversion.viaversion.api.protocol.packet.PacketWrapper click = com.viaversion.viaversion.api.protocol.packet.PacketWrapper.create(
                com.viaversion.viaversion.protocols.v1_21_2to1_21_4.packet.ServerboundPackets1_21_4.CONTAINER_CLICK, connection);
            click.write(com.viaversion.viaversion.api.type.Types.VAR_INT, containerId);
            click.write(com.viaversion.viaversion.api.type.Types.VAR_INT, stateId);
            click.write(com.viaversion.viaversion.api.type.Types.SHORT, (short) slot);
            click.write(com.viaversion.viaversion.api.type.Types.BYTE, (byte) button);
            click.write(com.viaversion.viaversion.api.type.Types.VAR_INT, mode);
            click.write(com.viaversion.viaversion.api.type.Types.VAR_INT, items.size());
            for (Map.Entry<Integer, com.viaversion.viaversion.api.minecraft.item.Item> entry : items) {
                click.write(com.viaversion.viaversion.api.type.Types.SHORT, entry.getKey().shortValue());
                click.write(com.viaversion.viaversion.api.type.types.version.VersionedTypes.V1_21_4.item, entry.getValue());
            }
            click.write(com.viaversion.viaversion.api.type.types.version.VersionedTypes.V1_21_4.item, carriedItem);
            click.scheduleSendToServer(com.viaversion.viaversion.protocols.v1_21_4to1_21_5.Protocol1_21_4To1_21_5.class);
            return true;
        }

        static void sendSneak1_21_5(boolean sneaking) throws Exception {
            com.viaversion.viaversion.api.connection.UserConnection connection = userConnection();
            if (connection == null || net.minecraft.client.Minecraft.getInstance().player == null) {
                return;
            }
            com.viaversion.viaversion.api.protocol.packet.PacketWrapper wrapper = com.viaversion.viaversion.api.protocol.packet.PacketWrapper.create(
                com.viaversion.viaversion.protocols.v1_21_4to1_21_5.packet.ServerboundPackets1_21_5.PLAYER_COMMAND, connection);
            wrapper.write(com.viaversion.viaversion.api.type.Types.VAR_INT, net.minecraft.client.Minecraft.getInstance().player.getId());
            wrapper.write(com.viaversion.viaversion.api.type.Types.VAR_INT, sneaking ? 0 : 1); // 0 = START_SNEAKING, 1 = STOP_SNEAKING
            wrapper.write(com.viaversion.viaversion.api.type.Types.VAR_INT, 0);
            wrapper.scheduleSendToServer(com.viaversion.viaversion.protocols.v1_21_5to1_21_6.Protocol1_21_5To1_21_6.class);
        }
    }

    public static boolean isOlderThanOrEqual1_8() {
        return targetVersion().olderThanOrEqualTo(Version.v1_8);
    }

    public static boolean isEqual1_8() {
        return targetVersion().equalTo(Version.v1_8);
    }

    public static boolean isOlderThanOrEquals1_7_10() {
        return targetVersion().olderThanOrEqualTo(Version.v1_7_6);
    }

    public static boolean isNewerThanOrEqual1_9() {
        return targetVersion().newerThanOrEqualTo(Version.v1_9);
    }

    public static boolean isNewerThanOrEquals1_16() {
        return targetVersion().newerThanOrEqualTo(Version.v1_16);
    }

    public static boolean isOlderThanOrEqual1_12_2() {
        return targetVersion().olderThanOrEqualTo(Version.v1_12_2);
    }

    public static boolean isOlderThanOrEqual1_15_2() {
        return targetVersion().olderThanOrEqualTo(Version.v1_15_2);
    }

    public static boolean isOlderThan1_21() {
        return targetVersion().olderThan(Version.v1_21);
    }

    public static boolean isNewerThanOrEquals1_21_5() {
        return targetVersion().newerThanOrEqualTo(Version.v1_21_5);
    }

    public static boolean isBlocksAttacksExisting() {
        return isOlderThanOrEqual1_8() || isNewerThanOrEquals1_21_5();
    }

    public static boolean isEqual1_21_4() {
        return targetVersion().equalTo(Version.v1_21_4);
    }

    public static boolean isNewerThanOrEquals1_21_6() {
        return targetVersion().newerThanOrEqualTo(Version.v1_21_6);
    }

    public static boolean isNewerThanOrEquals1_21_9() {
        return targetVersion().newerThanOrEqualTo(Version.v1_21_9);
    }

    public static boolean isOlderThanOrEquals1_21_11() {
        return targetVersion().olderThanOrEqualTo(Version.v1_21_11);
    }

    public static boolean isOlderThanOrEqual1_11_1() {
        return targetVersion().olderThanOrEqualTo(Version.v1_11_1);
    }
}
