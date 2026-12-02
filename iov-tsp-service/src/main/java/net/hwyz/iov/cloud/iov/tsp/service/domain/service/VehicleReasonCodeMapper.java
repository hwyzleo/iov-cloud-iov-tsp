package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationReasonCode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 车端原始数字码 → 云端受控 reasonCode 的<b>确定性</b>映射（IOV-TSP-DSN-CR-023 §3.7.1）。
 * <p>
 * 约束：
 * <ol>
 *   <li>原始数字码<b>原文</b>写入 {@code tb_remote_operation.vehicle_reason_code} 与事件摘录，
 *       禁止用受控码反推；</li>
 *   <li>按<b>精确码值</b>映射，<b>禁止码段区间</b>匹配，禁止「或」模糊表述；</li>
 *   <li>表外数字码一律 {@code VEHICLE_INTERNAL} 并保留原值（不猜语义）；
 *       {@code 2002}/{@code 9002}/{@code 9003} 自 v0.7 起在表内，<b>不适用</b>表外兜底；</li>
 *   <li>SOME/IP wire {@code return_code}(0x00–0x08) 属车端内部码，云端不接收、不映射。</li>
 * </ol>
 *
 * @author hwyz_leo
 */
public class VehicleReasonCodeMapper {

    /**
     * 契约强制要求的三个码值（配置缺项 → 启动失败，IOV-TSP-DSN-CR-023 §12.2）
     */
    public static final Map<Integer, RemoteOperationReasonCode> REQUIRED_CODES = Map.of(
            2002, RemoteOperationReasonCode.VEHICLE_OPERATION_EXPIRED,
            9002, RemoteOperationReasonCode.RESULT_UNKNOWN,
            9003, RemoteOperationReasonCode.VEHICLE_INTERNAL);

    /**
     * 契约冻结的默认码表（15 个码值 + 成功码 0）
     */
    private static final Map<Integer, RemoteOperationReasonCode> DEFAULT_TABLE = defaultTable();

    private final Map<Integer, RemoteOperationReasonCode> table;

    private final RemoteOperationReasonCode fallback;

    /**
     * 使用契约默认码表构造
     */
    public VehicleReasonCodeMapper() {
        this(DEFAULT_TABLE, RemoteOperationReasonCode.VEHICLE_INTERNAL);
    }

    /**
     * 使用配置码表构造（配置值需先经 {@link #validateConfiguredTable(Map)} 校验）
     *
     * @param table    数字码 → 受控码（键必须为精确整数）
     * @param fallback 表外兜底（固定 VEHICLE_INTERNAL）
     */
    public VehicleReasonCodeMapper(Map<Integer, RemoteOperationReasonCode> table,
                                   RemoteOperationReasonCode fallback) {
        // 注意：0（成功）映射为 null，禁止用 Map.copyOf（不接受 null 值）
        this.table = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(table));
        this.fallback = Objects.requireNonNullElse(fallback, RemoteOperationReasonCode.VEHICLE_INTERNAL);
    }

    /**
     * 映射车端数字码（uint32 原值以 Long 保留）
     *
     * @param vehicleReasonCode 车端原始码（可空）
     * @param defaultWhenAbsent 无码时的取值（如 RESULT_UNKNOWN）
     * @return 受控原因码；{@code 0} 返回 null（成功无原因码）
     */
    public RemoteOperationReasonCode map(Long vehicleReasonCode, RemoteOperationReasonCode defaultWhenAbsent) {
        if (vehicleReasonCode == null) {
            return defaultWhenAbsent;
        }
        if (vehicleReasonCode == 0L) {
            return null;
        }
        if (vehicleReasonCode > Integer.MAX_VALUE) {
            // uint32 表外码：原值另存，受控码兜底（不猜语义、不截断）
            return fallback;
        }
        return table.getOrDefault(vehicleReasonCode.intValue(), fallback);
    }

    /**
     * 映射车端数字码（表外兜底 VEHICLE_INTERNAL）
     *
     * @param vehicleReasonCode 车端原始码
     * @return 受控原因码
     */
    public RemoteOperationReasonCode map(Long vehicleReasonCode) {
        return map(vehicleReasonCode, null);
    }

    /**
     * 是否成功码（{@code 0}）
     *
     * @param vehicleReasonCode 车端原始码
     * @return true 表示成功
     */
    public static boolean successCode(Long vehicleReasonCode) {
        return vehicleReasonCode != null && vehicleReasonCode == 0L;
    }

    /**
     * 受控码是否可重试（由受控码唯一决定）
     *
     * @param reasonCode 受控码
     * @return true 表示可重试
     */
    public static boolean retryable(RemoteOperationReasonCode reasonCode) {
        return reasonCode != null && reasonCode.isRetryable();
    }

    /**
     * 校验配置码表（fail-fast）：
     * 必须含 {@code 2002/9002/9003}；键必须为精确整数（禁止码段区间/通配）；值必须为受控码。
     *
     * @param configured 配置码表（键=数字码字符串，值=受控码名）
     * @throws IllegalStateException 配置非法
     */
    public static void validateConfiguredTable(Map<String, String> configured) {
        if (configured == null || configured.isEmpty()) {
            throw new IllegalStateException("tsp.remote-operation.result.reason-codes must not be empty");
        }
        Map<Integer, RemoteOperationReasonCode> parsed = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : configured.entrySet()) {
            String key = entry.getKey();
            if (key == null || !key.matches("^\\d{1,6}$")) {
                throw new IllegalStateException(
                        "tsp.remote-operation.result.reason-codes key must be an exact integer code: " + key);
            }
            Integer code = Integer.valueOf(key);
            RemoteOperationReasonCode reasonCode = parseReasonCode(entry.getValue());
            parsed.put(code, reasonCode);
        }
        for (Map.Entry<Integer, RemoteOperationReasonCode> required : REQUIRED_CODES.entrySet()) {
            RemoteOperationReasonCode actual = parsed.get(required.getKey());
            if (actual != required.getValue()) {
                throw new IllegalStateException("tsp.remote-operation.result.reason-codes missing or wrong mapping: "
                        + required.getKey() + " -> " + required.getValue());
            }
        }
    }

    /**
     * 解析配置码表为映射器
     *
     * @param configured 配置码表
     * @return 映射器
     */
    public static VehicleReasonCodeMapper fromConfiguredTable(Map<String, String> configured) {
        validateConfiguredTable(configured);
        Map<Integer, RemoteOperationReasonCode> parsed = new LinkedHashMap<>();
        configured.forEach((key, value) -> parsed.put(Integer.valueOf(key), parseReasonCode(value)));
        return new VehicleReasonCodeMapper(parsed, RemoteOperationReasonCode.VEHICLE_INTERNAL);
    }

    private static RemoteOperationReasonCode parseReasonCode(String value) {
        if (value == null || value.isBlank() || "NULL".equalsIgnoreCase(value.trim())) {
            // 仅 0（成功）允许 NULL：由调用方用 0 键表达
            return null;
        }
        try {
            return RemoteOperationReasonCode.valueOf(value.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("unknown remote control reason code: " + value);
        }
    }

    private static Map<Integer, RemoteOperationReasonCode> defaultTable() {
        Map<Integer, RemoteOperationReasonCode> table = new LinkedHashMap<>();
        table.put(0, null);
        table.put(1004, RemoteOperationReasonCode.VEHICLE_PARAM_INVALID);
        table.put(2002, RemoteOperationReasonCode.VEHICLE_OPERATION_EXPIRED);
        table.put(2003, RemoteOperationReasonCode.VEHICLE_IDEMPOTENCY_REJECTED);
        table.put(3001, RemoteOperationReasonCode.CAPABILITY_MISMATCH);
        table.put(3002, RemoteOperationReasonCode.CAPABILITY_MISMATCH);
        table.put(3003, RemoteOperationReasonCode.CAPABILITY_MISMATCH);
        table.put(4001, RemoteOperationReasonCode.VEHICLE_SAFETY_REJECTED);
        table.put(4002, RemoteOperationReasonCode.VEHICLE_SAFETY_REJECTED);
        table.put(4003, RemoteOperationReasonCode.VEHICLE_SAFETY_REJECTED);
        table.put(4004, RemoteOperationReasonCode.VEHICLE_SAFETY_REJECTED);
        table.put(5001, RemoteOperationReasonCode.VEHICLE_BUSY);
        table.put(5002, RemoteOperationReasonCode.VEHICLE_EXEC_FAILED);
        table.put(5003, RemoteOperationReasonCode.VEHICLE_INTERNAL);
        table.put(5004, RemoteOperationReasonCode.VEHICLE_CONTROLLER_SLEEPING);
        table.put(9001, RemoteOperationReasonCode.VEHICLE_INTERNAL);
        table.put(9002, RemoteOperationReasonCode.RESULT_UNKNOWN);
        table.put(9003, RemoteOperationReasonCode.VEHICLE_INTERNAL);
        return table;
    }
}
