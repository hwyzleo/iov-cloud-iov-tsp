package net.hwyz.iov.cloud.iov.tsp.service.common.util;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * canonical JSON 唯一实现（IOV-TSP-DSN-CR-023 §3.8 / §7.12.5，冻结规则 F1）。
 * <p>
 * 幂等摘要与任何后续第二用途（如对账）<b>必须复用同一实现</b>；禁止 pipe 拼接、禁止按字段
 * 出现顺序拼接、禁止依赖 Java 默认 {@code toString}/JSON 序列化顺序派生摘要。
 * <p>
 * 冻结规则：
 * <ol>
 *   <li>UTF-8；对象键按 <b>code point 升序</b>（递归）；<b>无空格</b>；字符串按 JSON 标准转义；</li>
 *   <li>整数：十进制、<b>无前导零</b>、无小数点；小数：定点十进制并去尾零（{@code 16.0→16}、{@code 0.5→0.5}）；</li>
 *   <li>空集合必须输出：{@code "targets":[]}、{@code "requestedFields":[]}、{@code "parameters":{}}；</li>
 *   <li>缺省字段不输出、不补默认值（不补 {@code action}、不补 {@code positionPercent=100}）；</li>
 *   <li>数组顺序：{@code targets} 按 targetKey 升序、{@code requestedFields} 升序去重，其余不得重排；</li>
 *   <li>摘要对象固定 5 键且全部必现：{@code operationType}、{@code vin}、{@code requestedFields}、
 *       {@code targets}、{@code parameters}（<b>不含 capabilityVersion</b>）。</li>
 * </ol>
 *
 * @author hwyz_leo
 */
public final class RemoteOperationCanonicalJson {

    private RemoteOperationCanonicalJson() {
    }

    /**
     * 序列化为 canonical JSON 串（无空白、键升序、数值规范）。
     *
     * @param value 由 {@link Map}、{@link Collection}、{@link String}、{@link Number}、
     *              {@link Boolean}、{@code null} 组成的值
     * @return canonical JSON；入参为 null 时返回 {@code null}
     */
    public static String canonicalize(Object value) {
        StringBuilder builder = new StringBuilder(256);
        write(builder, value);
        return builder.toString();
    }

    /**
     * 计算摘要对象的 canonical JSON（固定 5 键，空集合必现，缺省字段不出现）。
     *
     * @param input 摘要输入
     * @return canonical JSON
     */
    public static String canonicalDigestJson(RemoteOperationDigestInput input) {
        Map<String, Object> digest = new TreeMap<>(Comparator.naturalOrder());
        digest.put("operationType", input.operationType());
        digest.put("vin", input.vin());
        digest.put("requestedFields", normalizeFields(input.requestedFields()));
        digest.put("targets", normalizeTargets(input.targets()));
        digest.put("parameters", normalizeParameters(input.parameters()));
        return canonicalize(digest);
    }

    /**
     * 计算 {@code request_digest = SHA-256(canonicalDigestJson)}。
     *
     * @param input 摘要输入
     * @return 小写十六进制摘要
     */
    public static String requestDigest(RemoteOperationDigestInput input) {
        return DigestUtils.sha256Hex(canonicalDigestJson(input));
    }

    /**
     * {@code requestedFields}：升序去重；缺省/空 → {@code []}（规则 3/5）。
     */
    private static List<String> normalizeFields(List<String> requestedFields) {
        if (requestedFields == null || requestedFields.isEmpty()) {
            return List.of();
        }
        return requestedFields.stream()
                .filter(field -> field != null && !field.isBlank())
                .map(String::trim)
                .distinct()
                .sorted()
                .toList();
    }

    /**
     * {@code targets}：按 targetKey 升序；每项只输出实际给出的键（规则 3/4/5）。
     */
    private static List<Map<String, Object>> normalizeTargets(List<RemoteOperationDigestInput.Target> targets) {
        if (targets == null || targets.isEmpty()) {
            return List.of();
        }
        List<RemoteOperationDigestInput.Target> sorted = new ArrayList<>(targets);
        sorted.sort(Comparator.comparing(RemoteOperationDigestInput.Target::targetKey,
                Comparator.nullsFirst(Comparator.naturalOrder())));
        List<Map<String, Object>> normalized = new ArrayList<>(sorted.size());
        for (RemoteOperationDigestInput.Target target : sorted) {
            Map<String, Object> item = new TreeMap<>(Comparator.naturalOrder());
            // 缺省字段不输出：action / positionPercent 为 null 即该键不出现（不补 100、不补 action）
            if (target.targetKey() != null) {
                item.put("targetKey", target.targetKey());
            }
            if (target.action() != null && !target.action().isBlank()) {
                item.put("action", target.action());
            }
            if (target.positionPercent() != null) {
                item.put("positionPercent", target.positionPercent());
            }
            normalized.add(item);
        }
        return normalized;
    }

    /**
     * {@code parameters}：键升序；缺省/空 → {@code {}}（规则 3/4a：业务默认值不进摘要）。
     */
    private static Map<String, Object> normalizeParameters(Map<String, Object> parameters) {
        if (parameters == null || parameters.isEmpty()) {
            return new TreeMap<>();
        }
        Map<String, Object> sorted = new TreeMap<>(Comparator.naturalOrder());
        sorted.putAll(parameters);
        return sorted;
    }

    /**
     * 递归写出 canonical JSON。
     */
    private static void write(StringBuilder builder, Object value) {
        if (value == null) {
            builder.append("null");
            return;
        }
        if (value instanceof String text) {
            writeString(builder, text);
            return;
        }
        if (value instanceof Boolean bool) {
            builder.append(bool.booleanValue() ? "true" : "false");
            return;
        }
        if (value instanceof Number number) {
            builder.append(numberToCanonical(number));
            return;
        }
        if (value instanceof Map<?, ?> map) {
            writeObject(builder, map);
            return;
        }
        if (value instanceof Collection<?> collection) {
            writeArray(builder, collection);
            return;
        }
        // 其他类型（如枚举）按字符串处理，避免隐式 toString 引入不可控表示
        writeString(builder, String.valueOf(value));
    }

    private static void writeObject(StringBuilder builder, Map<?, ?> map) {
        // 键按 code point 升序（TreeMap 的自然顺序等价于 UTF-16 码元序，对 ASCII 键与 code point 序一致）
        Map<String, Object> sorted = new TreeMap<>(Comparator.naturalOrder());
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            sorted.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        builder.append('{');
        boolean first = true;
        for (Map.Entry<String, Object> entry : sorted.entrySet()) {
            if (!first) {
                builder.append(',');
            }
            first = false;
            writeString(builder, entry.getKey());
            builder.append(':');
            write(builder, entry.getValue());
        }
        builder.append('}');
    }

    private static void writeArray(StringBuilder builder, Collection<?> values) {
        builder.append('[');
        boolean first = true;
        for (Object item : values) {
            if (!first) {
                builder.append(',');
            }
            first = false;
            write(builder, item);
        }
        builder.append(']');
    }

    /**
     * 数值规范化：整数无小数点/无前导零；小数定点去尾零。
     */
    static String numberToCanonical(Number number) {
        BigDecimal decimal;
        if (number instanceof BigDecimal bigDecimal) {
            decimal = bigDecimal;
        } else if (number instanceof BigInteger bigInteger) {
            return bigInteger.toString();
        } else if (number instanceof Double || number instanceof Float
                || number instanceof java.math.BigDecimal) {
            decimal = BigDecimal.valueOf(number.doubleValue());
        } else {
            // 整型族（Byte/Short/Integer/Long）：直接十进制
            return new BigInteger(number.toString()).toString();
        }
        if (decimal.signum() == 0) {
            return "0";
        }
        BigDecimal stripped = decimal.stripTrailingZeros();
        if (stripped.scale() <= 0) {
            return stripped.toBigInteger().toString();
        }
        return stripped.toPlainString();
    }

    /**
     * JSON 字符串转义（仅转义必需字符，非 ASCII 直出 UTF-8）。
     */
    static void writeString(StringBuilder builder, String text) {
        builder.append('"');
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\b' -> builder.append("\\b");
                case '\f' -> builder.append("\\f");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        builder.append(String.format("\\u%04x", (int) ch));
                    } else {
                        builder.append(ch);
                    }
                }
            }
        }
        builder.append('"');
    }
}
