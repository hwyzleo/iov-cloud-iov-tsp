package net.hwyz.iov.cloud.iov.tsp.service.common.util;

import java.security.SecureRandom;

/**
 * 远程操作业务 ID 生成器（IOV-TSP-DSN-CR-023 §3.1）。
 * <p>
 * {@code operationId = "RMT" + 26 位 Crockford Base32 ULID}（共 29 字符）：
 * 前 10 位为 48 位毫秒时间戳（单调可排序），后 16 位为 80 位随机量；
 * 同毫秒内按序号自增保证单调，非敏感、可对外展示。
 *
 * @author hwyz_leo
 */
public final class RemoteOperationIdGenerator {

    private static final char[] CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();

    private static final String PREFIX = "RMT";

    /**
     * 下行 Envelope message_id 前缀（IOV-TSP-DSN-CR-024 §14.2：每传输唯一 ULID）
     */
    private static final String MESSAGE_PREFIX = "MSG";

    private static final int TIME_CHARS = 10;

    private static final int RANDOM_CHARS = 16;

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final Object LOCK = new Object();

    private static long lastTimestamp = -1L;

    private static byte[] lastRandom = new byte[RANDOM_CHARS];

    private RemoteOperationIdGenerator() {
    }

    /**
     * 生成新的操作 ID。
     *
     * @return {@code RMT} + 26 位 ULID
     */
    public static String nextOperationId() {
        return PREFIX + ulid(System.currentTimeMillis());
    }

    /**
     * 生成新的下行 Envelope message_id（每实际传输唯一，不得固定由 operationId 派生）。
     *
     * @return {@code MSG} + 26 位 ULID
     */
    public static String nextMessageId() {
        return MESSAGE_PREFIX + ulid(System.currentTimeMillis());
    }

    /**
     * 生成指定前缀的业务 ID（IOV-TSP-DSN-CR-026：审计/覆盖业务号同样使用 26 位 ULID）。
     *
     * @param prefix 业务前缀（如 VSQ/VSE）
     * @return {@code prefix} + 26 位 ULID
     */
    public static String nextId(String prefix) {
        return prefix + ulid(System.currentTimeMillis());
    }

    /**
     * 生成指定时刻的 ULID（测试可用固定时刻）。
     *
     * @param epochMillis 毫秒时刻
     * @return 26 位 ULID
     */
    static String ulid(long epochMillis) {
        synchronized (LOCK) {
            if (epochMillis <= lastTimestamp) {
                // 同毫秒（或时钟回拨）：随机量自增，保证单调
                epochMillis = lastTimestamp;
                increment(lastRandom);
            } else {
                lastTimestamp = epochMillis;
                byte[] fresh = new byte[RANDOM_CHARS];
                for (int i = 0; i < RANDOM_CHARS; i++) {
                    fresh[i] = (byte) RANDOM.nextInt(CROCKFORD.length);
                }
                lastRandom = fresh;
            }
            return encodeTime(epochMillis) + encodeRandom(lastRandom);
        }
    }

    private static String encodeTime(long epochMillis) {
        char[] chars = new char[TIME_CHARS];
        long value = epochMillis;
        for (int i = TIME_CHARS - 1; i >= 0; i--) {
            chars[i] = CROCKFORD[(int) (value & 0x1F)];
            value >>>= 5;
        }
        return new String(chars);
    }

    private static String encodeRandom(byte[] random) {
        char[] chars = new char[RANDOM_CHARS];
        for (int i = 0; i < RANDOM_CHARS; i++) {
            chars[i] = CROCKFORD[random[i] & 0x1F];
        }
        return new String(chars);
    }

    private static void increment(byte[] random) {
        for (int i = random.length - 1; i >= 0; i--) {
            int next = (random[i] + 1) % CROCKFORD.length;
            random[i] = (byte) next;
            if (next != 0) {
                return;
            }
        }
        // 全部回绕：保持原值（概率极低，可接受）
    }
}
