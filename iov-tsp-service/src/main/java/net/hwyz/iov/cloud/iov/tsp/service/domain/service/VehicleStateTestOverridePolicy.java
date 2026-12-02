package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationPhase;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.MptVehicleStateTestOverrideRequest;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.DigestUtils;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateTestOverride;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * 测试覆盖策略（IOV-TSP-DSN-CR-026 D026-10 §12.2～§12.4，确定性、无 I/O）。
 * <p>
 * 职责：
 * <ol>
 *   <li><b>整批纯校验</b>（零写入）：字段必须在 29 个 P0 目录内、不重复；质量四值；VALID 值必须匹配
 *       字段目录类型/枚举/精度/上下限；非 VALID 值必须为 null；collectedAt 必须是带 Z/offset 的绝对时刻
 *       且不得晚于 {@code now + clockSkewTolerance}；</li>
 *   <li><b>能力目录约束</b>：当前能力标为 unsupported 的字段只允许 {@code quality=UNSUPPORTED}，
 *       请求 VALID → 401203（不静默裁剪）；</li>
 *   <li><b>有效字段构造</b>：覆盖字段整体替换同 fieldCode 的完整元数据（不接受 value 来自测试而
 *       collectedAt/source 来自真实上报的混合事实）；</li>
 *   <li><b>有效版本</b>：{@code test-<16位摘要>}，随任一覆盖值/质量/时间变化，且不回写原始快照。</li>
 * </ol>
 * 错误码：目录外/P2/能力不支持 → 401203；字段值或结构非法 → 401204。均无新增 HTTP 业务错误码。
 *
 * @author hwyz_leo
 */
public class VehicleStateTestOverridePolicy {

    /**
     * 有效版本前缀（有覆盖时使用，无覆盖时等于基础版本）
     */
    public static final String EFFECTIVE_VERSION_PREFIX = "test-";

    /**
     * 摘要截取长度
     */
    private static final int DIGEST_LENGTH = 16;

    private final VehicleFieldDictionary dictionary;

    private final RemoteCapabilityCatalogPolicy capabilityPolicy;

    private final Duration clockSkewTolerance;

    public VehicleStateTestOverridePolicy(VehicleFieldDictionary dictionary,
                                          RemoteCapabilityCatalogPolicy capabilityPolicy,
                                          Duration clockSkewTolerance) {
        this.dictionary = dictionary;
        this.capabilityPolicy = capabilityPolicy;
        this.clockSkewTolerance = clockSkewTolerance;
    }

    /**
     * 整批纯校验并构建覆盖行（不写库；任一非法即整批抛错）。
     *
     * @param vin        归一 VIN
     * @param fields     请求字段
     * @param now        服务端当前时刻
     * @param ttlSeconds 字段 → 云端 TTL 秒数
     * @return 待 upsert 的覆盖行（保持请求顺序）
     * @throws BusinessException 401203（目录/能力不支持）或 401204（字段值/结构非法）
     */
    public List<VehicleStateTestOverride> validate(String vin, List<MptVehicleStateTestOverrideRequest.Field> fields,
                                                   Instant now, ToIntFunction<String> ttlSeconds) {
        if (fields == null || fields.isEmpty()) {
            throw paramInvalid("fields 不得为空");
        }
        if (fields.size() > dictionary.p0Catalog().size()) {
            throw paramInvalid("fields 数量超过 P0 目录上限");
        }
        Set<String> seen = new LinkedHashSet<>();
        List<VehicleStateTestOverride> result = new ArrayList<>(fields.size());
        for (MptVehicleStateTestOverrideRequest.Field field : fields) {
            if (field == null || field.getFieldCode() == null || field.getFieldCode().isBlank()) {
                throw paramInvalid("fieldCode 缺失");
            }
            String fieldCode = field.getFieldCode().trim();
            RemoteVehicleFieldCode code = dictionary.lookup(fieldCode)
                    .filter(candidate -> candidate.getPhase() == RemoteOperationPhase.P0)
                    .orElseThrow(() -> capability("字段不在 29 个 P0 目录内: " + fieldCode));
            if (!seen.add(fieldCode)) {
                throw paramInvalid("fieldCode 重复: " + fieldCode);
            }
            VehicleFieldQuality quality = parseQuality(field.getQuality());
            boolean capabilityUnsupported = capabilityPolicy.unsupportedFields().contains(fieldCode);
            if (capabilityUnsupported && quality != VehicleFieldQuality.UNSUPPORTED) {
                throw capability("字段当前能力不支持，仅允许 quality=UNSUPPORTED: " + fieldCode);
            }
            String value = null;
            if (quality == VehicleFieldQuality.VALID) {
                value = controlledValue(code, field.getValue());
            } else if (field.getValue() != null) {
                throw paramInvalid("非 VALID 字段 value 必须为 null: " + fieldCode);
            }
            Instant collectedAt = parseCollectedAt(field.getCollectedAt(), now);
            if (quality == VehicleFieldQuality.VALID && collectedAt == null) {
                throw paramInvalid("VALID 字段 collectedAt 必填: " + fieldCode);
            }
            int ttl = ttlSeconds.applyAsInt(fieldCode);
            result.add(VehicleStateTestOverride.builder()
                    .vin(vin)
                    .fieldCode(fieldCode)
                    .value(value)
                    .quality(quality)
                    .collectedAt(collectedAt)
                    .receivedAt(now)
                    .cloudTtlSeconds(ttl)
                    .rowVersion(0)
                    .build());
        }
        return result;
    }

    /**
     * 覆盖行 → 有效视图字段（整字段替换：值/质量/来源/时间全部来自覆盖）。
     *
     * @param override 覆盖行
     * @param now      服务端当前时刻（保留参数以便后续派生）
     * @return 有效视图字段
     */
    public VehicleStateField toEffectiveField(VehicleStateTestOverride override, Instant now) {
        RemoteVehicleFieldCode code = dictionary.lookup(override.getFieldCode()).orElse(null);
        int ttlSeconds = Math.max(1, override.getCloudTtlSeconds());
        return VehicleStateField.builder()
                .vin(override.getVin())
                .fieldCode(override.getFieldCode())
                .value(override.getValue())
                .valueType(code == null ? null : code.getValueType())
                .unit(code == null ? null : code.getUnit())
                .quality(override.getQuality())
                .source(VehicleFieldSource.MPT_TEST)
                .collectedAt(override.getCollectedAt())
                .receivedAt(override.getReceivedAt())
                .cloudTtlSeconds(override.getCloudTtlSeconds())
                .expiresAt(override.getCollectedAt() == null ? null
                        : override.getCollectedAt().plusSeconds(ttlSeconds))
                .reasonCode(reasonCode(override.getQuality()))
                .rowVersion(override.getRowVersion())
                .build();
    }

    /**
     * 有效快照版本：无覆盖时等于基础版本；有覆盖时 {@code test-<16位摘要>}。
     *
     * @param vin         归一 VIN
     * @param baseVersion 基础版本（真实快照聚合版本，可空）
     * @param overrides   覆盖行
     * @return 有效版本
     */
    public String effectiveVersion(String vin, String baseVersion, List<VehicleStateTestOverride> overrides) {
        if (overrides == null || overrides.isEmpty()) {
            return baseVersion;
        }
        StringBuilder material = new StringBuilder(vin == null ? "" : vin)
                .append('|').append(baseVersion == null ? "" : baseVersion);
        overrides.stream()
                .sorted(Comparator.comparing(VehicleStateTestOverride::getFieldCode,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(override -> material.append('|').append(override.getFieldCode())
                        .append(':').append(override.getValue() == null ? "" : override.getValue())
                        .append('/').append(override.getQuality() == null ? "" : override.getQuality().name())
                        .append('@').append(override.getCollectedAt() == null ? "" : override.getCollectedAt())
                        .append('#').append(override.getReceivedAt() == null ? "" : override.getReceivedAt()));
        String digest = DigestUtils.sha256Hex(material.toString());
        return EFFECTIVE_VERSION_PREFIX + digest.substring(0, DIGEST_LENGTH);
    }

    /**
     * 覆盖质量 → 字段原因码（VALID 无原因码；STALE 由读侧按 TTL 派生）
     *
     * @param quality 覆盖质量
     * @return 原因码
     */
    public String reasonCode(VehicleFieldQuality quality) {
        if (quality == VehicleFieldQuality.INVALID) {
            return VehicleFieldQuality.FieldReasonCode.INVALID.name();
        }
        if (quality == VehicleFieldQuality.UNSUPPORTED) {
            return VehicleFieldQuality.FieldReasonCode.NOT_SUPPORTED.name();
        }
        if (quality == VehicleFieldQuality.UNKNOWN) {
            return VehicleFieldQuality.FieldReasonCode.NOT_YET_REPORTED.name();
        }
        return null;
    }

    private VehicleFieldQuality parseQuality(String quality) {
        if (quality == null || quality.isBlank()) {
            throw paramInvalid("quality 缺失");
        }
        String literal = quality.trim();
        if (VehicleFieldQuality.STALE.name().equals(literal)) {
            // STALE 只能由旧 collectedAt + 云端 TTL 在读取时派生，不接受直接输入
            throw paramInvalid("quality 不接受 STALE（由 TTL 派生）");
        }
        VehicleFieldQuality parsed;
        try {
            parsed = VehicleFieldQuality.valueOf(literal);
        } catch (IllegalArgumentException e) {
            throw paramInvalid("quality 非法: " + literal);
        }
        if (!parsed.isWireAndStored()) {
            throw paramInvalid("quality 非法: " + literal);
        }
        return parsed;
    }

    private String controlledValue(RemoteVehicleFieldCode code, Object rawValue) {
        if (rawValue == null) {
            throw paramInvalid("VALID 字段 value 必填: " + code.name());
        }
        if (rawValue instanceof Boolean) {
            throw paramInvalid("value 类型非法: " + code.name());
        }
        switch (code.getValueType()) {
            case ENUM -> {
                if (!(rawValue instanceof String text)) {
                    throw paramInvalid("枚举字段 value 必须为字符串: " + code.name());
                }
                if (!VehicleFieldValueDomain.enumLiterals(code).contains(text)) {
                    throw paramInvalid("枚举值不在受控集合内: " + code.name());
                }
                return text;
            }
            case INT -> {
                // 只接受 JSON 整数，禁止字符串数字隐式转换与浮点截断
                if (!(rawValue instanceof Integer || rawValue instanceof Long
                        || rawValue instanceof java.math.BigInteger)) {
                    throw paramInvalid("整数字段 value 必须为整数: " + code.name());
                }
                BigDecimal decimal = new BigDecimal(rawValue.toString());
                requireWithinDomain(code, decimal);
                return decimal.setScale(0).toPlainString();
            }
            case DECIMAL -> {
                if (!(rawValue instanceof Number number)) {
                    throw paramInvalid("小数字段 value 必须为数字: " + code.name());
                }
                if (number instanceof Double || number instanceof Float) {
                    String literal = number.toString();
                    if (literal.contains("E") || literal.contains("e")) {
                        throw paramInvalid("小数字段 value 非法: " + code.name());
                    }
                }
                BigDecimal decimal = new BigDecimal(number.toString());
                requireWithinDomain(code, decimal);
                return VehicleFieldValueDomain.canonical(code, decimal);
            }
            default -> throw paramInvalid("字段类型不支持测试编辑: " + code.name());
        }
    }

    private void requireWithinDomain(RemoteVehicleFieldCode code, BigDecimal value) {
        if (!VehicleFieldValueDomain.withinDomain(code, value)) {
            throw paramInvalid("value 超出字段受控值域或精度: " + code.name());
        }
    }

    private Instant parseCollectedAt(String collectedAt, Instant now) {
        if (collectedAt == null || collectedAt.isBlank()) {
            return null;
        }
        Instant parsed;
        try {
            // 仅接受带 Z/offset 的绝对时刻；MPT 无偏移展示墙钟不得作为采集事实
            parsed = OffsetDateTime.parse(collectedAt.trim()).toInstant();
        } catch (DateTimeParseException e) {
            throw paramInvalid("collectedAt 必须为带时区的 ISO-8601 绝对时刻");
        }
        if (parsed.isAfter(now.plus(clockSkewTolerance))) {
            throw paramInvalid("collectedAt 超出时钟偏移容差");
        }
        return parsed;
    }

    private BusinessException paramInvalid(String message) {
        return new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID, message);
    }

    private BusinessException capability(String message) {
        return new BusinessException(RemoteOperationErrorCode.CAPABILITY_NOT_SUPPORTED, message);
    }
}
