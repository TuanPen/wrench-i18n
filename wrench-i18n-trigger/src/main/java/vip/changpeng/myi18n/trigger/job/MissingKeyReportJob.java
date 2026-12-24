package vip.changpeng.myi18n.trigger.job;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.api.constant.I18nProtocolConstants;
import vip.changpeng.myi18n.api.dto.inner.MissingKeyReportDTO;
import vip.changpeng.myi18n.cases.runtime.IMissingKeyCollector;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/**
 * 缺失词条上报：把本实例累计的缺词计数批量上报控制台，成功后再扣减本地计数。
 */
@Slf4j
@Component
public class MissingKeyReportJob {

    @Resource
    private IMissingKeyCollector collector;
    @Resource
    private ObjectMapper objectMapper;

    @Value("${wrench.i18n.sidecar.missing-report.enabled:true}")
    private boolean enabled;
    @Value("${wrench.i18n.sidecar.distribution.base-url:http://127.0.0.1:8080}")
    private String baseUrl;
    @Value("${wrench.i18n.sidecar.internal-token:}")
    private String internalToken;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(1))
            .build();

    @Scheduled(initialDelay = 15000, fixedDelayString = "${wrench.i18n.sidecar.missing-report.interval-ms:15000}")
    public void report() {
        if (!enabled) {
            return;
        }
        List<MissingKeyReportDTO> items = collector.snapshot();
        if (items.isEmpty()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(items);
            String url = (baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl)
                    + "/inner/v1/distribution/missing-keys";
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(2))
                    .header("Content-Type", "application/json")
                    .header(I18nProtocolConstants.HEADER_INTERNAL_TOKEN, internalToken == null ? "" : internalToken)
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() / 100 == 2) {
                collector.ack(items);
            } else {
                log.debug("missing key report rejected: status={}", response.statusCode());
            }
        } catch (Exception e) {
            log.debug("missing key report failed: {}", e.getMessage());
        }
    }
}
