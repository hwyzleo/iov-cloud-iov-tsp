package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.SnapshotWriteDecision;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateCandidate;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 快照写入九条规则与聚合质量测试（IOV-TSP-DSN-CR-023 TC023-01/02/04/12/18）。
 *
 * @author hwyz_leo
 */
class VehicleStateSnapshotPolicyTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final Instant NOW = Instant.parse("2026-11-30T07:40:00Z");

    private final VehicleStateSnapshotPolicy policy =
            new VehicleStateSnapshotPolicy(new VehicleFieldDictionary("vss-fields-1"), Duration.ofMinutes(5));

    @Test
    @DisplayName("规则 1：字典外字段丢弃 NOT_SUPPORTED，不建行")
    void rule1UnknownFieldDiscarded() {
        SnapshotWriteDecision decision = policy.decide(null,
                candidate("TIRE_TEMPERATURE_FL", "20", VehicleFieldQuality.VALID, VehicleFieldSource.VEHICLE_REPORT,
                        NOW), NOW);
        assertThat(decision.applied()).isFalse();
        assertThat(decision.ignoreReason()).isEqualTo("NOT_SUPPORTED");
    }

    @Test
    @DisplayName("规则 1a：车端显式 UNSUPPORTED 原样采信（value=null），不降级为 UNKNOWN")
    void rule1aUnsupportedAccepted() {
        VehicleStateField existing = field("WINDOW_REAR_LEFT_POSITION", "0", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW.minusSeconds(30));
        SnapshotWriteDecision decision = policy.decide(existing,
                candidate("WINDOW_REAR_LEFT_POSITION", null, VehicleFieldQuality.UNSUPPORTED,
                        VehicleFieldSource.VEHICLE_REPORT, NOW), NOW);
        assertThat(decision.applied()).isTrue();
    }

    @Test
    @DisplayName("规则 1b：车端上报 STALE 视为契约违背（质量按 UNKNOWN，原因 INVALID）")
    void rule1bStaleReportIsContractViolation() {
        VehicleStateSnapshotPolicy.SanitizedQuality sanitized = policy.sanitize("STALE");
        assertThat(sanitized.contractViolation()).isTrue();
        assertThat(sanitized.quality()).isEqualTo(VehicleFieldQuality.UNKNOWN);
        assertThat(sanitized.reasonCode()).isEqualTo(VehicleFieldQuality.FieldReasonCode.INVALID);
    }

    @Test
    @DisplayName("规则 2/3：collectedAt 缺失 → MISSING_COLLECTED_AT；超前 5min 以上 → TIME_SKEW")
    void rule2AndRule3() {
        assertThat(policy.decide(null, candidate("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                        VehicleFieldSource.VEHICLE_REPORT, null), NOW).ignoreReason())
                .isEqualTo("MISSING_COLLECTED_AT");
        assertThat(policy.decide(null, candidate("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                        VehicleFieldSource.VEHICLE_REPORT, NOW.plus(Duration.ofMinutes(6))), NOW).ignoreReason())
                .isEqualTo("TIME_SKEW");
    }

    @Test
    @DisplayName("规则 4：候选非 VALID 不得覆盖既有 VALID（INVALID_NOT_OVERWRITE）")
    void rule4InvalidDoesNotOverwriteValid() {
        VehicleStateField existing = field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW.minusSeconds(10));
        SnapshotWriteDecision decision = policy.decide(existing,
                candidate("LOCK_STATE", null, VehicleFieldQuality.INVALID, VehicleFieldSource.VEHICLE_REPORT,
                        NOW), NOW);
        assertThat(decision.applied()).isFalse();
        assertThat(decision.ignoreReason()).isEqualTo("INVALID_NOT_OVERWRITE");
    }

    @Test
    @DisplayName("规则 5/6/7/8/9：无行写入、更新覆盖、同时间按来源秩、重复丢弃、乱序丢弃")
    void rules5To9() {
        // 规则 5
        assertThat(policy.decide(null, candidate("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW), NOW).applied()).isTrue();
        VehicleStateField existing = field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW.minusSeconds(10));
        // 规则 6：更新
        assertThat(policy.decide(existing, candidate("LOCK_STATE", "UNLOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW), NOW).applied()).isTrue();
        // 规则 7：同时间 REFRESH_RESULT(2) > VEHICLE_REPORT(1)
        VehicleStateField sameTime = field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW);
        assertThat(policy.decide(sameTime, candidate("LOCK_STATE", "UNLOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.REFRESH_RESULT, NOW), NOW).applied()).isTrue();
        // 规则 8：同时间且秩相等 → DUPLICATE（不刷新 expiresAt）
        assertThat(policy.decide(sameTime, candidate("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW), NOW).ignoreReason()).isEqualTo("DUPLICATE");
        // 规则 9：乱序
        assertThat(policy.decide(existing, candidate("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW.minusSeconds(60)), NOW).ignoreReason())
                .isEqualTo("OUT_OF_ORDER");
    }

    @Test
    @DisplayName("expiresAt = collectedAt + 云端 TTL（默认 60s；可按字段覆盖）")
    void expiresAtUsesCloudTtl() {
        assertThat(policy.expiresAt(NOW, 60)).isEqualTo(NOW.plusSeconds(60));
        assertThat(policy.expiresAt(NOW, 30)).isEqualTo(NOW.plusSeconds(30));
        assertThat(policy.expiresAt(null, 60)).isNull();
    }

    @Test
    @DisplayName("overallQuality：无字段/全 UNKNOWN → UNKNOWN；required 全 VALID 且未过期 → FRESH")
    void overallQualityFreshAndUnknown() {
        assertThat(policy.overallQuality(List.of(), List.of("LOCK_STATE"), NOW))
                .isEqualTo(VehicleSnapshotOverallQuality.UNKNOWN);
        VehicleStateField locked = field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW);
        locked.setExpiresAt(NOW.plusSeconds(60));
        assertThat(policy.overallQuality(List.of(locked), List.of("LOCK_STATE"), NOW))
                .isEqualTo(VehicleSnapshotOverallQuality.FRESH);
    }

    @Test
    @DisplayName("overallQuality：部分 VALID + 部分 INVALID → PARTIAL；全部超云端 TTL → STALE")
    void overallQualityPartialAndStale() {
        VehicleStateField locked = field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW.minusSeconds(30));
        locked.setExpiresAt(NOW.plusSeconds(30));
        VehicleStateField windowInvalid = field("WINDOW_FRONT_LEFT_POSITION", null, VehicleFieldQuality.INVALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW.minusSeconds(30));
        windowInvalid.setExpiresAt(NOW.plusSeconds(30));
        assertThat(policy.overallQuality(List.of(locked, windowInvalid),
                List.of("LOCK_STATE", "WINDOW_FRONT_LEFT_POSITION"), NOW))
                .isEqualTo(VehicleSnapshotOverallQuality.PARTIAL);

        VehicleStateField expired = field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW.minusSeconds(120));
        expired.setExpiresAt(NOW.minusSeconds(60));
        assertThat(policy.overallQuality(List.of(expired), List.of("LOCK_STATE"), NOW))
                .isEqualTo(VehicleSnapshotOverallQuality.STALE);
    }

    @Test
    @DisplayName("UNSUPPORTED 不参与 FRESH 判定，也不计为 PARTIAL 失败字段")
    void unsupportedIgnoredInQuality() {
        VehicleStateField locked = field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW);
        locked.setExpiresAt(NOW.plusSeconds(60));
        VehicleStateField unsupported = field("WINDOW_REAR_RIGHT_POSITION", null,
                VehicleFieldQuality.UNSUPPORTED, VehicleFieldSource.VEHICLE_REPORT, NOW);
        assertThat(policy.overallQuality(List.of(locked, unsupported), List.of("LOCK_STATE"), NOW))
                .isEqualTo(VehicleSnapshotOverallQuality.FRESH);
    }

    @Test
    @DisplayName("展示质量：VALID 且超 TTL → STALE + STALE_BEYOND_TTL（仅读侧派生，不落库）")
    void displayQualityDerivation() {
        VehicleStateField expired = field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW.minusSeconds(120));
        expired.setExpiresAt(NOW.minusSeconds(60));
        assertThat(policy.displayQuality(expired, NOW)).isEqualTo(VehicleFieldQuality.STALE);
        assertThat(policy.displayReasonCode(expired, NOW)).isEqualTo("STALE_BEYOND_TTL");
        assertThat(expired.getQuality()).isEqualTo(VehicleFieldQuality.VALID);
        assertThat(expired.getQuality().isWireAndStored()).isTrue();
    }

    @Test
    @DisplayName("snapshotVersion：v-<snapshotAt>-<8位哈希>，值/时间变化即变化")
    void snapshotVersion() {
        VehicleStateField locked = field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                VehicleFieldSource.VEHICLE_REPORT, NOW);
        String first = policy.snapshotVersion(VIN, List.of(locked), NOW);
        assertThat(first).matches("^v-\\d{8}T\\d{9}Z-[0-9a-f]{8}$");
        locked.setValue("UNLOCKED");
        assertThat(policy.snapshotVersion(VIN, List.of(locked), NOW)).isNotEqualTo(first);
    }

    private VehicleStateCandidate candidate(String fieldCode, String value, VehicleFieldQuality quality,
                                            VehicleFieldSource source, Instant collectedAt) {
        return new VehicleStateCandidate(VIN, fieldCode, value, quality, source, collectedAt, NOW, null, null);
    }

    private VehicleStateField field(String fieldCode, String value, VehicleFieldQuality quality,
                                    VehicleFieldSource source, Instant collectedAt) {
        return VehicleStateField.builder()
                .vin(VIN)
                .fieldCode(fieldCode)
                .value(value)
                .valueType(VehicleFieldValueType.ENUM)
                .quality(quality)
                .source(source)
                .collectedAt(collectedAt)
                .receivedAt(NOW)
                .cloudTtlSeconds(60)
                .rowVersion(1)
                .build();
    }
}
