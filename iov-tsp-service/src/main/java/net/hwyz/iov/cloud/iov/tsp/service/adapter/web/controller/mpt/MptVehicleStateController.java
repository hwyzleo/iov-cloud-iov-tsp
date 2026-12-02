package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.controller.mpt;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.framework.audit.annotation.Log;
import net.hwyz.iov.cloud.framework.audit.enums.BusinessType;
import net.hwyz.iov.cloud.framework.common.bean.ApiResponse;
import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.framework.security.annotation.RequiresPermissions;
import net.hwyz.iov.cloud.framework.web.context.SecurityContextHolder;
import net.hwyz.iov.cloud.framework.web.controller.BaseController;
import net.hwyz.iov.cloud.framework.web.timezone.DisplayTimeFacade;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.MptVehicleStateSnapshotVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.MptVehicleStateTestOverrideRequest;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.web.assembler.MptVehicleStateVoAssembler;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.MptVehicleStateQueryAppService;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.MptVehicleStateTestOverrideAppService;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.UserVehicleBindingErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.SensitiveDataMasker;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneId;

/**
 * MPT 车辆状态快照接口（IOV-TSP-DSN-CR-026 D026-04 §4.2 / D026-10 §12.2）。
 * <p>
 * 端点：
 * <ul>
 *   <li>{@code GET /snapshot}：只读查询，权限 {@code tsp:vehicle:status:query}；</li>
 *   <li>{@code PATCH|DELETE /snapshot/test-overrides}：测试覆盖编辑/清除，权限
 *       {@code tsp:vehicle:status:edit}（<b>独立于 query</b>），并受默认关闭的
 *       {@code snapshot.test-override-enabled} 双重门禁。</li>
 * </ul>
 * 查询不创建远程操作、不下发、不唤醒；测试编辑只改 V23 覆盖层与有效视图，不改写真实快照。
 * 响应遵循 {@code Cache-Control: private, no-store}，不进入共享缓存。
 * 时间按 CR-015 在 Adapter 边界输出生效展示时区墙钟；日志不含位置与字段值。
 *
 * @author hwyz_leo
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/mpt/vehicle-state/v1")
public class MptVehicleStateController extends BaseController {

    private static final String PERMISSION_QUERY = "tsp:vehicle:status:query";

    private static final String PERMISSION_EDIT = "tsp:vehicle:status:edit";

    private final MptVehicleStateQueryAppService mptVehicleStateQueryAppService;
    private final MptVehicleStateTestOverrideAppService testOverrideAppService;
    private final DisplayTimeFacade displayTimeFacade;

    /**
     * 按 VIN 查询车辆状态快照（只读，含查询审计）
     *
     * @param vin         VIN（单值、trim + 大写、17 位）
     * @param httpRequest HTTP 请求（展示时区）
     * @return 200 + 快照
     */
    @RequiresPermissions(PERMISSION_QUERY)
    @GetMapping("/vehicles/{vin}/snapshot")
    public ResponseEntity<ApiResponse<MptVehicleStateSnapshotVo>> snapshot(@PathVariable String vin,
                                                                          HttpServletRequest httpRequest) {
        String operatorId = requireOperator();
        ZoneId zone = displayTimeFacade.resolveEffectiveZone(httpRequest);
        log.info("管理后台用户[{}]查询车辆[{}]状态快照", operatorId, SensitiveDataMasker.mask(vin, 3, 4));
        return noStore(ApiResponse.ok(MptVehicleStateVoAssembler.INSTANCE.toVo(
                mptVehicleStateQueryAppService.query(vin, operatorId), zone)));
    }

    /**
     * 批量编辑本 VIN 测试覆盖（整批原子生效，需独立 edit 权限且开关启用）
     *
     * @param vin         VIN
     * @param request     测试覆盖请求
     * @param httpRequest HTTP 请求（展示时区）
     * @return 200 + 覆盖后的快照
     */
    @RequiresPermissions(PERMISSION_EDIT)
    @Log(title = "车辆状态快照", businessType = BusinessType.UPDATE)
    @PatchMapping("/vehicles/{vin}/snapshot/test-overrides")
    public ResponseEntity<ApiResponse<MptVehicleStateSnapshotVo>> patchTestOverrides(
            @PathVariable String vin, @RequestBody(required = false) MptVehicleStateTestOverrideRequest request,
            HttpServletRequest httpRequest) {
        String operatorId = requireOperator();
        ZoneId zone = displayTimeFacade.resolveEffectiveZone(httpRequest);
        int fieldCount = request == null || request.getFields() == null ? 0 : request.getFields().size();
        log.info("管理后台用户[{}]编辑车辆[{}]测试覆盖, fieldCount={}", operatorId,
                SensitiveDataMasker.mask(vin, 3, 4), fieldCount);
        return noStore(ApiResponse.ok(MptVehicleStateVoAssembler.INSTANCE.toVo(
                testOverrideAppService.patch(operatorId, vin, request), zone)));
    }

    /**
     * 清除本 VIN 全部测试覆盖（只删测试数据，恢复最新真实快照）
     *
     * @param vin         VIN
     * @param httpRequest HTTP 请求（展示时区）
     * @return 200 + 清除后的快照
     */
    @RequiresPermissions(PERMISSION_EDIT)
    @Log(title = "车辆状态快照", businessType = BusinessType.DELETE)
    @DeleteMapping("/vehicles/{vin}/snapshot/test-overrides")
    public ResponseEntity<ApiResponse<MptVehicleStateSnapshotVo>> clearTestOverrides(
            @PathVariable String vin, HttpServletRequest httpRequest) {
        String operatorId = requireOperator();
        ZoneId zone = displayTimeFacade.resolveEffectiveZone(httpRequest);
        log.info("管理后台用户[{}]清除车辆[{}]测试覆盖", operatorId, SensitiveDataMasker.mask(vin, 3, 4));
        return noStore(ApiResponse.ok(MptVehicleStateVoAssembler.INSTANCE.toVo(
                testOverrideAppService.clear(operatorId, vin), zone)));
    }

    private ResponseEntity<ApiResponse<MptVehicleStateSnapshotVo>> noStore(
            ApiResponse<MptVehicleStateSnapshotVo> body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate()).body(body);
    }

    private String requireOperator() {
        String operator = currentOperator();
        if (operator == null || operator.isBlank()) {
            // 查询审计与测试编辑审计都必须可追溯到可信操作人
            throw new BusinessException(UserVehicleBindingErrorCode.INVALID_REQUEST);
        }
        return operator;
    }

    private String currentOperator() {
        try {
            return SecurityContextHolder.getUserName();
        } catch (Exception e) {
            return null;
        }
    }
}
