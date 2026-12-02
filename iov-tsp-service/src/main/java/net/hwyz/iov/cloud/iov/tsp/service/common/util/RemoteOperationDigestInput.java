package net.hwyz.iov.cloud.iov.tsp.service.common.util;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 幂等摘要输入（IOV-TSP-DSN-CR-023 §3.8 唯一形态）。
 * <p>
 * 与 {@link RemoteOperationCanonicalJson} 配对：本记录只承载「语义输入」，
 * canonical JSON 的键序/空集合/缺省字段规则由 canonicalizer 单点实现。
 *
 * @param operationType   操作类型字符串字面量（8 值之一）
 * @param vin             归一后 VIN
 * @param requestedFields 请求字段（可为空，摘要中仍输出 {@code []}）
 * @param targets         目标集合（可为空，摘要中仍输出 {@code []}）
 * @param parameters      操作级参数（可为空，摘要中仍输出 {@code {}}）
 * @author hwyz_leo
 */
public record RemoteOperationDigestInput(String operationType, String vin, List<String> requestedFields,
                                         List<Target> targets, Map<String, Object> parameters) {

    /**
     * 摘要目标项（只含可能出现的三键；缺省即不出现，不补默认值）。
     *
     * @param targetKey       目标键
     * @param action          动作字面量（可空）
     * @param positionPercent 开度百分比（可空）
     * @author hwyz_leo
     */
    public record Target(String targetKey, String action, Integer positionPercent) {
    }

    /**
     * VIN 归一（trim + uppercase），确保同一车辆的大小写差异不产生第二个摘要。
     *
     * @param vin 原始 VIN
     * @return 归一 VIN
     */
    public static String normalizeVin(String vin) {
        return vin == null ? null : vin.trim().toUpperCase(Locale.ROOT);
    }
}
