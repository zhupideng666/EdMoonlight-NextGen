package wtf.moonlight.protocol.heypixel.id1;

import java.util.Locale;

/**
 * ID1 挑战应答的子类型。线上以单字节写出枚举的 {@link #wireId()}，不是名字长度或哈希，
 * 因此新增类型只能追加在尾部，已有值不可调整。
 *
 * <p>每个子类型对应一套不同的证据字段：疾跑上报环境指纹、潜行上报状态序列、游泳上报键值对、
 * 攻击上报由挑战值派生的校验值。服务端按同一编号选择对应的校验器。</p>
 */
public enum Id1Subtype {
    /** 0：疾跑（含模组与运行环境指纹）。 */
    SPRINT(0),
    /** 1：潜行（状态码 + 文本序列）。 */
    SNEAK(1),
    /** 2：游泳（键值对序列）。 */
    SWIM(2),
    /** 3：攻击（由挑战值派生的校验值）。 */
    ATTACK(3);

    private final int wireId;

    Id1Subtype(int wireId) {
        this.wireId = wireId;
    }

    public int wireId() {
        return wireId;
    }

    /**
     * 解析服务端下发的子类型名。
     *
     * <p>服务端多数版本下发大写枚举名，少数版本下发十进制编号，两种都要认；都不匹配时报错，
     * 而不是猜一个默认值——猜错会用一个字段表去填另一个子类型的消息体。</p>
     */
    public static Id1Subtype parse(String name) {
        if (name == null) throw new IllegalArgumentException("missing ID1 subtype");
        String upper = name.toUpperCase(Locale.ROOT);
        try {
            return valueOf(upper);
        } catch (IllegalArgumentException ignored) {
            try {
                int wire = Integer.parseInt(name.trim());
                for (Id1Subtype subtype : values()) {
                    if (subtype.wireId == wire) return subtype;
                }
            } catch (NumberFormatException ignoredNumber) {
                // 落到下面的统一报错
            }
            throw new IllegalArgumentException("unsupported ID1 subtype: " + name);
        }
    }
}
