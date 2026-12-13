package wtf.moonlight.protocol.heypixel.codec;

import java.util.List;
import java.util.Objects;
import wtf.moonlight.protocol.heypixel.wire.MsgPackWriter;
import wtf.moonlight.protocol.heypixel.wire.PayloadFramer;

/**
 * 上行消息：每种业务消息一个记录类，自己声明包号并写出消息体。
 *
 * <p>这一层只负责"字段顺序 + 字段形态"，组帧（id/长度前缀）统一交给
 * {@link PayloadFramer}。每个记录类的 javadoc 说明该包在协议里的作用与字段含义：
 * 坐标、角度这类字段的顺序一旦调整，服务端就会读出错误的位姿并触发反作弊。</p>
 *
 * <p>约定：</p>
 * <ul>
 *   <li>{@link MsgPack} 家族的消息体是 MessagePack 文档，{@link #encode()} 由接口统一实现。</li>
 *   <li>{@link RawJson} 的消息体是裸 UTF-8 JSON，自己实现 {@link #encode()}。</li>
 *   <li>时间字段（{@code writerTime}）恒为客户端写入时刻的毫秒值，服务端用它做时序校验，
 *       不参与身份校验，因此允许本地时钟误差。</li>
 * </ul>
 */
public interface C2SMessage {
    /** 线上包号，取值见 {@link PacketIds}。 */
    int id();

    /** 完整的上行字节（含 id 与长度前缀）。 */
    byte[] encode();

    /** 消息体为 MessagePack 文档的上行包。 */
    interface MsgPack extends C2SMessage {
        /** 按协议字段顺序写出消息体，不含 id/长度前缀。 */
        void writeBody(MsgPackWriter writer);

        @Override
        default byte[] encode() {
            return PayloadFramer.messagePack(id(), this::writeBody);
        }
    }

    /**
     * 包号 2：写入时刻 + 一个服务端下发的 long 值（非负时按无符号升位写出）。
     *
     * <p>服务端用第二个 long 与自身签发值比对，判断该客户端会话是否仍在自己维护的窗口内。</p>
     */
    record TimeAndLong(long writerTime, long serverValue) implements MsgPack {
        @Override
        public int id() {
            return PacketIds.C2S_TIME_AND_LONG;
        }

        @Override
        public void writeBody(MsgPackWriter writer) {
            writer.packLong(writerTime).packLong(serverValue);
        }
    }

    /**
     * 包号 3：写入时刻 + 两个状态码。
     *
     * <p>两个状态码均为有符号整数形态（可能为负，走 negative fixint/int8），
     * 服务端按"上一 tick 状态 / 当前 tick 状态"成对读取。</p>
     */
    record TimeAndStatePair(long writerTime, int first, int second) implements MsgPack {
        @Override
        public int id() {
            return PacketIds.C2S_TIME_AND_STATE_PAIR;
        }

        @Override
        public void writeBody(MsgPackWriter writer) {
            writer.packLong(writerTime).packInt(first).packInt(second);
        }
    }

    /**
     * 包号 4：写入时刻 + 字符串列表。
     *
     * <p>线上会连续出现两个数组头：一个声明条数，后面紧跟对整个列表再次编码得到的数组头。
     * 服务端解析器按"先读头、再整体读数组"实现，去掉任一个都会让它少读一层结构而错位，
     * 因此必须原样保留。</p>
     */
    record TimeAndStrings(long writerTime, List<String> values) implements MsgPack {
        public TimeAndStrings {
            values = List.copyOf(values);
        }

        @Override
        public int id() {
            return PacketIds.C2S_TIME_AND_STRING_LIST;
        }

        @Override
        public void writeBody(MsgPackWriter writer) {
            writer.packLong(writerTime);
            writer.packArrayHeader(values.size());
            writer.packValue(values);
        }
    }

    /**
     * 包号 5：使用方块（放置/交互）上报。
     *
     * <p>字段顺序即服务端校验顺序：</p>
     * <ol>
     *   <li>{@code writerTime}：写入时刻。</li>
     *   <li>{@code playerX/Y/Z}：交互瞬间玩家坐标（双精度）。</li>
     *   <li>{@code directionOrdinal}、{@code hitTypeOrdinal}：面向与命中类型的枚举序号。</li>
     *   <li>{@code hitX/Y/Z}：命中点在方块表面上的精确坐标，服务端用它算面朝向。</li>
     *   <li>{@code blockX/Y/Z}：被操作方块的整块坐标（仍以双精度写出）。</li>
     *   <li>{@code inside}：命中点是否落在方块内部（液体/草方块等特例）。</li>
     *   <li>{@code yaw}/{@code pitch}：单精度视角，服务端与命中点做一致性校验。</li>
     *   <li>{@code mainHand}：是否主手。</li>
     * </ol>
     */
    record BlockUse(
        long writerTime,
        double playerX,
        double playerY,
        double playerZ,
        int directionOrdinal,
        int hitTypeOrdinal,
        double hitX,
        double hitY,
        double hitZ,
        double blockX,
        double blockY,
        double blockZ,
        boolean inside,
        float yaw,
        float pitch,
        boolean mainHand
    ) implements MsgPack {
        @Override
        public int id() {
            return PacketIds.C2S_BLOCK_USE;
        }

        @Override
        public void writeBody(MsgPackWriter writer) {
            writer.packLong(writerTime);
            writer.packDouble(playerX);
            writer.packDouble(playerY);
            writer.packDouble(playerZ);
            writer.packInt(directionOrdinal);
            writer.packInt(hitTypeOrdinal);
            writer.packDouble(hitX);
            writer.packDouble(hitY);
            writer.packDouble(hitZ);
            writer.packDouble(blockX);
            writer.packDouble(blockY);
            writer.packDouble(blockZ);
            writer.packBoolean(inside);
            writer.packFloat(yaw);
            writer.packFloat(pitch);
            writer.packBoolean(mainHand);
        }
    }

    /**
     * 包号 6：攻击实体上报。
     *
     * <p>玩家与目标各写一整组位姿，服务端据此复算攻击距离与角度。目标 UUID 用
     * {@link MsgPackWriter#packValue(Object)} 写出而不是 {@code packString}：这里要求标准
     * MessagePack 形态（短 UUID 文本会被压成 fixstr），与协议字段字符串的形态不同。</p>
     */
    record EntityAttack(
        long writerTime,
        String targetUuid,
        int hitTypeOrdinal,
        double hitX,
        double hitY,
        double hitZ,
        int playerPoseOrdinal,
        double playerX,
        double playerY,
        double playerZ,
        float playerYaw,
        float playerPitch,
        int targetPoseOrdinal,
        double targetX,
        double targetY,
        double targetZ,
        float targetYaw,
        float targetPitch
    ) implements MsgPack {
        public EntityAttack {
            Objects.requireNonNull(targetUuid, "targetUuid");
        }

        @Override
        public int id() {
            return PacketIds.C2S_ENTITY_ATTACK;
        }

        @Override
        public void writeBody(MsgPackWriter writer) {
            writer.packLong(writerTime);
            writer.packValue(targetUuid);
            writer.packInt(hitTypeOrdinal);
            writer.packDouble(hitX);
            writer.packDouble(hitY);
            writer.packDouble(hitZ);
            writer.packInt(playerPoseOrdinal);
            writer.packDouble(playerX);
            writer.packDouble(playerY);
            writer.packDouble(playerZ);
            writer.packFloat(playerYaw);
            writer.packFloat(playerPitch);
            writer.packInt(targetPoseOrdinal);
            writer.packDouble(targetX);
            writer.packDouble(targetY);
            writer.packDouble(targetZ);
            writer.packFloat(targetYaw);
            writer.packFloat(targetPitch);
        }
    }

    /** 包号 7：写入时刻 + 一个 long 值 + 一段协议字符串（走 str8 起的长度前缀形态）。 */
    record TimeLongText(long writerTime, long value, String text) implements MsgPack {
        public TimeLongText {
            Objects.requireNonNull(text, "text");
        }

        @Override
        public int id() {
            return PacketIds.C2S_TIME_LONG_TEXT;
        }

        @Override
        public void writeBody(MsgPackWriter writer) {
            writer.packLong(writerTime).packLong(value).packString(text);
        }
    }

    /**
     * 包号 108：写入时刻 + 主文本 + 可选附加文本。
     *
     * <p>可选字段为 {@code null} 时整段不写，服务端按"读完主文本即结束"处理；写 nil 会多出
     * 一个元素，属于另一种语义，因此这里用"省略"而不是 {@code packNil()}。</p>
     */
    record TimeTextPair(long writerTime, String primary, String optionalSecond) implements MsgPack {
        public TimeTextPair {
            Objects.requireNonNull(primary, "primary");
        }

        @Override
        public int id() {
            return PacketIds.C2S_TIME_TEXT_PAIR;
        }

        @Override
        public void writeBody(MsgPackWriter writer) {
            writer.packLong(writerTime).packString(primary);
            if (optionalSecond != null) writer.packString(optionalSecond);
        }
    }

    /** 包号 109：写入时刻 + 两段文本 + 可选整型尾部（{@code null} 时整段省略）。 */
    record TimeTextTriple(long writerTime, String primary, String secondary, Integer optionalCode)
        implements MsgPack {
        public TimeTextTriple {
            Objects.requireNonNull(primary, "primary");
            Objects.requireNonNull(secondary, "secondary");
        }

        @Override
        public int id() {
            return PacketIds.C2S_TIME_TEXT_TRIPLE;
        }

        @Override
        public void writeBody(MsgPackWriter writer) {
            writer.packLong(writerTime).packString(primary).packString(secondary);
            if (optionalCode != null) writer.packInt(optionalCode);
        }
    }

    /**
     * 裸 JSON 上行包（包号 8/9/10）。
     *
     * <p>消息体是 UTF-8 JSON 原文，长度前缀统计的是 JSON 字节数；服务端对这三个包号不按
     * MessagePack 解析，因此不能套 {@link MsgPackWriter}。</p>
     */
    record RawJson(int packetId, String json) implements C2SMessage {
        public RawJson {
            Objects.requireNonNull(json, "json");
            if (!PacketIds.C2S_RAW_JSON.contains(packetId)) {
                throw new IllegalArgumentException("packet " + packetId + " is not a raw JSON uplink packet");
            }
        }

        @Override
        public int id() {
            return packetId;
        }

        @Override
        public byte[] encode() {
            return PayloadFramer.raw(packetId, PayloadFramer.utf8(json));
        }
    }
}
