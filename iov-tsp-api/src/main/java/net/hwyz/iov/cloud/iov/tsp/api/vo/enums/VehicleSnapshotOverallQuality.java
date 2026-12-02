package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

/**
 * 快照聚合质量（IOV-TSP-DSN-CR-023 §3.4，确定性派生）。
 *
 * @author hwyz_leo
 */
public enum VehicleSnapshotOverallQuality {

    /**
     * 全部 required 字段 VALID 且未超云端 TTL
     */
    FRESH,

    /**
     * 存在至少 1 个 VALID 且存在非 VALID/非 UNSUPPORTED 字段
     */
    PARTIAL,

    /**
     * 存在 VALID 但全部已超云端 TTL
     */
    STALE,

    /**
     * 无任何字段或全部 UNKNOWN/UNSUPPORTED
     */
    UNKNOWN
}
