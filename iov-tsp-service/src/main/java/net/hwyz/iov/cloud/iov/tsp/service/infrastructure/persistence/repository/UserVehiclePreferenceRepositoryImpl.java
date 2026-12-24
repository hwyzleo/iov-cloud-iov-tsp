package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.UtcTime;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehicleBindingView;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehiclePreference;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.UserVehiclePreferenceRepository;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper.UserVehiclePreferenceMapper;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.UserVehicleBindingViewPo;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.UserVehiclePreferencePo;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 用户车辆昵称偏好仓储实现（IOV-TSP-DSN-CR-028）。
 *
 * @author hwyz_leo
 */
@Repository
@RequiredArgsConstructor
public class UserVehiclePreferenceRepositoryImpl implements UserVehiclePreferenceRepository {

    private final UserVehiclePreferenceMapper userVehiclePreferenceMapper;

    @Override
    public Optional<UserVehiclePreference> findActiveByAccountAndVin(String accountId, String vin) {
        return Optional.ofNullable(userVehiclePreferenceMapper.selectByAccountAndVin(accountId, vin))
                .map(this::toEntity);
    }

    @Override
    public List<UserVehicleBindingView> findActiveBindingsWithNickname(String accountId) {
        return userVehiclePreferenceMapper.selectActiveBindingsWithNickname(accountId).stream()
                .map(this::toView)
                .toList();
    }

    @Override
    public void insert(String accountId, String vin, String vehicleNickname, String actor, Instant now) {
        userVehiclePreferenceMapper.insert(accountId, vin, vehicleNickname, actor, UtcTime.toLocalDateTime(now));
    }

    @Override
    public boolean updateNickname(String accountId, String vin, String vehicleNickname, int expectedVersion,
                                  String actor, Instant now) {
        return userVehiclePreferenceMapper.updateNickname(accountId, vin, vehicleNickname, expectedVersion,
                actor, UtcTime.toLocalDateTime(now)) > 0;
    }

    private UserVehiclePreference toEntity(UserVehiclePreferencePo po) {
        return UserVehiclePreference.builder()
                .id(po.getId())
                .accountId(po.getAccountId())
                .vin(po.getVin())
                .vehicleNickname(po.getVehicleNickname())
                .rowVersion(po.getRowVersion())
                .build();
    }

    private UserVehicleBindingView toView(UserVehicleBindingViewPo po) {
        return UserVehicleBindingView.builder()
                .vin(po.getVin())
                .relationId(po.getRelationId())
                .role(po.getRole())
                .boundAt(UtcTime.toInstant(po.getBoundAt()))
                .vehicleNickname(po.getVehicleNickname())
                .build();
    }
}
