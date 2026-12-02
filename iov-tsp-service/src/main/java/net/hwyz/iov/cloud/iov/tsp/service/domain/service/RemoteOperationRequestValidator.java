package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationTargetAction;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.CreateRemoteOperationRequest;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.RemoteOperationTargetRequest;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationDigestInput;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 受理参数/目标/字段的取值域校验（IOV-TSP-DSN-CR-023 §3.2 第 6 步）。
 * <p>
 * 只做<b>结构与非歧义</b>校验，不补默认值：缺省 {@code action}/{@code positionPercent}/参数按业务
 * 默认语义执行，但<b>不得</b>写入幂等摘要（F1 规则 4/4a）。
 * <p>
 * P1（WINDOW_x/LOCK/UNLOCK）与 P2（CLIMATE_*）的结构规则在本类保留（枚举与校验层支持），
 * 但业务语义门禁在 {@link RemoteCapabilityCatalogPolicy} 处以 401203（{@code TBD-P12}）短路。
 *
 * @author hwyz_leo
 */
public class RemoteOperationRequestValidator {

    /**
     * 目标键语法
     */
    private static final String TARGET_KEY_PATTERN = "^[A-Z_]+:[A-Z_]+$";

    /**
     * WINDOW 段合法目标
     */
    private static final Set<String> WINDOW_TARGETS = Set.of("WINDOW:FRONT_LEFT", "WINDOW:FRONT_RIGHT",
            "WINDOW:REAR_LEFT", "WINDOW:REAR_RIGHT", "WINDOW:ALL");

    /**
     * 寻车模式词表
     */
    private static final Set<String> FIND_VEHICLE_MODES = Set.of("LIGHT_ONLY", "HORN_ONLY", "LIGHT_AND_HORN");

    private final RemoteCapabilityCatalogPolicy capabilityPolicy;

    private final int maxTargets;

    private final int maxRequestedFields;

    public RemoteOperationRequestValidator(RemoteCapabilityCatalogPolicy capabilityPolicy, int maxTargets,
                                           int maxRequestedFields) {
        this.capabilityPolicy = capabilityPolicy;
        this.maxTargets = maxTargets;
        this.maxRequestedFields = maxRequestedFields;
    }

    /**
     * 校验并归一（不补默认值）。
     *
     * @param operationTypeLiteral 请求 operationType 字面量
     * @param request              创建请求
     * @return 校验结果
     * @throws BusinessException 401203 / 401204
     */
    public ValidatedOperation validate(String operationTypeLiteral, CreateRemoteOperationRequest request) {
        RemoteOperationType type = RemoteOperationType.parse(operationTypeLiteral)
                .orElseThrow(() -> new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                        "operationType 非法（禁止别名归一）: " + operationTypeLiteral));
        // 第 5 步：能力目录（P1/P2 → 401203 + TBD-P12）
        capabilityPolicy.assertOperationSupported(type);
        if (request == null) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID, "请求体缺失");
        }

        List<RemoteOperationDigestInput.Target> targets = validateTargets(type, request.getTargets());
        List<String> requestedFields = validateRequestedFields(type, request.getRequestedFields());
        Map<String, Object> parameters = validateParameters(type, request.getParameters());
        return new ValidatedOperation(type, targets, requestedFields, parameters);
    }

    private List<RemoteOperationDigestInput.Target> validateTargets(RemoteOperationType type,
                                                                   List<RemoteOperationTargetRequest> rawTargets) {
        List<RemoteOperationTargetRequest> targets = rawTargets == null ? List.of() : rawTargets;
        boolean windowType = type == RemoteOperationType.WINDOW_OPEN || type == RemoteOperationType.WINDOW_CLOSE;
        if (!windowType && !targets.isEmpty()) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    type.name() + " 必须缺省或空数组 targets");
        }
        if (windowType && targets.isEmpty()) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    type.name() + " 的 targets 必填（1.." + maxTargets + "）");
        }
        if (targets.size() > maxTargets) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    "targets 超过上限 " + maxTargets);
        }
        Set<String> seen = new LinkedHashSet<>();
        List<RemoteOperationDigestInput.Target> normalized = new ArrayList<>(targets.size());
        for (RemoteOperationTargetRequest target : targets) {
            if (target == null) {
                throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID, "targets 项为空");
            }
            // targets[].parameters 一律 401204（v0.7 平铺结构，禁止嵌套容器）
            if (target.getParameters() != null) {
                throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                        "禁止在 target 内嵌套 parameters");
            }
            String targetKey = target.getTargetKey() == null ? null : target.getTargetKey().trim();
            if (targetKey == null || !targetKey.matches(TARGET_KEY_PATTERN)) {
                throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                        "targetKey 语法非法: " + target.getTargetKey());
            }
            if (!WINDOW_TARGETS.contains(targetKey)) {
                // 其它 capability 段本期不支持（不静默归一）
                throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                        "targetKey 不在本期值域: " + targetKey);
            }
            if (!seen.add(targetKey)) {
                throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                        "重复 targetKey: " + targetKey);
            }
            String action = validateAction(type, target.getAction());
            Integer positionPercent = validatePositionPercent(type, target.getPositionPercent());
            normalized.add(new RemoteOperationDigestInput.Target(targetKey, action, positionPercent));
        }
        if (seen.contains("WINDOW:ALL") && seen.size() > 1) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    "WINDOW:ALL 与具体窗互斥");
        }
        return normalized;
    }

    private String validateAction(RemoteOperationType type, String rawAction) {
        if (rawAction == null || rawAction.isBlank()) {
            return null;
        }
        RemoteOperationTargetAction action = RemoteOperationTargetAction.parse(rawAction)
                .orElseThrow(() -> new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                        "action 非法: " + rawAction));
        if (action.getDerivedFrom() != type) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    "action 与 operationType 不一致: " + rawAction);
        }
        return action.name();
    }

    private Integer validatePositionPercent(RemoteOperationType type, Integer positionPercent) {
        if (positionPercent == null) {
            return null;
        }
        if (positionPercent < 0 || positionPercent > 100) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    "positionPercent 越界: " + positionPercent);
        }
        if (type == RemoteOperationType.WINDOW_CLOSE && positionPercent != 0) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    "WINDOW_CLOSE 的 positionPercent 只能为 0");
        }
        return positionPercent;
    }

    private List<String> validateRequestedFields(RemoteOperationType type, List<String> rawFields) {
        List<String> fields = rawFields == null ? List.of() : rawFields;
        if (type != RemoteOperationType.STATE_REFRESH && !fields.isEmpty()) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    "requestedFields 仅 STATE_REFRESH 可传");
        }
        if (fields.size() > maxRequestedFields) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    "requestedFields 超过上限 " + maxRequestedFields);
        }
        List<String> normalized = new ArrayList<>(fields.size());
        for (String field : fields) {
            if (field == null || field.isBlank()) {
                throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                        "requestedFields 含空值");
            }
            normalized.add(field.trim());
        }
        capabilityPolicy.assertFieldsSupported(normalized);
        return normalized;
    }

    private Map<String, Object> validateParameters(RemoteOperationType type, Map<String, Object> rawParameters) {
        Map<String, Object> parameters = rawParameters == null ? Map.of() : rawParameters;
        if (parameters.containsKey("positionPercent")) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                    "开度只能由 targets[].positionPercent 承载，禁止放在全局 parameters");
        }
        Set<String> allowed = switch (type) {
            case FIND_VEHICLE -> Set.of("mode", "durationSeconds");
            case CLIMATE_ON -> Set.of("targetTempCelsius", "zone", "durationMinutes");
            case CLIMATE_OFF -> Set.of("zone");
            default -> Set.of();
        };
        for (String key : parameters.keySet()) {
            if (!allowed.contains(key)) {
                throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                        type.name() + " 不接受参数键: " + key);
            }
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        if (type == RemoteOperationType.FIND_VEHICLE) {
            Object mode = parameters.get("mode");
            if (mode != null) {
                String modeText = String.valueOf(mode);
                if (!FIND_VEHICLE_MODES.contains(modeText)) {
                    throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                            "mode 非法: " + modeText);
                }
                normalized.put("mode", modeText);
            }
            Object duration = parameters.get("durationSeconds");
            if (duration != null) {
                int seconds = requireInt(duration, "durationSeconds");
                if (seconds < 1 || seconds > 30) {
                    throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID,
                            "durationSeconds 越界: " + seconds);
                }
                normalized.put("durationSeconds", seconds);
            }
        } else {
            normalized.putAll(parameters);
        }
        return normalized;
    }

    private int requireInt(Object value, String field) {
        if (value instanceof Integer intValue) {
            return intValue;
        }
        if (value instanceof Number number) {
            double asDouble = number.doubleValue();
            if (asDouble == Math.rint(asDouble)) {
                return (int) asDouble;
            }
        }
        if (value instanceof String text && text.matches("^\\d{1,4}$")) {
            return Integer.parseInt(text);
        }
        throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID, field + " 必须为整数");
    }

    /**
     * 校验结果（供摘要与落库共用）。
     *
     * @param type            操作类型
     * @param targets         归一目标（缺省字段不补）
     * @param requestedFields 请求字段（原样，不展开默认值）
     * @param parameters      操作级参数（键升序由摘要器保证）
     * @author hwyz_leo
     */
    public record ValidatedOperation(RemoteOperationType type, List<RemoteOperationDigestInput.Target> targets,
                                     List<String> requestedFields, Map<String, Object> parameters) {
    }
}
