package wtf.moonlight.protocol.heypixel.id1;

import java.util.Objects;

/**
 * ID1 各子类型的消息体载体。
 *
 * <p>用密封接口把"子类型"和"证据结构"绑在一起：{@link #subtype()} 决定线上单字节编号，
 * 具体类型决定后续字段表。这样装配层不可能把潜行证据塞进疾跑包，而旧写法只能在写字节时
 * 才发现类型不匹配。</p>
 */
public sealed interface Id1Payload {
    /** 该负载对应的线上子类型编号。 */
    Id1Subtype subtype();

    /** 疾跑：环境指纹负载。 */
    record Sprint(Id1Evidence.SprintEnvironment environment) implements Id1Payload {
        public Sprint {
            Objects.requireNonNull(environment, "environment");
        }

        @Override
        public Id1Subtype subtype() {
            return Id1Subtype.SPRINT;
        }
    }

    /** 潜行：状态与文本序列负载。 */
    record Sneak(Id1Evidence.Sneak evidence) implements Id1Payload {
        public Sneak {
            Objects.requireNonNull(evidence, "evidence");
        }

        @Override
        public Id1Subtype subtype() {
            return Id1Subtype.SNEAK;
        }
    }

    /** 游泳：键值对负载。 */
    record Swim(Id1Evidence.Swim evidence) implements Id1Payload {
        public Swim {
            Objects.requireNonNull(evidence, "evidence");
        }

        @Override
        public Id1Subtype subtype() {
            return Id1Subtype.SWIM;
        }
    }

    /**
     * 攻击：没有独立负载。所有字段都由挑战值派生（派生对象的哈希 + 其文本摘要），
     * 因此这里只作类型标记，保证字段表仍由子类型决定。
     */
    record Attack() implements Id1Payload {
        public static final Attack INSTANCE = new Attack();

        @Override
        public Id1Subtype subtype() {
            return Id1Subtype.ATTACK;
        }
    }
}
