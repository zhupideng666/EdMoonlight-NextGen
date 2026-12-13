package wtf.moonlight.protocol.heypixel.session;

import java.time.Instant;

/**
 * 一次已签名的会话快照，对应配置目录里那份 {@code protocol-session.json}。
 *
 * <p>字段来源：启动器写入。客户端只读不写，并且只信任经过 HMAC 校验、未过期、且服务器地址与
 * 当前连接一致的那一份。</p>
 *
 * <ul>
 *   <li>{@code roleName} / {@code entityId} / {@code sdkUid} / {@code sessionId} / {@code deviceId}：
 *       账号与设备标识；{@code sdkUid} 还会被解析成 UUID 用作 ID1 的本地 UUID（决定排布）。</li>
 *   <li>{@code serverAddress} / {@code serverPort}：会话绑定的目标服，地址参与 HMAC 规范化。</li>
 *   <li>{@code userTokenHash}：令牌摘要，参与 HMAC，不在网络上出现。</li>
 *   <li>{@code createdAt} / {@code expiresAt}：有效期窗口；{@code createdAt} 晚于本机时钟视为无效
 *       （防止用未来时间戳延长会话）。</li>
 *   <li>{@code signature}：启动器私钥对这 13 个字段的 HMAC-SHA256。</li>
 * </ul>
 */
public record ProtocolSessionSnapshot(
    String roleName,
    String serverAddress,
    int serverPort,
    int userId,
    String userTokenHash,
    String entityId,
    String sdkUid,
    String sessionId,
    String deviceId,
    String gameId,
    String launcherVersion,
    Instant createdAt,
    Instant expiresAt,
    String signature
) {
    /** 到期判定：结束时刻不晚于当前时刻即视为过期（边界按已过期处理）。 */
    public boolean isExpired(Instant now) {
        return expiresAt == null || !expiresAt.isAfter(now);
    }
}
