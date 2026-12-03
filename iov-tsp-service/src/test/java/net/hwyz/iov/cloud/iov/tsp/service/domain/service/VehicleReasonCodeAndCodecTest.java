package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationReasonCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 车端码表映射与字段编解码测试（IOV-TSP-DSN-CR-023 TC023-14/18/19/28）。
 *
 * @author hwyz_leo
 */
class VehicleReasonCodeAndCodecTest {

    private final VehicleReasonCodeMapper mapper = new VehicleReasonCodeMapper();

    private final FieldValueCodec codec = new FieldValueCodec();

    @Test
    @DisplayName("精确码表逐一映射（含 v0.7 新增 2002/9002/9003，不得落表外兜底）")
    void exactCodeTable() {
        assertThat(mapper.map(0L)).isNull();
        assertThat(mapper.map(1004L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_PARAM_INVALID);
        assertThat(mapper.map(2002L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_OPERATION_EXPIRED);
        assertThat(mapper.map(2003L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_IDEMPOTENCY_REJECTED);
        assertThat(mapper.map(3001L)).isEqualTo(RemoteOperationReasonCode.CAPABILITY_MISMATCH);
        assertThat(mapper.map(3002L)).isEqualTo(RemoteOperationReasonCode.CAPABILITY_MISMATCH);
        assertThat(mapper.map(3003L)).isEqualTo(RemoteOperationReasonCode.CAPABILITY_MISMATCH);
        assertThat(mapper.map(4001L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_SAFETY_REJECTED);
        assertThat(mapper.map(4002L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_SAFETY_REJECTED);
        assertThat(mapper.map(4003L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_SAFETY_REJECTED);
        assertThat(mapper.map(4004L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_SAFETY_REJECTED);
        assertThat(mapper.map(5001L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_BUSY);
        assertThat(mapper.map(5002L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_EXEC_FAILED);
        assertThat(mapper.map(5003L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_INTERNAL);
        assertThat(mapper.map(5004L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_CONTROLLER_SLEEPING);
        assertThat(mapper.map(9001L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_INTERNAL);
        assertThat(mapper.map(9002L)).isEqualTo(RemoteOperationReasonCode.RESULT_UNKNOWN);
        assertThat(mapper.map(9003L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_INTERNAL);
    }

    @Test
    @DisplayName("表外码兜底 VEHICLE_INTERNAL（不猜语义）；retryable 由受控码唯一决定")
    void unknownCodeFallbackAndRetryable() {
        assertThat(mapper.map(1001L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_INTERNAL);
        assertThat(mapper.map(9999L)).isEqualTo(RemoteOperationReasonCode.VEHICLE_INTERNAL);
        assertThat(VehicleReasonCodeMapper.retryable(RemoteOperationReasonCode.VEHICLE_CONTROLLER_SLEEPING))
                .isTrue();
        assertThat(VehicleReasonCodeMapper.retryable(RemoteOperationReasonCode.VEHICLE_OPERATION_EXPIRED))
                .isFalse();
        assertThat(VehicleReasonCodeMapper.retryable(RemoteOperationReasonCode.RESULT_UNKNOWN)).isFalse();
    }

    @Test
    @DisplayName("配置码表校验：缺 2002/9002/9003 或出现码段区间 → 启动失败")
    void configuredTableValidation() {
        Map<String, String> valid = new LinkedHashMap<>();
        valid.put("0", "NULL");
        valid.put("2002", "VEHICLE_OPERATION_EXPIRED");
        valid.put("9002", "RESULT_UNKNOWN");
        valid.put("9003", "VEHICLE_INTERNAL");
        VehicleReasonCodeMapper.fromConfiguredTable(valid);

        Map<String, String> missing = new LinkedHashMap<>(valid);
        missing.remove("9002");
        assertThatThrownBy(() -> VehicleReasonCodeMapper.validateConfiguredTable(missing))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("9002");

        Map<String, String> rangeConfig = new LinkedHashMap<>(valid);
        rangeConfig.put("4001-4004", "VEHICLE_SAFETY_REJECTED");
        assertThatThrownBy(() -> VehicleReasonCodeMapper.validateConfiguredTable(rangeConfig))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exact integer code");
    }

    @Test
    @DisplayName("字段编解码：LOCK_STATE 1/2 → LOCKED/UNLOCKED（内码不透出），温度 220 → 22")
    void fieldCodec() {
        assertThat(codec.encode(RemoteVehicleFieldCode.LOCK_STATE, 1L)).isEqualTo("LOCKED");
        assertThat(codec.encode(RemoteVehicleFieldCode.LOCK_STATE, 2L)).isEqualTo("UNLOCKED");
        assertThat(codec.encode(RemoteVehicleFieldCode.LOCK_STATE, 9L)).isNull();
        assertThat(codec.encode(RemoteVehicleFieldCode.WINDOW_FRONT_LEFT_POSITION, 50L)).isEqualTo("50");
        assertThat(codec.encode(RemoteVehicleFieldCode.WINDOW_FRONT_LEFT_POSITION, 101L)).isNull();
        assertThat(codec.encode(RemoteVehicleFieldCode.CLIMATE_TARGET_TEMP, 220L)).isEqualTo("22");
        assertThat(codec.encode(RemoteVehicleFieldCode.CLIMATE_TARGET_TEMP, 225L)).isEqualTo("22.5");
        assertThat(codec.encode(RemoteVehicleFieldCode.CLIMATE_TARGET_TEMP, 310L)).isNull();
        assertThat(codec.encode(RemoteVehicleFieldCode.CLIMATE_STATE, 1L)).isNull();
        assertThat(codec.encode(RemoteVehicleFieldCode.CLIMATE_TARGET_TEMP, 1000L)).isNull();
        assertThat(codec.decode(RemoteVehicleFieldCode.LOCK_STATE, "LOCKED")).isEqualTo("LOCKED");
        assertThat(codec.decode(RemoteVehicleFieldCode.WINDOW_FRONT_LEFT_POSITION, "50")).isEqualTo(50);
        assertThat(codec.decode(RemoteVehicleFieldCode.CLIMATE_TARGET_TEMP, "22.5").toString()).isEqualTo("22.5");
    }
}
