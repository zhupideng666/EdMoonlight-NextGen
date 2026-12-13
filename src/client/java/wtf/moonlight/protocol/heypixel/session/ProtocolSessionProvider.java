package wtf.moonlight.protocol.heypixel.session;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 会话快照的读取与校验。
 *
 * <p>会话文件由启动器在登录后写入配置目录，客户端只负责"读 + 验"：</p>
 * <ol>
 *   <li>JSON 必须包含全部字段；缺失即判为无效（不做默认值填充，避免用半个会话去发 ID1）。</li>
 *   <li>结构校验：关键文本非空、端口在 1..65535、创建时刻不能晚于本机时钟。</li>
 *   <li>时效校验：结束时刻必须晚于当前时刻。</li>
 *   <li>主机校验：会话绑定的服务器地址（归一化后）必须与当前连接一致。</li>
 *   <li>签名校验：用配置目录里的密钥对 13 个字段的规范化文本做 HMAC-SHA256，与签名比对。</li>
 * </ol>
 *
 * <p>任一步失败都返回"无有效会话"，由上层把状态置为需要会话，而不是带着可疑数据继续发送。
 * 签名比较使用 {@link MessageDigest#isEqual(byte[], byte[])}，避免逐字节提前返回泄露信息。</p>
 */
public final class ProtocolSessionProvider {
    /** 会话快照文件名。 */
    public static final String SNAPSHOT_NAME = "protocol-session.json";
    /** 签名密钥文件名（Base64 编码的原始密钥）。 */
    public static final String KEY_NAME = "protocol-session.key";

    /** 快照体积上限：正常文件几百字节，超过说明被替换或写坏。 */
    private static final long SNAPSHOT_LIMIT = 65_536;
    /** 密钥体积上限。 */
    private static final long KEY_LIMIT = 4_096;

    private final Path snapshotPath;
    private final Path keyPath;
    private final Clock clock;

    public ProtocolSessionProvider(Path configDirectory) {
        this(configDirectory.resolve(SNAPSHOT_NAME), configDirectory.resolve(KEY_NAME), Clock.systemUTC());
    }

    ProtocolSessionProvider(Path snapshotPath, Path keyPath, Clock clock) {
        this.snapshotPath = snapshotPath;
        this.keyPath = keyPath;
        this.clock = clock;
    }

    /** 读并校验会话；任何异常都折叠成空，调用方据此决定是否允许发送。 */
    public Optional<ProtocolSessionSnapshot> loadValid(String expectedHost) {
        try {
            ProtocolSessionSnapshot snapshot = parse(readSnapshot());
            validate(snapshot, expectedHost);
            return Optional.of(snapshot);
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    /** 同上，但把失败原因抛给调用方，用于命令行/诊断场景。 */
    public ProtocolSessionSnapshot loadRequired(String expectedHost) throws IOException {
        ProtocolSessionSnapshot snapshot = parse(readSnapshot());
        validate(snapshot, expectedHost);
        return snapshot;
    }

    private String readSnapshot() throws IOException {
        if (Files.size(snapshotPath) > SNAPSHOT_LIMIT) throw new IOException("protocol session is too large");
        return Files.readString(snapshotPath, StandardCharsets.UTF_8);
    }

    ProtocolSessionSnapshot parse(String json) {
        JsonObject value = JsonParser.parseString(json).getAsJsonObject();
        return new ProtocolSessionSnapshot(
            requiredString(value, "roleName"),
            requiredString(value, "serverAddress"),
            requiredInt(value, "serverPort"),
            requiredInt(value, "userId"),
            requiredString(value, "userTokenHash"),
            requiredString(value, "entityId"),
            requiredString(value, "sdkUid"),
            requiredString(value, "sessionId"),
            requiredString(value, "deviceId"),
            requiredString(value, "gameId"),
            requiredString(value, "launcherVersion"),
            Instant.parse(requiredString(value, "createdAt")),
            Instant.parse(requiredString(value, "expiresAt")),
            requiredString(value, "signature")
        );
    }

    void validate(ProtocolSessionSnapshot snapshot, String expectedHost) {
        if (snapshot.roleName().isBlank() || snapshot.serverAddress().isBlank()
            || snapshot.serverPort() < 1 || snapshot.serverPort() > 65535
            || snapshot.userTokenHash().isBlank() || snapshot.createdAt().isAfter(clock.instant())) {
            throw new IllegalArgumentException("protocol session is incomplete");
        }
        if (snapshot.isExpired(clock.instant())) {
            throw new IllegalArgumentException("protocol session is expired");
        }
        if (expectedHost != null && !expectedHost.isBlank()
            && !HostNames.normalize(snapshot.serverAddress()).equals(HostNames.normalize(expectedHost))) {
            throw new IllegalArgumentException("protocol session host mismatch");
        }
        byte[] key;
        try {
            if (Files.size(keyPath) > KEY_LIMIT) throw new IOException("protocol key is too large");
            key = Base64.getDecoder().decode(Files.readString(keyPath, StandardCharsets.US_ASCII).trim());
        } catch (Exception error) {
            throw new IllegalArgumentException("protocol session key is unavailable", error);
        }
        byte[] expected = hmac(key, canonical(snapshot));
        byte[] actual;
        try {
            actual = Base64.getDecoder().decode(snapshot.signature());
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("protocol session signature is malformed", error);
        }
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new IllegalArgumentException("protocol session signature mismatch");
        }
    }

    /**
     * 参与签名的规范化文本：13 个字段按固定顺序用换行连接。
     *
     * <p>顺序与分隔符都是签名协议的一部分，启动器按同一规则复算；改动任一字段顺序、增删空白
     * 或换行符都会让所有既有会话立刻失效。</p>
     */
    public static String canonical(ProtocolSessionSnapshot snapshot) {
        return String.join("\n",
            snapshot.roleName(),
            HostNames.normalize(snapshot.serverAddress()),
            Integer.toString(snapshot.serverPort()),
            Integer.toString(snapshot.userId()),
            snapshot.userTokenHash(),
            snapshot.entityId(),
            snapshot.sdkUid(),
            snapshot.sessionId(),
            snapshot.deviceId(),
            snapshot.gameId(),
            snapshot.launcherVersion(),
            Long.toString(snapshot.createdAt().toEpochMilli()),
            Long.toString(snapshot.expiresAt().toEpochMilli())
        );
    }

    private static byte[] hmac(byte[] key, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception error) {
            throw new IllegalStateException("HmacSHA256 is unavailable", error);
        }
    }

    private static String requiredString(JsonObject value, String key) {
        if (!value.has(key) || value.get(key).isJsonNull()) {
            throw new IllegalArgumentException("missing protocol session field: " + key);
        }
        return value.get(key).getAsString();
    }

    private static int requiredInt(JsonObject value, String key) {
        if (!value.has(key) || value.get(key).isJsonNull()) {
            throw new IllegalArgumentException("missing protocol session field: " + key);
        }
        return value.get(key).getAsInt();
    }
}
