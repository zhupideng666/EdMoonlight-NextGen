package wtf.moonlight.protocol.heypixel.codec;

import java.util.Set;

/**
 * 协议包号表：每个包号在这一层只声明"方向 + 载体形态"，字段级语义由各自的 codec 记录描述。
 *
 * <p>这张表是排查掉线的第一入口。线上出问题时先看包号，再看该包号属于哪种载体：</p>
 * <ul>
 *   <li>MessagePack 包：id 前缀之后是一段 MessagePack 文档，字段顺序固定。</li>
 *   <li>裸 JSON 包：id 前缀之后直接是 UTF-8 JSON 文本，不套 MessagePack。</li>
 *   <li>ID1：唯一一个在长度前缀之后还要按本地 UUID 做排布变换、并且消息体先加密的包，
 *       组帧逻辑在 {@code id1} 包里，不走通用编码表。</li>
 * </ul>
 *
 * <p>下行包号由服务端固定：包体是 int32 大端包号 + 消息体，这段包装在
 * {@link S2CDecoder#unwrap(byte[])} 里解析，与上行 varint 前缀不是同一种编码。</p>
 */
public final class PacketIds {
    // ---- 上行（客户端 -> 服务端）----

    /**
     * ID1：挑战应答。包号 1 的消息体先由 AES/GCM 加密，再按本地 UUID 选一种排布整体变换，
     * 是唯一带前置加密的上行包，见 {@code id1.Id1PacketBuilder}。
     */
    public static final int C2S_CHALLENGE_RESPONSE = 1;
    /** 写入时刻 + 一个 long 值；服务端用写入时刻判断时钟漂移。 */
    public static final int C2S_TIME_AND_LONG = 2;
    /** 写入时刻 + 两个状态码。 */
    public static final int C2S_TIME_AND_STATE_PAIR = 3;
    /** 写入时刻 + 字符串列表。 */
    public static final int C2S_TIME_AND_STRING_LIST = 4;
    /** 使用方块：玩家位姿 + 命中点 + 方块坐标 + 视角。 */
    public static final int C2S_BLOCK_USE = 5;
    /** 攻击实体：玩家位姿 + 目标实体位姿 + 命中点。 */
    public static final int C2S_ENTITY_ATTACK = 6;
    /** 写入时刻 + 一个 long + 一段文本。 */
    public static final int C2S_TIME_LONG_TEXT = 7;
    /** 写入时刻 + 一段文本（可选第二段）。 */
    public static final int C2S_TIME_TEXT_PAIR = 108;
    /** 写入时刻 + 两段文本（可选整型尾部）。 */
    public static final int C2S_TIME_TEXT_TRIPLE = 109;

    /** 裸 JSON 上行包号：消息体是 UTF-8 JSON 原文，不套 MessagePack。 */
    public static final Set<Integer> C2S_RAW_JSON = Set.of(8, 9, 10);

    // ---- 下行（服务端 -> 客户端）----

    /** 挑战下发：UUID + 一个 long + 子类型名 + 挑战值，客户端据此构造 ID1。 */
    public static final int S2C_CHALLENGE = 101;
    /** 规则全集：服务端下发一张"键 + 两个状态码 + 四段文本"的表。 */
    public static final int S2C_RULE_TABLE = 111;
    /** 规则增量：一个操作码 + 若干 JSON 文本条目。 */
    public static final int S2C_RULE_UPDATE = 112;
    /** 同步令牌：服务端下发的文本令牌，用于后续请求关联。 */
    public static final int S2C_SYNC_TOKEN = 114;

    /** 定时状态包号：消息体是 zlib 压缩（失败时按原文）的 JSON。 */
    public static final Set<Integer> S2C_JSON_STATE = Set.of(113, 115, 116, 118, 119);
    /** 不透传解析、只记录长度的下行包号。 */
    public static final Set<Integer> S2C_OPAQUE = Set.of(117, 120);

    /** 下行 JSON 解压后的上限，超过即判定为异常包，避免压缩炸弹撑爆内存。 */
    public static final int S2C_JSON_LIMIT = 1_048_576;
    /** 单张规则表的条目上限，同时受剩余字节数二次约束。 */
    public static final int S2C_RULE_LIMIT = 4096;

    private PacketIds() {
    }
}
