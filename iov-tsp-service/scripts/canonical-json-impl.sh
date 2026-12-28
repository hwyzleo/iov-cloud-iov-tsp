#!/usr/bin/env bash
# canonical JSON 实现包装（供三端 CI 对拍，IOV-TSP-DSN-CR-023 §3.8 F1）
#
# 用法（在 open-iov 工作区根目录执行；向量已由 PAR-PROTO-DSN-CR-015 迁至 PAR-PROTO）：
#   python3 cloud/parent/iov-cloud-parent-proto/verify/rvo-canonical-json/verify.py \
#     --impl "cloud/iov/iov-cloud-iov-tsp/iov-tsp-service/scripts/canonical-json-impl.sh"
#
# 约定：读取 stdin 的语义请求 JSON，输出唯一合法的 canonical JSON（UTF-8、无空白、键升序、
#       空集合必现、缺省字段不出现）。禁止任何 pipe/分隔符拼接路径。
set -euo pipefail

MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CLASSPATH_FILE="${MODULE_DIR}/target/canonical-cli-classpath.txt"
MAIN_CLASS="net.hwyz.iov.cloud.iov.tsp.service.adapter.cli.CanonicalDigestCli"

if [[ ! -f "${CLASSPATH_FILE}" || ! -d "${MODULE_DIR}/target/classes" ]]; then
  ( cd "${MODULE_DIR}/.." \
      && mvn -o -q -DskipTests -pl iov-tsp-service -am compile \
      && mvn -o -q -pl iov-tsp-service dependency:build-classpath \
           -Dmdep.outputFile="${CLASSPATH_FILE}" )
fi

exec java -cp "${MODULE_DIR}/target/classes:$(cat "${CLASSPATH_FILE}")" "${MAIN_CLASS}"
