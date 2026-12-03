package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.assembler;

import net.hwyz.iov.cloud.framework.common.util.DisplayTimeUtil;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.MptVehicleStateFieldVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.MptVehicleStateSnapshotVo;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateFieldResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateSnapshotResult;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

/**
 * MPT 车辆状态快照 Result→VO 转换（IOV-TSP-DSN-CR-026 D026-04 / D026-07 §7.3）。
 * <p>
 * 展示时区只在 Adapter/VO 边界应用<b>一次</b>（CR-015）：内部 Result 始终是 UTC {@link Instant}，
 * 转换不原地修改 Result，也不改变 STALE 判定或字段排序。移动端 ISO-8601 {@code Z} 序列化路径不受影响。
 *
 * @author hwyz_leo
 */
public interface MptVehicleStateVoAssembler {

    MptVehicleStateVoAssembler INSTANCE = new MptVehicleStateVoAssembler() {
    };

    /**
     * 快照展示投影（生效展示时区墙钟，无偏移、不追加 Z）
     *
     * @param result 读模型结果（UTC 事实）
     * @param zone   生效展示时区
     * @return MPT 快照 VO
     */
    default MptVehicleStateSnapshotVo toVo(VehicleStateSnapshotResult result, ZoneId zone) {
        if (result == null) {
            return null;
        }
        List<MptVehicleStateFieldVo> fields = result.getFields() == null ? List.of()
                : result.getFields().stream().map(field -> toFieldVo(field, zone)).toList();
        return MptVehicleStateSnapshotVo.builder()
                .vin(result.getVin())
                .snapshotAt(toWallClock(result.getSnapshotAt(), zone))
                .oldestCollectedAt(toWallClock(result.getOldestCollectedAt(), zone))
                .overallQuality(result.getOverallQuality())
                .isRealtime(Boolean.FALSE)
                .snapshotVersion(result.getSnapshotVersion())
                .linkStatus(result.getLinkStatus())
                .lastReportedAt(toWallClock(result.getLastReportedAt(), zone))
                .capabilities(result.getCapabilities())
                .fields(fields)
                .testOverrideEnabled(result.getTestOverrideEnabled())
                .testOverrideActive(result.getTestOverrideActive())
                .build();
    }

    /**
     * 字段展示投影
     *
     * @param field 字段结果
     * @param zone  生效展示时区
     * @return MPT 字段 VO
     */
    default MptVehicleStateFieldVo toFieldVo(VehicleStateFieldResult field, ZoneId zone) {
        if (field == null) {
            return null;
        }
        return MptVehicleStateFieldVo.builder()
                .fieldCode(field.getFieldCode())
                .value(field.getValue())
                .valueType(field.getValueType())
                .unit(field.getUnit())
                .quality(field.getQuality())
                .source(field.getSource())
                .collectedAt(toWallClock(field.getCollectedAt(), zone))
                .receivedAt(toWallClock(field.getReceivedAt(), zone))
                .expiresAt(toWallClock(field.getExpiresAt(), zone))
                .reasonCode(field.getReasonCode())
                .build();
    }

    /**
     * UTC 绝对时刻 → 生效展示时区墙钟（可空）
     *
     * @param value 绝对时刻
     * @param zone  生效展示时区
     * @return 墙钟时间
     */
    default java.time.LocalDateTime toWallClock(Instant value, ZoneId zone) {
        return value == null || zone == null ? null : DisplayTimeUtil.toLocalDateTime(value, zone);
    }
}
