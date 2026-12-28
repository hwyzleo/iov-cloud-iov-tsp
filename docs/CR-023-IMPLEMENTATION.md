# IOV-TSP-DSN-CR-023 实施说明（实现清单 / 迁移 / 对拍 / 测试 / 风险）

| 项目 | 内容 |
|---|---|
| CR | IOV-TSP-REQ-CR-023 / IOV-TSP-DSN-CR-023（v0.9，已合入设计 §7.12.1～§7.12.12、需求 §3.20） |
| 模块 | `cloud/iov/iov-cloud-iov-tsp`（仅本模块改动；未触碰 `vehicle/`、`mp/`） |
| 实现范围 | **P0**：四端点、九态状态机、幂等（canonical JSON）、同 VIN 互斥、快照九条写入规则、V21/V22 五表、限流、车端码表映射 |
| 分期隔离 | P0 业务语义仅 `STATE_REFRESH`、`FIND_VEHICLE`；`LOCK/UNLOCK/WINDOW_*`（P1）与 `CLIMATE_*`（P2）**只保留枚举与校验层**，受理即 `401203` 且附带 `TBD-P12`，不实现任何控制语义 |
| 交付状态 | 已实现 + 单元/契约测试通过（新增 74 项，全量 394 项 0 失败）；canonical JSON 三端对拍 6/6 PASS；**未**做真实 VAGW/TBOX/EMQX 联调、**未**连真库执行迁移；**未**提交/发布 |
| 命名口径（v0.9） | 本模块术语统一为 `remote-operation`：基础路径 `/api/mobile/remote-operation/v1`（全小写 + 连字符，**不采用驼峰**）、配置前缀 `tsp.remote-operation.*`（环境变量 `TSP_REMOTE_OPERATION_ENABLED`）、类名 `MobileRemoteOperationController` / `RemoteOperationErrorCode` / `RemoteOperationClock` / `RemoteOperationConfiguration` / `TspRemoteOperationProperties`、SGW `route_code=mobile-remote-operation-v1`、限流键前缀 `tsp:remote-operation:rl:`。遗留远控 `RemoteControl` / `RemoteControlType` / `RemoteControlRepository` / `tb_cmd_record` / `tsp:remoteControl:{vin}` **保持原名**；401206 标识 `REMOTE_CONTROL_DEPENDENCY_UNAVAILABLE` 已登记错误码文档，同样不改名 |

## 1. 实现清单

### 1.1 `iov-tsp-api`（对外契约，与 §3 字段级 SSOT 一致）

| 类型 | 文件 |
|---|---|
| 枚举 | `RemoteOperationType`（8 值字面量 + 分期）、`RemoteOperationPhase`、`RemoteOperationState`（九态 + 进行中/终态集合）、`RemoteOperationOutcome`、`RemoteOperationTargetState`、`RemoteOperationTargetAction`、`RemoteOperationReasonCode`（19 个受控码 + retryable）、`RemoteDispatchTechnicalStatus`、`RemoteWakeState`、`VehicleFieldQuality`（基础四值 + 展示派生 `STALE`）、`VehicleFieldSource`（含秩）、`VehicleFieldValueType`、`VehicleSnapshotOverallQuality`、`RemoteOperationCallerScope`、`RemoteVehicleFieldCode`（字段目录 + 单位/分期） |
| 请求 | `CreateRemoteOperationRequest`、`RemoteOperationTargetRequest`（平铺结构 + 嵌套 `parameters` 检出位）、`RefreshVehicleStateRequest`（含双来源 `vin` 检出位） |
| 响应 | `RemoteOperationAcceptedVo`（202 受理/回放）、`RemoteOperationVo`（查询，可空字段显式 null）、`RemoteOperationTimelineVo`/`DispatchVo`/`WakeVo`/`ResultVo`/`TargetResultVo`/`LateResultVo`/`LinksVo`、`VehicleStateSnapshotVo`、`VehicleStateFieldVo`、`RemoteCapabilityVo` |

### 1.2 `iov-tsp-service`（分层与 §D023-01 对齐）

| 层 | 组件 | 说明 |
|---|---|---|
| Adapter-Web | `MobileRemoteOperationController` | 四端点；`TrustedCallerResolver.requireAppAccount()`；创建/回放 `202`，查询 `200`；限流补 `Retry-After`；互斥补 `data.inFlightOperationId` |
| Adapter-CLI | `CanonicalDigestCli` + `scripts/canonical-json-impl.sh` | `verify.py --impl` 对拍入口（读取 stdin 语义 JSON，输出 canonical） |
| Application | `RemoteVehicleOperationAppService` | 受理链（身份→VIN→类型→关系→能力→参数→幂等键→幂等/摘要→**限流**→互斥→依赖→落库+编排）、查询（惰性结算）、快照读、刷新、超时结算、上行/投递事实应用、快照写入编排、**终态结果触达**（`pushIfNeeded`，账本 `RESULT_PUSH` 判重） |
| Domain | `RemoteOperationStateMachine` | 允许迁移表 + 终态保护 + 迟到结果 + `Result{UNKNOWN}` + 超时矩阵 |
| Domain | `RemoteCapabilityCatalogPolicy` / `RemoteCapabilityCatalog` | 配置驱动目录、fail-fast、P1/P2 门禁（`TBD-P12`） |
| Domain | `VehicleStateSnapshotPolicy` | 九条写入规则、云端 TTL、`overallQuality`、`snapshotVersion`、STALE 读时派生 |
| Domain | `VehicleReasonCodeMapper` | §3.7.1 **精确码表**（禁码段区间），含 `2002/9002/9003`，表外兜底 `VEHICLE_INTERNAL` |
| Domain | `FieldValueCodec` / `VehicleFieldDictionary` | 内码单点转换（`1/2→LOCKED/UNLOCKED`、`220→22`）；目录边界 |
| Domain | `RemoteOperationRequestValidator` | 参数/目标/字段取值域（401203/401204），缺省值**不补** |
| Domain ports | `VehicleSessionFactPort` / `VehicleWakePort` / `RemoteOperationDispatchPort` / `RemoteOperationResultPushPort` | 交界点端口化，桩/真实适配可替换；推送失败只回 `accepted=false` 不外抛 |
| Adapter-MQ | `RemoteOperationDispatchProducer`（`tsp.rvo.downlink`，Key=VIN，完整 Envelope）、`KafkaVehicleWakeAdapter`（`tsp.rvo.wake`，snake_case + epoch millis） | v0.11 接线；发送成功只表示「已交给 Kafka」，接管/受理结论仍以 `vagw.rvo.*` 事实为准 |
| Adapter-MQ | `RemoteUplinkConsumer`（`vagw.rvo.uplink`）、`RemoteDeliveryFactConsumer`（`vagw.rvo.delivery`）、`RemoteWakeFactConsumer`（`vagw.rvo.wake`）+ `RemoteEnvelopeCodec` | 按 `payload_type` 分派、不按 `message_kind` 拒收；EX-01/EX-02 容忍；单条失败只告警不阻塞 |
| Adapter-REST | `VagwVehicleSessionClient`（`iov-tsp-api`）+ `VagwVehicleSessionFactAdapter` | v0.12：`GET /v1/vehicles/{vin}/status`（服务发现 `edd-vagw`，`vagw-base-url` 可覆盖，500/2000ms）；`online→ONLINE/OFFLINE`，缺失/异常→`UNKNOWN`；时间字段 snake_case/camelCase 宽容 |
| Infra | `StubVehicleSessionFactAdapter`（UNKNOWN）、`StubVehicleWakeAdapter`（CHANNEL_NOT_CONFIGURED）、`StubRemoteOperationDispatchAdapter`（不伪造接管） | 桩由 `session-fact.adapter`/`dispatch.adapter`/`wake.adapter` 条件装配；默认 `session-fact.adapter=STUB`（恒 UNKNOWN），联调后切 `VAGW` |
| Infra | 5 表 PO / Mapper / RepositoryImpl | 主表条件更新（乐观锁）、事件账本唯一键幂等、快照条件覆盖 |
| Infra | `RemoteOperationConfiguration` + `TspRemoteOperationProperties` | 启动期 fail-fast 校验 + 各策略装配 |
| Infra | `RemoteOperationSettleJob` | 有界扫描结算（5s 周期，可配） |
| Infra | `RemoteOperationSessionPollJob` | 唤醒等待期（`WAITING_CONNECTION`）按 `session-fact.poll-interval`（默认 PT3S）轮询 VAGW `/status`，在线即 `SESSION_RESTORED` → 回 `CREATED` → 立即投递 |
| Infra | `UmrResultPushAdapter` + `UmrNotificationClient`（`iov-tsp-api`） | 终态结果触达 EDD-UMR `POST /api/service/notification/v1/push`（body 5 字段、无模板码、`occurredAt` ISO-8601 Z 三毫秒）；2xx 仅表示受理、**不重试** |
| Web support | `RemoteRateLimiter` + `RedisFixedWindowCounterStore` | 60s 固定窗口、`(accountId,vin,category)`、fail-open |

### 1.3 幂等与摘要（F1 单点实现）

- 唯一实现：`RemoteOperationCanonicalJson`（UTF-8、键 code point 升序、无空白、整数无前导零/小数点、小数去尾零、空集合必现、缺省字段不输出、targets 按 targetKey 升序、requestedFields 升序去重、固定 5 键不含 `capabilityVersion`）。
- `request_digest = SHA-256(canonicalJson)`；作用域 `(MOBILE, accountId, vin, operationType, key)`（DB 唯一键）+ 摘要比较；同键异内容 → `401110`；保留期 `operation.ttl + PT24H` 到期视为新请求（释放唯一键）。
- **禁止** pipe/字符串拼接派生摘要：实现内无第二路径，CLI 与生产共用同一 canonicalizer。

## 2. 迁移版本号与表

| 迁移 | 内容 | 备注 |
|---|---|---|
| `V21__remote_operation.sql` | `tb_remote_operation`（含生成列 `active_vin_key` + `uk_ro_active_vin`、`uk_ro_idempotency`、`vehicle_reason_code`）、`tb_remote_operation_event`（`uk_roe_source_ref` append-only）、`tb_remote_operation_target` | 照 §5.2–§5.4 原文；仅 CREATE TABLE + 索引，无 ALTER/回填 |
| `V22__vehicle_state_snapshot.sql` | `tb_vehicle_state_snapshot`（`uk_vss_vin_field`、`cloud_ttl_seconds`、`snapshot_version`）、`tb_vehicle_state_snapshot_log`（append-only） | 照 §5.5–§5.6 原文 |

- 迁移编号按仓库实际最新版本（既有最新 `V20__user_vehicle_unbind.sql`）接续，与设计 §5.1 一致。
- 真库验证脚本：`RemoteOperationSchemaMySqlIt`（`...It` 结尾，surefire 默认不跑；本机 13306 隔离 schema `db_tsp_cr023` 执行 V21/V22 并断言生成列互斥/唯一键/终态释放）。

## 3. 三端向量对拍（canonical JSON）

```bash
python3 cloud/parent/iov-cloud-parent-proto/verify/rvo-canonical-json/verify.py \
  --impl "cloud/iov/iov-cloud-iov-tsp/iov-tsp-service/scripts/canonical-json-impl.sh"
```

> 说明（2026-12-28）：向量与 verify.py 已由 **PAR-PROTO-DSN-CR-015** 从 `open-iov/contracts/rvo/v1/` 迁至 PAR-PROTO `verify/rvo-canonical-json/`（配套需求 PAR-PROTO-REQ-CR-015，消费端 IOV-TSP-DSN-CR-029 仅对齐路径）；上面 2026-11-30 的实测输出为迁移前历史记录，向量内容与 sha256 未变化。

实测输出（2026-11-30，本地）：

```text
OK   V1
OK   V2
OK   V3
OK   V4
OK   V5
OK   V6
------------------------------------------------------------
IMPL-CHECK PASS
```

单元测试侧同时读取 `cloud/parent/iov-cloud-parent-proto/verify/rvo-canonical-json/golden-vectors.json`（**不在代码中抄写向量**；PAR-PROTO-DSN-CR-015 后的唯一权威来源，支持 `-Drvo.golden.vectors=` / `RVO_GOLDEN_VECTORS` 覆盖，无旧路径回退）逐字节校验 canonical/bytes/sha256。

## 4. 测试结果

```
mvn -o test  →  Tests run: 386, Failures: 0, Errors: 0, Skipped: 0   （新增 74 项；既有 312 项回归通过）
```

| TC | 覆盖点 | 断言位置 |
|---|---|---|
| TC023-01 快照读取 | 质量/时间/来源齐全、无值 null、`isRealtime=false`、`overallQuality` 派生、`expiresAt=collectedAt+云端TTL`、不建操作/不下发/不唤醒 | `RemoteVehicleOperationAppServiceTest#statusReadsSnapshotOnly`、`VehicleStateSnapshotPolicyTest` |
| TC023-02 快照边界与 TTL | 无快照 → UNKNOWN + `NOT_YET_REPORTED`；UNSUPPORTED 与 UNKNOWN 可区分；60s TTL 派生；同值同 `collectedAt` 不刷新 `expiresAt`（DUPLICATE）；`field-ttl < min-field-ttl` 启动失败 | `VehicleStateSnapshotPolicyTest`、`RemoteOperationConfiguration#validate` |
| TC023-03 刷新成功 | 受理 202 + STATE_REFRESH；有效字段写快照并更新 `snapshotVersion` | `RemoteVehicleOperationAppServiceTest#refreshEqualsStateRefresh`、`#applyField`、`VehicleStateSnapshotPolicyTest#snapshotVersion` |
| TC023-04 刷新部分失败 | 非 VALID 不覆盖既有 VALID（INVALID_NOT_OVERWRITE）；旧值保留原 `collectedAt` | `VehicleStateSnapshotPolicyTest#rule4InvalidDoesNotOverwriteValid` |
| TC023-05 权限/能力/参数 | 无关系 401202；能力不支持 401203；别名/未知键/越界/body 带 vin 401204；均无操作行 | `RemoteVehicleOperationAppServiceTest#vinAndRelationGuards/#p1Rejected/#refreshRejectsBodyVin`、`RemoteOperationRequestValidatorTest` |
| TC023-06 寻车全链路 | 受理/投递/Ack/Result 可见；Ack{ACCEPTED} 后 `ACKNOWLEDGED` 且 `outcome=null` | `RemoteOperationStateMachineTest#ackSemantics`、`RemoteVehicleOperationAppServiceTest#acceptCreatesOperation` |
| TC023-07 车锁状态确认 | `SUCCEEDED` 但无有效 `LOCK_STATE` → `vehicleStateConfirmed=false` | `RemoteOperation`/VO 装配（`vehicleStateConfirmed` 默认 false，仅有效 LOCK_STATE 事实置位；见 §6 R-4） |
| TC023-08 车窗逐目标 | 2 成功 1 失败 → `PARTIAL` + `targets[]`；`WINDOW:ALL` 互斥 | 状态机 `PARTIAL` 用例；`RemoteOperationRequestValidator` 结构性约束（P1 受理仍 401203，见 §5） |
| TC023-09 离线（桩） | `wake.enabled=false` → `FAILED` + `WAKE_NOT_SUPPORTED` + `not_dispatched=1`，无下行 | `#offlineWithWakeDisabled`、`RemoteOperationStateMachineTest#wakeRejected` |
| TC023-10 唤醒等待（桩契约开） | stub rejected → 不进入 WAITING_CONNECTION；超时 → `TIMED_OUT`+`SESSION_NOT_RESTORED`；恢复后过期 → 不下发 | `#offlineWithWakeEnabledStubRejected`、`RemoteOperationStateMachineTest#wakeWaitTimeout/#sessionRestored` |
| TC023-11 幂等/互斥 | 回放 202/不新增行/不二次发送/`idempotentReplay=true`；同键异摘要 401110；并发仅一条成功另一条 401205 | `#idempotentReplay/#sameKeyDifferentContent/#vinMutexConflict`、`RemoteOperationSchemaMySqlIt`（生成列唯一键） |
| TC023-12 迟到/乱序/显式未知 | TIMED_OUT 后迟到 Result → `lateResult`、state 不变；旧 `collectedAt` 不覆盖；UNKNOWN → TIMED_OUT+`RESULT_UNKNOWN` | `RemoteOperationStateMachineTest#lateResultDoesNotRewriteState/#explicitUnknownResult`、`#uplinkUnknownAndLateResult`、`VehicleStateSnapshotPolicyTest#rules5To9` |
| TC023-13 上行映射与可选能力 | 按 payload_type 分派；Ack{DUPLICATE}/Progress{VALIDATING/DISPATCHING} applied=0；EXECUTING→EXECUTING；精确码表 + 原值留存；VehicleStateReport 不关联操作、`source=VEHICLE_REPORT`；EX-01 缺失容忍 | `RemoteOperationStateMachineTest#ackSemantics/#progressSemantics`、`#uplinkDuplicateIgnored`、`VehicleReasonCodeAndCodecTest`、`RemoteOperationStateMachineTest#wakeGateStageIsObservedOnly` |
| TC023-14 审计/隐私/类型口径 | 迁移与丢弃原因可追溯；`LOCK_STATE` 只出字符串、内码仅进摘录；`220→22`；越界 INVALID | `VehicleReasonCodeAndCodecTest#fieldCodec`、事件摘录白名单 `sanitizeExcerpt` |
| TC023-15～20 / 25～28 | Topic/配置守卫、message_kind、targets 平铺、value 转换、码表确定性、delivery EX-01/EX-02、canonical JSON | `RemoteOperationConfiguration#validate`、`RemoteOperationRequestValidatorTest`、`VehicleReasonCodeAndCodecTest`、`RemoteOperationCanonicalJsonTest`、`RemoteOperationStateMachineTest#wakeGateStageIsObservedOnly` |
| TC023-22 UMR 结果触达（本期） | 终态落库后只触发一次；非终态零调用；`push.enabled=false` 零调用零记账；UMR 异常不改写 `state`；账本 `RESULT_PUSH applied=false` 且不重试 | `RemoteVehicleOperationAppServiceTest#pushOnceOnTerminal/#pushSkippedForNonTerminal/#pushDisabled/#pushFailureDoesNotAffectFact/#pushIdempotentByLedger`、`RemoteOperationSessionPollJobTest`（4 项） |
| TC023-29 GV 逐字节 | V1–V6 逐字节 + sha256 | `RemoteOperationCanonicalJsonTest#goldenVectorsMatchByteForByte` + `verify.py --impl` 6/6 |

**未测（如实标注）**：真实 VAGW/TBOX/EMQX 联调（Topic 已登记、生产/消费已接线，但无真实 Broker/网关环境，未做端到端）；真实 MySQL 上的 V21/V22 执行（本机无 Docker/MySQL，脚本已就绪待环境）；真实 EDD-UMR 联调（适配器与 Feign 客户端已就位，联调需 UMR 环境）；VAGW `/status` 真实联调（适配器已实现，默认 `session-fact.adapter=STUB`），会话恢复轮询未在真实环境验证。

## 5. P1 / P2 如何隔开

1. **枚举层**：`RemoteOperationType` 8 值全在；`RemoteOperationPhase` 标注 P0/P1/P2；`RemoteVehicleFieldCode` 中 `CLIMATE_*` 为 P2（`availableThisPhase=false`）。
2. **门禁单点**：`RemoteCapabilityCatalogPolicy#assertOperationSupported` 先判 `implemented()`（P0），P1/P2 直接 `401203` 且 message 含 `TBD-P12`；再由配置目录 `default-operations` 二次收口（默认仅 `STATE_REFRESH`、`FIND_VEHICLE`）。
3. **校验层保留但不生效**：`RemoteOperationRequestValidator` 内含 WINDOW 平铺目标、`WINDOW:ALL` 互斥、`positionPercent` 位点、`action` 推导、CLIMATE 参数白名单等结构规则（枚举与校验层支持），但受理链在能力门禁处短路，控制语义**未实现**（无任何下发/执行逻辑）。
4. **数据层**：`tb_remote_operation_target` 已建表，P0 仅在 WINDOW 场景写入 PENDING（实际不可达），不会产生 P1/P2 事实。
5. **码表**：P1/P2 车端码（3001/3002 等）仍在同一精确码表内（映射不依赖分期），避免后续启用时改表。

## 6. 风险与遗留（Residual Risks）

| # | 风险/决策 | 影响 | 处置 |
|---|---|---|---|
| R-1 | rvo 五个 Topic 已登记并接线（v0.11）；**rvo 输入侧 Topic 责任已明确（2026-12-07 修复）**：`tsp.rvo.downlink` / `tsp.rvo.wake` 由 TSP 在 `TspCommandTopicDefinitionProvider` 中声明并自动预创建（3 分区 / RF 1），VAGW 侧不纳入其 Catalog；`GET /v1/vehicles/{vin}/status` 适配已实现但默认 `STUB`（v0.12，恒 UNKNOWN）；`wake.enabled` 默认 false（VAGW 通道本期仅 NONE/STUB） | 默认配置下会话恒 UNKNOWN → 按「不唤醒、直接投递」；唤醒关闭 → 离线 `FAILED/WAKE_NOT_SUPPORTED`；无真实 Broker/网关环境时未做端到端 | 翻 `session-fact.adapter=VAGW` 与 `wake.enabled=true` 即接入；wire 字段命名（`last_online_at` vs `lastOnlineAt`）联调时核验（已宽容解析） |
| R-2 | 生成列 `active_vin_key` + UNIQUE 依赖 MySQL 版本（DQ-02），本环境**未能在真库验证** | 若目标库不支持，需退化行锁 + 条件插入 | 已提供 `RemoteOperationSchemaMySqlIt`；退化方案与偏差登记待实施环境确认 |
| R-3 | `snapshot.read-enabled` / `enabled` 回滚开关关闭时返回 `401206`；快照读取**不校验** ACTIVE 关系（§3.4 未定义该错误） | 关闭态 App 会看到 401206；无关系账号理论上可读快照 | 需产品/安全确认是否加 `401202`（**未擅自扩展契约**） |
| R-4 | `vehicleStateConfirmed` 仅在「结果携带有效 LOCK_STATE」时为 true；「结果后快照被有效更新」的置位需跨操作回填 | 车锁类 `SUCCEEDED` 可能短时为 false | P0 只有 STATE_REFRESH/FIND_VEHICLE，影响面可控；P1 窗口前补充回填逻辑 |
| R-5 | `result.reason-codes` 未显式配置时使用内置冻结码表（含 2002/9002/9003）并告警；显式配置时严格 fail-fast | 与 §12.2「缺项 → 启动失败」在「完全未配置」场景略有差异 | `application.yml` 已显式给出完整码表；Nacos 覆盖缺失时仍可用内置冻结表，避免部署自锁 |
| R-6 | `payload_excerpt` 白名单已实现，但 180 天归档任务未实现（§5.3 保留期） | 摘录长期留存（仍为白名单六键、无敏感原值） | 建议随运维归档任务单列（P1 前置） |
| R-7 | 事件 `event_seq` 由 `MAX+1` 计算，并发下可能重号（唯一键仍是 `(operation_id, source, source_ref)`） | 仅影响排序观感，不影响幂等与事实 | 后续可改为独立序列/雪花；已登记 |
| R-8 | `overallQuality` 的 `required` 取能力目录 `required-fields`（默认= supported-fields） | 若运营把 `required-fields` 配成子集，FRESH 判定会放宽 | 启动校验要求 required ⊆ supported；变更走配置评审 |
| R-10 | 结果触达触发点依赖「终态条件更新」，但 `update(...)` 返回值在四条路径上未逐一消费；极端并发（结算与上行同时落终态）理论上可能各触发一次推送 | 可能产生一次重复推送 | 账本 `RESULT_PUSH` 先 `exists` 判重 + UMR 幂等键 `(operationId, eventType, accountId)` 双保险；后续可把 `update()` 行数纳入触发条件进一步收敛 |
| R-9 | 速率计数存储以 `StringRedisTemplate` 为准，Redis 不可用默认 fail-open | 极端情况下限流失效 | 设计明确 fail-open（限流是保护性措施），`fail-open-on-store-error=false` 可切换为拒绝 |

## 7. 配置与回滚

- 配置块：`tsp.remote-operation.*`（已写入 `application.yml`，含启动守卫项）；通道切换 `dispatch.adapter`（默认 KAFKA）/`wake.adapter`（默认 KAFKA，但 `wake.enabled` 默认 false）/`result.ingress-enabled`，上行消费组 `result.group-id`（默认 `iov-tsp-remote-operation`）；会话事实 `session-fact.adapter`（默认 STUB，可切 VAGW）+ `vagw-base-url` + `vagwVehicleSessionClient` 超时；结果触达 `push.enabled`（默认 true）+ Feign 超时 `spring.cloud.openfeign.client.config.umrNotificationClient`；轮询间隔 `session-fact.poll-interval-ms`（默认 3000）。
- 回滚：`tsp.remote-operation.enabled=false`（4 端点 → `401206`，不新建/不下发；已受理操作按 `expires_at` 自然收敛）；`snapshot.read-enabled=false` 单独关快照读；`result.ingress-enabled` 须与受理同时停用；`push.enabled=false` 停止结果触达（不影响操作事实与查询）。
- 不删除任何表与已产生事实；**禁止**回退 `tbox-vagw-cmd`、禁止出现 `iov.vagw.down.rvo`（启动校验器会拒）。

## 8. 未做（明确边界）

- Notion 侧：CR 页已「已合入」并登记 V21/V22 与错误码 1.7，本次**无需**再改数据库/错误码页面；测试结果汇总回写 CR 页由主 Agent 决定（本子 Agent 仅回传结果）。
- 真实 VAGW/TBOX/EMQX 端到端联调（`session-fact.adapter=VAGW` 需联调后开启）、P1/P2 控制语义。
- UMR 口径（P2 接入前必读）：以 **EDD-UMR-SPEC设计 §13.1/§13.2** 为准——`POST /api/service/notification/v1/push`，body 仅 `{operationId, accountId, vin, state, occurredAt}`（前 4 项必填，`vin` 仅派生掩码），无模板码入参（`eventType = REMOTE_OPERATION_<state>` 由 UMR 推导），`state` 仅终态四值，`occurredAt` 仅 ISO-8601 UTC 带 `Z`（毫秒 0..3 位，拒收偏移/epoch/纳秒），2xx 仅表示「已受理」，重试与幂等在 UMR 侧（TSP **不重试**）；推送失败不得影响操作事实。
