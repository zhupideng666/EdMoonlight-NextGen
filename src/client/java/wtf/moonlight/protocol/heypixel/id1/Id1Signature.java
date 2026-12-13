package wtf.moonlight.protocol.heypixel.id1;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * ID1 的摘要实现。
 *
 * <p>两类字段用不同算法，服务端按字段位置选择对应校验器，不能互换：</p>
 * <ul>
 *   <li>{@link #signString(String)}：SHA-256，小写十六进制。用于模组名、jar 文本、派生值等
 *       需要强摘要的字段。</li>
 *   <li>{@link #digestPathLike(String)}：MD5，小写十六进制。用于文件路径类字段——服务端只做
 *       一致性比对，用短摘要控制包体大小。</li>
 * </ul>
 *
 * <p>摘要不可用（算法缺失）时返回空串而不是抛错：该位置是字符串槽位，空串仍是合法长度，
 * 抛出异常会让整个挑战应答发不出去。</p>
 */
public final class Id1Signature implements Id1PacketBuilder.SignatureProvider {

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public String digestPathLike(String path) {
        try {
            return hex(MessageDigest.getInstance("MD5").digest(path.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception error) {
            return "";
        }
    }

    @Override
    public String signString(String value) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception error) {
            return "";
        }
    }

    private static String hex(byte[] data) {
        StringBuilder hex = new StringBuilder(data.length * 2);
        for (byte b : data) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16));
            hex.append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }
}
