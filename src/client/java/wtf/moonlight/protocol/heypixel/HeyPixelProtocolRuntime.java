package wtf.moonlight.protocol.heypixel;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;
import wtf.moonlight.protocol.heypixel.codec.S2CDecoder;
import wtf.moonlight.protocol.heypixel.codec.S2CPacket;
import wtf.moonlight.protocol.heypixel.id1.Id1PacketBuilder;
import wtf.moonlight.protocol.heypixel.id1.Id1Payload;
import wtf.moonlight.protocol.heypixel.id1.Id1Subtype;
import wtf.moonlight.protocol.heypixel.session.HostNames;
import wtf.moonlight.protocol.heypixel.session.ProtocolRuleCache;
import wtf.moonlight.protocol.heypixel.session.ProtocolSessionProvider;
import wtf.moonlight.protocol.heypixel.session.ProtocolSessionSnapshot;
import wtf.moonlight.protocol.heypixel.session.ProtocolTraceLogger;

/**
 * 协议运行时的门面：负责"该不该启用、当前该处于什么状态、收到包交给谁"。
 *
 * <p>它不解析任何字段，只做四件事：</p>
 * <ol>
 *   <li><b>目标判定</b>：只有连接到白名单主机、且玩家与世界都已就绪时才工作；
 *       白名单支持 {@code *.example.com} 这种通配写法。</li>
 *   <li><b>会话切换</b>：连接对象或主机名一变，立刻丢弃上一个服务端的挑战与规则缓存，
 *       避免把 A 服的规则带到 B 服。</li>
 *   <li><b>下行分派</b>：把包交给 {@link S2CDecoder}，结果并入 {@link ProtocolRuleCache}，
 *       遇到挑战则走 ID1 应答流程。</li>
 *   <li><b>上行出口</b>：{@link #sendBusinessPacket(byte[], int, String)} 是唯一的上行发送点，
 *       统一做长度上限、观察模式、会话有效性三道闸门并写 trace。</li>
 * </ol>
 *
 * <p>状态字符串会直接显示在模块标签上，并被自动化测试断言（如切世界后必须回到 {@code Idle}），
 * 因此取值固定为：{@code Idle} / {@code Observe} / {@code HeyPixel} / {@code Session required} /
 * {@code ID1 sent}。</p>
 *
 * <p>所有状态都在 Minecraft 客户端线程上访问。</p>
 */
public final class HeyPixelProtocolRuntime {
    /** 协议承载的 Fabric 通道。 */
    public static final Identifier MAIN_CHANNEL = HeyPixelPayload.TYPE.id();

    /** 单包上行硬上限：与 {@link HeyPixelPayload#SERVERBOUND_CODEC} 的通道限制一致。 */
    private static final int MAX_UPLINK_BYTES = 32_767;
    /** 默认白名单：主域 + 其子域。 */
    private static final String DEFAULT_HOSTS = "pc.bjdmc.net,*.bjdmc.net";

    private final Minecraft minecraft;
    private final ProtocolSessionProvider sessions;
    private final ProtocolTraceLogger trace;
    private final ProtocolRuleCache rules = new ProtocolRuleCache();
    private boolean enabled;
    private boolean observeOnly;
    private boolean allowLiveSend = true;
    private String enabledHosts = DEFAULT_HOSTS;
    private String lastHost = "";
    private ClientPacketListener lastConnection;
    private String status = "Idle";
    private Id1PacketBuilder id1Builder;
    private BiFunction<S2CPacket.Challenge, ProtocolSessionSnapshot, Id1BuildInput> id1Input;

    public HeyPixelProtocolRuntime(Minecraft minecraft, Path configDirectory) {
        this.minecraft = minecraft;
        this.sessions = new ProtocolSessionProvider(configDirectory);
        this.trace = new ProtocolTraceLogger(configDirectory.resolve("protocol-trace"));
    }

    public void start() {
        resetSession();
        enabled = true;
        trace.log("runtime-start", null, null, Map.of("observeOnly", observeOnly));
    }

    public void stop() {
        if (enabled) trace.log("runtime-stop", null, null, Map.of());
        enabled = false;
        resetSession();
        id1Builder = null;
        id1Input = null;
    }

    /** 应用模块设置；白名单变化等价于换服，必须清空上一份服务端状态。 */
    public void configure(String hosts, boolean traceEnabled, boolean observeOnly, boolean allowLiveSend) {
        String nextHosts = hosts == null ? "" : hosts;
        if (!nextHosts.equals(enabledHosts)) resetSession();
        enabledHosts = nextHosts;
        trace.setEnabled(traceEnabled);
        this.observeOnly = observeOnly;
        this.allowLiveSend = allowLiveSend;
    }

    /**
     * 注入 ID1 组包器与其输入装配函数。
     *
     * <p>装配函数在每次挑战到达时被调用，负责把挑战和会话转换成"子类型 + 上下文 + 证据负载"；
     * 组包器负责编码、加密与按 UUID 排布组帧。</p>
     */
    public void configureId1(Id1PacketBuilder builder,
        BiFunction<S2CPacket.Challenge, ProtocolSessionSnapshot, Id1BuildInput> input) {
        id1Builder = builder;
        id1Input = input;
    }

    /** 每 tick 刷新连接归属与状态标签；不发送任何东西。 */
    public void tick() {
        if (!enabled) return;
        updateConnection();
        if (!isActiveForCurrentServer()) {
            status = "Idle";
        } else if (observeOnly || !allowLiveSend) {
            status = "Observe";
        } else if (!status.equals("Session required") && !status.equals("ID1 sent")) {
            status = "HeyPixel";
        }
    }

    /** 清空服务端数据；即使马上重连到同一主机也属于新会话，因此必须调用。 */
    public void resetSession() {
        lastHost = "";
        lastConnection = null;
        rules.reset();
        status = "Idle";
    }

    private void updateConnection() {
        String host = currentHost();
        ClientPacketListener connection = minecraft.getConnection();
        if (connection != lastConnection || !host.equals(lastHost)) {
            rules.reset();
            status = "Idle";
            lastHost = host;
            lastConnection = connection;
            trace.log("server-change", null, null, Map.of("target", matchesTargetHost(host)));
        }
    }

    /** 处理一个下行包：解码 -> 并入缓存 -> 记录 trace -> 需要时构造 ID1。 */
    public void handle(HeyPixelPayload packet) {
        if (!enabled) return;
        updateConnection();
        if (!isActiveForCurrentServer()) return;
        try {
            S2CDecoder.Decoded decoded = S2CDecoder.decode(packet.data());
            S2CPacket event = decoded.packet();
            rules.record(event);
            trace.log("s2c-dispatch", MAIN_CHANNEL.toString(), decoded.packetId(),
                Map.of("length", decoded.payloadLength(), "kind", event.kind()));
            if (event instanceof S2CPacket.Challenge challenge) {
                handleChallenge(challenge);
            }
        } catch (RuntimeException error) {
            // 异常消息里可能含服务端可控内容或挑战材料，只记类型名。
            trace.log("s2c-error", MAIN_CHANNEL.toString(), null,
                Map.of("error", error.getClass().getSimpleName()));
        }
    }

    /**
     * 唯一的上行发送点。
     *
     * <p>四道闸门依次是：目标服匹配、长度不超过通道上限、非观察模式、本地会话仍有效。
     * 会话失效时把状态置为 {@code Session required}，让用户知道需要重新登录启动器写会话。</p>
     */
    public boolean sendBusinessPacket(byte[] wire, int packetId, String trigger) {
        if (!isActiveForCurrentServer() || wire == null || wire.length > MAX_UPLINK_BYTES) return false;
        if (observeOnly || !allowLiveSend) return false;
        if (sessions.loadValid(currentHost()).isEmpty()) {
            status = "Session required";
            return false;
        }
        minecraft.getConnection().send(new ServerboundCustomPayloadPacket(new HeyPixelPayload(wire)));
        trace.log("c2s-send", MAIN_CHANNEL.toString(), packetId,
            Map.of("length", wire.length, "trigger", trigger));
        return true;
    }

    public boolean isActiveForCurrentServer() {
        return enabled && minecraft.getConnection() != null && minecraft.player != null
            && minecraft.level != null && matchesTargetHost(currentHost());
    }

    public String status() {
        return status;
    }

    public ProtocolRuleCache rules() {
        return rules;
    }

    /**
     * 挑战应答流程：读取本地会话 -> 装配 ID1 输入 -> 组包发送。
     *
     * <p>观察模式或会话/装配函数缺失时直接返回；后者会记录一次
     * {@code id1-provider-blocked}，把"缺哪一块"写进 trace，避免只看到状态停在需要会话。</p>
     */
    private void handleChallenge(S2CPacket.Challenge challenge) {
        if (observeOnly || !allowLiveSend) return;
        Optional<ProtocolSessionSnapshot> session = sessions.loadValid(currentHost());
        if (session.isEmpty() || id1Builder == null || id1Input == null) {
            status = "Session required";
            trace.log("id1-provider-blocked", MAIN_CHANNEL.toString(), 1,
                Map.of("session", session.isPresent(), "builder", id1Builder != null,
                    "input", id1Input != null));
            return;
        }
        Id1BuildInput input = id1Input.apply(challenge, session.get());
        Id1PacketBuilder.Challenge request = new Id1PacketBuilder.Challenge(challenge.packetUuid(),
            challenge.payloadLong(), input.subtype(), challenge.challengeValue());
        byte[] wire = id1Builder.buildPacket(request, input.context(), input.payload());
        if (sendBusinessPacket(wire, 1, "S2C_ID101")) status = "ID1 sent";
    }

    /** 白名单匹配：支持精确主机与 {@code *.host} 两种写法，两边都走同一套归一化。 */
    private boolean matchesTargetHost(String host) {
        if (host.isBlank()) return false;
        String normalized = HostNames.normalize(host);
        return Arrays.stream(enabledHosts.split("[,;\\s]+"))
            .map(HostNames::normalize)
            .filter(value -> !value.isBlank())
            .anyMatch(pattern -> pattern.startsWith("*.")
                ? normalized.equals(pattern.substring(2)) || normalized.endsWith(pattern.substring(1))
                : normalized.equals(pattern));
    }

    private String currentHost() {
        var server = minecraft.getCurrentServer();
        return server == null ? "" : HostNames.normalize(server.ip);
    }

    /** ID1 的装配结果：子类型决定字段表，上下文决定排布与写入时刻，负载是证据本体。 */
    public record Id1BuildInput(Id1Subtype subtype, Id1PacketBuilder.Context context, Id1Payload payload) {
    }
}
