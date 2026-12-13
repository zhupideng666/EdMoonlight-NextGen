package wtf.moonlight.protocol.heypixel.id1;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * ID1 的加密实现：AES-128/GCM，口令即服务端下发的挑战值。
 *
 * <p>派生规则（必须与线上一致，任何一处调整都会让服务端解密失败而直接掉线）：</p>
 * <ul>
 *   <li>密钥 = {@code MD5(口令 UTF-8 字节)} 的小写十六进制串取第 8..23 共 16 个字符，
 *       再把这段十六进制文本按 ASCII 当 16 字节密钥使用（不是把十六进制解码成字节）。</li>
 *   <li>IV = 口令原文的 UTF-8 字节，长度不固定，GCM 允许任意长度 IV。</li>
 *   <li>认证标签 128 位；密文输出附带标签，服务端按 GCM 规范校验。</li>
 * </ul>
 *
 * <p>口令在每次挑战下发时更新（{@link #setKeyString(String)}），因此同一个实例可以跨多次挑战
 * 复用，但每次组包前必须确认已用最新口令覆盖。</p>
 */
public final class Id1Crypto implements Id1PacketBuilder.CryptoTransform {
    private volatile String keyString;

    public Id1Crypto(String keyString) {
        this.keyString = keyString;
    }

    /** 用新的挑战值覆盖口令；未收到挑战时口令为空，此时 {@link #available()} 为 false。 */
    public void setKeyString(String keyString) {
        this.keyString = keyString;
    }

    @Override
    public boolean available() {
        return keyString != null && !keyString.isEmpty();
    }

    @Override
    public byte[] transform(byte[] preCrypto) {
        try {
            String keyHex = md5Hex(keyString.getBytes(StandardCharsets.UTF_8)).substring(8, 24);
            SecretKeySpec key = new SecretKeySpec(keyHex.getBytes(StandardCharsets.US_ASCII), "AES");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key,
                    new GCMParameterSpec(128, keyString.getBytes(StandardCharsets.UTF_8)));
            return cipher.doFinal(preCrypto);
        } catch (Exception error) {
            throw new IllegalStateException("ID1 crypto failed", error);
        }
    }

    private static String md5Hex(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("MD5").digest(data);
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16));
            hex.append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }
}
