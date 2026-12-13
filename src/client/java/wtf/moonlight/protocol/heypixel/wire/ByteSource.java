package wtf.moonlight.protocol.heypixel.wire;

/**
 * 大端字节读取器，与 {@link ByteSink} 对称。
 *
 * <p>直接持有输入的防御性副本：服务端负载可能在解码过程中被上层复用或改写，读缓冲一旦共享，
 * 后续解析就会读到不一致的字节。所有读取都做边界检查，越界抛
 * {@link IllegalArgumentException}，由会话层统一记成一次解包失败，而不会把半截数据交给业务层。</p>
 */
public final class ByteSource {
    private final byte[] data;
    private int cursor;

    public ByteSource(byte[] data) {
        this.data = data.clone();
    }

    public boolean hasRemaining() {
        return cursor < data.length;
    }

    /** 尚未消费的字节数，供解码层做长度上限/下界估算。 */
    public int remaining() {
        return data.length - cursor;
    }

    /** 当前游标，报错信息里用来定位出错偏移。 */
    public int position() {
        return cursor;
    }

    public int u8() {
        require(1);
        return data[cursor++] & 0xff;
    }

    public int u16() {
        return (u8() << 8) | u8();
    }

    public long u32() {
        return ((long) u8() << 24) | ((long) u8() << 16) | ((long) u8() << 8) | u8();
    }

    public long i64() {
        long value = 0;
        for (int i = 0; i < 8; i++) {
            value = (value << 8) | u8();
        }
        return value;
    }

    /** 读出连续字节；长度不足时整段拒绝，不返回半截数据。 */
    public byte[] take(int count) {
        require(count);
        byte[] slice = new byte[count];
        System.arraycopy(data, cursor, slice, 0, count);
        cursor += count;
        return slice;
    }

    private void require(int count) {
        if (count < 0 || count > data.length - cursor) {
            throw new IllegalArgumentException("truncated MessagePack at " + cursor + " need=" + count);
        }
    }
}
