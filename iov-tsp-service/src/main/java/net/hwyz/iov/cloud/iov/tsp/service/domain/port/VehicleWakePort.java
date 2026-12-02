package net.hwyz.iov.cloud.iov.tsp.service.domain.port;

/**
 * 唤醒端口（IOV-TSP-DSN-CR-023 §6.2 J1-b，Kafka {@code tsp.rvo.wake} / {@code vagw.rvo.wake}）。
 * <p>
 * {@code accepted} <b>仅</b>表示通道受理，不得据此认为车辆已上线/可执行；会话恢复只能由
 * {@code /v1/vehicles/{vin}/status} 轮询（或后续 CR 启用的会话恢复事实）判定。
 *
 * @author hwyz_leo
 */
public interface VehicleWakePort {

    /**
     * 请求唤醒
     *
     * @param operationId 操作 ID（仅关联/审计，不推进业务）
     * @param vin         VIN
     * @param timeoutSeconds 等待秒数
     * @return 唤醒通道结果
     */
    WakeResult requestWake(String operationId, String vin, int timeoutSeconds);

    /**
     * 唤醒通道结果
     *
     * @param accepted     是否通道受理（仅通道语义）
     * @param channel      通道（NONE/STUB/SMS/TBOX_SLEEP_WAKE）
     * @param rejectReason 拒绝原因（CHANNEL_NOT_CONFIGURED/DEVICE_NOT_WAKEABLE/RATE_LIMITED/DENIED）
     * @author hwyz_leo
     */
    record WakeResult(boolean accepted, String channel, String rejectReason) {

        /**
         * 通道未配置（本期默认）
         *
         * @return 结果
         */
        public static WakeResult channelNotConfigured() {
            return new WakeResult(false, "NONE", "CHANNEL_NOT_CONFIGURED");
        }
    }
}
