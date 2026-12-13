package wtf.moonlight.protocol.heypixel.codec;

import java.util.List;
import java.util.UUID;

/**
 * 下行包解码结果。每个包号对应一个记录类，字段顺序与线上一致。
 *
 * <p>{@link #kind()} 是写进协议日志的事件名，保持大写短名，便于在 trace 里按事件类型过滤；
 * 它不属于线上字节，但改动会让既有日志分析脚本失效，因此稳定不变。</p>
 *
 * <p>未知包号会被保留为 {@link Unsupported} 而不是丢弃：服务端会随版本新增包号，
 * 保留原始消息体可以让日志里直接看到新包的长度与内容，而不是静默消失。</p>
 */
public sealed interface S2CPacket {
    /** 日志事件名。 */
    String kind();

    /**
     * 包号 101：挑战下发。
     *
     * <p>字段依次为：挑战 UUID（least|most 文本还原）、一个随包 long（服务端签发的票据号或时戳，
     * 客户端只负责原样回写）、子类型名（{@code SPRINT}/{@code SNEAK}/{@code SWIM}/{@code ATTACK}
     * 或其数字形式）、挑战值（同时用作 ID1 的加密口令）。</p>
     */
    record Challenge(UUID packetUuid, long payloadLong, String subtypeName, String challengeValue)
        implements S2CPacket {
        @Override
        public String kind() {
            return "CHALLENGE";
        }
    }

    /**
     * 包号 111：规则全集。
     *
     * <p>每条记录是"键 + 两个状态码 + 四段文本"，服务端用它声明该会话允许/禁止的行为组合。
     * 解析时同时受条目上限与剩余字节数约束，防止伪造的超大数组头把客户端拖死在循环里。</p>
     */
    record RuleTable(List<Row> rows) implements S2CPacket {
        public RuleTable {
            rows = List.copyOf(rows);
        }

        @Override
        public String kind() {
            return "RULES";
        }

        /** 单条规则：{@code key} 为规则名，两个整数为状态码，四段文本为该规则的附加参数。 */
        public record Row(
            String key,
            int intA,
            int intB,
            String textA,
            String textB,
            String textC,
            String textD
        ) {
        }
    }

    /**
     * 包号 112：规则增量。
     *
     * <p>先读一个操作码，随后是若干 JSON 文本条目（读到包尾为止）。操作码 0 表示"清空既有规则
     * 后再合并"，其它值表示在既有规则上追加。</p>
     */
    record RuleUpdate(int operation, List<String> jsonEntries) implements S2CPacket {
        public RuleUpdate {
            jsonEntries = List.copyOf(jsonEntries);
        }

        @Override
        public String kind() {
            return "UPDATE";
        }
    }

    /** 包号 114：同步令牌，服务端下发的文本，用于后续请求关联同一会话。 */
    record SyncToken(String token) implements S2CPacket {
        @Override
        public String kind() {
            return "SYNC_TOKEN";
        }
    }

    /**
     * 包号 113/115/116/118/119：状态 JSON。
     *
     * <p>消息体按 zlib 解压，解压失败时按 UTF-8 原文使用；{@code zlibCompressed} 记录本次实际走
     * 了哪条路径，便于排查服务端是否切换了压缩开关。</p>
     */
    record JsonState(int packetId, String json, boolean zlibCompressed) implements S2CPacket {
        @Override
        public String kind() {
            return "JSON";
        }
    }

    /** 包号 117/120：不解析内容、只保留原始消息体的下行包。 */
    record Opaque(int packetId, byte[] payload) implements S2CPacket {
        public Opaque {
            payload = payload.clone();
        }

        @Override
        public byte[] payload() {
            return payload.clone();
        }

        @Override
        public String kind() {
            return "OPAQUE";
        }
    }

    /** 未登记的下行包号：保留包号与原文，供日志与后续适配使用。 */
    record Unsupported(int packetId, byte[] payload) implements S2CPacket {
        public Unsupported {
            payload = payload.clone();
        }

        @Override
        public byte[] payload() {
            return payload.clone();
        }

        @Override
        public String kind() {
            return "UNIMPLEMENTED";
        }
    }
}
