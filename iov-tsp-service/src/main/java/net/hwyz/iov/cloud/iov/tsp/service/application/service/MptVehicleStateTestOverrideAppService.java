package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.MptVehicleStateTestOverrideRequest;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateSnapshotResult;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.UserVehicleBindingErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationIdGenerator;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.SensitiveDataMasker;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.VinNormalizer;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehicleAuditRecord;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateTestOverride;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.UserVehicleAuditRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateTestOverrideRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateTestOverridePolicy;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * MPT 车辆状态测试覆盖编排（IOV-TSP-DSN-CR-026 D026-10 §12.2～§12.6）。
 * <p>
 * 硬约束：
 * <ul>
 *   <li>双重门禁：模块开关 + {@code snapshot.test-override-enabled}（默认 false）+ 独立
 *       {@code tsp:vehicle:status:edit} 权限（权限在 Controller 层）；关闭 → 401206；</li>
 *   <li>固定顺序：门禁 → VIN → <b>全字段纯校验（零写入）</b> → 编辑前有效版本 → 事务内整批 upsert →
 *       重读有效版本 → 同事务审计 → 提交（任一步失败全部回滚，无部分测试字段生效）；</li>
 *   <li>只写 V23 测试覆盖表；<b>不写</b> {@code tb_vehicle_state_snapshot}/{@code _log}、
 *       不写 Kafka/MQTT、不创建 RemoteOperation、不唤醒车辆、不触发 UMR；</li>
 *   <li>审计不含字段值/经纬度/海拔/完整 fields（{@code factRef} 仅前后版本、字段数量、覆盖ID摘要）。</li>
 * </ul>
 * {@code testOverrideEnabled=false} 时本服务不得被调用（Controller 已挡；此处再兜底 fail-closed）。
 *
 * @author hwyz_leo
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MptVehicleStateTestOverrideAppService {

    /**
     * 审计业务类型：测试覆盖编辑
     */
    public static final String BIZ_TYPE_EDIT = "VEHICLE_STATE_TEST_EDIT";

    /**
     * 审计业务类型：测试覆盖清除
     */
    public static final String BIZ_TYPE_CLEAR = "VEHICLE_STATE_TEST_CLEAR";

    /**
     * 审计操作人来源
     */
    public static final String OPERATOR_SOURCE_MPT = "MPT";

    private final TspRemoteOperationProperties properties;
    private final VehicleStateSnapshotQueryAppService snapshotQueryAppService;
    private final VehicleStateTestOverridePolicy testOverridePolicy;
    private final VehicleStateTestOverrideRepository testOverrideRepository;
    private final UserVehicleAuditRepository userVehicleAuditRepository;
    private final RemoteOperationClock clock;

    /**
     * 批量编辑本 VIN 测试覆盖（整批原子生效）。
     *
     * @param operatorId 可信 MPT 操作人
     * @param rawVin     路径 VIN
     * @param request    测试覆盖请求
     * @return 覆盖后的有效快照读模型结果
     */
    @Transactional(rollbackFor = Exception.class)
    public VehicleStateSnapshotResult patch(String operatorId, String rawVin,
                                            MptVehicleStateTestOverrideRequest request) {
        requireTestOverrideEnabled();
        String vin = requireVin(rawVin);
        Instant now = clock.now();
        List<MptVehicleStateTestOverrideRequest.Field> fields = request == null ? null : request.getFields();
        // 全字段纯校验（零写入）：任一字段非法则整批拒绝
        List<VehicleStateTestOverride> overrides =
                testOverridePolicy.validate(vin, fields, now, properties::cloudTtlSeconds);
        // 编辑前有效版本（含既有覆盖），用于审计前后对比
        String beforeVersion = snapshotQueryAppService.read(vin).getSnapshotVersion();
        for (VehicleStateTestOverride override : overrides) {
            testOverrideRepository.upsert(override);
        }
        VehicleStateSnapshotResult after = snapshotQueryAppService.read(vin);
        audit(BIZ_TYPE_EDIT, vin, operatorId, beforeVersion, after, overrides, now);
        log.info("MPT测试覆盖已编辑: operator={}, vin={}, fields={}, before={}, after={}", operatorId,
                SensitiveDataMasker.mask(vin, 3, 4), overrides.size(), beforeVersion, after.getSnapshotVersion());
        return after;
    }

    /**
     * 清除本 VIN 全部测试覆盖（只删测试数据，不删原始快照/日志/审计）。
     *
     * @param operatorId 可信 MPT 操作人
     * @param rawVin     路径 VIN
     * @return 清除后的真实快照读模型结果
     */
    @Transactional(rollbackFor = Exception.class)
    public VehicleStateSnapshotResult clear(String operatorId, String rawVin) {
        requireTestOverrideEnabled();
        String vin = requireVin(rawVin);
        Instant now = clock.now();
        String beforeVersion = snapshotQueryAppService.read(vin).getSnapshotVersion();
        int deleted = testOverrideRepository.deleteByVin(vin);
        VehicleStateSnapshotResult after = snapshotQueryAppService.read(vin);
        audit(BIZ_TYPE_CLEAR, vin, operatorId, beforeVersion, after, List.of(), now);
        log.info("MPT测试覆盖已清除: operator={}, vin={}, deleted={}, before={}, after={}", operatorId,
                SensitiveDataMasker.mask(vin, 3, 4), deleted, beforeVersion, after.getSnapshotVersion());
        return after;
    }

    private void requireTestOverrideEnabled() {
        if (!properties.isEnabled() || !properties.getSnapshot().isTestOverrideEnabled()) {
            log.warn("测试覆盖能力已关闭（snapshot.test-override-enabled=false）");
            throw new BusinessException(RemoteOperationErrorCode.REMOTE_CONTROL_DEPENDENCY_UNAVAILABLE,
                    "测试覆盖能力已关闭");
        }
    }

    private String requireVin(String rawVin) {
        if (!VinNormalizer.isValid(rawVin)) {
            throw new BusinessException(UserVehicleBindingErrorCode.INVALID_REQUEST, "VIN 非法");
        }
        return VinNormalizer.normalize(rawVin);
    }

    private void audit(String bizType, String vin, String operatorId, String beforeVersion,
                       VehicleStateSnapshotResult after, List<VehicleStateTestOverride> overrides, Instant now) {
        String bizId = RemoteOperationIdGenerator.nextId("VSE");
        userVehicleAuditRepository.insert(UserVehicleAuditRecord.builder()
                .auditId(RemoteOperationIdGenerator.nextId("VST"))
                .bizType(bizType)
                .bizId(bizId)
                .vin(vin)
                .accountId(operatorId)
                .fromState(beforeVersion)
                .toState(after.getSnapshotVersion())
                .operatorSource(OPERATOR_SOURCE_MPT)
                .reason(null)
                .factRef(factRef(bizId, after, overrides))
                .occurredAt(now)
                .build());
    }

    /**
     * 编辑/清除审计事实引用：前后版本 + 字段数量 + 覆盖ID（bizId）摘要，不含字段码/字段值/位置。
     *
     * @param bizId     业务ID（VSE+ULID）
     * @param after     编辑后有效结果
     * @param overrides 本次覆盖行
     * @return factRef 字符串
     */
    static String factRef(String bizId, VehicleStateSnapshotResult after,
                          List<VehicleStateTestOverride> overrides) {
        int fieldCount = after == null || after.getFields() == null ? 0 : after.getFields().size();
        String version = after == null ? null : after.getSnapshotVersion();
        return "overrideId=" + bizId + ";snapshotVersion=" + (version == null ? "" : version)
                + ";fieldCount=" + fieldCount + ";overriddenFields=" + overrides.size();
    }
}
