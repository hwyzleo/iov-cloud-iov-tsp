package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateSnapshotResult;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.UserVehicleBindingErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationIdGenerator;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.VinNormalizer;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehicleAuditRecord;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.UserVehicleAuditRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * MPT 车辆状态快照查询编排（IOV-TSP-DSN-CR-026 D026-04 §4.2 / D026-07 §7.1）。
 * <p>
 * 只读：委托共享读模型 {@link VehicleStateSnapshotQueryAppService#read(String)}，并追加
 * <b>MPT 查询审计</b>。不做手机端隐私授权判断（MPT 权限是唯一后台业务授权入口），
 * 也不做展示时区转换（由 Assembler 一次性完成）。
 * <p>
 * 审计不含任何字段值：{@code reason} 只记录「是否返回位置」，{@code factRef} 只含
 * {@code snapshotVersion} 与字段数量。
 *
 * @author hwyz_leo
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MptVehicleStateQueryAppService {

    /**
     * 审计业务类型：MPT 快照查询
     */
    public static final String BIZ_TYPE_QUERY = "VEHICLE_STATE_QUERY";

    /**
     * 审计操作人来源
     */
    public static final String OPERATOR_SOURCE_MPT = "MPT";

    /**
     * 审计 reason：本次响应含位置值
     */
    public static final String REASON_LOCATION_RETURNED = "LOCATION_RETURNED";

    /**
     * 审计 reason：本次响应不含位置值
     */
    public static final String REASON_LOCATION_NOT_RETURNED = "LOCATION_NOT_RETURNED";

    private final VehicleStateSnapshotQueryAppService snapshotQueryAppService;
    private final UserVehicleAuditRepository userVehicleAuditRepository;
    private final RemoteOperationClock clock;

    /**
     * 按 VIN 查询有效快照（同源读模型 + 查询审计）。
     *
     * @param rawVin     路径 VIN（单值、trim + 大写、17 位）
     * @param operatorId 可信 MPT 操作人（不从 query/body 自报）
     * @return 有效快照读模型结果（UTC 事实）
     */
    public VehicleStateSnapshotResult query(String rawVin, String operatorId) {
        if (!VinNormalizer.isValid(rawVin)) {
            throw new BusinessException(UserVehicleBindingErrorCode.INVALID_REQUEST, "VIN 非法");
        }
        String vin = VinNormalizer.normalize(rawVin);
        Instant now = clock.now();
        VehicleStateSnapshotResult result = snapshotQueryAppService.read(vin);
        String auditId = RemoteOperationIdGenerator.nextId("VSQ");
        userVehicleAuditRepository.insert(UserVehicleAuditRecord.builder()
                .auditId(auditId)
                .bizType(BIZ_TYPE_QUERY)
                .bizId(auditId)
                .vin(vin)
                .accountId(operatorId)
                .fromState(null)
                .toState(result.getOverallQuality() == null ? null : result.getOverallQuality().name())
                .operatorSource(OPERATOR_SOURCE_MPT)
                .reason(snapshotQueryAppService.locationReturned(result)
                        ? REASON_LOCATION_RETURNED : REASON_LOCATION_NOT_RETURNED)
                .factRef(factRef(result))
                .occurredAt(now)
                .build());
        return result;
    }

    /**
     * 审计事实引用：仅快照版本与字段数量（不含字段值/位置）
     *
     * @param result 读模型结果
     * @return factRef 字符串
     */
    public static String factRef(VehicleStateSnapshotResult result) {
        int fieldCount = result == null || result.getFields() == null ? 0 : result.getFields().size();
        String version = result == null ? null : result.getSnapshotVersion();
        return "snapshotVersion=" + (version == null ? "" : version) + ";fieldCount=" + fieldCount;
    }
}
