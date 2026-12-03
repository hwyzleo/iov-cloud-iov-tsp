package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.controller.mpt;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.framework.web.autoconfigure.IovJacksonAutoConfiguration;
import net.hwyz.iov.cloud.framework.web.context.SecurityContextHolder;
import net.hwyz.iov.cloud.framework.web.handler.GlobalExceptionHandler;
import net.hwyz.iov.cloud.framework.web.properties.IovRequestTimeZoneProperties;
import net.hwyz.iov.cloud.framework.web.timezone.AuthenticatedUserTimeZoneResolver;
import net.hwyz.iov.cloud.framework.web.timezone.DisplayTimeFacade;
import net.hwyz.iov.cloud.framework.web.timezone.RequestTimeZoneFallbackResolver;
import net.hwyz.iov.cloud.framework.web.timezone.RequestTimeZoneInterceptor;
import net.hwyz.iov.cloud.framework.web.timezone.RequestTimeZoneSnapshotResolver;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteCapabilityVo;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateFieldResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateSnapshotResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.MptVehicleStateQueryAppService;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.MptVehicleStateTestOverrideAppService;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MPT 车辆状态快照端点测试（IOV-TSP-DSN-CR-026 TC026-06/07/15）。
 * <p>
 * 覆盖三条路由（GET 查询、PATCH/DELETE 测试覆盖）、展示时区墙钟（无 Z）、
 * {@code Cache-Control: private, no-store}、可信操作人传递与错误码信封（401112/401204/401206）。
 * 权限注解由框架运行时装配，standalone 下不断言。
 *
 * @author hwyz_leo
 */
class MptVehicleStateControllerIntegrationTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final Instant SNAPSHOT_AT = Instant.parse("2026-12-02T09:00:50Z");

    private MptVehicleStateQueryAppService queryAppService;

    private MptVehicleStateTestOverrideAppService overrideAppService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        queryAppService = mock(MptVehicleStateQueryAppService.class);
        overrideAppService = mock(MptVehicleStateTestOverrideAppService.class);
        IovRequestTimeZoneProperties tzProperties = new IovRequestTimeZoneProperties();
        ObjectProvider<AuthenticatedUserTimeZoneResolver> userProvider = mock(ObjectProvider.class);
        ObjectProvider<List<RequestTimeZoneFallbackResolver>> fallbackProvider = mock(ObjectProvider.class);
        RequestTimeZoneSnapshotResolver snapshotResolver =
                new RequestTimeZoneSnapshotResolver(tzProperties, userProvider, fallbackProvider);
        DisplayTimeFacade facade = new DisplayTimeFacade(tzProperties, fallbackProvider);
        MptVehicleStateController controller = new MptVehicleStateController(queryAppService, overrideAppService,
                facade);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(new RequestTimeZoneInterceptor(snapshotResolver))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(productionMapper()))
                .build();
        SecurityContextHolder.setUserName("mpt-admin");
    }

    /**
     * 与生产一致：加载 Spring Boot JacksonAutoConfiguration + FW-WEB IovJacksonAutoConfiguration
     * （date-format=iso、zone-id=UTC），使 LocalDateTime 展示字段序列化形态与 MPT 其它端点一致。
     *
     * @return 生产等价的 ObjectMapper
     */
    private com.fasterxml.jackson.databind.ObjectMapper productionMapper() {
        com.fasterxml.jackson.databind.ObjectMapper[] holder = new com.fasterxml.jackson.databind.ObjectMapper[1];
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class,
                        IovJacksonAutoConfiguration.class))
                .withPropertyValues("iov.web.jackson.date-format=iso", "iov.web.jackson.zone-id=UTC")
                .run(context -> holder[0] = context.getBean(com.fasterxml.jackson.databind.ObjectMapper.class));
        return holder[0];
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.getLocalMap().clear();
    }

    @Test
    @DisplayName("GET /snapshot：200 + 墙钟时间（无 Z）+ no-store；操作人取可信上下文")
    void snapshotRoute() throws Exception {
        when(queryAppService.query(VIN, "mpt-admin")).thenReturn(result());

        mockMvc.perform(get("/api/mpt/vehicle-state/v1/vehicles/{vin}/snapshot", VIN)
                        .header("X-Timezone", "Asia/Shanghai"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store, private"))
                .andExpect(jsonPath("$.code").value("000000"))
                .andExpect(jsonPath("$.data.vin").value(VIN))
                .andExpect(jsonPath("$.data.overallQuality").value("FRESH"))
                .andExpect(jsonPath("$.data.isRealtime").value(false))
                .andExpect(jsonPath("$.data.snapshotAt").value("2026-12-02T17:00:50.000Z"))
                .andExpect(jsonPath("$.data.snapshotVersion").value("v-20261202T090050000Z-base0001"))
                .andExpect(jsonPath("$.data.linkStatus").value("ONLINE"))
                .andExpect(jsonPath("$.data.lastReportedAt").value("2026-12-02T17:00:50.000Z"))
                .andExpect(jsonPath("$.data.testOverrideEnabled").value(true))
                .andExpect(jsonPath("$.data.testOverrideActive").value(false))
                .andExpect(jsonPath("$.data.fields[0].fieldCode").value("BATTERY_SOC"))
                .andExpect(jsonPath("$.data.fields[0].value").value(88))
                .andExpect(jsonPath("$.data.fields[0].collectedAt").value("2026-12-02T17:00:00.000Z"));
        verify(queryAppService).query(VIN, "mpt-admin");
    }

    @Test
    @DisplayName("PATCH /snapshot/test-overrides：200 + 覆盖后快照；请求体原样交给应用层校验")
    void patchRoute() throws Exception {
        when(overrideAppService.patch(eq("mpt-admin"), eq(VIN), any())).thenReturn(result());

        mockMvc.perform(patch("/api/mpt/vehicle-state/v1/vehicles/{vin}/snapshot/test-overrides", VIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fields\":[{\"fieldCode\":\"BATTERY_SOC\",\"value\":88,"
                                + "\"quality\":\"VALID\",\"collectedAt\":\"2026-12-02T09:00:00Z\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("000000"))
                .andExpect(jsonPath("$.data.fields[0].value").value(88));
        verify(overrideAppService).patch(eq("mpt-admin"), eq(VIN), any());
    }

    @Test
    @DisplayName("DELETE /snapshot/test-overrides：200 + 清除后快照")
    void clearRoute() throws Exception {
        when(overrideAppService.clear("mpt-admin", VIN)).thenReturn(result());

        mockMvc.perform(delete("/api/mpt/vehicle-state/v1/vehicles/{vin}/snapshot/test-overrides", VIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("000000"));
        verify(overrideAppService).clear("mpt-admin", VIN);
    }

    @Test
    @DisplayName("TC026-15 开关关闭：401206 信封；VIN 非法 401112；参数非法 401204")
    void errorEnvelopes() throws Exception {
        when(overrideAppService.patch(eq("mpt-admin"), eq(VIN), any()))
                .thenThrow(new BusinessException(RemoteOperationErrorCode.REMOTE_CONTROL_DEPENDENCY_UNAVAILABLE));
        mockMvc.perform(patch("/api/mpt/vehicle-state/v1/vehicles/{vin}/snapshot/test-overrides", VIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fields\":[]}"))
                .andExpect(jsonPath("$.code").value("401206"));

        when(queryAppService.query("bad-vin", "mpt-admin"))
                .thenThrow(new BusinessException(
                        net.hwyz.iov.cloud.iov.tsp.service.common.exception.UserVehicleBindingErrorCode
                                .INVALID_REQUEST));
        mockMvc.perform(get("/api/mpt/vehicle-state/v1/vehicles/{vin}/snapshot", "bad-vin"))
                .andExpect(jsonPath("$.code").value("401112"));

        when(queryAppService.query(VIN, "mpt-admin"))
                .thenThrow(new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID));
        mockMvc.perform(get("/api/mpt/vehicle-state/v1/vehicles/{vin}/snapshot", VIN))
                .andExpect(jsonPath("$.code").value("401204"));
        verify(queryAppService, never()).query(eq("bad-vin"), eq("mpt-admin-2"));
    }

    private VehicleStateSnapshotResult result() {
        return VehicleStateSnapshotResult.builder()
                .vin(VIN)
                .snapshotAt(SNAPSHOT_AT)
                .oldestCollectedAt(Instant.parse("2026-12-02T09:00:00Z"))
                .overallQuality(VehicleSnapshotOverallQuality.FRESH)
                .isRealtime(false)
                .snapshotVersion("v-20261202T090050000Z-base0001")
                .linkStatus(VehicleLinkStatus.ONLINE)
                .lastReportedAt(SNAPSHOT_AT)
                .capabilities(RemoteCapabilityVo.builder().version("cap-v2").build())
                .testOverrideEnabled(true)
                .testOverrideActive(false)
                .fields(List.of(VehicleStateFieldResult.builder()
                        .fieldCode("BATTERY_SOC").value(88).valueType(VehicleFieldValueType.INT)
                        .unit("PERCENT").quality(VehicleFieldQuality.VALID)
                        .collectedAt(Instant.parse("2026-12-02T09:00:00Z"))
                        .receivedAt(Instant.parse("2026-12-02T09:00:01Z"))
                        .expiresAt(Instant.parse("2026-12-02T09:01:00Z"))
                        .build()))
                .build();
    }
}
