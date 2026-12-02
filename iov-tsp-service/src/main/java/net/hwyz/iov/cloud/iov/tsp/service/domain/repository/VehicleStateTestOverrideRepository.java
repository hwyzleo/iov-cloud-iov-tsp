package net.hwyz.iov.cloud.iov.tsp.service.domain.repository;

import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateTestOverride;

import java.util.List;

/**
 * 车辆状态测试覆盖仓储（IOV-TSP-DSN-CR-026 D026-10 §12.3，V23 表）。
 * <p>
 * 与 {@link VehicleStateSnapshotRepository} 严格分离：普通快照仓储<b>不得</b>提供写测试值的方法，
 * 测试覆盖也<b>不得</b>写入 V22 主表/日志。唯一键 {@code vin + field_code}。
 *
 * @author hwyz_leo
 */
public interface VehicleStateTestOverrideRepository {

    /**
     * 查询 VIN 全部测试覆盖
     *
     * @param vin VIN
     * @return 覆盖行（按字段码升序）
     */
    List<VehicleStateTestOverride> findByVin(String vin);

    /**
     * 按唯一键 upsert（编辑整批生效，行版本自增）
     *
     * @param override 覆盖行
     */
    void upsert(VehicleStateTestOverride override);

    /**
     * 物理删除 VIN 全部测试覆盖（测试数据可丢弃；原快照与审计保留）
     *
     * @param vin VIN
     * @return 删除行数
     */
    int deleteByVin(String vin);
}
