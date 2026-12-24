package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

/**
 * 车辆昵称规范化与校验策略（IOV-TSP-DSN-CR-028 D028-04）。
 * <p>
 * 纯函数、无 I/O：
 * <ul>
 *   <li>null 或空串 → null（清除）；</li>
 *   <li>拒绝换行与控制字符（C0/C1，如 {@code \n\r\t}）；</li>
 *   <li>trim 首尾空白后，仅空白视为非法；</li>
 *   <li>按 Unicode 码点计数，上限 20（emoji 等 4 字节字符按 1 码点计）。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
public final class VehicleNicknamePolicy {

    /**
     * 昵称码点长度上限
     */
    public static final int MAX_CODE_POINTS = 20;

    private VehicleNicknamePolicy() {
    }

    /**
     * 规范化并校验昵称。
     *
     * @param raw 原始昵称（可空）
     * @return 规范化后的昵称；null 表示清除
     * @throws IllegalArgumentException 仅空白、含换行/控制字符或超过 20 码点
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        if (raw.isEmpty()) {
            return null;
        }
        if (containsControlChar(raw)) {
            throw new IllegalArgumentException("nickname contains control character");
        }
        String trimmed = stripWhitespace(raw);
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("nickname is blank");
        }
        if (trimmed.codePointCount(0, trimmed.length()) > MAX_CODE_POINTS) {
            throw new IllegalArgumentException("nickname too long");
        }
        return trimmed;
    }

    private static boolean containsControlChar(String value) {
        for (int i = 0; i < value.length(); ) {
            int cp = value.codePointAt(i);
            if (Character.isISOControl(cp)) {
                return true;
            }
            i += Character.charCount(cp);
        }
        return false;
    }

    private static String stripWhitespace(String value) {
        int start = 0;
        int end = value.length();
        while (start < end) {
            int cp = value.codePointAt(start);
            if (!Character.isWhitespace(cp)) {
                break;
            }
            start += Character.charCount(cp);
        }
        while (end > start) {
            int cp = value.codePointBefore(end);
            if (!Character.isWhitespace(cp)) {
                break;
            }
            end -= Character.charCount(cp);
        }
        return value.substring(start, end);
    }
}
