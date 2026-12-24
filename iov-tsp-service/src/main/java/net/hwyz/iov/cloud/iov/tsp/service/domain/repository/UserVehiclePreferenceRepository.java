package net.hwyz.iov.cloud.iov.tsp.service.domain.repository;

import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehicleBindingView;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehiclePreference;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 用户车辆昵称偏好仓储（IOV-TSP-DSN-CR-028 D028-01/D028-03/D028-04）。
 *
 * @author hwyz_leo
 */
public interface UserVehiclePreferenceRepository {

    /**
     * 按账号 + VIN 查询有效偏好
     *
     * @param accountId 账号
     * @param vin       车辆 VIN
     * @return 偏好
     */
    Optional<UserVehiclePreference> findActiveByAccountAndVin(String accountId, String vin);

    /**
     * 单条 SQL 查询当前账号全部 ACTIVE 关系并左连接昵称（无 N+1）
     *
     * @param accountId 账号
     * @return 关系与昵称合并视图
     */
    List<UserVehicleBindingView> findActiveBindingsWithNickname(String accountId);

    /**
     * 新增偏好
     *
     * @param accountId       账号
     * @param vin             车辆 VIN
     * @param vehicleNickname 规范化昵称（可空）
     * @param actor           可信账号
     * @param now             当前时刻
     */
    void insert(String accountId, String vin, String vehicleNickname, String actor, Instant now);

    /**
     * 条件更新昵称（按 row_version 乐观锁）
     *
     * @param accountId       账号
     * @param vin             车辆 VIN
     * @param vehicleNickname 规范化昵称（可空）
     * @param expectedVersion 预期版本
     * @param actor           可信账号
     * @param now             当前时刻
     * @return 更新成功返回 true；版本冲突/行不存在返回 false
     */
    boolean updateNickname(String accountId, String vin, String vehicleNickname, int expectedVersion,
                           String actor, Instant now);
}
