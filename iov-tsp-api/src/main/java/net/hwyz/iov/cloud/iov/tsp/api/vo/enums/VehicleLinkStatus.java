package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

/**
 * 车辆连接状态（IOV-TSP-DSN-CR-027 D027-02）。
 * <p>
 * 语义为<b>最近上报新鲜度派生</b>（{@code lastReportedAt} = 本 VIN 全部快照字段 receivedAt 最大值），
 * 不是真实 MQTT 会话状态，也不得据此判定远控可下发或触发唤醒。
 * <ul>
 *   <li>{@link #ONLINE}：lastReportedAt ≥ now - link-online-window；</li>
 *   <li>{@link #LIKELY_OFFLINE}：超过窗口，<b>可能离线</b>而非确定断开；</li>
 *   <li>{@link #UNKNOWN}：无字段/全部 receivedAt 为空。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
public enum VehicleLinkStatus {

    /**
     * 最近有上报（在新鲜度窗口内）
     */
    ONLINE,

    /**
     * 超过新鲜度窗口（可能离线）
     */
    LIKELY_OFFLINE,

    /**
     * 无任何上报事实
     */
    UNKNOWN
}
