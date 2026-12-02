package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationPhase;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 车端字段字典云端投影（IOV-TSP-DSN-CR-023 §3.4，权威在 TBOX-VSS {@code vss-fields-1}）。
 * <p>
 * 只做「字段码 → 类型/单位/分期」查表与目录边界判定；<b>不</b>动态扩展目录外字段。
 *
 * @author hwyz_leo
 */
public class VehicleFieldDictionary {

    private final String version;

    public VehicleFieldDictionary(String version) {
        this.version = version;
    }

    /**
     * 字典版本
     *
     * @return 版本（如 vss-fields-1）
     */
    public String version() {
        return version;
    }

    /**
     * 查表
     *
     * @param fieldCode 字段码
     * @return 命中枚举
     */
    public Optional<RemoteVehicleFieldCode> lookup(String fieldCode) {
        return RemoteVehicleFieldCode.parse(fieldCode);
    }

    /**
     * 是否目录内字段
     *
     * @param fieldCode 字段码
     * @return true 表示目录内
     */
    public boolean inDirectory(String fieldCode) {
        return lookup(fieldCode).isPresent();
    }

    /**
     * 是否本期可用（P0 字段）
     *
     * @param fieldCode 字段码
     * @return true 表示 P0
     */
    public boolean availableThisPhase(String fieldCode) {
        return lookup(fieldCode).map(code -> code.getPhase() == RemoteOperationPhase.P0).orElse(false);
    }

    /**
     * 目录内全部字段码
     *
     * @return 字段码列表
     */
    public List<String> allCodes() {
        return RemoteVehicleFieldCode.allCodes();
    }

    /**
     * P0 字段目录
     *
     * @return 码 → 枚举
     */
    public Map<String, RemoteVehicleFieldCode> p0Catalog() {
        return RemoteVehicleFieldCode.p0Catalog();
    }
}
