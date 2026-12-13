package wtf.moonlight.protocol.heypixel.id1;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import wtf.moonlight.protocol.heypixel.wire.MsgPackWriter;
import wtf.moonlight.protocol.heypixel.wire.PayloadFramer;

/**
 * ID1 挑战应答的组包器。
 *
 * <p>ID1 是唯一一条"先编码、再加密、再按 UUID 排布变换"的上行链路，顺序不能调换：</p>
 * <pre>
 *   MessagePack 明文
 *     -> AES/GCM 加密（口令取自服务端下发的挑战值）
 *     -> varint(1) + varint(len+1) + UuidLayoutScrambler.apply(...)
 * </pre>
 *
 * <p>明文头部固定五个字段，服务端先按这五个字段定位子类型，再按子类型读剩余字段：</p>
 * <ol>
 *   <li>{@code writerTime}：客户端写入时刻（毫秒）。</li>
 *   <li>本地 UUID 文本：参与排布选择，服务端用它决定用哪种排布还原密文。</li>
 *   <li>子类型编号：单字节，取值见 {@link Id1Subtype}。</li>
 *   <li>挑战 UUID 文本：服务端下发的挑战标识，必须原样回写。</li>
 *   <li>挑战 long：随挑战下发的长整型，同样原样回写。</li>
 * </ol>
 *
 * <p>加密或签名不可用时直接抛错而不是降级：用占位值构造出的包会被服务端判定为伪造，
 * 反而可能污染该账号的会话状态。</p>
 */
public final class Id1PacketBuilder {
    /** ID1 的线上包号。 */
    public static final int PACKET_ID = 1;

    /** 潜行/游泳证据的采样上限：超出部分不写，避免单包超过服务端长度限制。 */
    public static final int SHORT_EVIDENCE_LIMIT = 40;

    private final SignatureProvider signatures;
    private final CryptoTransform crypto;
    private final EvidenceSampler sampler;
    private final AttackValueSource attackValues;

    public Id1PacketBuilder(
        SignatureProvider signatures,
        CryptoTransform crypto,
        EvidenceSampler sampler,
        AttackValueSource attackValues
    ) {
        this.signatures = Objects.requireNonNull(signatures, "signatures");
        this.crypto = Objects.requireNonNull(crypto, "crypto");
        this.sampler = Objects.requireNonNull(sampler, "sampler");
        this.attackValues = Objects.requireNonNull(attackValues, "attackValues");
    }

    /** 组装可直接发送的字节：编码 -> 加密 -> 组帧。 */
    public byte[] buildPacket(Challenge challenge, Context context, Id1Payload payload) {
        byte[] plain = buildPreCrypto(challenge, context, payload);
        if (!crypto.available()) {
            throw new IllegalStateException("ID1 crypto is unavailable; refusing to build a live packet");
        }
        byte[] cipher = Objects.requireNonNull(crypto.transform(plain), "crypto result");
        return PayloadFramer.scrambled(PACKET_ID, cipher, context.localUuid());
    }

    /** 只做明文编码，不加密不组帧；用于本地比对字段表。 */
    public byte[] buildPreCrypto(Challenge challenge, Context context, Id1Payload payload) {
        if (payload.subtype() != challenge.subtype()) {
            throw new IllegalArgumentException("ID1 payload " + payload.subtype()
                + " does not match challenge subtype " + challenge.subtype());
        }
        MsgPackWriter writer = new MsgPackWriter();
        writer.packLong(context.writerTime());
        writer.packString(context.localUuid().toString());
        writer.packByte((byte) challenge.subtype().wireId());
        writer.packString(challenge.packetUuid().toString());
        writer.packLong(challenge.payloadLong());

        switch (payload) {
            case Id1Payload.Sprint sprint -> writeSprint(writer, sprint.environment());
            case Id1Payload.Sneak sneak -> writeSneak(writer, sneak.evidence());
            case Id1Payload.Swim swim -> writeSwim(writer, swim.evidence());
            case Id1Payload.Attack ignored -> writeAttack(writer, challenge.challengeValue());
        }
        return writer.toByteArray();
    }

    /**
     * 疾跑字段表：模组清单（名称/路径/路径摘要）-> 目录与对象图 -> jar 列表（文本/路径摘要各签一次）。
     *
     * <p>模组数组头与 jar 数组头都在元素之前写，服务端按"先头后元素"顺序读。</p>
     */
    private void writeSprint(MsgPackWriter writer, Id1Evidence.SprintEnvironment environment) {
        requireSignatures();
        writer.packArrayHeader(environment.loadedMods().size());
        for (Id1Evidence.Mod mod : environment.loadedMods()) {
            writer.packString(mod.moduleName());
            writer.packString(mod.path());
            writer.packString(signatures.digestPathLike(mod.path()));
        }
        writer.packString(environment.gameDirectory());
        writer.packString(environment.javaHome());
        writer.packValue(environment.cpuInfo());
        writer.packValue(environment.computerSystemInfo());
        writer.packValue(environment.networkInterfaces());
        writer.packValue(environment.diskStores());
        writer.packValue(environment.accountTraces());
        writer.packValue(environment.userProperties());

        writer.packArrayHeader(environment.discoveredJars().size());
        for (String jar : environment.discoveredJars()) {
            writer.packString(signatures.signString(jar));
            writer.packString(signatures.signString(signatures.digestPathLike(jar)));
        }
    }

    /** 潜行字段表：状态码 -> 取值总数（原始条数）-> 采样后的取值数组。 */
    private void writeSneak(MsgPackWriter writer, Id1Evidence.Sneak evidence) {
        List<String> values = sampler.sample(new ArrayList<>(evidence.values()), SHORT_EVIDENCE_LIMIT);
        writer.packInt(evidence.stateCode());
        writer.packInt(evidence.values().size());
        writer.packValue(values);
    }

    /** 游泳字段表：声明键数 -> 实际条数 -> 采样后的 {@code key:value} 文本数组。 */
    private void writeSwim(MsgPackWriter writer, Id1Evidence.Swim evidence) {
        LinkedHashMap<String, String> values = new LinkedHashMap<>(evidence.valuesByKey());
        List<String> keys = sampler.sample(new ArrayList<>(values.keySet()), SHORT_EVIDENCE_LIMIT);
        List<String> samples = keys.stream().map(key -> key + ":" + values.get(key)).toList();
        writer.packInt(evidence.declaredKeyCount());
        writer.packInt(values.size());
        writer.packValue(samples);
    }

    /** 攻击字段表：派生对象的哈希（整型）-> 派生对象文本的摘要（字符串）。 */
    private void writeAttack(MsgPackWriter writer, String challengeValue) {
        requireSignatures();
        Object derived = Objects.requireNonNull(attackValues.derive(challengeValue), "derived attack value");
        writer.packInt(derived.hashCode());
        writer.packString(signatures.signString(derived.toString()));
    }

    private void requireSignatures() {
        if (!signatures.available()) {
            throw new IllegalStateException("ID1 signatures are unavailable; refusing to construct this subtype");
        }
    }

    /** 挑战请求：服务端下发的挑战标识 + 客户端选择的子类型。 */
    public record Challenge(UUID packetUuid, long payloadLong, Id1Subtype subtype, String challengeValue) {
        public Challenge {
            Objects.requireNonNull(packetUuid, "packetUuid");
            Objects.requireNonNull(subtype, "subtype");
        }
    }

    /** 本次组包的上下文：本地 UUID（决定排布）与写入时刻（服务端时序校验用）。 */
    public record Context(UUID localUuid, long writerTime) {
        public Context {
            Objects.requireNonNull(localUuid, "localUuid");
        }
    }

    /** 摘要/签名提供者：路径类用较短摘要，文本类用强摘要。 */
    public interface SignatureProvider {
        boolean available();

        String digestPathLike(String path);

        String signString(String value);
    }

    /** 加密变换：输入明文，输出密文（IV 与认证标签的处理由实现类负责）。 */
    public interface CryptoTransform {
        boolean available();

        byte[] transform(byte[] preCrypto);
    }

    /** 证据采样器：把长列表裁剪到服务端可接受的条数，顺序保持稳定。 */
    public interface EvidenceSampler {
        List<String> sample(List<String> values, int limit);

        /** 保留前 {@code limit} 条的稳定采样，顺序与原始列表一致。 */
        static EvidenceSampler preserveOrder() {
            return (values, limit) -> List.copyOf(values.subList(0, Math.min(values.size(), limit)));
        }
    }

    /** 挑战值派生器：把服务端下发的挑战值转成参与校验的对象。 */
    public interface AttackValueSource {
        Object derive(String challengeValue);
    }
}
