package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteCapabilityCatalog;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 能力目录策略（IOV-TSP-DSN-CR-023 §3.2 第 5 步 / §12.2，fail-closed）。
 * <p>
 * 三条硬约束：
 * <ol>
 *   <li>能力目录为空/版本为空/未知 operationType/未知 fieldCode/重复项 → <b>启动失败</b>；</li>
 *   <li>P1/P2 操作类型本期<b>未有业务语义</b>：受理时一律 401203，参数细则标注 {@code TBD-P12}；</li>
 *   <li>能力未知/字段不在支持集 → 401203（不静默裁剪、不动态扩展）。</li>
 * </ol>
 *
 * @author hwyz_leo
 */
public class RemoteCapabilityCatalogPolicy {

    /**
     * P1/P2 参数细则的悬置标记（对应需求 §13 TBD-P12）
     */
    public static final String TBD_P12 = "TBD-P12";

    private final RemoteCapabilityCatalog catalog;

    private final VehicleFieldDictionary dictionary;

    public RemoteCapabilityCatalogPolicy(RemoteCapabilityCatalog catalog, VehicleFieldDictionary dictionary) {
        this.catalog = build(catalog, dictionary);
        this.dictionary = dictionary;
    }

    /**
     * 能力目录
     *
     * @return 目录
     */
    public RemoteCapabilityCatalog catalog() {
        return catalog;
    }

    /**
     * 校验 operationType 是否在本期能力目录内（含 P0 门禁）。
     *
     * @param type 操作类型
     * @throws BusinessException 401203（不支持/能力未知；P1/P2 附带 TBD-P12）
     */
    public void assertOperationSupported(RemoteOperationType type) {
        if (!type.implemented()) {
            throw new BusinessException(RemoteOperationErrorCode.CAPABILITY_NOT_SUPPORTED,
                    "operationType " + type.name() + " 参数细则待需求细化（" + TBD_P12 + "），本期不支持");
        }
        if (!catalog.supportsOperation(type.name())) {
            throw new BusinessException(RemoteOperationErrorCode.CAPABILITY_NOT_SUPPORTED,
                    "该车型能力目录不支持 operationType " + type.name());
        }
    }

    /**
     * 校验请求字段集合（目录外/本期不启用 → 401203）。
     *
     * @param requestedFields 请求字段
     */
    public void assertFieldsSupported(List<String> requestedFields) {
        if (requestedFields == null) {
            return;
        }
        for (String fieldCode : requestedFields) {
            if (fieldCode == null || fieldCode.isBlank()) {
                continue;
            }
            if (!dictionary.inDirectory(fieldCode.trim()) || !catalog.supportsField(fieldCode.trim())) {
                throw new BusinessException(RemoteOperationErrorCode.CAPABILITY_NOT_SUPPORTED,
                        "字段不在支持目录内: " + fieldCode);
            }
        }
    }

    /**
     * 当前能力目录（对客 VO 投影用）。
     *
     * @return 允许的操作类型字面量
     */
    public List<String> supportedOperations() {
        return catalog.operations();
    }

    /**
     * 支持字段
     *
     * @return 字段码
     */
    public List<String> supportedFields() {
        return catalog.fields();
    }

    /**
     * 车型枚举但本车不支持字段
     *
     * @return 字段码
     */
    public List<String> unsupportedFields() {
        return List.copyOf(catalog.unsupportedFields() == null ? List.of() : catalog.unsupportedFields());
    }

    /**
     * required 集合
     *
     * @return 字段码
     */
    public List<String> requiredFields() {
        return catalog.required();
    }

    /**
     * 构建并 fail-fast 校验目录（缺失/重复/未知枚举一律抛 {@link IllegalStateException} 使启动失败）。
     *
     * @param raw        原始目录
     * @param dictionary 字段字典
     * @return 不可变目录
     */
    static RemoteCapabilityCatalog build(RemoteCapabilityCatalog raw, VehicleFieldDictionary dictionary) {
        if (raw == null) {
            throw new IllegalStateException("tsp.remote-operation.capability is required");
        }
        if (raw.version() == null || raw.version().isBlank()) {
            throw new IllegalStateException("tsp.remote-operation.capability.version must not be blank");
        }
        List<String> operations = validateOperations(raw.supportedOperations());
        List<String> fields = validateFields(raw.supportedFields(), dictionary, "supported-fields");
        List<String> unsupported = validateFields(raw.unsupportedFields(), dictionary, "unsupported-fields");
        List<String> required = raw.requiredFields() == null || raw.requiredFields().isEmpty()
                ? List.copyOf(fields) : validateFields(raw.requiredFields(), dictionary, "required-fields");
        if (!fields.containsAll(required)) {
            throw new IllegalStateException("tsp.remote-operation.capability.required-fields must be a subset of supported-fields");
        }
        if (raw.fieldDictionaryVersion() == null || raw.fieldDictionaryVersion().isBlank()) {
            throw new IllegalStateException("tsp.remote-operation.field-dictionary.version must not be blank");
        }
        return new RemoteCapabilityCatalog(raw.version(), operations, fields, unsupported, required,
                raw.fieldDictionaryVersion());
    }

    private static List<String> validateOperations(List<String> operations) {
        if (operations == null || operations.isEmpty()) {
            throw new IllegalStateException("tsp.remote-operation.capability supported-operations must not be empty");
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String operation : operations) {
            if (operation == null || operation.isBlank()) {
                throw new IllegalStateException("capability supported-operations contains blank entry");
            }
            String literal = operation.trim();
            RemoteOperationType type = RemoteOperationType.parse(literal)
                    .orElseThrow(() -> new IllegalStateException("unknown operationType in capability: " + literal));
            if (!type.name().equals(literal)) {
                throw new IllegalStateException("operationType must be wire literal: " + literal);
            }
            if (!unique.add(literal)) {
                throw new IllegalStateException("duplicate operationType in capability: " + literal);
            }
        }
        return List.copyOf(unique);
    }

    private static List<String> validateFields(List<String> fields, VehicleFieldDictionary dictionary, String section) {
        if (fields == null) {
            return List.of();
        }
        List<String> result = new ArrayList<>(fields.size());
        Set<String> unique = new LinkedHashSet<>();
        for (String field : fields) {
            if (field == null || field.isBlank()) {
                throw new IllegalStateException("capability " + section + " contains blank entry");
            }
            String code = field.trim();
            if (RemoteVehicleFieldCode.parse(code).isEmpty() || !dictionary.inDirectory(code)) {
                throw new IllegalStateException("unknown fieldCode in capability " + section + ": " + code);
            }
            if (!unique.add(code)) {
                throw new IllegalStateException("duplicate fieldCode in capability " + section + ": " + code);
            }
            result.add(code);
        }
        return List.copyOf(result);
    }
}
