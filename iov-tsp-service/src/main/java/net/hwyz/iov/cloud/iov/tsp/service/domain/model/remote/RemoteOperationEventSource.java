package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

/**
 * 事实账本事件来源（IOV-TSP-DSN-CR-023 §5.3）。
 *
 * @author hwyz_leo
 */
public enum RemoteOperationEventSource {

    /**
     * 车辆接入网关
     */
    VAGW,

    /**
     * 车端
     */
    TBOX,

    /**
     * 云端结算/受理
     */
    SYSTEM
}
