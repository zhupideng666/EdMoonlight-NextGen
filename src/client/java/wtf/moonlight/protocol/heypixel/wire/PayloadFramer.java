package wtf.moonlight.protocol.heypixel.wire;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 上行包外壳：id 前缀 + 长度前缀 + 消息体。
 *
 * <p>线上形态固定为：</p>
 * <pre>
 *   varint  packetId
 *   varint  bodyLength + 1      // 注意比实际消息体长 1，服务端按此值读正文后再吞掉那 1 字节的余量
 *   bytes   body                // MessagePack 文档，或裸 UTF-8 JSON
 * </pre>
 *
 * <p>长度前缀里的 {@code +1} 是协议既有约定，不是笔误：把正文长度直接写进去会让服务端少读
 * 一个字节，后续包全部错位。因此这里保留 {@code bodyLength + 1} 的写法，并由唯一实现负责，
 * 避免各 id 复制粘贴时改错。</p>
 *
 * <p>带本地 UUID 的包（ID1）在长度前缀之后还要过一遍 {@link UuidLayoutScrambler}；
 * 八种排布都不改变长度，所以长度前缀值不变。</p>
 */
public final class PayloadFramer {
    private PayloadFramer() {
    }

    /** 未加 id 前缀的原始消息体，供需要自行组帧的调用点使用。 */
    public static byte[] utf8(String value) {
        return Objects.requireNonNull(value, "value").getBytes(StandardCharsets.UTF_8);
    }

    /** 把一段 MessagePack 文档封装成上行包。 */
    public static byte[] messagePack(int packetId, Consumer<MsgPackWriter> body) {
        MsgPackWriter writer = new MsgPackWriter();
        body.accept(writer);
        return raw(packetId, writer.toByteArray());
    }

    /** 直接封装已经编码好的消息体（裸 JSON 包走这条路径）。 */
    public static byte[] raw(int packetId, byte[] body) {
        ByteSink sink = new ByteSink(body.length + 8);
        sink.varInt(packetId);
        sink.varInt(body.length + 1);
        sink.bytes(body);
        return sink.toByteArray();
    }

    /** 封装并按本地 UUID 选择排布变换消息体。 */
    public static byte[] scrambled(int packetId, byte[] body, UUID localUuid) {
        ByteSink sink = new ByteSink(body.length + 8);
        sink.varInt(packetId);
        sink.varInt(body.length + 1);
        sink.bytes(UuidLayoutScrambler.apply(body, UuidLayoutScrambler.layoutFor(localUuid)));
        return sink.toByteArray();
    }
}
