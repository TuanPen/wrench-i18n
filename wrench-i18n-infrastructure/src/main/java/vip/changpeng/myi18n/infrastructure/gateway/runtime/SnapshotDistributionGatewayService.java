package vip.changpeng.myi18n.infrastructure.gateway.runtime;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.infrastructure.config.SidecarProperties;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.Semaphore;

/**
 * 访问控制面分发接口的 HTTP 网关：带连接/读取超时与并发限制。
 */
@Service
@RequiredArgsConstructor
public class SnapshotDistributionGatewayService {

    private final SidecarProperties properties;

    private volatile HttpClient httpClient;
    private volatile Semaphore semaphore;

    /**
     * @return 响应字节；404 返回 null
     */
    public byte[] getBytes(String pathAndQuery) {
        Semaphore permits = semaphore();
        boolean acquired = permits.tryAcquire();
        if (!acquired) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "distribution concurrency limit reached");
        }
        try {
            SidecarProperties.Distribution cfg = properties.getDistribution();
            String base = cfg.getBaseUrl() == null ? "" : cfg.getBaseUrl().replaceAll("/+$", "");
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + pathAndQuery))
                    .GET()
                    .timeout(Duration.ofMillis(cfg.getReadTimeoutMs() == null ? 3000 : cfg.getReadTimeoutMs()));
            String token = properties.getInternalToken();
            if (token != null && !token.isBlank()) {
                builder.header("X-Internal-Token", token);
            }
            HttpResponse<byte[]> response = client().send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status == 200) {
                return response.body();
            }
            if (status == 404) {
                return null;
            }
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED,
                    "distribution returned HTTP " + status + " for " + pathAndQuery);
        } catch (AppException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "distribution request interrupted");
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "distribution request failed: " + reason);
        } finally {
            permits.release();
        }
    }

    private HttpClient client() {
        HttpClient local = httpClient;
        if (local == null) {
            synchronized (this) {
                local = httpClient;
                if (local == null) {
                    SidecarProperties.Distribution cfg = properties.getDistribution();
                    Duration connect = Duration.ofMillis(cfg.getConnectTimeoutMs() == null ? 200 : cfg.getConnectTimeoutMs());
                    local = HttpClient.newBuilder()
                            .connectTimeout(connect)
                            .version(HttpClient.Version.HTTP_1_1)
                            .build();
                    httpClient = local;
                }
            }
        }
        return local;
    }

    private Semaphore semaphore() {
        Semaphore local = semaphore;
        if (local == null) {
            synchronized (this) {
                local = semaphore;
                if (local == null) {
                    Integer max = properties.getDistribution().getMaxConcurrency();
                    local = new Semaphore(max == null || max <= 0 ? 4 : max);
                    semaphore = local;
                }
            }
        }
        return local;
    }
}
