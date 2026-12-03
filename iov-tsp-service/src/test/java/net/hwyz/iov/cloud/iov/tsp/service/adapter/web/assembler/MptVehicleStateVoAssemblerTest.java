package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.assembler;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.MptVehicleStateSnapshotVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteCapabilityVo;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateFieldResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateSnapshotResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MPT 快照 Assembler 测试（IOV-TSP-DSN-CR-026 TC026-07）。
 * <p>
 * 断言：上海/UTC/缺省时区输出无偏移墙钟（不追加 Z），嵌套字段（含 snapshotAt/oldestCollectedAt）同步转换，
 * 内部 Result 保持 UTC 不被原地修改，展示层不改变 STALE 判定与字段顺序。
 *
 * @author hwyz_leo
 */
class MptVehicleStateVoAssemblerTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private static final ZoneId UTC = ZoneId.of("UTC");

    private static final Instant SNAPSHOT_AT = Instant.parse("2026-12-02T09:00:50Z");

    @Test
    @DisplayName("上海时区：UTC 09:00:50Z → 17:00:50 墙钟，嵌套字段与快照时间一致转换")
    void shanghaiWallClock() {
        VehicleStateSnapshotResult result = result();

        MptVehicleStateSnapshotVo vo = MptVehicleStateVoAssembler.INSTANCE.toVo(result, SHANGHAI);

        assertThat(vo.getSnapshotAt()).isEqualTo(LocalDateTime.parse("2026-12-02T17:00:50"));
        assertThat(vo.getOldestCollectedAt()).isEqualTo(LocalDateTime.parse("2026-12-02T17:00:00"));
        assertThat(vo.getFields().get(0).getCollectedAt()).isEqualTo(LocalDateTime.parse("2026-12-02T17:00:00"));
        assertThat(vo.getFields().get(0).getExpiresAt()).isEqualTo(LocalDateTime.parse("2026-12-02T17:01:00"));
        // 展示层不改变 STALE 判定与顺序
        assertThat(vo.getFields().get(0).getQuality()).isEqualTo(VehicleFieldQuality.STALE);
        assertThat(vo.getFields()).extracting("fieldCode").containsExactly("BATTERY_SOC", "LOCATION_LATITUDE");
        // MPT 专用测试元数据与 isRealtime
        assertThat(vo.getTestOverrideEnabled()).isTrue();
        assertThat(vo.getTestOverrideActive()).isFalse();
        assertThat(vo.getIsRealtime()).isFalse();
        assertThat(vo.getSnapshotVersion()).isEqualTo("test-abcdef0123456789");
        // CR-027：连接状态原样透传，最近上报时刻同步转换为展示墙钟
        assertThat(vo.getLinkStatus()).isEqualTo(net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus.ONLINE);
        assertThat(vo.getLastReportedAt()).isEqualTo(LocalDateTime.parse("2026-12-02T17:00:50"));
        // 内部 Result 保持 UTC（未被原地修改）
        assertThat(result.getSnapshotAt()).isEqualTo(SNAPSHOT_AT);
        assertThat(result.getFields().get(0).getCollectedAt()).isEqualTo(Instant.parse("2026-12-02T09:00:00Z"));
    }

    @Test
    @DisplayName("UTC/缺省时区：墙钟等于 UTC 时刻；空快照依旧生成合法 VO")
    void utcAndEmpty() {
        MptVehicleStateSnapshotVo vo = MptVehicleStateVoAssembler.INSTANCE.toVo(result(), UTC);
        assertThat(vo.getSnapshotAt()).isEqualTo(LocalDateTime.parse("2026-12-02T09:00:50"));

        VehicleStateSnapshotResult empty = VehicleStateSnapshotResult.builder()
                .vin("LSGJA52U1NH000001")
                .overallQuality(VehicleSnapshotOverallQuality.UNKNOWN)
                .isRealtime(false)
                .capabilities(RemoteCapabilityVo.builder().version("cap-v2").build())
                .fields(List.of(VehicleStateFieldResult.builder()
                        .fieldCode("BATTERY_SOC").valueType(VehicleFieldValueType.INT).unit("PERCENT")
                        .quality(VehicleFieldQuality.UNKNOWN).reasonCode("NOT_YET_REPORTED").build()))
                .testOverrideEnabled(false)
                .testOverrideActive(false)
                .build();
        MptVehicleStateSnapshotVo emptyVo = MptVehicleStateVoAssembler.INSTANCE.toVo(empty, UTC);

        assertThat(emptyVo.getSnapshotAt()).isNull();
        assertThat(emptyVo.getOldestCollectedAt()).isNull();
        assertThat(emptyVo.getSnapshotVersion()).isNull();
        assertThat(emptyVo.getOverallQuality()).isEqualTo(VehicleSnapshotOverallQuality.UNKNOWN);
        assertThat(emptyVo.getFields().get(0).getValue()).isNull();
        assertThat(emptyVo.getFields().get(0).getQuality()).isEqualTo(VehicleFieldQuality.UNKNOWN);
        assertThat(MptVehicleStateVoAssembler.INSTANCE.toVo(null, UTC)).isNull();
    }

    private VehicleStateSnapshotResult result() {
        return VehicleStateSnapshotResult.builder()
                .vin("LSGJA52U1NH000001")
                .snapshotAt(SNAPSHOT_AT)
                .oldestCollectedAt(Instant.parse("2026-12-02T09:00:00Z"))
                .overallQuality(VehicleSnapshotOverallQuality.STALE)
                .isRealtime(false)
                .snapshotVersion("test-abcdef0123456789")
                .linkStatus(net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus.ONLINE)
                .lastReportedAt(SNAPSHOT_AT)
                .capabilities(RemoteCapabilityVo.builder().version("cap-v2").build())
                .testOverrideEnabled(true)
                .testOverrideActive(false)
                .fields(List.of(
                        VehicleStateFieldResult.builder()
                                .fieldCode("BATTERY_SOC").value(88).valueType(VehicleFieldValueType.INT)
                                .unit("PERCENT").quality(VehicleFieldQuality.STALE)
                                .source(VehicleFieldSource.MPT_TEST)
                                .collectedAt(Instant.parse("2026-12-02T09:00:00Z"))
                                .receivedAt(Instant.parse("2026-12-02T09:00:10Z"))
                                .expiresAt(Instant.parse("2026-12-02T09:01:00Z"))
                                .reasonCode("STALE_BEYOND_TTL").build(),
                        VehicleStateFieldResult.builder()
                                .fieldCode("LOCATION_LATITUDE").value(null).valueType(VehicleFieldValueType.DECIMAL)
                                .unit("DEGREE").quality(VehicleFieldQuality.UNKNOWN)
                                .reasonCode("NOT_YET_REPORTED").build()))
                .build();
    }
}
