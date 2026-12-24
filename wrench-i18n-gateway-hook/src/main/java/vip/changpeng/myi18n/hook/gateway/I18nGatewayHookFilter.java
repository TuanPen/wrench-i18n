package vip.changpeng.myi18n.hook.gateway;

import lombok.extern.slf4j.Slf4j;
import org.reactivestreams.Publisher;
import org.reactivestreams.Subscription;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.BaseSubscriber;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import vip.changpeng.myi18n.api.constant.I18nProtocolConstants;
import vip.changpeng.myi18n.api.dto.inner.TransformCommandDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformResultDTO;
import vip.changpeng.myi18n.api.util.HttpCompressionSupport;
import vip.changpeng.myi18n.hook.config.HookProperties;
import vip.changpeng.myi18n.hook.core.HookClient;
import vip.changpeng.myi18n.hook.core.HookSkipDecider;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Spring Cloud Gateway 薄钩子：在上游响应写出前调用本机数据面 /inner/v1/transform，按结果回写 body 与响应头。
 * 只处理路由白名单内、JSON/文本、未压缩、未带 X-I18n-Applied 的响应：
 * 有界缓冲（≤ max-body-bytes），超限立即切换为流式透传；调用失败/超时/熔断原样透传。
 * order=-100：必须早于 NettyWriteResponseFilter(-1) 包装响应对象。
 */
@Slf4j
public class I18nGatewayHookFilter implements GlobalFilter, Ordered {

    private static final int ORDER = -100;

    private final HookProperties properties;
    private final HookSkipDecider skipDecider;
    private final HookClient hookClient;

    public I18nGatewayHookFilter(HookProperties properties, HookSkipDecider skipDecider, HookClient hookClient) {
        this.properties = properties;
        this.skipDecider = skipDecider;
        this.hookClient = hookClient;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();
        String optOut = request.getHeaders().getFirst(I18nProtocolConstants.HEADER_OPT_OUT);
        boolean allowed = skipDecider.requestAllowed(path, optOut);
        log.debug("i18n hook filter path={} allowed={}", path, allowed);
        if (!allowed) {
            return chain.filter(exchange);
        }
        ServerHttpResponseDecorator decorator = new ResponseDecorator(exchange);
        return chain.filter(exchange.mutate().response(decorator).build());
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    private final class ResponseDecorator extends ServerHttpResponseDecorator {

        private final ServerWebExchange exchange;

        private ResponseDecorator(ServerWebExchange exchange) {
            super(exchange.getResponse());
            this.exchange = exchange;
        }

        @Override
        public Mono<Void> writeWith(Publisher<? extends DataBuffer> body) {
            HttpHeaders responseHeaders = getDelegate().getHeaders();
            HttpStatusCode statusCode = getDelegate().getStatusCode();
            String applied = responseHeaders.getFirst(I18nProtocolConstants.HEADER_APPLIED);
            String contentType = responseHeaders.getFirst(HttpHeaders.CONTENT_TYPE);
            String contentEncoding = responseHeaders.getFirst(HttpHeaders.CONTENT_ENCODING);
            long contentLength = responseHeaders.getContentLength();
            boolean eligible = skipDecider.responseEligible(contentType, contentEncoding, applied, contentLength);
            log.debug("i18n hook writeWith ct={} ce={} applied={} cl={} eligible={}",
                    contentType, contentEncoding, applied, contentLength, eligible);
            if (!eligible) {
                return super.writeWith(body);
            }
            return bufferAndWrite(body, responseHeaders, statusCode);
        }

        /**
         * 有界缓冲：正常结束（≤ max）走转换；中途超限或流式结束不可知时，把已缓冲部分连同后续数据切为透传。
         */
        private Mono<Void> bufferAndWrite(Publisher<? extends DataBuffer> body, HttpHeaders responseHeaders,
                                          HttpStatusCode statusCode) {
            int maxBytes = Math.max(1, properties.getMaxBodyBytes());
            return Mono.create(sink -> {
                ByteArrayOutputStream captured = new ByteArrayOutputStream();
                Sinks.Many<DataBuffer> relay = Sinks.many().unicast().onBackpressureBuffer();
                AtomicBoolean overflow = new AtomicBoolean(false);
                AtomicBoolean cancelled = new AtomicBoolean(false);
                BaseSubscriber<DataBuffer> subscriber = new BaseSubscriber<>() {
                    @Override
                    protected void hookOnSubscribe(Subscription subscription) {
                        request(1);
                    }

                    @Override
                    protected void hookOnNext(DataBuffer buffer) {
                        if (cancelled.get()) {
                            DataBufferUtils.release(buffer);
                            cancel();
                            return;
                        }
                        int len = buffer.readableByteCount();
                        if (!overflow.get() && captured.size() + len <= maxBytes) {
                            byte[] chunk = new byte[len];
                            buffer.read(chunk);
                            DataBufferUtils.release(buffer);
                            captured.writeBytes(chunk);
                            request(1);
                            return;
                        }
                        if (!overflow.get()) {
                            overflow.set(true);
                            byte[] capturedBytes = captured.toByteArray();
                            captured.reset();
                            log.debug("i18n hook overflow, captured={} current={}", capturedBytes.length, len);
                            writeDirect(relay.asFlux()).subscribe(ignored -> {}, sink::error, () -> sink.success());
                            if (capturedBytes.length > 0) {
                                log.debug("relay captured emit={}", relay.tryEmitNext(bufferFactory().wrap(capturedBytes)));
                            }
                            log.debug("relay current emit={}", relay.tryEmitNext(buffer));
                        } else {
                            relay.tryEmitNext(buffer);
                        }
                        request(1);
                    }

                    @Override
                    protected void hookOnComplete() {
                        if (overflow.get()) {
                            log.debug("hook complete overflow relay={}", relay.tryEmitComplete());
                            return;
                        }
                        byte[] original = captured.toByteArray();
                        String contentEncoding = responseHeaders.getFirst(HttpHeaders.CONTENT_ENCODING);
                        boolean compressed = HttpCompressionSupport.isCompressed(contentEncoding);
                        byte[] decoded = original;
                        if (compressed) {
                            decoded = HttpCompressionSupport.decode(original, contentEncoding, maxBytes);
                            if (decoded == null) {
                                // 解压失败或解压后超限：原样透传压缩响应
                                writeDirect(Mono.just(bufferFactory().wrap(original)))
                                        .subscribe(ignored -> {}, sink::error, () -> sink.success());
                                return;
                            }
                        }
                        if (properties.isMarkerRequired() && !skipDecider.markerPresent(decoded)) {
                            writeDirect(Mono.just(bufferFactory().wrap(original)))
                                    .subscribe(ignored -> {}, sink::error, () -> sink.success());
                            return;
                        }
                        String commandEncoding = compressed ? "identity" : contentEncoding;
                        TransformCommandDTO command = buildCommand(responseHeaders, statusCode, decoded, commandEncoding);
                        hookClient.transform(command).whenComplete((result, error) -> {
                            log.debug("i18n hook result verdict={} changed={}",
                                    result == null ? null : result.getVerdict(), result == null ? null : result.isChanged());
                            if (error != null || result == null || !result.isChanged() || result.getBody() == null) {
                                writeDirect(Mono.just(bufferFactory().wrap(original)))
                                        .subscribe(ignored -> {}, sink::error, () -> sink.success());
                                return;
                            }
                            applyResultHeaders(result);
                            writeDirect(Mono.just(bufferFactory().wrap(result.getBody())))
                                    .subscribe(ignored -> {}, sink::error, () -> sink.success());
                        });
                    }

                    @Override
                    protected void hookOnError(Throwable throwable) {
                        if (overflow.get()) {
                            relay.tryEmitError(throwable);
                        } else {
                            sink.error(throwable);
                        }
                    }
                };
                sink.onCancel(() -> {
                    cancelled.set(true);
                    subscriber.cancel();
                });
                body.subscribe(subscriber);
            });
        }

        private Mono<Void> writeDirect(Publisher<? extends DataBuffer> body) {
            return super.writeWith(body);
        }

        private void applyResultHeaders(TransformResultDTO result) {
            HttpHeaders headers = getDelegate().getHeaders();
            if (result.getRemoveHeaders() != null) {
                for (String name : result.getRemoveHeaders()) {
                    if (name != null && !name.isBlank()) {
                        headers.remove(name);
                    }
                }
            }
            if (result.getSetHeaders() != null) {
                result.getSetHeaders().forEach((key, value) -> {
                    if (key != null && value != null) {
                        headers.set(key, value);
                    }
                });
            }
            mergeVary(headers, result.getAddVary());
            byte[] newBody = result.getBody();
            // 转换结果为未压缩字节，移除原始压缩声明，由下游/网关按需重新压缩
            headers.remove(HttpHeaders.CONTENT_ENCODING);
            headers.remove(HttpHeaders.TRANSFER_ENCODING);
            headers.setContentLength(newBody.length);
        }

        private void mergeVary(HttpHeaders headers, List<String> additions) {
            List<String> values = new ArrayList<>();
            List<String> existing = headers.get(HttpHeaders.VARY);
            if (existing != null) {
                for (String header : existing) {
                    for (String token : header.split(",")) {
                        String trimmed = token.trim();
                        if (!trimmed.isEmpty() && values.stream().noneMatch(v -> v.equalsIgnoreCase(trimmed))) {
                            values.add(trimmed);
                        }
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
                headers.set(HttpHeaders.VARY, String.join(", ", values));
            }
        }

        private TransformCommandDTO buildCommand(HttpHeaders responseHeaders, HttpStatusCode statusCode,
                                                byte[] body, String contentEncoding) {
            ServerHttpRequest request = exchange.getRequest();
            HttpHeaders requestHeaders = request.getHeaders();
            URI uri = request.getURI();
            Map<String, String> query = parseQuery(uri.getRawQuery());
            String explicit = query.get("locale");
            if (explicit == null || explicit.isBlank()) {
                explicit = query.get("lang");
            }
            if (explicit == null || explicit.isBlank()) {
                explicit = requestHeaders.getFirst(I18nProtocolConstants.HEADER_LOCALE);
            }
            return TransformCommandDTO.builder()
                    .requestId(requestHeaders.getFirst(I18nProtocolConstants.HEADER_REQUEST_ID))
                    .route(uri.getPath())
                    .tenant(requestHeaders.getFirst(I18nProtocolConstants.HEADER_TENANT))
                    .channel(requestHeaders.getFirst(I18nProtocolConstants.HEADER_CHANNEL))
                    .userKey(requestHeaders.getFirst(I18nProtocolConstants.HEADER_USER_KEY))
                    .responseStatus(statusCode == null ? 200 : statusCode.value())
                    .contentType(responseHeaders.getFirst(HttpHeaders.CONTENT_TYPE))
                    .contentEncoding(contentEncoding == null ? "" : contentEncoding)
                    .appliedVersion(responseHeaders.getFirst(I18nProtocolConstants.HEADER_APPLIED))
                    .optOut(HookSkipDecider.isOptOut(requestHeaders.getFirst(I18nProtocolConstants.HEADER_OPT_OUT)))
                    .explicitLocale(explicit)
                    .userLocale(requestHeaders.getFirst("X-I18n-User-Locale"))
                    .cookieLocale(cookieLocale(requestHeaders.getFirst(HttpHeaders.COOKIE)))
                    .acceptLanguage(requestHeaders.getFirst(HttpHeaders.ACCEPT_LANGUAGE))
                    .routeDefaultLocale(requestHeaders.getFirst("X-I18n-Route-Locale"))
                    .body(body)
                    .build();
        }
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
            String name = item.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String value = item.substring(eq + 1).trim();
            if ("locale".equals(name)) {
                return value;
            }
            if ("lang".equals(name) && lang == null) {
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
                // 非法编码跳过
            }
        }
        return result;
    }
}
