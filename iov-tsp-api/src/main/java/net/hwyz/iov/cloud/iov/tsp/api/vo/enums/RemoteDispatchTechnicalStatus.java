package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

/**
 * 技术投递状态（IOV-TSP-DSN-CR-023 §3.3 / §6.3.2）。
 * <p>
 * 云端派生的展示口径，<b>不是 wire 字段</b>；不得由任一技术事实推进为业务 ACK 或成功。
 *
 * @author hwyz_leo
 */
public enum RemoteDispatchTechnicalStatus {

    /**
     * 网关技术接管
     */
    ACCEPTED,

    /**
     * 网关技术拒绝（确认未下发）
     */
    REJECTED,

    /**
     * 车辆离线（确认未下发，严禁并入 UNKNOWN）
     */
    OFFLINE,

    /**
     * 结果未知
     */
    UNKNOWN
}
