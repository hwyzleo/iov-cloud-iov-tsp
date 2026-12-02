package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.UtcTime;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEvent;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEventSource;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEventType;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationIgnoreReason;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationEventRepository;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper.RemoteOperationEventMapper;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.RemoteOperationEventPo;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 事实账本仓储实现（append-only；重复事实按唯一键丢弃）。
 *
 * @author hwyz_leo
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class RemoteOperationEventRepositoryImpl implements RemoteOperationEventRepository {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final RemoteOperationEventMapper mapper;

    @Override
    public boolean append(RemoteOperationEvent event) {
        RemoteOperationEventPo po = new RemoteOperationEventPo();
        po.setOperationId(event.getOperationId());
        po.setEventSeq(event.getEventSeq() > 0 ? event.getEventSeq() : mapper.nextEventSeq(event.getOperationId()));
        po.setEventType(event.getEventType() == null ? null : event.getEventType().name());
        po.setSource(event.getSource() == null ? null : event.getSource().name());
        po.setSourceRef(event.getSourceRef());
        po.setOccurredAt(UtcTime.toLocalDateTime(event.getOccurredAt()));
        po.setReceivedAt(UtcTime.toLocalDateTime(event.getReceivedAt()));
        po.setApplied(event.isApplied());
        po.setIgnoreReason(event.getIgnoreReason() == null ? null : event.getIgnoreReason().name());
        po.setPayloadDigest(event.getPayloadDigest());
        po.setPayloadExcerpt(toJson(event.getPayloadExcerpt()));
        try {
            mapper.insert(po);
            event.setId(po.getId());
            event.setEventSeq(po.getEventSeq());
            return true;
        } catch (DuplicateKeyException e) {
            // 重复回执：唯一键幂等丢弃（applied=0 的事实已存在，不重复记账）
            log.debug("重复事件丢弃: operationId={}, source={}, sourceRef={}", event.getOperationId(),
                    event.getSource(), event.getSourceRef());
            return false;
        }
    }

    @Override
    public boolean exists(String operationId, RemoteOperationEventSource source, String sourceRef) {
        if (operationId == null || source == null || sourceRef == null) {
            return false;
        }
        return mapper.countBySourceRef(operationId, source.name(), sourceRef) > 0;
    }

    @Override
    public List<RemoteOperationEvent> findByOperationId(String operationId) {        return mapper.selectByOperationId(operationId).stream().map(this::toEntity).toList();
    }

    private RemoteOperationEvent toEntity(RemoteOperationEventPo po) {
        return RemoteOperationEvent.builder()
                .id(po.getId())
                .operationId(po.getOperationId())
                .eventSeq(po.getEventSeq() == null ? 0 : po.getEventSeq())
                .eventType(enumValue(RemoteOperationEventType.class, po.getEventType()))
                .source(enumValue(RemoteOperationEventSource.class, po.getSource()))
                .sourceRef(po.getSourceRef())
                .occurredAt(UtcTime.toInstant(po.getOccurredAt()))
                .receivedAt(UtcTime.toInstant(po.getReceivedAt()))
                .applied(Boolean.TRUE.equals(po.getApplied()))
                .ignoreReason(enumValue(RemoteOperationIgnoreReason.class, po.getIgnoreReason()))
                .payloadDigest(po.getPayloadDigest())
                .description(po.getDescription())
                .build();
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("事件摘录序列化失败: {}", e.getMessage());
            return null;
        }
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
