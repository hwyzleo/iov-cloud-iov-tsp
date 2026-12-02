package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;

import java.time.Instant;

/**
 * 快照写入候选（未落库的「本次上报」事实）。
 *
 * @param vin           VIN
 * @param fieldCode     字段码
 * @param value         受控表示值（不可映射时为 null）
 * @param quality       候选质量（基础四值）
 * @param source        来源
 * @param collectedAt   车端采集时刻
 * @param receivedAt    云端接收时刻
 * @param sourceVersion 车端来源内版本
 * @param reasonCode    候选原因码（如 NOT_SUPPORTED/INVALID）
 * @author hwyz_leo
 */
public record VehicleStateCandidate(String vin, String fieldCode, String value, VehicleFieldQuality quality,
                                    VehicleFieldSource source, Instant collectedAt, Instant receivedAt,
                                    Long sourceVersion, String reasonCode) {
}
