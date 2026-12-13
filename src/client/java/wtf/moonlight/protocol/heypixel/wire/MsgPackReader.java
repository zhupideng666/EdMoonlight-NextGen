package wtf.moonlight.protocol.heypixel.wire;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * HeyPixel 下行使用的 MessagePack 解码器，覆盖服务端实际会下发的标签子集。
 *
 * <p>读取规则必须与线上保持一一对应：</p>
 * <ul>
 *   <li>无符号整数按标签升位；{@code 0xcf}(uint64) 与 {@code 0xd3}(int64) 都按 8 字节原样读，
 *       不做符号区分——服务端把时间戳放在同一位置时可能用任一标签。</li>
 *   <li>字符串同时接受 fixstr/str8/str16/str32；服务端对 ID101 的子类型名与挑战值用的是
 *       str8 及以上，但历史包里出现过 fixstr，两者都要能读。</li>
 *   <li>UUID 字段先读文本，含竖线分隔时按 least|most 反解，否则按标准 UUID 文本解析。</li>
 * </ul>
 */
public final class MsgPackReader {
    private final ByteSource source;

    public MsgPackReader(byte[] input) {
        this.source = new ByteSource(input);
    }

    public boolean hasRemaining() {
        return source.hasRemaining();
    }

    /** 剩余未读字节数，解码层用它限制数组长度的合理上界。 */
    public int remaining() {
        return source.remaining();
    }

    public long readLong() {
        int token = source.u8();
        if (token <= 0x7f) return token;
        if (token >= 0xe0) return (byte) token;
        return switch (token) {
            case 0xcc -> source.u8();
            case 0xcd -> source.u16();
            case 0xce -> source.u32();
            case 0xcf, 0xd3 -> source.i64();
            case 0xd0 -> (byte) source.u8();
            case 0xd1 -> (short) source.u16();
            case 0xd2 -> (int) source.u32();
            default -> throw tokenError("integer", token);
        };
    }

    /**
     * 32 位整数视图。服务端部分字段以 uint32 下发，最高位为 1 时对应 Java 的负数，
     * 因此这里允许到 0xffffffff 再截断，而不是按有符号 int 拒绝。
     */
    public int readInt() {
        long value = readLong();
        if (value < Integer.MIN_VALUE || value > 0xffffffffL) {
            throw new IllegalArgumentException("integer does not fit 32 bits: " + value);
        }
        return (int) value;
    }

    public String readString() {
        int token = source.u8();
        int length;
        if ((token & 0xe0) == 0xa0) {
            length = token & 0x1f;
        } else {
            length = switch (token) {
                case 0xd9 -> source.u8();
                case 0xda -> source.u16();
                case 0xdb -> Math.toIntExact(source.u32());
                default -> throw tokenError("string", token);
            };
        }
        return new String(source.take(length), StandardCharsets.UTF_8);
    }

    /** UUID 字段：least|most 文本按 (most, least) 顺序还原，其他文本按标准形式解析。 */
    public UUID readUuid() {
        String value = readString();
        int separator = value.indexOf("|-|");
        if (separator >= 0) {
            long least = Long.parseLong(value.substring(0, separator));
            long most = Long.parseLong(value.substring(separator + 3));
            return new UUID(most, least);
        }
        return UUID.fromString(value);
    }

    public int readArrayHeader() {
        int token = source.u8();
        if ((token & 0xf0) == 0x90) return token & 0x0f;
        return switch (token) {
            case 0xdc -> source.u16();
            case 0xdd -> Math.toIntExact(source.u32());
            default -> throw tokenError("array", token);
        };
    }

    private IllegalArgumentException tokenError(String expected, int token) {
        return new IllegalArgumentException("expected " + expected + " token at " + (source.position() - 1)
            + " but found 0x" + Integer.toHexString(token));
    }
}
