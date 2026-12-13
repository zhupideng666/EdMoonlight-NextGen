package wtf.moonlight.protocol.heypixel;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.misc.HeyPixelProtocol;

/**
 * 通道注册：把 {@link HeyPixelPayload} 登记到 Fabric 的 play 阶段双向通道，并挂一个全局接收器。
 *
 * <p>必须在客户端入口点、任何服务端构造载荷编解码器之前安装：Fabric 的载荷类型表是启动期注册的，
 * 晚注册会让服务端下发的 {@code heypixel:s2cevent} 找不到 codec 而断开连接。</p>
 *
 * <p>接收器做两次防护：</p>
 * <ul>
 *   <li>拿不到连接时直接返回——服务端会在本地玩家创建之前就下发载荷（刚进服或切服的瞬间），
 *       此时取玩家对象会抛异常，而监听器本身已经就绪。</li>
 *   <li>排队到客户端线程执行前再比对一次连接对象——已关闭连接的排队包绝不能作用在新会话上。</li>
 * </ul>
 */
public final class HeyPixelNetworking {
    private static boolean installed;

    private HeyPixelNetworking() {
    }

    public static synchronized void install() {
        if (installed) return;
        PayloadTypeRegistry.clientboundPlay().register(HeyPixelPayload.TYPE, HeyPixelPayload.CLIENTBOUND_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HeyPixelPayload.TYPE, HeyPixelPayload.SERVERBOUND_CODEC);
        ClientPlayNetworking.registerGlobalReceiver(HeyPixelPayload.TYPE, (payload, context) -> {
            var minecraft = context.client();
            var connection = minecraft.getConnection();
            if (connection == null) return;
            minecraft.execute(() -> {
                if (minecraft.getConnection() != connection) return;
                var manager = Client.INSTANCE.getModuleManager();
                if (manager == null) return;
                var module = manager.getModule(HeyPixelProtocol.class);
                if (module != null && module.isEnabled()) module.getRuntime().handle(payload);
            });
        });
        installed = true;
    }
}
