package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality.FieldReasonCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.DigestUtils;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.SnapshotWriteDecision;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateCandidate;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateSnapshotLogIgnoreReason;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 快照写入规则与聚合质量派生（IOV-TSP-DSN-CR-023 §5.7 / §3.4 / §3.4.1，确定性、无 I/O）。
 * <p>
 * 云端 TTL 是<b>展示新鲜度</b>（默认 60s，可按字段覆盖），与车端 TTL（3–5s 缓存新鲜度）
 * 严格分离，禁止互相套用；同值同 {@code collectedAt} 的重复上报<b>不刷新</b> {@code expiresAt}。
 *
 * @author hwyz_leo
 */
public class VehicleStateSnapshotPolicy {

    private static final DateTimeFormatter SNAPSHOT_TS =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssSSS'Z'").withZone(ZoneOffset.UTC);

    private final VehicleFieldDictionary dictionary;

    private final Duration clockSkewTolerance;

    public VehicleStateSnapshotPolicy(VehicleFieldDictionary dictionary, Duration clockSkewTolerance) {
        this.dictionary = dictionary;
        this.clockSkewTolerance = clockSkewTolerance;
    }

    /**
     * 车端上报质量清洗（规则 1b：车端上报 {@code STALE} 视为契约违背）。
     *
     * @param wireQuality 车端上报质量字面量
     * @return 清洗结果（契约违背时质量按 UNKNOWN、原因码 INVALID）
     */
    public SanitizedQuality sanitize(String wireQuality) {
        if (wireQuality == null || wireQuality.isBlank()) {
            return new SanitizedQuality(VehicleFieldQuality.UNKNOWN, FieldReasonCode.INVALID, false);
        }
        String value = wireQuality.trim();
        if ("STALE".equals(value)) {
            // STALE 仅云端展示派生，车端不得上报
            return new SanitizedQuality(VehicleFieldQuality.UNKNOWN, FieldReasonCode.INVALID, true);
        }
        try {
            VehicleFieldQuality quality = VehicleFieldQuality.valueOf(value);
            return new SanitizedQuality(quality, null, false);
        } catch (IllegalArgumentException e) {
            return new SanitizedQuality(VehicleFieldQuality.UNKNOWN, FieldReasonCode.INVALID, true);
        }
    }

    /**
     * 九条写入规则判定（规则号见 §5.7）。
     *
     * @param current   既有快照行（可空）
     * @param candidate 本次候选
     * @param now       云端当前时刻
     * @return 写入判定
     */
    public SnapshotWriteDecision decide(VehicleStateField current, VehicleStateCandidate candidate, Instant now) {
        // 规则 1：字段码不在目录 → 丢弃 NOT_SUPPORTED，不建行
        if (!dictionary.inDirectory(candidate.fieldCode())) {
            return SnapshotWriteDecision.discarded(VehicleStateSnapshotLogIgnoreReason.NOT_SUPPORTED);
        }
        // 规则 1a：车端显式 UNSUPPORTED 必须原样采信（value=null），不得降级为 UNKNOWN
        boolean unsupported = candidate.quality() == VehicleFieldQuality.UNSUPPORTED;
        // 规则 2：collectedAt 缺失
        if (candidate.collectedAt() == null) {
            return unsupported ? SnapshotWriteDecision.allowed()
                    : SnapshotWriteDecision.discarded(VehicleStateSnapshotLogIgnoreReason.MISSING_COLLECTED_AT);
        }
        // 规则 3：时钟偏移
        if (candidate.collectedAt().isAfter(now.plus(clockSkewTolerance))) {
            return SnapshotWriteDecision.discarded(VehicleStateSnapshotLogIgnoreReason.TIME_SKEW);
        }
        // 规则 4：候选非 VALID 不得覆盖既有 VALID（UNSUPPORTED 由规则 1a 优先）
        if (!unsupported && candidate.quality() != VehicleFieldQuality.VALID
                && current != null && current.getQuality() == VehicleFieldQuality.VALID) {
            return SnapshotWriteDecision.discarded(VehicleStateSnapshotLogIgnoreReason.INVALID_NOT_OVERWRITE);
        }
        // 规则 5：无既有行 → 写入
        if (current == null) {
            return SnapshotWriteDecision.allowed();
        }
        int compared = candidate.collectedAt().compareTo(current.getCollectedAt() == null
                ? Instant.MIN : current.getCollectedAt());
        // 规则 6：候选更新 → 覆盖
        if (compared > 0) {
            return SnapshotWriteDecision.allowed();
        }
        // 规则 7：同时间且来源秩更高 → 覆盖
        if (compared == 0 && sourceRank(candidate.source()) > sourceRank(current.getSource())) {
            return SnapshotWriteDecision.allowed();
        }
        // 规则 8：同时间且秩相等或更低 → 丢弃（不刷新 expiresAt）
        if (compared == 0) {
            return SnapshotWriteDecision.discarded(VehicleStateSnapshotLogIgnoreReason.DUPLICATE);
        }
        // 规则 9：乱序 → 丢弃
        return SnapshotWriteDecision.discarded(VehicleStateSnapshotLogIgnoreReason.OUT_OF_ORDER);
    }

    /**
     * 计算字段有效期截止（{@code collectedAt + 云端 field-ttl}）。
     *
     * @param collectedAt 采集时刻（可空）
     * @param ttlSeconds  云端 TTL（秒）
     * @return 有效期截止；采集时刻为空时返回 null
     */
    public Instant expiresAt(Instant collectedAt, int ttlSeconds) {
        return collectedAt == null ? null : collectedAt.plusSeconds(Math.max(1, ttlSeconds));
    }

    /**
     * 派生 {@code overallQuality}（确定性；只用云端 TTL）。
     * <ol>
     *   <li>无任何字段 或 全部 quality ∈ {UNKNOWN, UNSUPPORTED} → UNKNOWN</li>
     *   <li>全部 required 字段 VALID 且 now ≤ expiresAt → FRESH</li>
     *   <li>存在至少 1 个 VALID 且存在非 VALID/非 UNSUPPORTED 字段 → PARTIAL</li>
     *   <li>存在 VALID 但全部 now &gt; expiresAt → STALE</li>
     * </ol>
     *
     * @param fields   快照字段
     * @param required required 字段码集合（能力目录最小必需集）
     * @param now      云端当前时刻
     * @return 聚合质量
     */
    public VehicleSnapshotOverallQuality overallQuality(Collection<VehicleStateField> fields,
                                                        Collection<String> required, Instant now) {
        if (fields == null || fields.isEmpty()) {
            return VehicleSnapshotOverallQuality.UNKNOWN;
        }
        List<VehicleStateField> valid = fields.stream()
                .filter(field -> field.getQuality() == VehicleFieldQuality.VALID)
                .toList();
        boolean allUnknownOrUnsupported = fields.stream()
                .allMatch(field -> field.getQuality() == VehicleFieldQuality.UNKNOWN
                        || field.getQuality() == VehicleFieldQuality.UNSUPPORTED);
        if (allUnknownOrUnsupported) {
            return VehicleSnapshotOverallQuality.UNKNOWN;
        }
        boolean requiredAllFreshValid = !required.isEmpty() && required.stream().allMatch(code -> fields.stream()
                .filter(field -> code.equals(field.getFieldCode()))
                .anyMatch(field -> field.getQuality() == VehicleFieldQuality.VALID
                        && field.getExpiresAt() != null && !now.isAfter(field.getExpiresAt())));
        if (requiredAllFreshValid) {
            return VehicleSnapshotOverallQuality.FRESH;
        }
        boolean hasInvalidLike = fields.stream().anyMatch(field -> field.getQuality() != VehicleFieldQuality.VALID
                && field.getQuality() != VehicleFieldQuality.UNSUPPORTED);
        if (!valid.isEmpty() && hasInvalidLike) {
            return VehicleSnapshotOverallQuality.PARTIAL;
        }
        boolean allValidExpired = !valid.isEmpty()
                && valid.stream().allMatch(field -> field.getExpiresAt() != null && now.isAfter(field.getExpiresAt()));
        if (allValidExpired) {
            return VehicleSnapshotOverallQuality.STALE;
        }
        return VehicleSnapshotOverallQuality.UNKNOWN;
    }

    /**
     * 派生快照聚合版本 {@code v-<snapshotAt>-<8 位哈希>}（值+时间摘要，仅用于变更检测）。
     *
     * @param vin     VIN
     * @param fields  字段集合
     * @param fallbackNow 无字段时的替代时刻
     * @return 快照版本
     */
    public String snapshotVersion(String vin, Collection<VehicleStateField> fields, Instant fallbackNow) {
        Instant snapshotAt = snapshotAt(fields).orElse(fallbackNow);
        StringBuilder material = new StringBuilder(vin == null ? "" : vin);
        fields.stream()
                .sorted(Comparator.comparing(VehicleStateField::getFieldCode,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(field -> material.append('|').append(field.getFieldCode())
                        .append(':').append(field.getValue() == null ? "" : field.getValue())
                        .append('@').append(field.getCollectedAt() == null ? "" : field.getCollectedAt()));
        String digest = DigestUtils.sha256Hex(material.toString());
        return "v-" + SNAPSHOT_TS.format(snapshotAt) + "-" + digest.substring(0, 8);
    }

    /**
     * 全部字段 {@code collectedAt} 最大值（{@code snapshotAt}）。
     *
     * @param fields 字段集合
     * @return 最大采集时刻
     */
    public Optional<Instant> snapshotAt(Collection<VehicleStateField> fields) {
        if (fields == null) {
            return Optional.empty();
        }
        return fields.stream().map(VehicleStateField::getCollectedAt).filter(java.util.Objects::nonNull)
                .max(Comparator.naturalOrder());
    }

    /**
     * 全部字段 {@code collectedAt} 最小值（{@code oldestCollectedAt}）。
     *
     * @param fields 字段集合
     * @return 最小采集时刻
     */
    public Optional<Instant> oldestCollectedAt(Collection<VehicleStateField> fields) {
        if (fields == null) {
            return Optional.empty();
        }
        return fields.stream().map(VehicleStateField::getCollectedAt).filter(java.util.Objects::nonNull)
                .min(Comparator.naturalOrder());
    }

    private static int sourceRank(VehicleFieldSource source) {
        return source == null ? 0 : source.getRank();
    }

    /**
     * 质量清洗结果。
     *
     * @param quality           清洗后质量（基础四值）
     * @param reasonCode        原因码
     * @param contractViolation 是否契约违背（需记事件账本 {@code CONTRACT_VIOLATION}）
     * @author hwyz_leo
     */
    public record SanitizedQuality(VehicleFieldQuality quality, FieldReasonCode reasonCode,
                                   boolean contractViolation) {
    }

    /**
     * 是否为立即可展示的目录内字段（读侧 {@code UNSUPPORTED} 判定辅助）。
     *
     * @param fieldCode 字段码
     * @return true 表示目录内
     */
    public boolean knownField(String fieldCode) {
        return dictionary.lookup(fieldCode).map(RemoteVehicleFieldCode::name).isPresent();
    }

    /**
     * 目录内但本期不启用的字段（读侧用于区分 UNSUPPORTED 与 UNKNOWN）。
     *
     * @param fieldCode 字段码
     * @return true 表示本期不启用
     */
    public boolean notEnabledThisPhase(String fieldCode) {
        return dictionary.lookup(fieldCode)
                .map(code -> code.getPhase() != net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationPhase.P0)
                .orElse(true);
    }

    /**
     * required 集合是否全部在目录内（配置校验辅助）
     *
     * @param codes 字段码集合
     * @return true 表示全部目录内
     */
    public boolean allKnown(Collection<String> codes) {
        return codes != null && codes.stream().allMatch(dictionary::inDirectory);
    }

    /**
     * 本期无条件返回 UNKNOWN 质量字段集合的辅助判定（无字段/全 UNKNOWN）。
     *
     * @param fields 字段集合
     * @return true 表示无有效事实
     */
    public boolean noEffectiveFact(Collection<VehicleStateField> fields) {
        return fields == null || fields.isEmpty() || fields.stream().allMatch(field ->
                field.getQuality() == VehicleFieldQuality.UNKNOWN
                        || field.getQuality() == VehicleFieldQuality.UNSUPPORTED);
    }

    /**
     * 展示质量（读侧派生 STALE）
     *
     * @param field 字段
     * @param now   当前时刻
     * @return 展示质量
     */
    public VehicleFieldQuality displayQuality(VehicleStateField field, Instant now) {
        return field.displayQuality(now);
    }

    /**
     * 展示原因码（读侧派生 STALE_BEYOND_TTL / NOT_YET_REPORTED）
     *
     * @param field 字段
     * @param now   当前时刻
     * @return 原因码
     */
    public String displayReasonCode(VehicleStateField field, Instant now) {
        if (field.getQuality() == VehicleFieldQuality.VALID && field.getExpiresAt() != null
                && now.isAfter(field.getExpiresAt())) {
            return FieldReasonCode.STALE_BEYOND_TTL.name();
        }
        if (field.getReasonCode() != null) {
            return field.getReasonCode();
        }
        if (field.getQuality() == VehicleFieldQuality.UNKNOWN) {
            return FieldReasonCode.NOT_YET_REPORTED.name();
        }
        if (field.getQuality() == VehicleFieldQuality.UNSUPPORTED) {
            return FieldReasonCode.NOT_SUPPORTED.name();
        }
        return null;
    }

    /**
     * P0 必需字段集合（required = 能力目录最小必需集）
     *
     * @return 字段码集合
     */
    public Set<String> p0RequiredFields() {
        return dictionary.p0Catalog().keySet();
    }
}
