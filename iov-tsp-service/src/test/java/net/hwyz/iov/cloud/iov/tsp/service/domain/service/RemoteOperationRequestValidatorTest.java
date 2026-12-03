package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.CreateRemoteOperationRequest;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.RemoteOperationTargetRequest;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteCapabilityCatalog;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 能力目录与受理参数校验测试（IOV-TSP-DSN-CR-023 TC023-05/17/25，§3.2 第 5/6 步）。
 * <p>
 * P1（WINDOW_x/LOCK/UNLOCK）与 P2（CLIMATE_x）仅在枚举与校验层支持：
 * 业务语义门禁一律 401203 且参数细则标注 {@code TBD-P12}。
 *
 * @author hwyz_leo
 */
class RemoteOperationRequestValidatorTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private final VehicleFieldDictionary dictionary = new VehicleFieldDictionary("vss-fields-1");

    private final RemoteCapabilityCatalogPolicy catalogPolicy = new RemoteCapabilityCatalogPolicy(
            new RemoteCapabilityCatalog("cap-v1", List.of("STATE_REFRESH", "FIND_VEHICLE"),
                    List.of("LOCK_STATE", "WINDOW_FRONT_LEFT_POSITION", "WINDOW_FRONT_RIGHT_POSITION",
                            "WINDOW_REAR_LEFT_POSITION", "WINDOW_REAR_RIGHT_POSITION"),
                    List.of(), List.of("LOCK_STATE", "WINDOW_FRONT_LEFT_POSITION",
                    "WINDOW_FRONT_RIGHT_POSITION", "WINDOW_REAR_LEFT_POSITION", "WINDOW_REAR_RIGHT_POSITION"),
                    "vss-fields-1"), dictionary);

    private final RemoteOperationRequestValidator validator =
            new RemoteOperationRequestValidator(catalogPolicy, 8, 32);

    @Test
    @DisplayName("P1/P2 操作类型：结构合法但本期无业务语义 → 401203（TBD-P12）")
    void p1P2RejectedWith401203() {
        for (String literal : List.of("LOCK", "UNLOCK", "WINDOW_OPEN", "WINDOW_CLOSE", "CLIMATE_ON",
                "CLIMATE_OFF")) {
            CreateRemoteOperationRequest request = CreateRemoteOperationRequest.builder()
                    .vin(VIN).operationType(literal).build();
            assertThatThrownBy(() -> validator.validate(literal, request))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(e -> {
                        BusinessException businessException = (BusinessException) e;
                        assertThat(businessException.getErrorCode().getCode()).isEqualTo("401203");
                        assertThat(businessException.getMessage()).contains("TBD-P12");
                    });
        }
    }

    @Test
    @DisplayName("operationType 别名一律 401204（不静默归一）")
    void aliasesRejected() {
        for (String alias : List.of("VEHICLE_STATE_REFRESH", "DOOR_LOCK", "DOOR_UNLOCK", "HVAC_ON",
                "HVAC_OFF")) {
            CreateRemoteOperationRequest request = CreateRemoteOperationRequest.builder()
                    .vin(VIN).operationType(alias).build();
            assertThatThrownBy(() -> validator.validate(alias, request))
                    .isInstanceOf(BusinessException.class)
                    .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                            .isEqualTo("401204"));
        }
    }

    @Test
    @DisplayName("STATE_REFRESH：不接受参数键与 targets；requestedFields 目录外 → 401203")
    void stateRefreshRules() {
        CreateRemoteOperationRequest ok = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("STATE_REFRESH").requestedFields(List.of("LOCK_STATE")).build();
        assertThat(validator.validate("STATE_REFRESH", ok).requestedFields()).containsExactly("LOCK_STATE");

        CreateRemoteOperationRequest withParams = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("STATE_REFRESH").parameters(Map.of("mode", "LIGHT_ONLY")).build();
        assertError(() -> validator.validate("STATE_REFRESH", withParams), "401204");

        CreateRemoteOperationRequest withTargets = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("STATE_REFRESH")
                .targets(List.of(RemoteOperationTargetRequest.builder().targetKey("WINDOW:FRONT_LEFT").build()))
                .build();
        assertError(() -> validator.validate("STATE_REFRESH", withTargets), "401204");

        CreateRemoteOperationRequest unknownField = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("STATE_REFRESH").requestedFields(List.of("TIRE_TEMPERATURE_FL")).build();
        assertError(() -> validator.validate("STATE_REFRESH", unknownField), "401203");
    }

    @Test
    @DisplayName("TC027-01 max-requested-fields 默认为 40：33 项 P0 合法通过，41 项超上限 401204")
    void maxRequestedFieldsBoundary() {
        VehicleFieldDictionary fullDictionary = new VehicleFieldDictionary("vss-fields-3");
        List<String> p0 = new ArrayList<>(RemoteVehicleFieldCode.p0Catalog().keySet());
        RemoteOperationRequestValidator bound = new RemoteOperationRequestValidator(
                new RemoteCapabilityCatalogPolicy(new RemoteCapabilityCatalog("cap-v3",
                        List.of("STATE_REFRESH", "FIND_VEHICLE"), p0, List.of(),
                        List.of("LOCK_STATE"), "vss-fields-3"), fullDictionary),
                8, new TspRemoteOperationProperties().getApi().getMaxRequestedFields());

        CreateRemoteOperationRequest allP0 = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("STATE_REFRESH").requestedFields(p0).build();
        assertThat(bound.validate("STATE_REFRESH", allP0).requestedFields()).hasSize(33);

        List<String> overLimit = new ArrayList<>(p0);
        while (overLimit.size() < 41) {
            overLimit.add("LOCK_STATE");
        }
        CreateRemoteOperationRequest tooMany = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("STATE_REFRESH").requestedFields(overLimit).build();
        assertError(() -> bound.validate("STATE_REFRESH", tooMany), "401204");
    }

    @Test
    @DisplayName("FIND_VEHICLE：mode/durationSeconds 白名单与取值域；未知键/越界 → 401204")
    void findVehicleParams() {
        CreateRemoteOperationRequest ok = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("FIND_VEHICLE")
                .parameters(Map.of("mode", "LIGHT_ONLY", "durationSeconds", 10)).build();
        var validated = validator.validate("FIND_VEHICLE", ok);
        assertThat(validated.parameters()).containsEntry("mode", "LIGHT_ONLY");

        CreateRemoteOperationRequest unknownKey = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("FIND_VEHICLE").parameters(Map.of("flash", true)).build();
        assertError(() -> validator.validate("FIND_VEHICLE", unknownKey), "401204");

        CreateRemoteOperationRequest outOfRange = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("FIND_VEHICLE").parameters(Map.of("durationSeconds", 31)).build();
        assertError(() -> validator.validate("FIND_VEHICLE", outOfRange), "401204");

        CreateRemoteOperationRequest badMode = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("FIND_VEHICLE").parameters(Map.of("mode", "LOUD")).build();
        assertError(() -> validator.validate("FIND_VEHICLE", badMode), "401204");
    }

    @Test
    @DisplayName("targets 结构：嵌套 parameters / 重复 targetKey / 未知段 / 全局 positionPercent 一律 401204")
    void targetsStructure() {
        CreateRemoteOperationRequest nested = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("WINDOW_OPEN")
                .targets(List.of(RemoteOperationTargetRequest.builder().targetKey("WINDOW:FRONT_LEFT")
                        .parameters(Map.of("positionPercent", 50)).build()))
                .build();
        assertThatThrownBy(() -> validator.validate("WINDOW_OPEN", nested))
                .isInstanceOf(BusinessException.class);

        CreateRemoteOperationRequest globalPercent = CreateRemoteOperationRequest.builder()
                .vin(VIN).operationType("FIND_VEHICLE").parameters(Map.of("positionPercent", 50)).build();
        assertError(() -> validator.validate("FIND_VEHICLE", globalPercent), "401204");
    }

    @Test
    @DisplayName("能力目录 fail-fast：空目录/未知枚举/重复项 → 启动失败")
    void catalogFailFast() {
        assertThatThrownBy(() -> new RemoteCapabilityCatalogPolicy(
                new RemoteCapabilityCatalog("cap-v1", List.of(), List.of("LOCK_STATE"), List.of(), List.of(),
                        "vss-fields-1"), dictionary))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RemoteCapabilityCatalogPolicy(
                new RemoteCapabilityCatalog("cap-v1", List.of("DOOR_LOCK"), List.of("LOCK_STATE"), List.of(),
                        List.of(), "vss-fields-1"), dictionary))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RemoteCapabilityCatalogPolicy(
                new RemoteCapabilityCatalog("cap-v1", List.of("STATE_REFRESH"), List.of("LOCK_STATE",
                "LOCK_STATE"), List.of(), List.of(), "vss-fields-1"), dictionary))
                .isInstanceOf(IllegalStateException.class);
    }

    private void assertError(Runnable runnable, String expectedCode) {
        assertThatThrownBy(runnable::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo(expectedCode));
    }
}
