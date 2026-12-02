package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

/**
 * 车端逐目标结果上报。
 *
 * @param targetKey        目标键
 * @param state            车端结论（SUCCEEDED/FAILED/UNKNOWN）
 * @param vehicleReasonCode 车端原始数字码（目标级，可空）
 * @author hwyz_leo
 */
public record RemoteTargetReport(String targetKey, String state, Integer vehicleReasonCode) {
}
