package net.hwyz.iov.cloud.iov.tsp.service.domain.port;

import java.time.Instant;

/**
 * 结果触达端口（IOV-TSP-DSN-CR-023 §6.6 J4，本期接入）。
 * <p>
 * 只负责「终态结果的投递动作」，<b>不</b>承载投递状态：通道失败、重试与最终送达由 EDD-UMR 侧
 * {@code tb_push_record} 负责（UMR 2xx 仅表示「已受理」，不表示送达）。实现必须：
 * <ul>
 *   <li>不抛业务异常（超时/4xx/异常一律转为 {@code accepted=false} + 归因），由应用层只记账不改写事实；</li>
 *   <li>不自行重试（重试归 UMR，幂等键 {@code (operationId, eventType, accountId)}）；</li>
 *   <li>日志不落 VIN 明文、账号与任何凭据。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
public interface RemoteOperationResultPushPort {

    /**
     * 投递终态结果
     *
     * @param command 推送命令（字段与 EDD-UMR §13.1 契约一一对应）
     * @return 投递受理结果
     */
    PushReceipt push(PushCommand command);

    /**
     * 推送命令
     *
     * @param operationId 操作 ID（UMR 幂等键组成部分）
     * @param accountId   目标账号
     * @param vin         VIN（UMR 仅据此派生掩码，不落明文；可空）
     * @param state       终态四值之一
     * @param occurredAt  结果事实时刻（ISO-8601 UTC 带 Z 由适配器格式化）
     */
    record PushCommand(String operationId, String accountId, String vin, String state, Instant occurredAt) {
    }

    /**
     * 投递受理结果
     *
     * @param accepted   是否已被 UMR 受理（true 仅表示受理，不表示送达）
     * @param failReason 未受理归因（受控短码，不含异常明文与敏感字段）
     */
    record PushReceipt(boolean accepted, String failReason) {

        /**
         * 已受理
         *
         * @return 受理结果
         */
        public static PushReceipt ofAccepted() {
            return new PushReceipt(true, null);
        }

        /**
         * 未受理
         *
         * @param failReason 受控归因码
         * @return 受理结果
         */
        public static PushReceipt ofFailed(String failReason) {
            return new PushReceipt(false, failReason);
        }
    }
}
