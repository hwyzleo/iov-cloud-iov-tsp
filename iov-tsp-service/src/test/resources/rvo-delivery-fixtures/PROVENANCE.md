# RVO delivery JSON fixtures（同源 vendor）

IOV-TSP-DSN-CR-025 的消费端契约测试使用 PAR-PROTO 同源 fixtures，原样 vendor 到本测试资源目录。

| 项目 | 值 |
|---|---|
| 上游仓库 | `iov-cloud-parent-proto`（PAR-PROTO） |
| 上游提交 | `1d69acee65989b4bc502a02643dd789ffd90719b` |
| 上游路径 | `verify/vagw-delivery-json/`（`positive/` 6 个、`negative/` 14 个、`SHA256SUMS`） |
| profile registry | `verify/vagw-delivery-profiles.json` → `profiles.rvo` |
| 复制方式 | 原样复制（含 `SHA256SUMS`），未修改任何字节 |
| 完整性校验 | `RemoteDeliveryJsonProfileTest#fixturesMatchPublishedDigests` 按 `SHA256SUMS` 逐文件校验 SHA-256 |

说明：

1. 该提交同时承载 PAR-PROTO-DSN-CR-013（RVO delivery profile registry + fixtures）。
2. PAR-PROTO 正式 release 标签、registry/fixtures 最终 hash 与 VAGW 生产端锁版尚未完成；本 vendor 只是
   TSP 开发期同源对拍证据，**不等于** VAGW→Kafka→TSP 跨端 E2E 通过（TC025-10 未执行）。
3. 上游正式 release-set 变更时，须同步更新本目录、`SHA256SUMS` 与本文件记录，否则 TSP 侧同源门禁失效。
