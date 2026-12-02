package net.hwyz.iov.cloud.iov.tsp.service.domain.port;

import java.time.Instant;

/**
 * 会话/连接事实端口（IOV-TSP-DSN-CR-023 §6.1 J1-a）。
 * <p>
 * 本期唯一判据为 {@code GET {vagw}/v1/vehicles/{vin}/status}（查询面/过渡，超时 2s）；
 * 失败/5xx/非法响应一律 <b>UNKNOWN</b>（不当作 online/offline），此时按「不唤醒、尝试投递」处理。
 *
 * @author hwyz_leo
 */
public interface VehicleSessionFactPort {

    /**
     * 查询当前可信会话事实
     *
     * @param vin VIN
     * @return 会话事实（永不返回 null）
     */
    SessionFact query(String vin);

    /**
     * 会话事实状态
     */
    enum State {

        /**
         * 存在可信会话
         */
        ONLINE,

        /**
         * 无会话（离线）
         */
        OFFLINE,

        /**
         * 事实不可得（依赖故障/非法响应）
         */
        UNKNOWN
    }

    /**
     * 会话事实
     *
     * @param state        状态
     * @param lastOnlineAt 最近在线时刻（可空）
     * @author hwyz_leo
     */
    record SessionFact(State state, Instant lastOnlineAt) {

        /**
         * 事实不可得
         *
         * @return 会话事实
         */
        public static SessionFact unknown() {
            return new SessionFact(State.UNKNOWN, null);
        }
    }
}
