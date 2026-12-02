package net.hwyz.iov.cloud.iov.tsp.service.common.exception;

import lombok.Getter;
import net.hwyz.iov.cloud.framework.common.exception.BusinessException;

/**
 * 同 VIN 互斥冲突（IOV-TSP-DSN-CR-023 §3.2 第 9 步 / §3.7 {@code 401205}）。
 * <p>
 * 响应必须在 {@code data.inFlightOperationId} 中给出既有操作 ID（该操作可直接查询复用），
 * 因此与普通 {@link BusinessException} 分开，由端点补充 {@code data}。
 *
 * @author hwyz_leo
 */
@Getter
public class RemoteOperationConflictException extends BusinessException {

    /**
     * 既有进行中操作 ID
     */
    private final String inFlightOperationId;

    /**
     * 构造冲突异常
     *
     * @param errorCode           错误码（401205）
     * @param inFlightOperationId 既有进行中操作 ID
     */
    public RemoteOperationConflictException(net.hwyz.iov.cloud.framework.common.exception.ErrorCode errorCode,
                                            String inFlightOperationId) {
        super(errorCode);
        this.inFlightOperationId = inFlightOperationId;
    }
}
