package wtf.moonlight.protocol.heypixel.wire;

import java.io.ByteArrayOutputStream;

/**
 * 大端字节写出器。
 *
 * <p>HeyPixel 线上所有多字节整数字段都是大端：MessagePack 的 uint16/uint32/int64 负载、
 * 以及每个包头的 varint 前缀。此前每个编码点都要重写一遍位移样板，一旦某一处把 u16 写成
 * 小端，服务端会静默解出错误的长度或坐标。这里把五种写入口收敛成唯一实现，编码层只表达
 * "写什么"，不再关心"怎么写"。</p>
 *
 * <p>语义约束（不可调整）：</p>
 * <ul>
 *   <li>{@link #u16(int)} 取低 16 位，高 24 位被丢弃；调用方负责先做范围判定。</li>
 *   <li>{@link #u32(long)} 接收 long 是为了让 {@code x & 0xffffffffL} 这种掩码写法可以直接落盘，
 *       不做符号扩展。</li>
 *   <li>{@link #varInt(int)} 是 LEB128：每字节低 7 位有效，最高位为"还有后续"标志，
 *       与 Minecraft 的 VarInt 逐位一致，服务端包解析器按同一规则读包头。</li>
 * </ul>
 */
public final class ByteSink {
    /** 单包常见体积在 64 字节以内，预分配可省掉小包扩容。 */
    private static final int DEFAULT_CAPACITY = 64;

    private final ByteArrayOutputStream out;

    public ByteSink() {
        this(DEFAULT_CAPACITY);
    }

    public ByteSink(int expectedSize) {
        this.out = new ByteArrayOutputStream(Math.max(0, expectedSize));
    }

    /** 写单字节，超出低 8 位的部分被截断（调用方保证值域）。 */
    public ByteSink u8(int value) {
        out.write(value & 0xff);
        return this;
    }

    public ByteSink u16(int value) {
        u8(value >>> 8);
        u8(value);
        return this;
    }

    public ByteSink u32(long value) {
        u8((int) (value >>> 24));
        u8((int) (value >>> 16));
        u8((int) (value >>> 8));
        u8((int) value);
        return this;
    }

    public ByteSink i64(long value) {
        for (int shift = 56; shift >= 0; shift -= 8) {
            u8((int) (value >>> shift));
        }
        return this;
    }

    /** LEB128 变长整数，与 Minecraft 包头使用的 VarInt 编码一致。 */
    public ByteSink varInt(int value) {
        int current = value;
        do {
            int next = current & 0x7f;
            current >>>= 7;
            if (current != 0) next |= 0x80;
            u8(next);
        } while (current != 0);
        return this;
    }

    public ByteSink bytes(byte[] data) {
        out.writeBytes(data);
        return this;
    }

    public int size() {
        return out.size();
    }

    public byte[] toByteArray() {
        return out.toByteArray();
    }
}
