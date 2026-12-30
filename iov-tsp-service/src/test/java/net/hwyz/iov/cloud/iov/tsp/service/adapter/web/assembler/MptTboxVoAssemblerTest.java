package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.assembler;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.TboxAnomalyType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.TboxTimelineMilestone;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.MptTboxDetailVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.MptTboxExportVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.MptTboxSummaryVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.MptTboxTimelineVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.TboxAnomalyTagVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.mpt.TboxTimelineItemVo;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.MptTboxDetailResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.MptTboxSummaryResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.MptTboxTimelineResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.TboxAnomalyTagResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.TboxTimelineItemResult;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * MPT TBOX 结果→VO 时间语义测试。
 * <p>
 * 存储/传输为 UTC 墙钟（DB 语义）：
 * <ul>
 *   <li>JSON 展示 VO 透传 UTC 墙钟，由框架 ISO 序列化为正确的绝对时刻（{@code ...Z}），
 *       前端 {@code parseTspTime()} 按门户时区只换算一次；</li>
 *   <li>Excel 导出面向运营人员，仍需转换为展示时区墙钟（默认 Asia/Shanghai），不带 Z 偏移语义。</li>
 * </ul>
 *
 * @author hwyz_leo
 * @since 2026-10-31
 */
class MptTboxVoAssemblerTest {

    private static final LocalDateTime UTC_WALL = LocalDateTime.of(2026, 10, 10, 8, 0, 0);
    private static final LocalDateTime REPORTED_DB_UTC_WALL = LocalDateTime.of(2026, 12, 30, 12, 12, 48);
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private final MptTboxVoAssembler assembler = MptTboxVoAssembler.INSTANCE;

    @Test
    void toExportVo_ShouldConvertUtcWallToDisplayZone() {
        MptTboxSummaryResult result = MptTboxSummaryResult.builder()
                .sn("SN-1")
                .firstLoginTime(UTC_WALL)
                .lastLoginTime(UTC_WALL.plusDays(8))
                .activateTime(UTC_WALL.plusDays(30))
                .createdAt(UTC_WALL)
                .updatedAt(UTC_WALL.plusDays(1))
                .build();

        MptTboxExportVo vo = assembler.toExportVo(result, SHANGHAI);

        // 2026-10-10 08:00:00 UTC 墙钟 → 2026-10-10 16:00:00 上海墙钟（+8h，同一绝对时刻）
        assertEquals(LocalDateTime.of(2026, 10, 10, 16, 0, 0), vo.getFirstLoginTime());
        assertEquals(LocalDateTime.of(2026, 10, 10, 16, 0, 0), vo.getCreatedAt());
        assertEquals(LocalDateTime.of(2026, 10, 18, 16, 0, 0), vo.getLastLoginTime());
        assertEquals(LocalDateTime.of(2026, 11, 9, 16, 0, 0), vo.getActivateTime());
        // 绝对时刻保持一致（转换不改变时间点）
        assertEquals(UTC_WALL.toInstant(ZoneOffset.UTC), vo.getFirstLoginTime().toInstant(SHANGHAI.getRules().getOffset(UTC_WALL)));
    }

    @Test
    void toExportVo_NullTime_ShouldPassThrough() {
        MptTboxSummaryResult result = MptTboxSummaryResult.builder().sn("SN-1").build();
        MptTboxExportVo vo = assembler.toExportVo(result, SHANGHAI);
        assertNull(vo.getFirstLoginTime());
        assertNull(vo.getCreatedAt());
    }

    @Test
    void toExportVoList_ShouldConvertEachItem() {
        List<MptTboxExportVo> vos = assembler.toExportVoList(List.of(
                MptTboxSummaryResult.builder().sn("A").firstLoginTime(UTC_WALL).build(),
                MptTboxSummaryResult.builder().sn("B").firstLoginTime(UTC_WALL.plusHours(2)).build()),
                SHANGHAI);
        assertEquals(2, vos.size());
        assertEquals(LocalDateTime.of(2026, 10, 10, 16, 0, 0), vos.get(0).getFirstLoginTime());
        assertEquals(LocalDateTime.of(2026, 10, 10, 18, 0, 0), vos.get(1).getFirstLoginTime());
    }

    @Test
    void toExportVo_ReportedScenario_ShouldRemainDisplayZoneWallClock() {
        MptTboxSummaryResult result = MptTboxSummaryResult.builder()
                .sn("SN-1")
                .lastLoginTime(REPORTED_DB_UTC_WALL)
                .build();

        MptTboxExportVo vo = assembler.toExportVo(result, SHANGHAI);

        // DB UTC 墙钟 2026-12-30 12:12:48 → Excel 展示墙钟 2026-12-30 20:12:48（不带 Z 语义偏移）
        assertEquals(LocalDateTime.of(2026, 12, 30, 20, 12, 48), vo.getLastLoginTime());
    }

    // ---------- JSON 展示投影：透传 UTC 墙钟事实（由框架 ISO 序列化为 ...Z） ----------

    @Test
    void toVo_JsonShouldPassThroughUtcWallClockRegardlessOfZone() {
        MptTboxSummaryResult result = MptTboxSummaryResult.builder()
                .sn("SN-1")
                .firstLoginTime(UTC_WALL)
                .lastLoginTime(UTC_WALL.plusDays(8))
                .activateTime(UTC_WALL.plusDays(30))
                .createdAt(UTC_WALL)
                .updatedAt(UTC_WALL.plusDays(1))
                .build();

        MptTboxSummaryVo vo = assembler.toVo(result, SHANGHAI);

        // JSON VO 不提前转换为展示时区墙钟：透传 DB UTC 墙钟，避免与前端门户时区形成双重偏移
        assertEquals(UTC_WALL, vo.getFirstLoginTime());
        assertEquals(UTC_WALL, vo.getCreatedAt());
        assertEquals(UTC_WALL.plusDays(8), vo.getLastLoginTime());
        assertEquals(UTC_WALL.plusDays(30), vo.getActivateTime());
        assertEquals(UTC_WALL.plusDays(1), vo.getUpdatedAt());
        // Result 保持 UTC 事实不被修改
        assertEquals(UTC_WALL, result.getFirstLoginTime());
        assertEquals(UTC_WALL.plusDays(8), result.getLastLoginTime());
    }

    @Test
    void toVo_ReportedScenario_ShouldPassThroughUtcWallClockWithoutAdvanceShift() {
        MptTboxSummaryResult result = MptTboxSummaryResult.builder()
                .sn("SN-1")
                .lastLoginTime(REPORTED_DB_UTC_WALL)
                .build();

        MptTboxSummaryVo vo = assembler.toVo(result, SHANGHAI);

        // 禁止提前 +8：JSON VO 保持 2026-12-30 12:12:48，由框架输出 2026-12-30T12:12:48.000Z
        assertEquals(REPORTED_DB_UTC_WALL, vo.getLastLoginTime());
        assertEquals(REPORTED_DB_UTC_WALL, result.getLastLoginTime());
    }

    @Test
    void toVo_UtcZone_ShouldKeepWallClock() {
        MptTboxSummaryResult result = MptTboxSummaryResult.builder()
                .sn("SN-1")
                .lastLoginTime(UTC_WALL)
                .build();
        MptTboxSummaryVo vo = assembler.toVo(result, ZoneId.of("UTC"));
        assertEquals(UTC_WALL, vo.getLastLoginTime());
    }

    @Test
    void toVo_NullTime_ShouldPassThrough() {
        MptTboxSummaryResult result = MptTboxSummaryResult.builder().sn("SN-1").build();
        MptTboxSummaryVo vo = assembler.toVo(result, SHANGHAI);
        assertNull(vo.getFirstLoginTime());
    }

    @Test
    void toVo_DetailAndTimeline_JsonShouldPassThroughUtcWallClock() {
        MptTboxDetailResult detail = MptTboxDetailResult.builder()
                .summary(MptTboxSummaryResult.builder().sn("SN-1").lastLoginTime(UTC_WALL).build())
                .bindingUpdatedAt(UTC_WALL)
                .activationMilestones(List.of(TboxTimelineItemResult.builder()
                        .milestone(TboxTimelineMilestone.FIRST_LOGIN)
                        .occurredAt(UTC_WALL)
                        .build()))
                .build();
        MptTboxDetailVo vo = assembler.toVo(detail, SHANGHAI);
        assertEquals(UTC_WALL, vo.getBindingUpdatedAt());
        assertEquals(UTC_WALL, vo.getSummary().getLastLoginTime());
        assertEquals(UTC_WALL, vo.getActivationMilestones().get(0).getOccurredAt());

        MptTboxTimelineResult timeline = MptTboxTimelineResult.builder()
                .partial(true)
                .milestones(List.of(TboxTimelineItemResult.builder()
                        .milestone(TboxTimelineMilestone.FIRST_LOGIN)
                        .occurredAt(UTC_WALL)
                        .build()))
                .build();
        MptTboxTimelineVo tv = assembler.toVo(timeline, SHANGHAI);
        assertEquals(UTC_WALL, tv.getMilestones().get(0).getOccurredAt());
    }

    @Test
    void toVo_AnomalyTag_JsonShouldPassThroughUtcWallClock() {
        TboxAnomalyTagResult tag = TboxAnomalyTagResult.builder()
                .type(TboxAnomalyType.LONG_OFFLINE)
                .evaluatedAt(UTC_WALL)
                .since(UTC_WALL.minusDays(1))
                .durationSeconds(86400L)
                .build();
        TboxAnomalyTagVo vo = assembler.toVo(tag, SHANGHAI);
        assertEquals(UTC_WALL, vo.getEvaluatedAt());
        assertEquals(UTC_WALL.minusDays(1), vo.getSince());
        assertEquals(TboxAnomalyType.LONG_OFFLINE, vo.getType());
    }
}
