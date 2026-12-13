package wtf.moonlight.protocol.heypixel.wire;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 按本地 UUID 选择的消息体置换层。
 *
 * <p>只有带本地 UUID 的那一类包（ID1 挑战应答）会在长度前缀之后再做一次整体变换；
 * 变换方案由 UUID 的两个 long 异或后对 8 取模决定，服务端按同样的 UUID 还原。因此它属于
 * "同一份明文、按账号选一种排布"，不是加密：不能省略，也不能只实现其中几种。</p>
 *
 * <p>8 种排布分别是：原样、整体反转、偶位在前奇位在后、按长度循环左移、逐字节异或 0xa5、
 * 4 字节分块反转、高低半字节交换、逐字节位反转。所有排布对空负载都退化为空负载。</p>
 */
public final class UuidLayoutScrambler {
    /** 排布总数，等于选择算法里的取模基数。 */
    public static final int LAYOUT_COUNT = 8;

    private UuidLayoutScrambler() {
    }

    /** 由 UUID 推导排布编号：most^least 取模，负数按 floorMod 折回非负区间。 */
    public static int layoutFor(UUID localUuid) {
        return Math.floorMod(localUuid.getMostSignificantBits() ^ localUuid.getLeastSignificantBits(),
            LAYOUT_COUNT);
    }

    public static byte[] apply(byte[] input, int layout) {
        byte[] bytes = input.clone();
        return switch (layout) {
            case 0 -> bytes;
            case 1 -> reversed(bytes);
            case 2 -> evenThenOdd(bytes);
            case 3 -> rotateLeft(bytes, bytes.length % 5 + 1);
            case 4 -> xor(bytes, (byte) 0xa5);
            case 5 -> reverseFourByteBlocks(bytes);
            case 6 -> swapNibbles(bytes);
            case 7 -> reverseBits(bytes);
            default -> throw new IllegalArgumentException("Unknown UUID payload layout: " + layout);
        };
    }

    private static byte[] reversed(byte[] bytes) {
        byte[] out = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            out[i] = bytes[bytes.length - 1 - i];
        }
        return out;
    }

    private static byte[] evenThenOdd(byte[] bytes) {
        byte[] out = new byte[bytes.length];
        int cursor = 0;
        for (int i = 0; i < bytes.length; i += 2) out[cursor++] = bytes[i];
        for (int i = 1; i < bytes.length; i += 2) out[cursor++] = bytes[i];
        return out;
    }

    /** 循环左移；空负载直接返回，长度非零时位移距离折回 [0, length)。 */
    private static byte[] rotateLeft(byte[] bytes, int distance) {
        if (bytes.length == 0) return bytes;
        byte[] out = new byte[bytes.length];
        int shift = Math.floorMod(distance, bytes.length);
        for (int i = 0; i < bytes.length; i++) {
            out[i] = bytes[(i + shift) % bytes.length];
        }
        return out;
    }

    private static byte[] xor(byte[] bytes, byte key) {
        byte[] out = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            out[i] = (byte) (bytes[i] ^ key);
        }
        return out;
    }

    /** 先按 4 字节切块（尾块可能不足 4 字节），再按块序反转后拼接。 */
    private static byte[] reverseFourByteBlocks(byte[] bytes) {
        List<byte[]> blocks = new ArrayList<>();
        for (int offset = 0; offset < bytes.length; offset += 4) {
            int length = Math.min(4, bytes.length - offset);
            byte[] block = new byte[length];
            System.arraycopy(bytes, offset, block, 0, length);
            blocks.add(block);
        }
        byte[] out = new byte[bytes.length];
        int cursor = 0;
        for (int i = blocks.size() - 1; i >= 0; i--) {
            byte[] block = blocks.get(i);
            System.arraycopy(block, 0, out, cursor, block.length);
            cursor += block.length;
        }
        return out;
    }

    private static byte[] swapNibbles(byte[] bytes) {
        byte[] out = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xff;
            out[i] = (byte) ((value << 4) | (value >>> 4));
        }
        return out;
    }

    private static byte[] reverseBits(byte[] bytes) {
        byte[] out = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            out[i] = (byte) (Integer.reverse(bytes[i] & 0xff) >>> 24);
        }
        return out;
    }
}
