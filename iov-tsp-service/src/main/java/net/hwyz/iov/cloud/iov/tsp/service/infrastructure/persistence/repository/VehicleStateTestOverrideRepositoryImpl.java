package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.UtcTime;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateTestOverride;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateTestOverrideRepository;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper.VehicleStateTestOverrideMapper;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.VehicleStateTestOverridePo;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 车辆状态测试覆盖仓储实现（IOV-TSP-DSN-CR-026 D026-10 §12.3）。
 * <p>
 * 只读写 V23 覆盖表；与真实快照仓储严格隔离。
 *
 * @author hwyz_leo
 */
@Repository
@RequiredArgsConstructor
public class VehicleStateTestOverrideRepositoryImpl implements VehicleStateTestOverrideRepository {

    private final VehicleStateTestOverrideMapper mapper;

    @Override
    public List<VehicleStateTestOverride> findByVin(String vin) {
        return mapper.selectByVin(vin).stream().map(this::toEntity).toList();
    }

    @Override
    public void upsert(VehicleStateTestOverride override) {
        mapper.upsert(toPo(override));
    }

    @Override
    public int deleteByVin(String vin) {
        return mapper.deleteByVin(vin);
    }

    private VehicleStateTestOverridePo toPo(VehicleStateTestOverride override) {
        return VehicleStateTestOverridePo.builder()
                .id(override.getId())
                .vin(override.getVin())
                .fieldCode(override.getFieldCode())
                .fieldValue(override.getValue())
                .quality(override.getQuality() == null ? null : override.getQuality().name())
                .collectedAt(UtcTime.toLocalDateTime(override.getCollectedAt()))
                .receivedAt(UtcTime.toLocalDateTime(override.getReceivedAt()))
                .cloudTtlSeconds(override.getCloudTtlSeconds())
                .rowVersion(override.getRowVersion())
                .rowValid(1)
                .build();
    }

    private VehicleStateTestOverride toEntity(VehicleStateTestOverridePo po) {
        return VehicleStateTestOverride.builder()
                .id(po.getId())
                .vin(po.getVin())
                .fieldCode(po.getFieldCode())
                .value(po.getFieldValue())
                .quality(enumQuality(po.getQuality()))
                .collectedAt(UtcTime.toInstant(po.getCollectedAt()))
                .receivedAt(UtcTime.toInstant(po.getReceivedAt()))
                .cloudTtlSeconds(po.getCloudTtlSeconds() == null ? 0 : po.getCloudTtlSeconds())
                .rowVersion(po.getRowVersion() == null ? 0 : po.getRowVersion())
                .build();
    }

    private VehicleFieldQuality enumQuality(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return VehicleFieldQuality.valueOf(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
