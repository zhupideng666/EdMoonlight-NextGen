package wtf.moonlight.protocol.heypixel.session;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 协议 trace：把每次收发、每次会话变化写成按天滚动的 JSONL 文件。
 *
 * <p>一行一个事件，字段固定为 {@code timestamp / event / channel / packetId / details}，
 * 方便按事件名、包号过滤。默认关闭，只在模块打开调试通道时写入。</p>
 *
 * <p>两条硬约束：</p>
 * <ul>
 *   <li>键名含 {@code token} 或 {@code secret} 的明细一律替换成 {@code <redacted>}，
 *       避免把会话令牌、同步令牌落到磁盘日志里。</li>
 *   <li>写盘失败（目录不可写、磁盘满）被静默吞掉：trace 是诊断手段，不能因为日志失败而影响
 *       协议流程。</li>
 * </ul>
 */
public final class ProtocolTraceLogger {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private final Path directory;
    private volatile boolean enabled;

    public ProtocolTraceLogger(Path directory) {
        this.directory = directory;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** 追加一条事件；{@code packetId} 可为 null（会话级事件没有包号）。 */
    public synchronized void log(String event, String channel, Integer packetId, Map<String, ?> details) {
        if (!enabled) return;
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("timestamp", Instant.now().toString());
        value.put("event", event);
        value.put("channel", channel);
        value.put("packetId", packetId);
        value.put("details", redact(details));
        try {
            Files.createDirectories(directory);
            Path file = directory.resolve("protocol-" + LocalDate.now() + ".jsonl");
            Files.writeString(file, GSON.toJson(value) + System.lineSeparator(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // trace 失败不影响协议流程
        }
    }

    private static Map<String, ?> redact(Map<String, ?> details) {
        Map<String, Object> safe = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entry : details.entrySet()) {
            String key = entry.getKey();
            String lower = key.toLowerCase(Locale.ROOT);
            if (lower.contains("token") || lower.contains("secret")) {
                safe.put(key, "<redacted>");
            } else {
                safe.put(key, entry.getValue());
            }
        }
        return safe;
    }
}
