package net.hwyz.iov.cloud.iov.tsp.service.adapter.cli;

import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationCanonicalJson;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationDigestInput;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationDigestInputs;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * canonical JSON 命令行实现（供三端 CI 对拍使用）。
 * <p>
 * 用法（与 {@code verify/rvo-canonical-json/verify.py --impl}（PAR-PROTO-DSN-CR-015 迁移后路径） 约定一致）：
 * <pre>
 *   echo '{"operationType":"STATE_REFRESH","vin":"LSGJA52U1NH000001"}' | java ... CanonicalDigestCli
 * </pre>
 * 读取 stdin 的语义请求 JSON，输出唯一合法 canonical JSON（UTF-8，无空白，键按 code point 升序，
 * 空集合必现、缺省字段不出现）。<b>禁止</b>任何 pipe/字符串拼接路径。
 *
 * @author hwyz_leo
 */
public final class CanonicalDigestCli {

    private CanonicalDigestCli() {
    }

    /**
     * 入口
     *
     * @param args 忽略（可选 {@code --digest} 输出 SHA-256 而非 canonical 串）
     * @throws Exception 读取失败
     */
    public static void main(String[] args) throws Exception {
        boolean digestOnly = args != null && args.length > 0 && "--digest".equals(args[0]);
        StringBuilder input = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                input.append(line).append('\n');
            }
        }
        String trimmed = input.toString().trim();
        if (trimmed.isEmpty()) {
            System.err.println("empty stdin: expected a semantic request JSON");
            System.exit(2);
        }
        RemoteOperationDigestInput digestInput = RemoteOperationDigestInputs.fromJson(
                RemoteOperationDigestInputs.parse(trimmed));
        String canonical = RemoteOperationCanonicalJson.canonicalDigestJson(digestInput);
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        out.print(digestOnly ? RemoteOperationCanonicalJson.requestDigest(digestInput) : canonical);
        out.flush();
    }
}
