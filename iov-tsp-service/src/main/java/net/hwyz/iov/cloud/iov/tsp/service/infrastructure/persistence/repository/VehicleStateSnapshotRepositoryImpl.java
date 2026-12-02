package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.UtcTime;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateSnapshotRepository;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper.VehicleStateSnapshotMapper;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.VehicleStateSnapshotPo;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 车辆状态快照仓储实现（受控表示直接落库；车端内码禁止进入本层）。
 *
 * @author hwyz_leo
 */
@Repository
@RequiredArgsConstructor
public class VehicleStateSnapshotRepositoryImpl implements VehicleStateSnapshotRepository {

    private final VehicleStateSnapshotMapper mapper;

    @Override
    public List<VehicleStateField> findByVin(String vin) {
        return mapper.selectByVin(vin).stream().map(this::toEntity).toList();
    }

    @Override
    public Optional<VehicleStateField> findOne(String vin, String fieldCode) {
        return Optional.ofNullable(mapper.selectOne(vin, fieldCode)).map(this::toEntity);
    }

    @Override
    public void insert(VehicleStateField field) {
        VehicleStateSnapshotPo po = toPo(field);
        mapper.insert(po);
        field.setId(po.getId());
    }

    @Override
    public boolean updateIfNotOlder(VehicleStateField field, Instant collectedAt) {
        return mapper.updateIfNotOlder(toPo(field), UtcTime.toLocalDateTime(collectedAt)) > 0;
    }

    @Override
    public int updateSnapshotVersion(String vin, String snapshotVersion, Instant now) {
        return mapper.updateSnapshotVersion(vin, snapshotVersion, UtcTime.toLocalDateTime(now));
    }

    private VehicleStateSnapshotPo toPo(VehicleStateField field) {
        VehicleStateSnapshotPo po = new VehicleStateSnapshotPo();
        po.setId(field.getId());
        po.setVin(field.getVin());
        po.setFieldCode(field.getFieldCode());
        po.setFieldValue(field.getValue());
        po.setValueType(field.getValueType() == null ? null : field.getValueType().name());
        po.setUnit(field.getUnit());
        po.setQuality(field.getQuality() == null ? null : field.getQuality().name());
        po.setSource(field.getSource() == null ? null : field.getSource().name());
        po.setCollectedAt(UtcTime.toLocalDateTime(field.getCollectedAt()));
        po.setReceivedAt(UtcTime.toLocalDateTime(field.getReceivedAt()));
        po.setSourceVersion(field.getSourceVersion());
        po.setCloudTtlSeconds(field.getCloudTtlSeconds());
        po.setExpiresAt(UtcTime.toLocalDateTime(field.getExpiresAt()));
        po.setSnapshotVersion(field.getSnapshotVersion());
        po.setReasonCode(field.getReasonCode());
        po.setRowVersion(field.getRowVersion());
        return po;
    }

    private VehicleStateField toEntity(VehicleStateSnapshotPo po) {
        return VehicleStateField.builder()
                .id(po.getId())
                .vin(po.getVin())
                .fieldCode(po.getFieldCode())
                .value(po.getFieldValue())
                .valueType(enumValue(VehicleFieldValueType.class, po.getValueType()))
                .unit(po.getUnit())
                .quality(enumValue(VehicleFieldQuality.class, po.getQuality()))
                .source(enumValue(VehicleFieldSource.class, po.getSource()))
                .collectedAt(UtcTime.toInstant(po.getCollectedAt()))
                .receivedAt(UtcTime.toInstant(po.getReceivedAt()))
                .sourceVersion(po.getSourceVersion())
                .cloudTtlSeconds(po.getCloudTtlSeconds() == null ? 0 : po.getCloudTtlSeconds())
                .expiresAt(UtcTime.toInstant(po.getExpiresAt()))
                .snapshotVersion(po.getSnapshotVersion())
                .reasonCode(po.getReasonCode())
                .rowVersion(po.getRowVersion() == null ? 0 : po.getRowVersion())
                .build();
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
