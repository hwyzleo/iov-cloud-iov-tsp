package net.hwyz.iov.cloud.iov.tsp.service.common.util;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.CreateRemoteOperationRequest;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.RemoteOperationTargetRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 幂等摘要输入的两种装配入口（HTTP 请求 / 原始 JSON 树）。
 * <p>
 * 单点装配保证「HTTP 请求」「CI 向量对拍」使用同一摘要口径（§3.8 F1）：
 * {@code verify/rvo-canonical-json/verify.py --impl}（PAR-PROTO-DSN-CR-015 迁移后路径） 指向的 CLI 即使用本类。
 *
 * @author hwyz_leo
 */
public final class RemoteOperationDigestInputs {

    /**
     * CLI 解析用 ObjectMapper：小数保留为 BigDecimal，避免 double 精度漂移改变 canonical 字节。
     */
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private RemoteOperationDigestInputs() {
    }

    /**
     * 由请求对象装配摘要输入（调用方已保证参数合法与操作类型合法）。
     *
     * @param operationType 操作类型字面量（已校验）
     * @param request       创建请求
     * @return 摘要输入
     */
    public static RemoteOperationDigestInput fromRequest(String operationType, CreateRemoteOperationRequest request) {
        List<RemoteOperationDigestInput.Target> targets = new ArrayList<>();
        if (request.getTargets() != null) {
            for (RemoteOperationTargetRequest target : request.getTargets()) {
                if (target == null) {
                    continue;
                }
                targets.add(new RemoteOperationDigestInput.Target(target.getTargetKey(), target.getAction(),
                        target.getPositionPercent()));
            }
        }
        return new RemoteOperationDigestInput(operationType,
                RemoteOperationDigestInput.normalizeVin(request.getVin()),
                request.getRequestedFields(),
                targets,
                request.getParameters());
    }

    /**
     * 由 JSON 树装配摘要输入（CI 向量对拍与测试用）。
     * <p>
     * 输入为语义请求 JSON（允许键序任意、集合缺省）；输出 canonical 串与新增/删除无关。
     *
     * @param node 语义请求 JSON
     * @return 摘要输入
     */
    public static RemoteOperationDigestInput fromJson(JsonNode node) {
        if (node == null || !node.isObject()) {
            throw new IllegalArgumentException("digest input must be a JSON object");
        }
        String operationType = text(node, "operationType");
        String vin = RemoteOperationDigestInput.normalizeVin(text(node, "vin"));

        List<String> requestedFields = new ArrayList<>();
        JsonNode fieldsNode = node.get("requestedFields");
        if (fieldsNode != null && fieldsNode.isArray()) {
            fieldsNode.forEach(field -> requestedFields.add(field.asText()));
        }

        List<RemoteOperationDigestInput.Target> targets = new ArrayList<>();
        JsonNode targetsNode = node.get("targets");
        if (targetsNode != null && targetsNode.isArray()) {
            for (JsonNode target : targetsNode) {
                Integer positionPercent = target.hasNonNull("positionPercent")
                        ? target.get("positionPercent").asInt() : null;
                targets.add(new RemoteOperationDigestInput.Target(text(target, "targetKey"),
                        text(target, "action"), positionPercent));
            }
        }

        Map<String, Object> parameters = new LinkedHashMap<>();
        JsonNode paramsNode = node.get("parameters");
        if (paramsNode != null && paramsNode.isObject()) {
            parameters.putAll(toMap(paramsNode));
        }
        return new RemoteOperationDigestInput(operationType, vin, requestedFields, targets, parameters);
    }

    /**
     * 解析语义请求 JSON 串。
     *
     * @param json JSON 串
     * @return JSON 树
     */
    public static JsonNode parse(String json) {
        try {
            return JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid JSON: " + e.getMessage(), e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> toMap(JsonNode node) {
        try {
            return JSON.treeToValue(node, Map.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid parameters: " + e.getMessage(), e);
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
