package vip.changpeng.myi18n.cases.release.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.api.dto.admin.SimulateRequestDTO;
import vip.changpeng.myi18n.api.dto.admin.SimulateResultDTO;
import vip.changpeng.myi18n.api.dto.admin.SimulateSampleDTO;
import vip.changpeng.myi18n.cases.release.ISimulateCase;
import vip.changpeng.myi18n.domain.release.adapter.repository.ISimulateSampleRepository;
import vip.changpeng.myi18n.domain.release.model.entity.SimulateSampleEntity;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class SimulateCaseImpl implements ISimulateCase {

    private static final int MAX_BODY_BYTES = 1024 * 1024;
    private static final int MAX_SAMPLES = 100;

    @Resource
    private ISimulateSampleRepository sampleRepository;
    @Resource
    private ObjectMapper objectMapper;

    @Value("${wrench.i18n.control.simulate.sidecar-url:http://127.0.0.1:18080}")
    private String sidecarUrl;
    @Value("${wrench.i18n.control.simulate.timeout-ms:3000}")
    private long timeoutMs;

    @Override
    public SimulateResultDTO simulate(SimulateRequestDTO request) {
        SimulateRequestDTO payload = request == null ? SimulateRequestDTO.builder().body("").build() : request;
        if (payload.getBody() != null && payload.getBody().getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "body 超过 1MB 上限");
        }
        String base = sidecarUrl.endsWith("/") ? sidecarUrl.substring(0, sidecarUrl.length() - 1) : sidecarUrl;
        try {
            String json = objectMapper.writeValueAsString(payload);
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(Math.min(1000, timeoutMs)))
                    .build();
            HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(base + "/inner/v1/simulate"))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = client.send(httpRequest,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                throw new AppException(ResponseCode.SYSTEM_ERROR,
                        "数据面模拟失败：HTTP " + response.statusCode() + "，请确认数据面版本已同步");
            }
            return objectMapper.readValue(response.body(), SimulateResultDTO.class);
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ResponseCode.SYSTEM_ERROR,
                    "无法连接数据面模拟接口（" + base + "）：" + e.getClass().getSimpleName());
        }
    }

    @Override
    public List<SimulateSampleDTO> listSamples() {
        List<SimulateSampleDTO> result = new ArrayList<>();
        for (SimulateSampleEntity entity : sampleRepository.list(MAX_SAMPLES)) {
            result.add(toDTO(entity));
        }
        return result;
    }

    @Override
    public SimulateSampleDTO saveSample(SimulateSampleDTO sample, String operator) {
        if (sample == null || sample.getName() == null || sample.getName().isBlank()) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "name is required");
        }
        if (sample.getBody() != null && sample.getBody().getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "body 超过 1MB 上限");
        }
        SimulateSampleEntity entity = SimulateSampleEntity.builder()
                .id(sample.getId())
                .name(sample.getName().trim())
                .route(sample.getRoute())
                .contentType(sample.getContentType())
                .locale(sample.getLocale())
                .acceptLanguage(sample.getAcceptLanguage())
                .userLocale(sample.getUserLocale())
                .cookieLocale(sample.getCookieLocale())
                .routeDefaultLocale(sample.getRouteDefaultLocale())
                .optOut(Boolean.TRUE.equals(sample.getOptOut()))
                .body(sample.getBody())
                .createdBy(operator == null || operator.isBlank() ? "admin" : operator.trim())
                .createTime(LocalDateTime.now())
                .build();
        return toDTO(sampleRepository.save(entity));
    }

    @Override
    public void deleteSample(Long id) {
        if (id == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "id is required");
        }
        sampleRepository.delete(id);
    }

    private static SimulateSampleDTO toDTO(SimulateSampleEntity e) {
        return SimulateSampleDTO.builder()
                .id(e.getId())
                .name(e.getName())
                .route(e.getRoute())
                .contentType(e.getContentType())
                .locale(e.getLocale())
                .acceptLanguage(e.getAcceptLanguage())
                .userLocale(e.getUserLocale())
                .cookieLocale(e.getCookieLocale())
                .routeDefaultLocale(e.getRouteDefaultLocale())
                .optOut(Boolean.TRUE.equals(e.getOptOut()))
                .body(e.getBody())
                .createdBy(e.getCreatedBy())
                .createTime(e.getCreateTime())
                .build();
    }
}
