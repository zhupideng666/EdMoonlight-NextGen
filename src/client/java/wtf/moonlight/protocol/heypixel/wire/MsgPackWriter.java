package wtf.moonlight.protocol.heypixel.wire;

import java.lang.reflect.Array;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * HeyPixel 客户端上行使用的 MessagePack 编码器（只覆盖实际需要的标签子集）。
 *
 * <p>服务端解析器按标准 MessagePack 标签逐字节分派，标签选择、升位时机、字段顺序任何一处偏移
 * 都表现为"解包成功但字段错位"或直接断开，所以这里的标签判定属于协议，不能当作普通编码
 * 细节来优化。</p>
 *
 * <h2>整数升位规则</h2>
 * <ul>
 *   <li>非负：0..127 用 positive fixint；128..255 用 uint8(0xcc)；256..65535 用 uint16(0xcd)；
 *       更大用 uint32(0xce)，超出 32 位用 uint64(0xcf)。</li>
 *   <li>负：-1..-32 用 negative fixint；-33..-128 用 int8(0xd0)；-129..-32768 用 int16(0xd1)；
 *       更小用 int32(0xd2)，超出 32 位用 int64(0xd3)。</li>
 * </ul>
 * <p>例如服务端下发的时刻值在毫秒级仍落在 uint48 区间，正常都会走 uint32/int64 分支；
 * 若把 {@code packInt} 与 {@code packLong} 合并成一个方法，短值会被压成更小的标签而改变线上形状，
 * 因此两者各自保留完整分支。</p>
 *
 * <h2>字符串的两条写路径（重要）</h2>
 * <ul>
 *   <li>{@link #packString(String)}：协议字段专用。非空串一律从 str8(0xd9) 起步，只有空串写
 *       fixstr 0xa0；它就是服务端按"长度前缀 1/2/4 字节"读取的形态，不能改写成 fixstr。</li>
 *   <li>{@link #packValue(Object)} 内的字符串：通用容器元素，按标准 MessagePack 优先 fixstr
 *       （长度 ≤ 31）。</li>
 * </ul>
 * <p>两条路径语义不同，不能合并，也不能"统一成标准写法"。</p>
 *
 * <h2>UUID 文本改写</h2>
 * <p>标准 UUID 文本（{@code 8-4-4-4-12}）在写入前会被改写成 least|most 两个十进制 long，
 * 中间用竖线与短横分隔；服务端据此还原 UUID。非 UUID 文本原样写出。</p>
 */
public final class MsgPackWriter {
    private final ByteSink sink = new ByteSink();

    /** 有符号字节按整数规则写出：负值走 negative fixint，不能写成 uint8。 */
    public MsgPackWriter packByte(byte value) {
        return packInt(value);
    }

    public MsgPackWriter packInt(int value) {
        if (value >= 0) {
            if (value <= 0x7f) {
                sink.u8(value);
            } else if (value <= 0xff) {
                sink.u8(0xcc);
                sink.u8(value);
            } else if (value <= 0xffff) {
                sink.u8(0xcd);
                sink.u16(value);
            } else {
                sink.u8(0xce);
                sink.u32(value & 0xffffffffL);
            }
        } else if (value >= -32) {
            sink.u8(value);
        } else if (value >= Byte.MIN_VALUE) {
            sink.u8(0xd0);
            sink.u8(value);
        } else if (value >= Short.MIN_VALUE) {
            sink.u8(0xd1);
            sink.u16(value);
        } else {
            sink.u8(0xd2);
            sink.u32(value & 0xffffffffL);
        }
        return this;
    }

    public MsgPackWriter packLong(long value) {
        if (value >= 0) {
            if (value <= 0x7fL) {
                sink.u8((int) value);
            } else if (value <= 0xffL) {
                sink.u8(0xcc);
                sink.u8((int) value);
            } else if (value <= 0xffffL) {
                sink.u8(0xcd);
                sink.u16((int) value);
            } else if (value <= 0xffffffffL) {
                sink.u8(0xce);
                sink.u32(value);
            } else {
                sink.u8(0xcf);
                sink.i64(value);
            }
        } else if (value >= -32L) {
            sink.u8((int) value);
        } else if (value >= Byte.MIN_VALUE) {
            sink.u8(0xd0);
            sink.u8((int) value);
        } else if (value >= Short.MIN_VALUE) {
            sink.u8(0xd1);
            sink.u16((int) value);
        } else if (value >= Integer.MIN_VALUE) {
            sink.u8(0xd2);
            sink.u32(value & 0xffffffffL);
        } else {
            sink.u8(0xd3);
            sink.i64(value);
        }
        return this;
    }

    /** 恒为 float32(0xca)：服务端按单精度读角度，改成 float64 会整体错位。 */
    public MsgPackWriter packFloat(float value) {
        sink.u8(0xca);
        sink.u32(Float.floatToRawIntBits(value) & 0xffffffffL);
        return this;
    }

    /** 恒为 float64(0xcb)：坐标一律双精度，避免服务端反作弊判定精度不足。 */
    public MsgPackWriter packDouble(double value) {
        sink.u8(0xcb);
        sink.i64(Double.doubleToRawLongBits(value));
        return this;
    }

    public MsgPackWriter packBoolean(boolean value) {
        sink.u8(value ? 0xc3 : 0xc2);
        return this;
    }

    public MsgPackWriter packNil() {
        sink.u8(0xc0);
        return this;
    }

    /**
     * 协议字段字符串：空串 0xa0，非空一律 str8/str16/str32（不用 fixstr）。
     *
     * <p>写入前先做 UUID 文本改写，因为服务端对"看起来像 UUID"的字符串会按 least|most 形式解析，
     * 标准文本送过去会被判为格式错误。</p>
     */
    public MsgPackWriter packString(String value) {
        byte[] utf8 = canonicalizeUuidText(Objects.requireNonNull(value, "value"))
            .getBytes(StandardCharsets.UTF_8);
        if (utf8.length == 0) {
            sink.u8(0xa0);
        } else if (utf8.length <= 0xff) {
            sink.u8(0xd9);
            sink.u8(utf8.length);
        } else if (utf8.length <= 0xffff) {
            sink.u8(0xda);
            sink.u16(utf8.length);
        } else {
            sink.u8(0xdb);
            sink.u32(utf8.length);
        }
        sink.bytes(utf8);
        return this;
    }

    /** 数组头：≤15 用 fixarray，否则 array16/array32。 */
    public MsgPackWriter packArrayHeader(int size) {
        requireContainerSize(size);
        if (size <= 15) {
            sink.u8(0x90 | size);
        } else if (size <= 0xffff) {
            sink.u8(0xdc);
            sink.u16(size);
        } else {
            sink.u8(0xdd);
            sink.u32(size);
        }
        return this;
    }

    /** 映射头：≤15 用 fixmap，否则 map16/map32。元素顺序按传入 Map 的迭代顺序落盘。 */
    public MsgPackWriter packMapHeader(int size) {
        requireContainerSize(size);
        if (size <= 15) {
            sink.u8(0x80 | size);
        } else if (size <= 0xffff) {
            sink.u8(0xde);
            sink.u16(size);
        } else {
            sink.u8(0xdf);
            sink.u32(size);
        }
        return this;
    }

    /**
     * 通用值写出，ID1 的环境证据（CPU/磁盘/网卡等对象图）走这条路径。
     *
     * <p>注意：这里的字符串元素用标准 MessagePack 形态（短串 fixstr），与
     * {@link #packString(String)} 的协议字段形态不同；修改前先确认调用点，两者不能互换。</p>
     */
    public MsgPackWriter packValue(Object value) {
        if (value == null) return packNil();
        if (value instanceof RawValue raw) {
            sink.bytes(raw.bytes());
            return this;
        }
        if (value instanceof Boolean bool) return packBoolean(bool);
        if (value instanceof Byte number) return packInt(number.intValue());
        if (value instanceof Short number) return packInt(number.intValue());
        if (value instanceof Integer number) return packInt(number);
        if (value instanceof Long number) return packLong(number);
        if (value instanceof Float number) return packFloat(number);
        if (value instanceof Double number) return packDouble(number);
        if (value instanceof String string) return packCanonicalString(string);
        if (value instanceof byte[] bytes) return packBinary(bytes);
        if (value instanceof Map<?, ?> map) {
            packMapHeader(map.size());
            map.forEach((key, entryValue) -> {
                packValue(key);
                packValue(entryValue);
            });
            return this;
        }
        if (value instanceof Iterable<?> iterable) {
            // 数组头必须与实际写出的元素数一致，所以只接受有稳定 size/顺序的 List。
            if (!(iterable instanceof List<?> list)) {
                throw new IllegalArgumentException("Iterable values must have a stable List size/order");
            }
            packArrayHeader(list.size());
            list.forEach(this::packValue);
            return this;
        }
        if (value.getClass().isArray()) {
            int length = Array.getLength(value);
            packArrayHeader(length);
            for (int i = 0; i < length; i++) packValue(Array.get(value, i));
            return this;
        }
        throw new IllegalArgumentException("Unsupported MessagePack value: " + value.getClass().getName());
    }

    public byte[] toByteArray() {
        return sink.toByteArray();
    }

    /** 容器元素用的标准字符串形态：短串优先 fixstr。 */
    private MsgPackWriter packCanonicalString(String value) {
        byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
        if (utf8.length <= 31) {
            sink.u8(0xa0 | utf8.length);
        } else if (utf8.length <= 0xff) {
            sink.u8(0xd9);
            sink.u8(utf8.length);
        } else if (utf8.length <= 0xffff) {
            sink.u8(0xda);
            sink.u16(utf8.length);
        } else {
            sink.u8(0xdb);
            sink.u32(utf8.length);
        }
        sink.bytes(utf8);
        return this;
    }

    /** bin8/bin16/bin32，用于已经编码好的二进制块。 */
    private MsgPackWriter packBinary(byte[] bytes) {
        if (bytes.length <= 0xff) {
            sink.u8(0xc4);
            sink.u8(bytes.length);
        } else if (bytes.length <= 0xffff) {
            sink.u8(0xc5);
            sink.u16(bytes.length);
        } else {
            sink.u8(0xc6);
            sink.u32(bytes.length);
        }
        sink.bytes(bytes);
        return this;
    }

    /**
     * 标准 UUID 文本改写为 least|most：顺序是 least 在前、most 在后，
     * 中间用竖线与短横分隔，服务端按同样规则反解。不是合法 UUID 的文本保持原样。
     */
    private static String canonicalizeUuidText(String value) {
        try {
            UUID uuid = UUID.fromString(value);
            return uuid.getLeastSignificantBits() + "|-|" + uuid.getMostSignificantBits();
        } catch (IllegalArgumentException ignored) {
            return value;
        }
    }

    private static void requireContainerSize(int size) {
        if (size < 0) throw new IllegalArgumentException("negative container size");
    }

    /**
     * 已编码好的 MessagePack 片段。作为 {@link #packValue(Object)} 的值传入时按原字节落盘，
     * 用于把外部已经组装好的子结构嵌入到当前文档中。
     */
    public record RawValue(byte[] bytes) {
        public RawValue {
            bytes = bytes.clone();
        }

        @Override
        public byte[] bytes() {
            return bytes.clone();
        }
    }
}
