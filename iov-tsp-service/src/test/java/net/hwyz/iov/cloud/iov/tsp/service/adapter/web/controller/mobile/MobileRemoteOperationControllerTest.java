package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.controller.mobile;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.framework.security.interceptor.HeaderInterceptor;
import net.hwyz.iov.cloud.framework.web.context.SecurityContextHolder;
import net.hwyz.iov.cloud.framework.web.handler.GlobalExceptionHandler;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationAcceptedVo;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.web.support.TrustedCallerResolver;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.RemoteVehicleOperationAppService;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationConflictException;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteRateLimitedException;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.UserVehicleBindingErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspUserVehicleProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 手机端远程操作端点契约测试（IOV-TSP-DSN-CR-023 TC023-05/11、§3.1/§3.2/§3.7）。
 * <p>
 * 断言：四端点路径、创建/回放 202、查询 200、业务拒绝 200 + 非 000000 信封、
 * 限流 200 + 701003 + Retry-After、互斥 200 + 401205 + data.inFlightOperationId、
 * 账号只取可信上下文（不接受 body/query 自报）。
 *
 * @author hwyz_leo
 */
class MobileRemoteOperationControllerTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private RemoteVehicleOperationAppService appService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        appService = mock(RemoteVehicleOperationAppService.class);
        MobileRemoteOperationController controller = new MobileRemoteOperationController(appService,
                new TrustedCallerResolver(new TspUserVehicleProperties()));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(new HeaderInterceptor())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.remove();
    }

    @Test
    @DisplayName("创建操作：202 + code=000000；账号取可信上下文，Idempotency-Key 透传")
    void createReturns202() throws Exception {
        when(appService.accept(eq("account-1"), eq("key-1"), any())).thenReturn(accepted(false));
        mockMvc.perform(post("/api/mobile/remote-operation/v1/operations")
                        .header("X-User-Id", "account-1")
                        .header("X-Client-Type", "MOBILE")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vin\":\"" + VIN + "\",\"operationType\":\"STATE_REFRESH\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.code").value("000000"))
                .andExpect(jsonPath("$.data.state").value("CREATED"))
                .andExpect(jsonPath("$.data.idempotentReplay").value(false));
        verify(appService).accept(eq("account-1"), eq("key-1"), any());
    }

    @Test
    @DisplayName("幂等回放：同样 202 + idempotentReplay=true")
    void replayReturns202() throws Exception {
        when(appService.accept(anyString(), anyString(), any())).thenReturn(accepted(true));
        mockMvc.perform(post("/api/mobile/remote-operation/v1/operations")
                        .header("X-User-Id", "account-1")
                        .header("X-Client-Type", "MOBILE")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vin\":\"" + VIN + "\",\"operationType\":\"STATE_REFRESH\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.idempotentReplay").value(true));
    }

    @Test
    @DisplayName("业务拒绝：HTTP 200 + 非 000000 信封（401112 缺 Idempotency-Key 由服务判定）")
    void businessRejectKeepsHttp200() throws Exception {
        when(appService.accept(anyString(), isNull(), any()))
                .thenThrow(new BusinessException(UserVehicleBindingErrorCode.INVALID_REQUEST,
                        "Idempotency-Key 缺失或非法"));
        mockMvc.perform(post("/api/mobile/remote-operation/v1/operations")
                        .header("X-User-Id", "account-1")
                        .header("X-Client-Type", "MOBILE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vin\":\"" + VIN + "\",\"operationType\":\"STATE_REFRESH\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("401112"));
    }

    @Test
    @DisplayName("限流：HTTP 200 + code=701003 + Retry-After（1..60）")
    void rateLimitedWithRetryAfter() throws Exception {
        when(appService.accept(anyString(), anyString(), any()))
                .thenThrow(new RemoteRateLimitedException(RemoteOperationErrorCode.RATE_LIMITED, 37));
        mockMvc.perform(post("/api/mobile/remote-operation/v1/operations")
                        .header("X-User-Id", "account-1")
                        .header("X-Client-Type", "MOBILE")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vin\":\"" + VIN + "\",\"operationType\":\"FIND_VEHICLE\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Retry-After", "37"))
                .andExpect(jsonPath("$.code").value("701003"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("互斥：HTTP 200 + 401205 + data.inFlightOperationId")
    void conflictCarriesInFlightOperationId() throws Exception {
        when(appService.accept(anyString(), anyString(), any()))
                .thenThrow(new RemoteOperationConflictException(RemoteOperationErrorCode.OPERATION_CONFLICT,
                        "RMT-INFLIGHT"));
        mockMvc.perform(post("/api/mobile/remote-operation/v1/operations")
                        .header("X-User-Id", "account-1")
                        .header("X-Client-Type", "MOBILE")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vin\":\"" + VIN + "\",\"operationType\":\"FIND_VEHICLE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("401205"))
                .andExpect(jsonPath("$.data.inFlightOperationId").value("RMT-INFLIGHT"));
    }

    @Test
    @DisplayName("刷新端点：202 + 路径 VIN 透传（请求体可空）")
    void refreshReturns202() throws Exception {
        when(appService.refresh(anyString(), anyString(), anyString(), any())).thenReturn(accepted(false));
        mockMvc.perform(post("/api/mobile/remote-operation/v1/vehicles/" + VIN + "/status/refresh")
                        .header("X-User-Id", "account-1")
                        .header("X-Client-Type", "MOBILE")
                        .header("Idempotency-Key", "key-2"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.code").value("000000"));
        verify(appService).refresh(eq("account-1"), eq("key-2"), eq(VIN), isNull());
    }

    @Test
    @DisplayName("查询端点：200；快照端点：200 且 isRealtime=false")
    void queryAndStatusReturn200() throws Exception {
        when(appService.query(anyString(), anyString())).thenThrow(
                new BusinessException(RemoteOperationErrorCode.OPERATION_NOT_FOUND));
        mockMvc.perform(get("/api/mobile/remote-operation/v1/operations/RMT-1")
                        .header("X-User-Id", "account-1")
                        .header("X-Client-Type", "MOBILE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("401201"));

        when(appService.status(anyString(), anyString())).thenReturn(
                net.hwyz.iov.cloud.iov.tsp.api.vo.response.VehicleStateSnapshotVo.builder()
                        .vin(VIN).isRealtime(false).fields(java.util.List.of()).build());
        mockMvc.perform(get("/api/mobile/remote-operation/v1/vehicles/" + VIN + "/status")
                        .header("X-User-Id", "account-1")
                        .header("X-Client-Type", "MOBILE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("000000"))
                .andExpect(jsonPath("$.data.isRealtime").value(false));
    }

    @Test
    @DisplayName("缺少可信账号上下文 → 401112（不进入业务层）")
    void missingTrustedContextRejected() throws Exception {
        mockMvc.perform(get("/api/mobile/remote-operation/v1/vehicles/" + VIN + "/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("401112"));
    }

    private RemoteOperationAcceptedVo accepted(boolean replay) {
        return RemoteOperationAcceptedVo.builder()
                .operationId("RMT01JQ8Z3K4M5N6P7Q8R9S0T1U")
                .vin(VIN)
                .operationType("STATE_REFRESH")
                .state(RemoteOperationState.CREATED)
                .accepted(true)
                .idempotentReplay(replay)
                .acceptedAt(Instant.parse("2026-11-30T07:50:00Z"))
                .expiresAt(Instant.parse("2026-11-30T07:53:00Z"))
                .links(net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationLinksVo.builder()
                        .self("/api/mobile/remote-operation/v1/operations/RMT01JQ8Z3K4M5N6P7Q8R9S0T1U").build())
                .build();
    }
}
