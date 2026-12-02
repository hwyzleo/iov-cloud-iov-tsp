package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.controller.mobile;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.framework.common.bean.ApiResponse;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.CreateRemoteOperationRequest;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.RefreshVehicleStateRequest;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.web.support.TrustedCallerResolver;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.RemoteVehicleOperationAppService;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationConflictException;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteRateLimitedException;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteIdempotencyKey;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 手机端远程车辆操作入口（IOV-TSP-DSN-CR-023 §3.1～§3.5，基础路径 {@code /api/mobile/remote-operation/v1}）。
 * <p>
 * 契约要点：
 * <ul>
 *   <li>账号只取 {@link TrustedCallerResolver#requireAppAccount()}（SGW 注入可信上下文），
 *       不接受 body/query/普通外部头中的 accountId；</li>
 *   <li>创建成功与幂等回放均为 <b>HTTP 202</b> + {@code code=000000}；查询成功 200；</li>
 *   <li>业务拒绝为 <b>HTTP 200</b> + 非 {@code 000000} 信封（端点声明返回 {@code ApiResponse}，
 *       由全局异常处理器按信封端点语义转 200）；</li>
 *   <li>限流命中：HTTP 200 + {@code code=701003} + <b>必带</b> {@code Retry-After}（1..60）；</li>
 *   <li>同 VIN 互斥：HTTP 200 + {@code 401205} + {@code data.inFlightOperationId}。</li>
 * </ul>
 * 返回类型统一声明为 {@code ResponseEntity<ApiResponse<Object>>}：既保留「信封端点」语义
 * （业务失败 → HTTP 200 + 业务码），又允许错误体携带结构化 {@code data}。
 *
 * @author hwyz_leo
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/mobile/remote-operation/v1")
public class MobileRemoteOperationController {

    private static final String RETRY_AFTER = "Retry-After";

    private static final String SELF_PREFIX = "/api/mobile/remote-operation/v1/operations/";

    private final RemoteVehicleOperationAppService operationAppService;
    private final TrustedCallerResolver trustedCallerResolver;

    /**
     * 创建操作（控制 / 显式刷新）
     *
     * @param idempotencyKey Idempotency-Key（必填）
     * @param request        请求体
     * @return 202 + 受理信息（幂等回放同样 202）
     */
    @PostMapping("/operations")
    public ResponseEntity<ApiResponse<Object>> create(
            @RequestHeader(name = RemoteIdempotencyKey.HEADER, required = false) String idempotencyKey,
            @RequestBody(required = false) CreateRemoteOperationRequest request) {
        String accountId = trustedCallerResolver.requireAppAccount();
        log.info("用户[{}]创建远程操作: operationType={}, idempotencyKeyPresent={}", accountId,
                request == null ? null : request.getOperationType(), idempotencyKey != null);
        try {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(ApiResponse.ok(operationAppService.accept(accountId, idempotencyKey, request)));
        } catch (RemoteOperationConflictException e) {
            return conflict(e.getInFlightOperationId());
        } catch (RemoteRateLimitedException e) {
            return rateLimited(e.getRetryAfterSeconds());
        }
    }

    /**
     * 查询操作
     *
     * @param operationId 操作 ID
     * @return 200 + 操作详情
     */
    @GetMapping("/operations/{operationId}")
    public ResponseEntity<ApiResponse<Object>> query(@PathVariable String operationId) {
        String accountId = trustedCallerResolver.requireAppAccount();
        log.info("用户[{}]查询远程操作[{}]", accountId, operationId);
        try {
            return ResponseEntity.ok(ApiResponse.ok(operationAppService.query(accountId, operationId)));
        } catch (RemoteRateLimitedException e) {
            return rateLimited(e.getRetryAfterSeconds());
        }
    }

    /**
     * 查询云端快照（不创建操作、不下发、不唤醒）
     *
     * @param vin VIN
     * @return 200 + 快照
     */
    @GetMapping("/vehicles/{vin}/status")
    public ResponseEntity<ApiResponse<Object>> status(@PathVariable String vin) {
        String accountId = trustedCallerResolver.requireAppAccount();
        log.info("用户[{}]查询车辆[{}]云端快照", accountId, maskVin(vin));
        try {
            return ResponseEntity.ok(ApiResponse.ok(operationAppService.status(accountId, vin)));
        } catch (RemoteRateLimitedException e) {
            return rateLimited(e.getRetryAfterSeconds());
        }
    }

    /**
     * 主动刷新车况（等价 STATE_REFRESH）
     *
     * @param vin            VIN（仅来自路径）
     * @param idempotencyKey Idempotency-Key（必填）
     * @param request        刷新请求（可空）
     * @return 202 + 受理信息
     */
    @PostMapping("/vehicles/{vin}/status/refresh")
    public ResponseEntity<ApiResponse<Object>> refresh(
            @PathVariable String vin,
            @RequestHeader(name = RemoteIdempotencyKey.HEADER, required = false) String idempotencyKey,
            @RequestBody(required = false) RefreshVehicleStateRequest request) {
        String accountId = trustedCallerResolver.requireAppAccount();
        log.info("用户[{}]主动刷新车辆[{}]车况", accountId, maskVin(vin));
        try {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(ApiResponse.ok(operationAppService.refresh(accountId, idempotencyKey, vin, request)));
        } catch (RemoteOperationConflictException e) {
            return conflict(e.getInFlightOperationId());
        } catch (RemoteRateLimitedException e) {
            return rateLimited(e.getRetryAfterSeconds());
        }
    }

    /**
     * 401205 + {@code data.inFlightOperationId}（HTTP 200）
     *
     * @param inFlightOperationId 既有进行中操作 ID
     * @return 统一错误信封
     */
    private ResponseEntity<ApiResponse<Object>> conflict(String inFlightOperationId) {
        return ResponseEntity.status(HttpStatus.OK)
                .body(ApiResponse.<Object>builder()
                        .code(RemoteOperationErrorCode.OPERATION_CONFLICT.getCode())
                        .message(RemoteOperationErrorCode.OPERATION_CONFLICT.getMessage())
                        .data(Map.of("inFlightOperationId", inFlightOperationId,
                                "self", SELF_PREFIX + inFlightOperationId))
                        .timestamp(System.currentTimeMillis())
                        .build());
    }

    /**
     * 701003 + {@code Retry-After}（HTTP 200，data 恒 null）
     *
     * @param retryAfterSeconds 窗口剩余秒数（1..60）
     * @return 统一错误信封
     */
    private ResponseEntity<ApiResponse<Object>> rateLimited(long retryAfterSeconds) {
        return ResponseEntity.status(HttpStatus.OK)
                .header(RETRY_AFTER, Long.toString(retryAfterSeconds))
                .body(ApiResponse.<Object>builder()
                        .code(RemoteOperationErrorCode.RATE_LIMITED.getCode())
                        .message(RemoteOperationErrorCode.RATE_LIMITED.getMessage())
                        .timestamp(System.currentTimeMillis())
                        .build());
    }

    private String maskVin(String vin) {
        if (vin == null || vin.length() <= 7) {
            return "***";
        }
        return vin.substring(0, 3) + "***" + vin.substring(vin.length() - 4);
    }
}
