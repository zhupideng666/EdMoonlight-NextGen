package wtf.moonlight.protocol.heypixel.session;

import java.util.Locale;

/**
 * 服务器地址归一化。
 *
 * <p>会话绑定与白名单匹配都依赖同一个归一化结果，否则 {@code pc.bjdmc.net:25565}、
 * {@code PC.BJDMC.NET.} 这类写法会被当成不同主机，导致明明连对了也判定为"会话不匹配"。</p>
 *
 * <p>规则：去空白、转小写、去掉方括号包裹的 IPv6 标记、去掉唯一的 {@code :端口}（仅当端口是纯数字
 * 且冒号只有一个，避免把裸 IPv6 地址截断）、去掉结尾的点。</p>
 */
public final class HostNames {
    private HostNames() {
    }

    public static String normalize(String value) {
        String host = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[")) {
            int closing = host.indexOf(']');
            return closing > 0 ? host.substring(1, closing) : host;
        }
        int colon = host.lastIndexOf(':');
        if (colon > 0 && host.indexOf(':') == colon) {
            String port = host.substring(colon + 1);
            if (port.chars().allMatch(Character::isDigit)) host = host.substring(0, colon);
        }
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }
}
