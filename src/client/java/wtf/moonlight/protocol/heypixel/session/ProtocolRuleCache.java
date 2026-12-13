package wtf.moonlight.protocol.heypixel.session;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import wtf.moonlight.protocol.heypixel.codec.S2CPacket;

/**
 * 会话内的下行状态缓存：最近一次挑战、规则表、增量、同步令牌与状态 JSON。
 *
 * <p>服务端把"这个会话能做什么"拆成几类下发，缓存层负责把它们叠成一份可查询的状态：</p>
 * <ul>
 *   <li><b>挑战</b>：只保留最近一次，ID1 组包时读取。</li>
 *   <li><b>规则表</b>：整表替换；<b>增量</b>：操作码 0 表示先清空再合并，其它值表示追加。</li>
 *   <li><b>同步令牌</b>：后续请求的关联标识，只保留最新值。</li>
 *   <li><b>状态 JSON</b>：按包号分别保留，包号之间互不覆盖。</li>
 * </ul>
 *
 * <p>线程约定：Minecraft 客户端线程写入；查询方法可能被其它线程（HUD、诊断命令）调用，
 * 因此对外返回不可变快照而不是内部集合本身。切服时必须 {@link #reset()}——
 * 规则和令牌都属于上一个服务端，跨服复用会让服务端拒绝后续请求。</p>
 */
public final class ProtocolRuleCache {
    private volatile S2CPacket.Challenge challenge;
    private volatile String syncToken;
    private volatile int updateOperation;
    private final Map<String, S2CPacket.RuleTable.Row> rules = new LinkedHashMap<>();
    private final Map<Integer, String> jsonState = new LinkedHashMap<>();
    private List<String> updateEntries = List.of();

    /** 清空全部下行状态。 */
    public synchronized void reset() {
        challenge = null;
        syncToken = null;
        updateOperation = 0;
        rules.clear();
        jsonState.clear();
        updateEntries = List.of();
    }

    /** 把一次解码结果并进缓存；不透明与未登记包不改变状态。 */
    public synchronized void record(S2CPacket packet) {
        switch (packet) {
            case S2CPacket.Challenge value -> challenge = value;
            case S2CPacket.RuleTable table -> {
                rules.clear();
                for (S2CPacket.RuleTable.Row row : table.rows()) rules.put(row.key(), row);
            }
            case S2CPacket.RuleUpdate update -> {
                updateOperation = update.operation();
                updateEntries = List.copyOf(update.jsonEntries());
                // 操作码 0 是"重建"语义：先丢掉旧表，再由后续增量补齐。
                if (update.operation() == 0) rules.clear();
            }
            case S2CPacket.SyncToken token -> syncToken = token.token();
            case S2CPacket.JsonState json -> jsonState.put(json.packetId(), json.json());
            case S2CPacket.Opaque ignored -> {
            }
            case S2CPacket.Unsupported ignored -> {
            }
        }
    }

    public Optional<S2CPacket.Challenge> challenge() {
        return Optional.ofNullable(challenge);
    }

    public synchronized Map<String, S2CPacket.RuleTable.Row> rules() {
        return Map.copyOf(rules);
    }

    public int updateOperation() {
        return updateOperation;
    }

    public synchronized List<String> updateEntries() {
        return updateEntries;
    }

    public Optional<String> syncToken() {
        return Optional.ofNullable(syncToken);
    }

    public synchronized Map<Integer, String> jsonState() {
        return Map.copyOf(jsonState);
    }
}
