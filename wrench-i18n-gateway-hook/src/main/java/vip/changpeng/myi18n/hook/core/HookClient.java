package vip.changpeng.myi18n.hook.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import vip.changpeng.myi18n.api.constant.I18nProtocolConstants;
import vip.changpeng.myi18n.api.dto.inner.TransformCommandDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformResultDTO;
import vip.changpeng.myi18n.hook.config.HookProperties;

import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 调用数据面 /inner/v1/transform：异步、有超时与熔断，任何失败都返回未改动的结果（调用方直接透传原文）。
 */
@Slf4j
public class HookClient {

    private final HookProperties properties;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SimpleCircuitBreaker circuitBreaker;
    private final URI transformUri;

    public HookClient(HookProperties properties) {
        this.properties = properties;
        String base = properties.getSidecarUrl() == null ? "" : properties.getSidecarUrl().replaceAll("/+$", "");
        this.transformUri = URI.create(base + I18nProtocolConstants.TRANSFORM_PATH);
        this.circuitBreaker = new SimpleCircuitBreaker(properties.getCircuitBreakerThreshold(),
                properties.getCircuitBreakerOpenMs());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(1, properties.getConnectTimeoutMs())))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    public CompletableFuture<TransformResultDTO> transform(TransformCommandDTO command) {
        if (!circuitBreaker.allowRequest()) {
            return CompletableFuture.completedFuture(unchanged("degraded"));
        }
        HttpRequest request;
        try {
            request = buildRequest(command);
        } catch (RuntimeException e) {
            circuitBreaker.recordFailure();
            return CompletableFuture.completedFuture(unchanged("degraded"));
        }
        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray())
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        throw new IllegalStateException("sidecar returned HTTP " + response.statusCode());
                    }
                    TransformResultDTO result = parseResponse(response);
                    circuitBreaker.recordSuccess();
                    return result;
                })
                .exceptionally(e -> {
                    circuitBreaker.recordFailure();
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    log.debug("i18n hook call failed, pass through original: {}", cause.toString());
                    return unchanged("degraded");
                });
    }

    private HttpRequest buildRequest(TransformCommandDTO command) {
        byte[] body = command.getBody() == null ? new byte[0] : command.getBody();
        HttpRequest.Builder builder = HttpRequest.newBuilder(transformUri)
                .timeout(Duration.ofMillis(Math.max(1, properties.getReadTimeoutMs())))
                .header("Content-Type", "application/octet-stream")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        addHeader(builder, I18nProtocolConstants.HEADER_INTERNAL_TOKEN, properties.getInternalToken());
        addHeader(builder, I18nProtocolConstants.HEADER_REQUEST_ID, command.getRequestId());
        addHeader(builder, I18nProtocolConstants.HEADER_ROUTE, command.getRoute());
        addHeader(builder, I18nProtocolConstants.HEADER_TENANT, command.getTenant());
        addHeader(builder, I18nProtocolConstants.HEADER_CHANNEL, command.getChannel());
        addHeader(builder, I18nProtocolConstants.HEADER_USER_KEY, command.getUserKey());
        if (command.getResponseStatus() != null) {
            addHeader(builder, I18nProtocolConstants.HEADER_RESP_STATUS, String.valueOf(command.getResponseStatus()));
        }
        addHeader(builder, I18nProtocolConstants.HEADER_RESP_CONTENT_TYPE, command.getContentType());
        addHeader(builder, I18nProtocolConstants.HEADER_RESP_ENCODING, command.getContentEncoding());
        addHeader(builder, I18nProtocolConstants.HEADER_APPLIED, command.getAppliedVersion());
        if (Boolean.TRUE.equals(command.getOptOut())) {
            builder.header(I18nProtocolConstants.HEADER_OPT_OUT, "off");
        }
        addHeader(builder, I18nProtocolConstants.HEADER_LOCALE, command.getExplicitLocale());
        addHeader(builder, "X-I18n-User-Locale", command.getUserLocale());
        addHeader(builder, "X-I18n-Route-Locale",
                command.getRouteDefaultLocale() == null || command.getRouteDefaultLocale().isBlank()
                        ? properties.getRouteDefaultLocale() : command.getRouteDefaultLocale());
        addHeader(builder, "Cookie", command.getCookieLocale() == null ? null : "locale=" + command.getCookieLocale());
        addHeader(builder, "Accept-Language", command.getAcceptLanguage());
        return builder.build();
    }

    private static void addHeader(HttpRequest.Builder builder, String name, String value) {
        if (value != null && !value.isBlank()) {
            builder.header(name, value);
        }
    }

    private TransformResultDTO parseResponse(HttpResponse<byte[]> response) {
        boolean changed = "true".equalsIgnoreCase(header(response, I18nProtocolConstants.HEADER_CHANGED));
        TransformResultDTO.TransformResultDTOBuilder builder = TransformResultDTO.builder()
                .changed(changed)
                .verdict(header(response, I18nProtocolConstants.HEADER_VERDICT))
                .locale(emptyIfNull(header(response, I18nProtocolConstants.HEADER_LOCALE)))
                .version(emptyIfNull(header(response, I18nProtocolConstants.HEADER_VERSION)))
                .body(changed && response.body() != null ? response.body() : new byte[0])
                .setHeaders(new LinkedHashMap<>())
                .addVary(new ArrayList<>())
                .removeHeaders(new ArrayList<>());
        String deltaHeader = header(response, I18nProtocolConstants.HEADER_DELTA);
        if (!deltaHeader.isBlank()) {
            try {
                String json = URLDecoder.decode(deltaHeader, StandardCharsets.UTF_8);
                applyDelta(objectMapper.readTree(json), builder);
            } catch (Exception e) {
                log.warn("i18n hook decode delta failed: {}", e.getMessage());
            }
        }
        return builder.build();
    }

    private void applyDelta(JsonNode root, TransformResultDTO.TransformResultDTOBuilder builder) {
        JsonNode set = root.path("set");
        if (set.isObject()) {
            Map<String, String> headers = new LinkedHashMap<>();
            for (Iterator<Map.Entry<String, JsonNode>> it = set.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                headers.put(e.getKey(), e.getValue().asText());
            }
            builder.setHeaders(headers);
        }
        JsonNode addVary = root.path("addVary");
        if (addVary.isArray()) {
            List<String> values = new ArrayList<>();
            addVary.forEach(n -> values.add(n.asText()));
            builder.addVary(values);
        }
        JsonNode remove = root.path("remove");
        if (remove.isArray()) {
            List<String> values = new ArrayList<>();
            remove.forEach(n -> values.add(n.asText()));
            builder.removeHeaders(values);
        }
    }

    private static String header(HttpResponse<?> response, String name) {
        return response.headers().firstValue(name).orElse("");
    }

    private static String emptyIfNull(String value) {
        return value == null ? "" : value;
    }

    static TransformResultDTO unchanged(String verdict) {
        return TransformResultDTO.builder()
                .changed(false)
                .verdict(verdict)
                .body(new byte[0])
                .setHeaders(new LinkedHashMap<>())
                .addVary(new ArrayList<>())
                .removeHeaders(new ArrayList<>())
                .build();
    }
}
