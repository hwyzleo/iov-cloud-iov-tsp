package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 车辆昵称规范化策略测试（IOV-TSP-DSN-CR-028 TC028-03/04）。
 *
 * @author hwyz_leo
 */
class VehicleNicknamePolicyTest {

    @Test
    @DisplayName("null/空串 → null（清除）")
    void nullAndEmptyMeanClear() {
        assertThat(VehicleNicknamePolicy.normalize(null)).isNull();
        assertThat(VehicleNicknamePolicy.normalize("")).isNull();
    }

    @Test
    @DisplayName("trim 首尾空白并保留内部空白")
    void trimsLeadingAndTrailingWhitespace() {
        assertThat(VehicleNicknamePolicy.normalize("  小白  ")).isEqualTo("小白");
        assertThat(VehicleNicknamePolicy.normalize("小 白")).isEqualTo("小 白");
    }

    @Test
    @DisplayName("仅空白非法")
    void blankOnlyRejected() {
        assertThatThrownBy(() -> VehicleNicknamePolicy.normalize("   "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VehicleNicknamePolicy.normalize("\u3000"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("换行与控制字符（C0/C1）拒绝")
    void controlCharsRejected() {
        assertThatThrownBy(() -> VehicleNicknamePolicy.normalize("小\n白"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VehicleNicknamePolicy.normalize("小\r白"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VehicleNicknamePolicy.normalize("\t小白"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VehicleNicknamePolicy.normalize("小白\u007F"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VehicleNicknamePolicy.normalize("小白\u0085"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VehicleNicknamePolicy.normalize("小\u0000白"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("码点上限 20：20 合法（含 emoji）、21 拒绝")
    void codePointLimit() {
        String twenty = "😀一二三四五六七八九十一二三四五六七八九";
        assertThat(twenty.codePointCount(0, twenty.length())).isEqualTo(20);
        assertThat(VehicleNicknamePolicy.normalize(twenty)).isEqualTo(twenty);

        String twentyOne = twenty + "a";
        assertThatThrownBy(() -> VehicleNicknamePolicy.normalize(twentyOne))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
