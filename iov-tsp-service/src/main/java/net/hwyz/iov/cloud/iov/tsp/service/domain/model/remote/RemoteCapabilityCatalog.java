package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import java.util.List;

/**
 * 车辆能力目录（IOV-TSP-DSN-CR-023 §3.4 / §12.2 {@code tsp.remote-operation.capability}）。
 * <p>
 * 配置即权威（P0 配置驱动，P2 才落库 + 运营维护）；能力未知一律 fail-closed。
 *
 * @param version               能力目录版本（如 cap-v1）
 * @param supportedOperations   支持的 operationType 字面量
 * @param supportedFields       支持字段（P0 目录）
 * @param unsupportedFields     车型枚举但本车不支持字段
 * @param requiredFields        required 集合（最小必需集，用于 FRESH 判定）
 * @param fieldDictionaryVersion 受理时使用的车端字段字典版本
 * @author hwyz_leo
 */
public record RemoteCapabilityCatalog(String version, List<String> supportedOperations, List<String> supportedFields,
                                      List<String> unsupportedFields, List<String> requiredFields,
                                      String fieldDictionaryVersion) {

    /**
     * 是否支持该操作类型
     *
     * @param operationType operationType 字面量
     * @return true 表示支持
     */
    public boolean supportsOperation(String operationType) {
        return operations().contains(operationType);
    }

    /**
     * 是否支持该字段
     *
     * @param fieldCode 字段码
     * @return true 表示支持
     */
    public boolean supportsField(String fieldCode) {
        return fields().contains(fieldCode);
    }

    /**
     * 不可变操作集合
     *
     * @return 操作字面量列表
     */
    public List<String> operations() {
        return List.copyOf(supportedOperations == null ? List.of() : supportedOperations);
    }

    /**
     * 不可变字段集合
     *
     * @return 字段码列表
     */
    public List<String> fields() {
        return List.copyOf(supportedFields == null ? List.of() : supportedFields);
    }

    /**
     * 不可变 required 集合
     *
     * @return required 字段列表
     */
    public List<String> required() {
        return List.copyOf(requiredFields == null ? List.of() : requiredFields);
    }
}
