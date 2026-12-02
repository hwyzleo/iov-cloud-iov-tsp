package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import java.time.Instant;

/**
 * 车端字段上报（wire 值一律车端内码，云端单点转换为受控表示）。
 *
 * @param fieldCode     字段目录码
 * @param rawValue      车端原始值（int 内码 / 0.1℃ 原值 / 枚举内码）；无法解析时为 null
 * @param quality       车端上报质量（基础四值；上报 STALE 视为契约违背）
 * @param collectedAt   车端采集时刻（事实时间）
 * @param receivedAt    云端接收时刻
 * @param sourceVersion 车端来源内版本（可空）
 * @author hwyz_leo
 */
public record RemoteFieldReport(String fieldCode, Integer rawValue, String quality, Instant collectedAt,
                                Instant receivedAt, Long sourceVersion) {
}
