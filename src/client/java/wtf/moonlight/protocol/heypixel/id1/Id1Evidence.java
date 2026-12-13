package wtf.moonlight.protocol.heypixel.id1;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * ID1 各子类型的证据载体。它们只描述"要写哪些字段"，序列化顺序在
 * {@link Id1PacketBuilder} 里按协议固定，不在记录类里。
 *
 * <p>字段语义：</p>
 * <ul>
 *   <li>疾跑：已加载模组清单（名称 + 路径 + 路径摘要）、游戏目录、Java 目录、CPU/整机/网卡/磁盘/
 *       账号痕迹/用户属性等对象图、以及扫描到的 jar 列表（jar 文本与路径摘要各签一次）。</li>
 *   <li>潜行：一个状态码加一串文本取值，取值的<b>总数</b>与<b>实际写出条数</b>分别落盘，
 *       两者可能不同（见 {@link Sneak}）。</li>
 *   <li>游泳：声明键数 + 键值对（协议里以 {@code key:value} 文本序列写出）。</li>
 * </ul>
 *
 * <p>本工程只保留协议外形：实际装配时环境类字段全部留空，不上报本机模组、路径、硬件与账号信息。</p>
 */
public final class Id1Evidence {
    private Id1Evidence() {
    }

    /** 单个已加载模组：显示名与加载路径。 */
    public record Mod(String moduleName, String path) {
        public Mod {
            Objects.requireNonNull(moduleName, "moduleName");
            Objects.requireNonNull(path, "path");
        }
    }

    /**
     * 疾跑证据。
     *
     * <p>{@code cpuInfo} 等对象图按通用 MessagePack 值写出（映射/列表/字符串），字段本身可以为
     * {@code null}，此时写 nil；协议允许这些位置为空，但槽位必须占位，否则后续字段整体前移。</p>
     */
    public record SprintEnvironment(
        List<Mod> loadedMods,
        String gameDirectory,
        String javaHome,
        Object cpuInfo,
        Object computerSystemInfo,
        Object networkInterfaces,
        Object diskStores,
        Object accountTraces,
        Object userProperties,
        List<String> discoveredJars
    ) {
        public SprintEnvironment {
            loadedMods = List.copyOf(loadedMods);
            discoveredJars = List.copyOf(discoveredJars);
        }
    }

    /**
     * 潜行证据。
     *
     * <p>{@code values} 是原始取值全集；线上先写 {@code values.size()} 声明总数，再写采样后的
     * 前 {@code SHORT_EVIDENCE_LIMIT} 条。服务端按"总数 + 数组"两段读取，因此总数必须保持
     * 原始长度，不能改成采样后的条数。</p>
     */
    public record Sneak(int stateCode, List<String> values) {
        public Sneak {
            values = List.copyOf(values);
        }
    }

    /**
     * 游泳证据。
     *
     * <p>{@code declaredKeyCount} 是服务端下发的键数声明，{@code valuesByKey} 是实际取值；
     * 线上先写声明数，再写实际条数，最后写采样后的 {@code key:value} 文本数组。</p>
     */
    public record Swim(int declaredKeyCount, Map<String, String> valuesByKey) {
        public Swim {
            valuesByKey = Map.copyOf(valuesByKey);
        }
    }
}
