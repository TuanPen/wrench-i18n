package vip.changpeng.myi18n.infrastructure.gateway.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.domain.collab.adapter.port.IMachineTranslationPort;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 机翻 HTTP 适配：POST {sourceLocale,targetLocale,texts}，响应 {"translations":[...]}。
 * 未配置 endpoint 时明确报未配置，结果不落库、必须人工审校。
 */
@Service
public class MachineTranslationGatewayService implements IMachineTranslationPort {

    @Resource
    private ObjectMapper objectMapper;
    @Value("${wrench.i18n.control.collab.mt.endpoint:}")
    private String endpoint;
    @Value("${wrench.i18n.control.collab.mt.api-key:}")
    private String apiKey;
    @Value("${wrench.i18n.control.collab.mt.timeout-ms:3000}")
    private long timeoutMs;

    @Override
    public List<String> translate(String sourceLocale, String targetLocale, List<String> texts) {
        if (endpoint == null || endpoint.isBlank()) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER,
                    "未配置机翻接口（wrench.i18n.control.collab.mt.endpoint）");
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("sourceLocale", sourceLocale);
            body.put("targetLocale", targetLocale);
            body.put("texts", texts);
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint.trim()))
                    .timeout(Duration.ofMillis(Math.max(100, timeoutMs)))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body),
                            StandardCharsets.UTF_8));
            if (apiKey != null && !apiKey.isBlank()) {
                builder.header("Authorization", "Bearer " + apiKey.trim());
            }
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(Math.min(1000, Math.max(100, timeoutMs)))).build();
            HttpResponse<String> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                throw new AppException(ResponseCode.SYSTEM_ERROR,
                        "机翻接口返回 HTTP " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode arr = root.isArray() ? root : root.path("translations");
            List<String> out = new ArrayList<>();
            if (arr.isArray()) {
                arr.forEach(n -> out.add(n.isTextual() ? n.asText() : n.toString()));
            }
            if (out.size() != texts.size()) {
                throw new AppException(ResponseCode.SYSTEM_ERROR,
                        "机翻接口返回条数不一致：期望 " + texts.size() + " 实际 " + out.size());
            }
            return out;
        } catch (AppException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException(ResponseCode.SYSTEM_ERROR, "机翻请求被中断");
        } catch (Exception e) {
            throw new AppException(ResponseCode.SYSTEM_ERROR, "机翻调用失败：" + e.getMessage());
        }
    }
}
