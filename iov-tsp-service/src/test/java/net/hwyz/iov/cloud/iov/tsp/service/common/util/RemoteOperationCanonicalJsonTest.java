package net.hwyz.iov.cloud.iov.tsp.service.common.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 幂等摘要 canonical JSON 测试（IOV-TSP-DSN-CR-023 TC023-24 / TC023-26 / TC023-29）。
 * <p>
 * 向量<b>不在代码中抄写</b>：直接读取 PAR-PROTO 仓
 * {@code cloud/parent/iov-cloud-parent-proto/verify/rvo-canonical-json/golden-vectors.json}
 * （PAR-PROTO-DSN-CR-015 迁移后的唯一权威来源）逐字节对拍（V1–V6，bytes + sha256）；
 * 文件不存在时跳过（CI 在仓库根执行即为强制项）。
 *
 * @author hwyz_leo
 */
class RemoteOperationCanonicalJsonTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    @DisplayName("golden-vectors V1–V6：与唯一权威向量集逐字节一致（canonical + sha256）")
    void goldenVectorsMatchByteForByte() throws Exception {
        Path vectors = locateGoldenVectors();
        Assumptions.assumeTrue(vectors != null, "PAR-PROTO verify/rvo-canonical-json/golden-vectors.json not found from workdir");
        JsonNode root = JSON.readTree(Files.readString(vectors, StandardCharsets.UTF_8));
        List<String> checked = new ArrayList<>();
        for (JsonNode vector : root.get("vectors")) {
            String canonical = vector.get("canonical").asText();
            RemoteOperationDigestInput input = RemoteOperationDigestInputs.fromJson(
                    RemoteOperationDigestInputs.parse(canonical));
            String actual = RemoteOperationCanonicalJson.canonicalDigestJson(input);
            assertThat(actual).as("vector %s canonical", vector.get("id").asText()).isEqualTo(canonical);
            assertThat(actual.getBytes(StandardCharsets.UTF_8).length)
                    .as("vector %s bytes", vector.get("id").asText()).isEqualTo(vector.get("bytes").asInt());
            assertThat(sha256(actual)).as("vector %s sha256", vector.get("id").asText())
                    .isEqualTo(vector.get("sha256").asText());
            checked.add(vector.get("id").asText());
        }
        assertThat(checked).containsExactly("V1", "V2", "V3", "V4", "V5", "V6");
    }

    @Test
    @DisplayName("F1 规则 3/4/5：空集合必现、缺省字段不填充、targets 按 targetKey 升序、字段升序去重")
    void canonicalizationRules() {
        RemoteOperationDigestInput input = new RemoteOperationDigestInput("WINDOW_OPEN", "LSGJA52U1NH000001",
                List.of("LOCK_STATE", "LOCK_STATE", "WINDOW_FRONT_LEFT_POSITION"),
                List.of(new RemoteOperationDigestInput.Target("WINDOW:FRONT_RIGHT", "OPEN", 50),
                        new RemoteOperationDigestInput.Target("WINDOW:FRONT_LEFT", null, null)),
                Map.of());
        String canonical = RemoteOperationCanonicalJson.canonicalDigestJson(input);
        assertThat(canonical).isEqualTo("{\"operationType\":\"WINDOW_OPEN\",\"parameters\":{},"
                + "\"requestedFields\":[\"LOCK_STATE\",\"WINDOW_FRONT_LEFT_POSITION\"],"
                + "\"targets\":[{\"targetKey\":\"WINDOW:FRONT_LEFT\"},"
                + "{\"action\":\"OPEN\",\"positionPercent\":50,\"targetKey\":\"WINDOW:FRONT_RIGHT\"}],"
                + "\"vin\":\"LSGJA52U1NH000001\"}");
        // 不补 action / 不补 positionPercent=100
        assertThat(canonical).doesNotContain("\"positionPercent\":100");
        assertThat(canonical).contains("{\"targetKey\":\"WINDOW:FRONT_LEFT\"}");
    }

    @Test
    @DisplayName("F1 规则 2：整数无前导零/无小数点，小数去尾零")
    void numberCanonicalization() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("intValue", 10);
        value.put("decimalWithTrailingZero", new java.math.BigDecimal("22.50"));
        value.put("halfDecimal", new java.math.BigDecimal("0.50"));
        value.put("zeroDecimal", new java.math.BigDecimal("16.0"));
        String canonical = RemoteOperationCanonicalJson.canonicalize(value);
        assertThat(canonical).isEqualTo(
                "{\"decimalWithTrailingZero\":22.5,\"halfDecimal\":0.5,\"intValue\":10,\"zeroDecimal\":16}");
    }

    @Test
    @DisplayName("摘要对象固定 5 键：不含 capabilityVersion / clientOccurredAt / idempotencyKey")
    void digestObjectHasExactlyFiveKeys() {
        RemoteOperationDigestInput input = new RemoteOperationDigestInput("STATE_REFRESH", "LSGJA52U1NH000001",
                List.of(), List.of(), Map.of());
        String canonical = RemoteOperationCanonicalJson.canonicalDigestJson(input);
        JsonNode node = readTree(canonical);
        List<String> keys = new ArrayList<>();
        node.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactly("operationType", "parameters", "requestedFields", "targets", "vin");
    }

    @Test
    @DisplayName("摘要稳定：键序/大小写/空集合写法差异不改变摘要；禁止 pipe 拼接")
    void digestIsStableAndNotPipeBuilt() {
        RemoteOperationDigestInput first = RemoteOperationDigestInputs.fromJson(
                RemoteOperationDigestInputs.parse("{\"vin\":\"LSGJA52U1NH000001\",\"operationType\":\"FIND_VEHICLE\","
                        + "\"parameters\":{\"durationSeconds\":10,\"mode\":\"LIGHT_AND_HORN\"}}"));
        RemoteOperationDigestInput second = RemoteOperationDigestInputs.fromJson(
                RemoteOperationDigestInputs.parse("{\"operationType\":\"FIND_VEHICLE\",\"vin\":\"lsgja52u1nh000001\","
                        + "\"parameters\":{\"mode\":\"LIGHT_AND_HORN\",\"durationSeconds\":10},"
                        + "\"requestedFields\":[],\"targets\":[]}"));
        assertThat(RemoteOperationCanonicalJson.requestDigest(first))
                .isEqualTo(RemoteOperationCanonicalJson.requestDigest(second))
                .isEqualTo("db4254070e6198c683bf9490f4302be4447fe200d12f379cef7a64cdcf29696c");
        assertThat(RemoteOperationCanonicalJson.canonicalDigestJson(first)).doesNotContain("|");
    }

    private JsonNode readTree(String json) {
        try {
            return JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String sha256(String text) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    /**
     * 定位 PAR-PROTO 仓内的唯一权威向量集（PAR-PROTO-DSN-CR-015）。
     * <p>
     * 优先使用系统属性 {@code rvo.golden.vectors} 或环境变量 {@code RVO_GOLDEN_VECTORS}；
     * 否则从工作目录向上查找 {@code cloud/parent/iov-cloud-parent-proto/verify/rvo-canonical-json/golden-vectors.json}。
     * 不保留旧 {@code contracts/rvo/v1} 路径回退，避免双 SSOT。
     */
    static Path locateGoldenVectors() {
        String override = System.getProperty("rvo.golden.vectors");
        if (override == null || override.isBlank()) {
            override = System.getenv("RVO_GOLDEN_VECTORS");
        }
        if (override != null && !override.isBlank()) {
            Path candidate = Path.of(override).toAbsolutePath();
            return Files.isRegularFile(candidate) ? candidate : null;
        }
        Path current = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(
                    "cloud/parent/iov-cloud-parent-proto/verify/rvo-canonical-json/golden-vectors.json");
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        return null;
    }
}
