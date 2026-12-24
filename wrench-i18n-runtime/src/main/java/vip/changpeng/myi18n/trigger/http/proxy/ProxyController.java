package vip.changpeng.myi18n.trigger.http.proxy;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vip.changpeng.myi18n.api.constant.I18nProtocolConstants;
import vip.changpeng.myi18n.api.dto.inner.ProxyRouteDTO;
import vip.changpeng.myi18n.api.dto.inner.ProxySettingsDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformCommandDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformResultDTO;
import vip.changpeng.myi18n.api.util.HttpCompressionSupport;
import vip.changpeng.myi18n.cases.runtime.IProxyRouteCase;
import vip.changpeng.myi18n.cases.runtime.ITransformCase;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 翻译代理入口：按路径前缀转发到原上游，回程走同一转换管线。
 * 小体积 JSON/文本先缓冲再转换；超限、压缩、非文本或流式响应直接流式透传。
 */
@Slf4j
@RestController
public class ProxyController {

    private static final Set<String> HOP_BY_HOP = Set.of(
            "connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
            "te", "trailer", "transfer-encoding", "upgrade", "host", "content-length",
            "accept-encoding", "expect");

    private static final Set<String> INTERNAL_REQUEST_PREFIXES = Set.of("x-i18n", "x-internal-token");

    @Resource
    private IProxyRouteCase proxyRouteCase;
    @Resource
    private ITransformCase transformCase;

    private volatile HttpClient httpClient;
    private volatile int clientConnectTimeoutMs = -1;

    @RequestMapping("/**")
    public void proxy(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getRequestURI();
        if (path == null || path.isEmpty()) {
            path = "/";
        }
        if (path.startsWith("/inner/") || "/inner".equals(path) || "/error".equals(path)) {
            writeError(response, 404, "not found");
            return;
        }
        ProxySettingsDTO settings = proxyRouteCase.settings();
        if (!settings.isEnabled()) {
            writeError(response, 404, "proxy disabled");
            return;
        }
        ProxyRouteDTO route = proxyRouteCase.resolve(path);
        if (route == null) {
            writeError(response, 404, "no route");
            return;
        }

        int maxRequestBytes = Math.max(1, settings.getMaxRequestBytes());
        byte[] requestBody;
        try {
            requestBody = request.getInputStream().readNBytes(maxRequestBytes + 1);
        } catch (IOException e) {
            writeError(response, 400, "read request body failed");
            return;
        }
        if (requestBody.length > maxRequestBytes) {
            writeError(response, 413, "request body too large");
            return;
        }

        URI target;
        try {
            target = buildTarget(route, request);
        } catch (RuntimeException e) {
            writeError(response, 502, "invalid upstream url");
            return;
        }
        HttpRequest upstreamRequest = buildUpstreamRequest(target, request, requestBody, settings.getReadTimeoutMs());

        HttpResponse<InputStream> upstream;
        try {
            upstream = httpClient(settings.getConnectTimeoutMs())
                    .send(upstreamRequest, HttpResponse.BodyHandlers.ofInputStream());
        } catch (HttpTimeoutException e) {
            writeError(response, 504, "upstream timeout");
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            writeError(response, 502, "upstream interrupted");
            return;
        } catch (Exception e) {
            writeError(response, 502, "upstream unavailable");
            return;
        }

        try (InputStream in = upstream.body()) {
            String baseContentType = baseContentType(upstream.headers().firstValue("Content-Type").orElse(""));
            String encoding = upstream.headers().firstValue("Content-Encoding").orElse("");
            String applied = upstream.headers().firstValue("X-I18n-Applied").orElse(null);
            boolean optOut = isOptOut(request.getHeader(I18nProtocolConstants.HEADER_OPT_OUT));
            boolean typeEligible = "application/json".equals(baseContentType)
                    || baseContentType.endsWith("+json") || "text/plain".equals(baseContentType);
            boolean encodingEligible = HttpCompressionSupport.isDecodable(encoding);
            long contentLength = upstream.headers().firstValueAsLong("Content-Length").orElse(-1L);
            int maxResponseBytes = Math.max(0, settings.getMaxResponseBytes());
            boolean eligible = !optOut && (applied == null || applied.isBlank())
                    && typeEligible && encodingEligible
                    && (contentLength < 0 || contentLength <= maxResponseBytes);

            if (!eligible) {
                streamPassthrough(upstream, in, response);
                return;
            }
            byte[] prefix = in.readNBytes(maxResponseBytes + 1);
            if (prefix.length > maxResponseBytes) {
                writeOversize(upstream, prefix, in, response);
                return;
            }
            byte[] transformBody = prefix;
            String commandEncoding = encoding;
            if (HttpCompressionSupport.isCompressed(encoding)) {
                byte[] decoded = HttpCompressionSupport.decode(prefix, encoding, maxResponseBytes);
                if (decoded == null) {
                    // 解压失败或解压后超限：保持原始压缩响应透传
                    writeOriginal(upstream, response, prefix);
                    return;
                }
                transformBody = decoded;
                commandEncoding = "identity";
            }
            TransformResultDTO result = null;
            try {
                TransformCommandDTO command = buildTransformCommand(request, route, upstream, transformBody,
                        commandEncoding, optOut, applied);
                result = transformCase.transform(command);
            } catch (RuntimeException e) {
                log.warn("proxy transform failed, pass through original: {}", e.getMessage());
            }
            if (result != null && result.isChanged() && result.getBody() != null) {
                writeTransformed(upstream, response, result);
            } else {
                writeOriginal(upstream, response, prefix);
            }
        } catch (IOException e) {
            if (!response.isCommitted()) {
                writeError(response, 502, "upstream read failed");
            } else {
                log.debug("proxy stream interrupted: {}", e.getMessage());
            }
        }
    }

    private URI buildTarget(ProxyRouteDTO route, HttpServletRequest request) {
        String upstream = route.getUpstream().trim();
        while (upstream.endsWith("/")) {
            upstream = upstream.substring(0, upstream.length() - 1);
        }
        String uri = request.getRequestURI();
        String query = request.getQueryString();
        return URI.create(upstream + uri + (query == null || query.isEmpty() ? "" : "?" + query));
    }

    private HttpRequest buildUpstreamRequest(URI target, HttpServletRequest request, byte[] body, int readTimeoutMs) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(target)
                .timeout(Duration.ofMillis(Math.max(1, readTimeoutMs)));
        Enumeration<String> names = request.getHeaderNames();
        while (names != null && names.hasMoreElements()) {
            String name = names.nextElement();
            String lower = name.toLowerCase(Locale.ROOT);
            if (HOP_BY_HOP.contains(lower) || lower.startsWith("x-forwarded-") || isInternalHeader(lower)) {
                continue;
            }
            Enumeration<String> values = request.getHeaders(name);
            while (values != null && values.hasMoreElements()) {
                builder.header(name, values.nextElement());
            }
        }
        String remote = request.getRemoteAddr();
        String existingXff = request.getHeader("X-Forwarded-For");
        builder.header("X-Forwarded-For", existingXff == null || existingXff.isBlank() ? remote : existingXff + ", " + remote);
        if (request.getScheme() != null) {
            builder.header("X-Forwarded-Proto", request.getScheme());
        }
        String method = request.getMethod() == null ? "GET" : request.getMethod().toUpperCase(Locale.ROOT);
        HttpRequest.BodyPublisher publisher = body == null || body.length == 0
                || "GET".equals(method) || "HEAD".equals(method)
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(body);
        builder.method(method, publisher);
        return builder.build();
    }

    private TransformCommandDTO buildTransformCommand(HttpServletRequest request, ProxyRouteDTO route,
                                                      HttpResponse<?> upstream, byte[] body,
                                                      String contentEncoding, boolean optOut, String applied) {
        Map<String, String> query = parseQuery(request.getQueryString());
        String explicit = query.get("locale");
        if (explicit == null || explicit.isBlank()) {
            explicit = query.get("lang");
        }
        if (explicit == null || explicit.isBlank()) {
            explicit = request.getHeader(I18nProtocolConstants.HEADER_LOCALE);
        }
        return TransformCommandDTO.builder()
                .requestId(request.getHeader(I18nProtocolConstants.HEADER_REQUEST_ID))
                .route(request.getRequestURI())
                .tenant(request.getHeader(I18nProtocolConstants.HEADER_TENANT))
                .channel(request.getHeader(I18nProtocolConstants.HEADER_CHANNEL))
                .userKey(request.getHeader(I18nProtocolConstants.HEADER_USER_KEY))
                .responseStatus(upstream.statusCode())
                .contentType(upstream.headers().firstValue("Content-Type").orElse(""))
                .contentEncoding(contentEncoding == null ? "" : contentEncoding)
                .appliedVersion(applied)
                .optOut(optOut)
                .explicitLocale(explicit)
                .userLocale(request.getHeader("X-I18n-User-Locale"))
                .cookieLocale(cookieLocale(request.getHeader("Cookie")))
                .acceptLanguage(request.getHeader("Accept-Language"))
                .routeDefaultLocale(route.getDefaultLocale())
                .body(body)
                .build();
    }

    private void streamPassthrough(HttpResponse<InputStream> upstream, InputStream in, HttpServletResponse response)
            throws IOException {
        response.setStatus(upstream.statusCode());
        copyResponseHeaders(upstream.headers(), response, Set.of());
        long contentLength = upstream.headers().firstValueAsLong("Content-Length").orElse(-1L);
        if (contentLength >= 0) {
            response.setContentLengthLong(contentLength);
        }
        copy(in, response.getOutputStream());
        response.flushBuffer();
    }

    private void writeOriginal(HttpResponse<InputStream> upstream, HttpServletResponse response, byte[] body)
            throws IOException {
        response.setStatus(upstream.statusCode());
        copyResponseHeaders(upstream.headers(), response, Set.of());
        long contentLength = upstream.headers().firstValueAsLong("Content-Length").orElse(-1L);
        response.setContentLengthLong(contentLength >= 0 ? contentLength : body.length);
        response.getOutputStream().write(body);
        response.flushBuffer();
    }

    private void writeOversize(HttpResponse<InputStream> upstream, byte[] prefix, InputStream in,
                               HttpServletResponse response) throws IOException {
        response.setStatus(upstream.statusCode());
        copyResponseHeaders(upstream.headers(), response, Set.of());
        long contentLength = upstream.headers().firstValueAsLong("Content-Length").orElse(-1L);
        if (contentLength >= 0) {
            response.setContentLengthLong(contentLength);
        }
        OutputStream out = response.getOutputStream();
        out.write(prefix);
        copy(in, out);
        response.flushBuffer();
    }

    private void writeTransformed(HttpResponse<InputStream> upstream, HttpServletResponse response,
                                  TransformResultDTO result) throws IOException {
        Set<String> removed = new HashSet<>();
        // 转换结果统一为 identity 字节，需移除原始 Content-Encoding
        removed.add("content-encoding");
        if (result.getRemoveHeaders() != null) {
            for (String header : result.getRemoveHeaders()) {
                if (header != null) {
                    removed.add(header.toLowerCase(Locale.ROOT));
                }
            }
        }
        response.setStatus(upstream.statusCode());
        copyResponseHeaders(upstream.headers(), response, removed);
        if (result.getSetHeaders() != null) {
            for (Map.Entry<String, String> entry : result.getSetHeaders().entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    response.setHeader(entry.getKey(), entry.getValue());
                }
            }
        }
        mergeVary(upstream.headers(), response, result.getAddVary());
        byte[] newBody = result.getBody() == null ? new byte[0] : result.getBody();
        response.setContentLengthLong(newBody.length);
        response.getOutputStream().write(newBody);
        response.flushBuffer();
    }

    private void copyResponseHeaders(HttpHeaders headers, HttpServletResponse response, Set<String> extraExcluded) {
        Set<String> excluded = new HashSet<>(HOP_BY_HOP);
        excluded.addAll(extraExcluded);
        for (String connection : headers.allValues("Connection")) {
            for (String token : connection.split(",")) {
                if (!token.isBlank()) {
                    excluded.add(token.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        for (Map.Entry<String, List<String>> entry : headers.map().entrySet()) {
            String lower = entry.getKey().toLowerCase(Locale.ROOT);
            if (excluded.contains(lower) || lower.equals("content-length") || lower.equals("transfer-encoding")) {
                continue;
            }
            for (String value : entry.getValue()) {
                response.addHeader(entry.getKey(), value);
            }
        }
    }

    private void mergeVary(HttpHeaders upstreamHeaders, HttpServletResponse response, List<String> additions) {
        List<String> values = new ArrayList<>();
        for (String existing : upstreamHeaders.allValues("Vary")) {
            for (String token : existing.split(",")) {
                String trimmed = token.trim();
                if (!trimmed.isEmpty() && values.stream().noneMatch(v -> v.equalsIgnoreCase(trimmed))) {
                    values.add(trimmed);
                }
            }
        }
        if (additions != null) {
            for (String token : additions) {
                if (token != null && !token.isBlank()
                        && values.stream().noneMatch(v -> v.equalsIgnoreCase(token.trim()))) {
                    values.add(token.trim());
                }
            }
        }
        if (!values.isEmpty()) {
            response.setHeader("Vary", String.join(", ", values));
        }
    }

    private HttpClient httpClient(int connectTimeoutMs) {
        HttpClient local = httpClient;
        if (local == null || clientConnectTimeoutMs != connectTimeoutMs) {
            synchronized (this) {
                local = httpClient;
                if (local == null || clientConnectTimeoutMs != connectTimeoutMs) {
                    local = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofMillis(Math.max(1, connectTimeoutMs)))
                            .followRedirects(HttpClient.Redirect.NEVER)
                            .version(HttpClient.Version.HTTP_1_1)
                            .build();
                    httpClient = local;
                    clientConnectTimeoutMs = connectTimeoutMs;
                }
            }
        }
        return local;
    }

    private static boolean isInternalHeader(String lowerName) {
        for (String prefix : INTERNAL_REQUEST_PREFIXES) {
            if (lowerName.equals(prefix) || lowerName.startsWith(prefix + "-")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOptOut(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim();
        return "off".equalsIgnoreCase(v) || "false".equalsIgnoreCase(v) || "0".equals(v);
    }

    private static String baseContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int idx = contentType.indexOf(';');
        return (idx >= 0 ? contentType.substring(0, idx) : contentType).trim().toLowerCase(Locale.ROOT);
    }

    private static String cookieLocale(String cookieHeader) {
        if (cookieHeader == null || cookieHeader.isBlank()) {
            return null;
        }
        String lang = null;
        for (String part : cookieHeader.split(";")) {
            String item = part.trim();
            int eq = item.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String name = item.substring(0, eq).trim();
            String value = item.substring(eq + 1).trim();
            if ("locale".equalsIgnoreCase(name)) {
                return value;
            }
            if ("lang".equalsIgnoreCase(name) && lang == null) {
                lang = value;
            }
        }
        return lang;
    }

    private static Map<String, String> parseQuery(String query) {
        if (query == null || query.isEmpty()) {
            return Map.of();
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (String pair : query.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String rawKey = eq >= 0 ? pair.substring(0, eq) : pair;
            String rawValue = eq >= 0 ? pair.substring(eq + 1) : "";
            try {
                result.putIfAbsent(URLDecoder.decode(rawKey, StandardCharsets.UTF_8),
                        URLDecoder.decode(rawValue, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException ignored) {
                // 非法编码按原文跳过
            }
        }
        return result;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) >= 0) {
            if (n > 0) {
                out.write(buffer, 0, n);
            }
        }
    }

    private static void writeError(HttpServletResponse response, int status, String message) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.reset();
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        String safe = message == null ? "" : message.replace("\\", "\\\\").replace("\"", "\\\"");
        byte[] body = ("{\"code\":" + status + ",\"message\":\"" + safe + "\"}")
                .getBytes(StandardCharsets.UTF_8);
        response.setContentLengthLong(body.length);
        response.getOutputStream().write(body);
        response.flushBuffer();
    }
}
