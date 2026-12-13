package wtf.moonlight.protocol.heypixel;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import wtf.moonlight.protocol.heypixel.id1.Id1Crypto;
import wtf.moonlight.protocol.heypixel.id1.Id1Evidence;
import wtf.moonlight.protocol.heypixel.id1.Id1PacketBuilder;
import wtf.moonlight.protocol.heypixel.id1.Id1Payload;
import wtf.moonlight.protocol.heypixel.id1.Id1Signature;
import wtf.moonlight.protocol.heypixel.id1.Id1Subtype;

/**
 * 把 ID1 的各个部件接到运行时上，是模块启用时唯一需要调用的装配入口。
 *
 * <p>装配三件事：</p>
 * <ol>
 *   <li>摘要实现（{@link Id1Signature}）与加密实现（{@link Id1Crypto}）。加密口令此时为空，
 *       每个挑战到达时用挑战值覆盖。</li>
 *   <li>组包器：证据采样用"保留前 N 条"的稳定策略；攻击子类型不做额外派生，
 *       直接用挑战值本身（协议要求该位置是挑战文本的强摘要）。</li>
 *   <li>输入装配函数：挑战 -> 子类型 + 上下文 + 证据负载。</li>
 * </ol>
 *
 * <p>上下文里的本地 UUID 取自会话的 {@code sdkUid}：它既参与 ID1 的排布选择，也参与会话签名，
 * 缺省或非法时不能用空值，可按文本派生一个稳定 UUID（非法 UUID 文本）或临时随机值（字段为空）。</p>
 *
 * <p>疾跑证据按"只保留协议外形"的约定装配：模组、目录、硬件、账号痕迹等位置全部留空，
 * 不上报本机信息。</p>
 */
public final class HeyPixelId1Wiring {
    private HeyPixelId1Wiring() {
    }

    public static void configure(HeyPixelProtocolRuntime runtime) {
        Id1Crypto crypto = new Id1Crypto(null);
        Id1Signature signature = new Id1Signature();
        Id1PacketBuilder builder = new Id1PacketBuilder(
            signature,
            crypto,
            Id1PacketBuilder.EvidenceSampler.preserveOrder(),
            challengeValue -> challengeValue);

        runtime.configureId1(builder, (challenge, session) -> {
            // 挑战值同时是 ID1 的加密口令，必须在本包发送前覆盖。
            crypto.setKeyString(challenge.challengeValue());

            Id1Subtype subtype = Id1Subtype.parse(challenge.subtypeName());
            UUID localUuid = localUuidOf(session.sdkUid());
            Id1PacketBuilder.Context context =
                new Id1PacketBuilder.Context(localUuid, System.currentTimeMillis());

            Id1Payload payload = switch (subtype) {
                case SPRINT -> new Id1Payload.Sprint(emptySprintEnvironment());
                case SNEAK -> new Id1Payload.Sneak(new Id1Evidence.Sneak(0, List.of()));
                case SWIM -> new Id1Payload.Swim(new Id1Evidence.Swim(0, Map.of()));
                case ATTACK -> Id1Payload.Attack.INSTANCE;
            };
            return new HeyPixelProtocolRuntime.Id1BuildInput(subtype, context, payload);
        });
    }

    /**
     * 解析会话里的本地 UUID：合法 UUID 直接用；非法文本按 UTF-8 字节派生同名 UUID（同一账号稳定）；
     * 字段为空时只能临时随机，此时该次排布选择不保证与服务端预期一致。
     */
    private static UUID localUuidOf(String sdkUid) {
        if (sdkUid == null || sdkUid.isBlank()) return UUID.randomUUID();
        try {
            return UUID.fromString(sdkUid.trim());
        } catch (IllegalArgumentException ignored) {
            return UUID.nameUUIDFromBytes(sdkUid.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** 空环境：字段槽位必须占满（null 会写成 nil），但不上报任何本机信息。 */
    private static Id1Evidence.SprintEnvironment emptySprintEnvironment() {
        return new Id1Evidence.SprintEnvironment(
            List.of(), "", "", null, null, null, null, null, null, List.of());
    }
}
