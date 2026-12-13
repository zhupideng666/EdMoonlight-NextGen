package wtf.moonlight.component;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import wtf.moonlight.Client;

/**
 * "重新配置中…" 卡死兜底。
 *
 * <p>26.2 换服要走配置阶段：{@code handleConfigurationStart} 清空世界并切到配置监听器，
 * 配置结束后回到 Play 监听器，等新世界的 Login。1.17 代理 / ViaFabricPlus 的合成配置阶段有时不会
 * 把排队中的 Join Game 放出来，客户端于是永远停在 {@link ServerReconfigScreen}（按钮还是灰的，点不动）。
 *
 * <p>这里盯住这个界面：超过 {@link #STUCK_MS} 没有任何进展就自动重连同一台服务器（同一 IP:端口），
 * 两次尝试之间间隔 {@link #RETRY_MS}，避免刷屏式掉线重连。重连是唯一能同时绕开
 * "配置阶段/协议状态不同步" 和 "Via 队列回放" 两条死路的手段。
 */
public final class ReconfigWatchdog {
    private static final long STUCK_MS = 3500L;
    private static final long RETRY_MS = 60000L;

    private static long stuckSince;
    private static long lastAttempt;
    private static boolean armed = true;

    private ReconfigWatchdog() {
    }

  /** Client tick head (EdMoonlightClient), render thread. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.gui.screen() instanceof ServerReconfigScreen) || mc.getConnection() == null) {
            stuckSince = 0L;
            return;
        }
        long now = System.currentTimeMillis();
        if (stuckSince == 0L) {
            stuckSince = now;
            return;
        }
        if (!armed || now - stuckSince < STUCK_MS || now - lastAttempt < RETRY_MS) {
            return;
        }
        ServerData server = mc.getCurrentServer();
        if (server == null) {
            return;
        }
        armed = false;
        lastAttempt = now;
        stuckSince = 0L;
        Client.LOGGER.warn("[Net] stuck on the reconfig screen for {} ms (level={}); reconnecting to {}",
                now - lastAttempt, mc.level != null, server.ip);
        mc.execute(() -> {
            try {
                if (mc.getConnection() != null) {
                    mc.getConnection().getConnection().disconnect(Component.literal("reconfig watchdog"));
                }
            } catch (Throwable ignored) {
  // the connection may already be gone; the reconnect below is what matters
            }
            try {
                net.minecraft.client.gui.screens.ConnectScreen.startConnecting(
                        new TitleScreen(),
                        mc,
                        ServerAddress.parseString(server.ip),
                        server,
                        false,
                        null
                );
            } catch (Throwable throwable) {
                Client.LOGGER.warn("[Net] watchdog reconnect failed: {}", throwable.toString());
            }
            armed = true;
        });
    }
}
