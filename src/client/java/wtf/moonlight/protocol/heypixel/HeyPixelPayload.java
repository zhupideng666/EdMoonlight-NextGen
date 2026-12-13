package wtf.moonlight.protocol.heypixel;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 协议载荷：把一串原始字节原样放进 Fabric 的 {@code heypixel:s2cevent} 通道。
 *
 * <p>HeyPixel 自带完整的包号与长度前缀，所以这一层不做任何结构解释，只负责搬运字节：</p>
 * <ul>
 *   <li>下行（客户端接收）上限 1 MiB：服务端的规则表与状态 JSON 可能较大，但仍要有硬上限，
 *       防止异常包长度字段把内存打满。</li>
 *   <li>上行（客户端发送）上限 32 KiB：与服务端读取后的缓冲上限一致，超长包在编码阶段就应该
 *       被拒，而不是发到线上才被踢。</li>
 *   <li>构造与读取都返回副本：字节数组会在多线程间传递，共享同一份 buffer 会让解码看到被改写的
 *       数据。</li>
 * </ul>
 */
public record HeyPixelPayload(byte[] data) implements CustomPacketPayload {
    public static final Type<HeyPixelPayload> TYPE =
        new Type<>(Identifier.parse("heypixel:s2cevent"));
    public static final StreamCodec<FriendlyByteBuf, HeyPixelPayload> CLIENTBOUND_CODEC = codec(1_048_576);
    public static final StreamCodec<FriendlyByteBuf, HeyPixelPayload> SERVERBOUND_CODEC = codec(32_767);

    public HeyPixelPayload {
        if (data.length > 1_048_576) throw new IllegalArgumentException("HeyPixel payload exceeds 1 MiB");
        data = data.clone();
    }

    @Override
    public byte[] data() {
        return data.clone();
    }

    @Override
    public Type<HeyPixelPayload> type() {
        return TYPE;
    }

    /** 通道编解码：整段可读字节即消息体，长度超限直接拒绝。 */
    private static StreamCodec<FriendlyByteBuf, HeyPixelPayload> codec(int limit) {
        return StreamCodec.of((buffer, payload) -> {
            if (payload.data.length > limit) {
                throw new IllegalArgumentException("HeyPixel payload exceeds channel limit");
            }
            buffer.writeBytes(payload.data);
        }, buffer -> {
            int length = buffer.readableBytes();
            if (length > limit) {
                throw new IllegalArgumentException("HeyPixel payload exceeds channel limit");
            }
            byte[] bytes = new byte[length];
            buffer.readBytes(bytes);
            return new HeyPixelPayload(bytes);
        });
    }
}
