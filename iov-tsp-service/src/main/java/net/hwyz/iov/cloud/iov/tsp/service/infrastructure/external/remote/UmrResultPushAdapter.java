package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.external.remote;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.api.external.UmrNotificationClient;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationResultPushPort;
import org.springframework.stereotype.Component;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * EDD-UMR 结果触达适配（IOV-TSP-DSN-CR-023 §6.6 J4，本期接入）。
 * <p>
 * 契约要点（EDD-UMR-SPEC设计 §13.1）：body 仅 5 字段、无模板码入参、{@code occurredAt} 仅 ISO-8601 UTC 带
 * {@code Z}（毫秒 0..3 位，偏移/epoch/纳秒一律拒收，UMR 不以当前时间兜底）；<b>2xx 仅表示已受理</b>。
 * 因此本适配器只把「是否受理」回给应用层，任何异常/未受理都转成 {@code accepted=false} + 受控归因码，
 * 不重试、不抛业务异常、日志不落 VIN 明文与账号。
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UmrResultPushAdapter implements RemoteOperationResultPushPort {

    private static final String SUCCESS_CODE = "000000";

    private static final DateTimeFormatter WIRE_INSTANT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    private final UmrNotificationClient umrNotificationClient;

    @Override
    public PushReceipt push(PushCommand command) {
        if (command == null || command.operationId() == null || command.state() == null) {
            return PushReceipt.ofFailed("INVALID_PUSH_COMMAND");
        }
        try {
            UmrNotificationClient.PushResponse response = umrNotificationClient.push(
                    new UmrNotificationClient.PushRequest(command.operationId(), command.accountId(), command.vin(),
                            command.state(), WIRE_INSTANT.format(command.occurredAt())));
            if (response != null && response.code() != null && !SUCCESS_CODE.equals(response.code())) {
                log.warn("结果推送未受理: operationId={}, code={}", command.operationId(), response.code());
                return PushReceipt.ofFailed(response.code());
            }
            return PushReceipt.ofAccepted();
        } catch (RuntimeException e) {
            // 超时/连接失败/4xx/降级：只归因，不重试（重试与投递状态归 UMR）
            log.warn("结果推送调用失败: operationId={}, error={}", command.operationId(),
                    e.getClass().getSimpleName());
            return PushReceipt.ofFailed("UMR_UNAVAILABLE");
        }
    }
}
