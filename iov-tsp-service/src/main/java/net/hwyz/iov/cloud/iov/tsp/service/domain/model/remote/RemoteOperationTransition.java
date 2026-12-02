package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

/**
 * 状态迁移结果（无 I/O 的纯领域返回值）。
 *
 * @param applied      是否已推进状态/快照（false 时必须落 {@code applied=0} 事件）
 * @param ignoreReason 未应用原因
 * @param eventType    对应事件类型
 * @param stateChanged 是否发生状态迁移
 * @author hwyz_leo
 */
public record RemoteOperationTransition(boolean applied, RemoteOperationIgnoreReason ignoreReason,
                                        RemoteOperationEventType eventType, boolean stateChanged) {

    /**
     * 已应用
     *
     * @param eventType    事件类型
     * @param stateChanged 是否迁移状态
     * @return 迁移结果
     */
    public static RemoteOperationTransition applied(RemoteOperationEventType eventType, boolean stateChanged) {
        return new RemoteOperationTransition(true, null, eventType, stateChanged);
    }

    /**
     * 未应用（必须落 applied=0 事件）
     *
     * @param eventType    事件类型
     * @param ignoreReason 未应用原因
     * @return 迁移结果
     */
    public static RemoteOperationTransition ignored(RemoteOperationEventType eventType,
                                                    RemoteOperationIgnoreReason ignoreReason) {
        return new RemoteOperationTransition(false, ignoreReason, eventType, false);
    }
}
