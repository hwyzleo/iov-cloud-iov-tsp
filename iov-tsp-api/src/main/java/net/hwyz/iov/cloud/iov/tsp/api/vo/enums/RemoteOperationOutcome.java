package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

/**
 * 远程操作结果 outcome（IOV-TSP-DSN-CR-023 §3.6 / §6.4）。
 * <p>
 * 对外 {@code result.outcome} 仅在终态 {@code SUCCEEDED}/{@code PARTIAL}/{@code FAILED} 出现；
 * {@link #UNKNOWN} 只存在于车端上行 {@code RemoteOperationResult}（显式未知），
 * 云端受理后一律落 {@code state=TIMED_OUT + reasonCode=RESULT_UNKNOWN}，且
 * {@code result.outcome=null}（不得提升为成功、不得记为 FAILED）。
 *
 * @author hwyz_leo
 */
public enum RemoteOperationOutcome {

    /**
     * 全部成功
     */
    SUCCEEDED,

    /**
     * 部分成功（逐目标/逐字段表达）
     */
    PARTIAL,

    /**
     * 失败
     */
    FAILED,

    /**
     * 车端显式未知（仅上行 wire，不作为对外终态 outcome 输出）
     */
    UNKNOWN;

    /**
     * 是否为可对外输出的终态 outcome
     *
     * @return true 表示可对外
     */
    public boolean externalTerminal() {
        return this == SUCCEEDED || this == PARTIAL || this == FAILED;
    }
}
