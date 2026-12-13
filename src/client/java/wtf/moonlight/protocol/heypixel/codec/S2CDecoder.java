package wtf.moonlight.protocol.heypixel.codec;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.InflaterInputStream;
import wtf.moonlight.protocol.heypixel.wire.MsgPackReader;

/**
 * 下行包解码：按包号查表，把消息体解成 {@link S2CPacket} 记录。
 *
 * <p>服务端下行外壳与上行不同：包体开头是 <b>int32 大端</b>包号（不是 varint），后面紧跟消息体。
 * 因此这里先做一次 unwrap，再按包号分派。</p>
 *
 * <p>解码器表只登记"有确定结构"的包号；JSON 状态包与不透明包按集合判定，其余一律落到
 * {@link S2CPacket.Unsupported}。所有结构化解码都要求把消息体读干净——留下未读字节说明字段表
 * 与服务端版本不一致，此时宁可报错交给日志，也不要把错位字段喂给业务层（错误的坐标或 UUID
 * 会直接导致上报数据被判作弊）。</p>
 */
public final class S2CDecoder {
    @FunctionalInterface
    private interface BodyDecoder {
        S2CPacket decode(byte[] payload);
    }

    /** 包号 -> 结构化解码器。新增下行包时只在这里加一行，分派逻辑不再改动。 */
    private static final Map<Integer, BodyDecoder> TABLE = Map.of(
        PacketIds.S2C_CHALLENGE, S2CDecoder::challenge,
        PacketIds.S2C_RULE_TABLE, S2CDecoder::ruleTable,
        PacketIds.S2C_RULE_UPDATE, S2CDecoder::ruleUpdate,
        PacketIds.S2C_SYNC_TOKEN, S2CDecoder::syncToken
    );

    private S2CDecoder() {
    }

    /** 解码一个完整下行包，返回包号、消息体长度与结构化结果。 */
    public static Decoded decode(byte[] wire) {
        Wrapper wrapper = unwrap(wire);
        int packetId = wrapper.packetId();
        byte[] payload = wrapper.payload();
        BodyDecoder decoder = TABLE.get(packetId);
        S2CPacket packet;
        if (decoder != null) {
            packet = decoder.decode(payload);
        } else if (PacketIds.S2C_JSON_STATE.contains(packetId)) {
            packet = jsonState(packetId, payload);
        } else if (PacketIds.S2C_OPAQUE.contains(packetId)) {
            packet = new S2CPacket.Opaque(packetId, payload);
        } else {
            packet = new S2CPacket.Unsupported(packetId, payload);
        }
        return new Decoded(packetId, payload.length, packet);
    }

    /** 拆出 int32 大端包号与剩余消息体。 */
    public static Wrapper unwrap(byte[] wire) {
        if (wire.length < 4) throw new IllegalArgumentException("S2C wrapper is shorter than int32 id");
        int packetId = (wire[0] & 0xff) << 24 | (wire[1] & 0xff) << 16
            | (wire[2] & 0xff) << 8 | wire[3] & 0xff;
        return new Wrapper(packetId, Arrays.copyOfRange(wire, 4, wire.length));
    }

    private static S2CPacket challenge(byte[] payload) {
        MsgPackReader reader = new MsgPackReader(payload);
        S2CPacket.Challenge result = new S2CPacket.Challenge(
            reader.readUuid(),
            reader.readLong(),
            reader.readString(),
            reader.readString()
        );
        requireFullyConsumed(PacketIds.S2C_CHALLENGE, reader);
        return result;
    }

    private static S2CPacket ruleTable(byte[] payload) {
        MsgPackReader reader = new MsgPackReader(payload);
        int count = reader.readArrayHeader();
        // 双重上界：既是业务上限，也防止伪造的数组头让循环空转到超时。
        if (count < 0 || count > PacketIds.S2C_RULE_LIMIT || count > reader.remaining() / 7) {
            throw new IllegalArgumentException("ID111 rule count exceeds payload bounds");
        }
        List<S2CPacket.RuleTable.Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            rows.add(new S2CPacket.RuleTable.Row(
                reader.readString(),
                reader.readInt(),
                reader.readInt(),
                reader.readString(),
                reader.readString(),
                reader.readString(),
                reader.readString()
            ));
        }
        requireFullyConsumed(PacketIds.S2C_RULE_TABLE, reader);
        return new S2CPacket.RuleTable(rows);
    }

    private static S2CPacket ruleUpdate(byte[] payload) {
        MsgPackReader reader = new MsgPackReader(payload);
        int operation = reader.readInt();
        List<String> entries = new ArrayList<>();
        while (reader.hasRemaining()) entries.add(reader.readString());
        return new S2CPacket.RuleUpdate(operation, entries);
    }

    private static S2CPacket syncToken(byte[] payload) {
        MsgPackReader reader = new MsgPackReader(payload);
        String token = reader.readString();
        requireFullyConsumed(PacketIds.S2C_SYNC_TOKEN, reader);
        return new S2CPacket.SyncToken(token);
    }

    /**
     * 状态 JSON：优先按 zlib 解压，解压失败按原文使用。
     *
     * <p>多读 1 字节是为了区分"刚好到上限"和"超限"；超过 1 MiB 直接判为异常包，
     * 避免压缩炸弹把内存打满。</p>
     */
    private static S2CPacket jsonState(int packetId, byte[] payload) {
        try (InflaterInputStream inflater = new InflaterInputStream(new ByteArrayInputStream(payload))) {
            byte[] inflated = inflater.readNBytes(PacketIds.S2C_JSON_LIMIT + 1);
            if (inflated.length > PacketIds.S2C_JSON_LIMIT) {
                throw new IllegalArgumentException("inflated protocol JSON exceeds 1 MiB");
            }
            return new S2CPacket.JsonState(packetId, new String(inflated, StandardCharsets.UTF_8), true);
        } catch (IOException ignored) {
            return new S2CPacket.JsonState(packetId, new String(payload, StandardCharsets.UTF_8), false);
        }
    }

    private static void requireFullyConsumed(int packetId, MsgPackReader reader) {
        if (reader.hasRemaining()) {
            throw new IllegalArgumentException("S2C ID" + packetId + " left " + reader.remaining()
                + " unread bytes");
        }
    }

    /** 下行外壳拆包结果。 */
    public record Wrapper(int packetId, byte[] payload) {
        public Wrapper {
            payload = payload.clone();
        }

        @Override
        public byte[] payload() {
            return payload.clone();
        }
    }

    /** 一次解码的完整结果：{@code payloadLength} 是消息体长度，用于日志体积统计。 */
    public record Decoded(int packetId, int payloadLength, S2CPacket packet) {
    }
}
