package vip.changpeng.myi18n.hook.core;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.api.dto.inner.TransformCommandDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformResultDTO;
import vip.changpeng.myi18n.hook.config.HookProperties;

import java.net.InetSocketAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HookClientTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private HookClient client(int port, int threshold, long openMs, int readTimeoutMs) {
        HookProperties properties = new HookProperties();
        properties.setSidecarUrl("http://127.0.0.1:" + port);
        properties.setReadTimeoutMs(readTimeoutMs);
        properties.setCircuitBreakerThreshold(threshold);
        properties.setCircuitBreakerOpenMs(openMs);
        return new HookClient(properties);
    }

    private static TransformCommandDTO command() {
        return TransformCommandDTO.builder()
                .requestId("req-1")
                .route("/api/order/detail")
                .tenant("t1")
                .channel("web")
                .userKey("u1")
                .responseStatus(200)
                .contentType("application/json; charset=UTF-8")
                .appliedVersion("")
                .acceptLanguage("en-US,en;q=0.9")
                .body("{\"a\":\"$i18n{order.a.b}\"}".getBytes(StandardCharsets.UTF_8))
                .build();
    }

    @Test
    void mapsRequestAndDecodesResponse() throws Exception {
        AtomicReference<String> bodyRef = new AtomicReference<>();
        AtomicReference<String> routeRef = new AtomicReference<>();
        AtomicReference<String> langRef = new AtomicReference<>();
        AtomicReference<String> statusRef = new AtomicReference<>();
        AtomicReference<String> contentTypeRef = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/inner/v1/transform", exchange -> {
            bodyRef.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            routeRef.set(exchange.getRequestHeaders().getFirst("X-I18n-Route"));
            langRef.set(exchange.getRequestHeaders().getFirst("Accept-Language"));
            statusRef.set(exchange.getRequestHeaders().getFirst("X-I18n-Resp-Status"));
            contentTypeRef.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            String delta = URLEncoder.encode("{\"set\":{\"Content-Language\":\"en-US\",\"X-I18n-Applied\":\"3\"},"
                    + "\"addVary\":[\"Accept-Language\",\"X-Locale\"],\"remove\":[\"ETag\",\"Content-MD5\"]}",
                    StandardCharsets.UTF_8);
            byte[] out = "{\"a\":\"Hi\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/octet-stream");
            exchange.getResponseHeaders().add("X-I18n-Changed", "true");
            exchange.getResponseHeaders().add("X-I18n-Verdict", "hit");
            exchange.getResponseHeaders().add("X-I18n-Locale", "en-US");
            exchange.getResponseHeaders().add("X-I18n-Version", "3");
            exchange.getResponseHeaders().add("X-I18n-Delta", delta);
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
        HookClient client = client(server.getAddress().getPort(), 5, 1000, 500);

        TransformResultDTO result = client.transform(command()).get(3, TimeUnit.SECONDS);

        assertTrue(result.isChanged());
        assertEquals("hit", result.getVerdict());
        assertEquals("en-US", result.getLocale());
        assertEquals("3", result.getVersion());
        assertEquals("{\"a\":\"Hi\"}", new String(result.getBody(), StandardCharsets.UTF_8));
        assertEquals("en-US", result.getSetHeaders().get("Content-Language"));
        assertEquals("3", result.getSetHeaders().get("X-I18n-Applied"));
        assertTrue(result.getAddVary().contains("X-Locale"));
        assertTrue(result.getRemoveHeaders().contains("ETag"));
        assertEquals("{\"a\":\"$i18n{order.a.b}\"}", bodyRef.get());
        assertEquals("/api/order/detail", routeRef.get());
        assertEquals("en-US,en;q=0.9", langRef.get());
        assertEquals("200", statusRef.get());
        assertEquals("application/octet-stream", contentTypeRef.get());
    }

    @Test
    void missReturnsUnchanged() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/inner/v1/transform", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().add("X-I18n-Changed", "false");
            exchange.getResponseHeaders().add("X-I18n-Verdict", "miss");
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        HookClient client = client(server.getAddress().getPort(), 5, 1000, 500);

        TransformResultDTO result = client.transform(command()).get(3, TimeUnit.SECONDS);
        assertFalse(result.isChanged());
        assertEquals("miss", result.getVerdict());
    }

    @Test
    void failuresPassThroughAndCircuitBreakerOpens() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/inner/v1/transform", exchange -> {
            hits.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.start();
        HookClient client = client(server.getAddress().getPort(), 2, 5000, 500);

        TransformResultDTO first = client.transform(command()).get(3, TimeUnit.SECONDS);
        TransformResultDTO second = client.transform(command()).get(3, TimeUnit.SECONDS);
        TransformResultDTO third = client.transform(command()).get(3, TimeUnit.SECONDS);

        assertFalse(first.isChanged());
        assertEquals("degraded", first.getVerdict());
        assertFalse(second.isChanged());
        assertFalse(third.isChanged());
        assertEquals(2, hits.get());
    }

    @Test
    void timeoutPassesThrough() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/inner/v1/transform", exchange -> {
            exchange.getRequestBody().readAllBytes();
            try {
                Thread.sleep(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        HookClient client = client(server.getAddress().getPort(), 5, 1000, 50);

        TransformResultDTO result = client.transform(command()).get(3, TimeUnit.SECONDS);
        assertFalse(result.isChanged());
        assertEquals("degraded", result.getVerdict());
    }

    @Test
    void sendsInternalTokenWhenConfigured() throws Exception {
        AtomicReference<String> tokenRef = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/inner/v1/transform", exchange -> {
            tokenRef.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().add("X-I18n-Changed", "false");
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        HookProperties properties = new HookProperties();
        properties.setSidecarUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setReadTimeoutMs(500);
        properties.setInternalToken("hook-secret");
        new HookClient(properties).transform(command()).get(3, TimeUnit.SECONDS);
        assertEquals("hook-secret", tokenRef.get());
    }
}
