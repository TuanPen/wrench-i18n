package vip.changpeng.myi18n.cases.runtime.impl;

import lombok.RequiredArgsConstructor;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.api.dto.inner.LocaleResolveResultDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformCommandDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformResultDTO;
import vip.changpeng.myi18n.cases.runtime.IMissingKeyCollector;
import vip.changpeng.myi18n.cases.runtime.ITransformCase;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.HeaderDeltaVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.LocaleContextVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.TransformResultVO;
import vip.changpeng.myi18n.domain.runtime.service.ITransformService;
import vip.changpeng.myi18n.domain.runtime.service.emergency.EmergencyFallbackPolicy;
import vip.changpeng.myi18n.domain.runtime.service.locale.ILocaleResolveService;
import vip.changpeng.myi18n.domain.runtime.service.snapshot.ISnapshotManageService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 转换用例：协议 DTO <-> 领域命令转换，配置项在此注入。
 */
@Service
@RequiredArgsConstructor
public class TransformCaseImpl implements ITransformCase {

    private final ITransformService transformService;
    private final ILocaleResolveService localeResolveService;
    private final ISnapshotManageService snapshotManageService;

    @Value("${wrench.i18n.sidecar.body.max-bytes:262144}")
    private int maxBodyBytes;
    @Value("${wrench.i18n.sidecar.transform.default-locale:zh-CN}")
    private String defaultLocale;
    @Value("${wrench.i18n.sidecar.transform.emergency-locale:en-US}")
    private String emergencyLocale;
    @Autowired(required = false)
    private MeterRegistry meterRegistry;
    @Resource
    private IMissingKeyCollector missingKeyCollector;

    @Override
    public TransformResultDTO transform(TransformCommandDTO dto) {
        TransformCommandDTO source = dto == null ? TransformCommandDTO.builder().build() : dto;
        TransformCommandEntity command = TransformCommandEntity.builder()
                .requestId(source.getRequestId())
                .route(source.getRoute())
                .tenant(source.getTenant())
                .channel(source.getChannel())
                .userKey(source.getUserKey())
                .responseStatus(source.getResponseStatus())
                .contentType(source.getContentType())
                .contentEncoding(source.getContentEncoding())
                .appliedVersion(source.getAppliedVersion())
                .optOut(Boolean.TRUE.equals(source.getOptOut()))
                .body(source.getBody())
                .maxBodyBytes(maxBodyBytes)
                .explicitLocale(source.getExplicitLocale())
                .userLocale(source.getUserLocale())
                .cookieLocale(source.getCookieLocale())
                .acceptLanguage(source.getAcceptLanguage())
                .routeDefaultLocale(source.getRouteDefaultLocale())
                .globalDefaultLocale(defaultLocale)
                .emergencyLocale(emergencyLocale)
                .build();
        TransformResultVO result = transformService.transform(command);
        recordMetrics(result);
        if (missingKeyCollector != null && result.getMissingKeys() != null
                && !result.getMissingKeys().isEmpty()) {
            missingKeyCollector.record(result.getMissingKeys());
        }
        HeaderDeltaVO delta = result.getDelta() == null ? HeaderDeltaVO.empty() : result.getDelta();
        return TransformResultDTO.builder()
                .changed(result.isChanged())
                .verdict(result.getVerdict())
                .locale(result.getLocale())
                .version(result.getVersion())
                .body(result.getBody())
                .setHeaders(new LinkedHashMap<>(delta.getSetHeaders()))
                .addVary(new ArrayList<>(delta.getAddVary()))
                .removeHeaders(new ArrayList<>(delta.getRemoveHeaders()))
                .markersResolved(result.getMarkersResolved())
                .missingCount(result.getMissingCount())
                .missingKeys(result.getMissingKeys() == null ? new ArrayList<>() : new ArrayList<>(result.getMissingKeys()))
                .resolvedKeys(result.getResolvedKeys() == null ? new ArrayList<>() : new ArrayList<>(result.getResolvedKeys()))
                .mappingHits(result.getMappingHits())
                .formatHits(result.getFormatHits())
                .ruleId(result.getRuleId())
                .ruleName(result.getRuleName())
                .mode(result.getMode())
                .namespaces(result.getNamespaces() == null ? new ArrayList<>() : new ArrayList<>(result.getNamespaces()))
                .elapsedMs(result.getElapsedMs())
                .build();
    }

    private void recordMetrics(TransformResultVO result) {
        if (meterRegistry == null || result == null) {
            return;
        }
        String verdict = result.getVerdict() == null ? "unknown" : result.getVerdict();
        meterRegistry.counter("wrench.i18n.transform", "verdict", verdict).increment();
        if (result.getMissingCount() > 0) {
            meterRegistry.counter("wrench.i18n.transform.missing").increment(result.getMissingCount());
        }
        meterRegistry.timer("wrench.i18n.transform.duration").record(result.getElapsedMs(), TimeUnit.MILLISECONDS);
    }

    @Override
    public LocaleResolveResultDTO resolveLocale(String explicitLocale, String userLocale, String cookieLocale,
                                                String acceptLanguage, String routeDefaultLocale) {
        TransformCommandEntity command = TransformCommandEntity.builder()
                .explicitLocale(explicitLocale)
                .userLocale(userLocale)
                .cookieLocale(cookieLocale)
                .acceptLanguage(acceptLanguage)
                .routeDefaultLocale(routeDefaultLocale)
                .globalDefaultLocale(defaultLocale)
                .emergencyLocale(emergencyLocale)
                .build();
        LocaleContextVO context = localeResolveService.resolve(command, snapshotManageService.current());
        if (snapshotManageService.emergencyDisabled()) {
            context = EmergencyFallbackPolicy.overrideLocale(context, command);
        }
        return LocaleResolveResultDTO.builder()
                .requested(context.getRequested())
                .resolved(context.getResolved())
                .chain(new ArrayList<>(context.getChain()))
                .direction(context.getDirection())
                .build();
    }
}
