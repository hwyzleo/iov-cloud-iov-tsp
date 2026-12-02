package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.external.remote;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.api.external.VagwVehicleSessionClient;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.consumer.support.WireInstantParser;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleSessionFactPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * VAGW 会话事实适配（IOV-TSP-DSN-CR-023 §6.1 J1-a，{@code session-fact.adapter=VAGW}）。
 * <p>
 * 唯一权威判据：{@code GET {vagw}/v1/vehicles/{vin}/status}。映射规则（fail-safe，不猜）：
 * <ul>
 *   <li>{@code online=true} → {@link State#ONLINE}；{@code online=false} → {@link State#OFFLINE}；</li>
 *   <li>{@code online} 缺失、非布尔字面量、响应为空、超时、5xx、降级 → {@link State#UNKNOWN}
 *       （<b>不</b>当作在线或离线，此时按「不唤醒、尝试投递」处理）；</li>
 *   <li>时间字段宽容解析：{@code last_online_at}/{@code lastOnlineAt} 等，ISO-8601 或 epoch 均可，非法即置 null
 *       （时间只作展示，不参与在线判定）。</li>
 * </ul>
 * 日志不落 VIN 明文。
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tsp.remote-operation.session-fact.adapter", havingValue = "VAGW")
public class VagwVehicleSessionFactAdapter implements VehicleSessionFactPort {

    private final VagwVehicleSessionClient vagwVehicleSessionClient;

    @Override
    public SessionFact query(String vin) {
        if (vin == null || vin.isBlank()) {
            return SessionFact.unknown();
        }
        Map<String, Object> body;
        try {
            body = vagwVehicleSessionClient.status(vin);
        } catch (RuntimeException e) {
            // 超时/连接失败/降级：不当作 online/offline
            log.warn("VAGW 会话事实查询失败，按 UNKNOWN 处理: vin={}, error={}", maskVin(vin),
                    e.getClass().getSimpleName());
            return SessionFact.unknown();
        }
        if (body == null || body.isEmpty()) {
            return SessionFact.unknown();
        }
        Boolean online = asBoolean(first(body, "online", "isOnline", "is_online"));
        if (online == null) {
            return SessionFact.unknown();
        }
        Instant lastOnlineAt = asInstant(first(body, "last_online_at", "lastOnlineAt"));
        return new SessionFact(online ? State.ONLINE : State.OFFLINE, lastOnlineAt);
    }

    private Object first(Map<String, Object> body, String... keys) {
        for (String key : keys) {
            if (body.containsKey(key) && body.get(key) != null) {
                return body.get(key);
            }
        }
        return null;
    }

    private Boolean asBoolean(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof String text) {
            if ("true".equalsIgnoreCase(text)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(text)) {
                return Boolean.FALSE;
            }
        }
        return null;
    }

    private Instant asInstant(Object value) {
        try {
            return WireInstantParser.parse(value);
        } catch (RuntimeException e) {
            // 时间仅展示用：非法不影响在线判定
            return null;
        }
    }

    private String maskVin(String vin) {
        if (vin.length() <= 7) {
            return "***";
        }
        return vin.substring(0, 3) + "***" + vin.substring(vin.length() - 4);
    }
}
