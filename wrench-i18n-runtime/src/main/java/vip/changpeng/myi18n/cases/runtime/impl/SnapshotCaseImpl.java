package vip.changpeng.myi18n.cases.runtime.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.api.dto.inner.SidecarStatusDTO;
import vip.changpeng.myi18n.cases.runtime.ISnapshotCase;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotStateVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotSyncOptionsVO;
import vip.changpeng.myi18n.domain.runtime.service.snapshot.ISnapshotManageService;

import java.util.List;

/**
 * 快照同步用例：从配置读取内存预算与保留版本数，驱动数据面同步并向上暴露状态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SnapshotCaseImpl implements ISnapshotCase, InitializingBean {

    private final ISnapshotManageService snapshotManageService;
    private final Environment environment;

    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    @Value("${wrench.i18n.sidecar.instance-id:local}")
    private String instanceId;
    @Value("${wrench.i18n.sidecar.release-scope:default}")
    private String releaseScope;
    @Value("${wrench.i18n.sidecar.index.memory-budget-mb:512}")
    private int memoryBudgetMb;
    @Value("${wrench.i18n.sidecar.index.retention-versions:5}")
    private int retentionVersions;

    @Override
    public SidecarStatusDTO status() {
        SnapshotStateVO state = snapshotManageService.state();
        return SidecarStatusDTO.builder()
                .instanceId(instanceId)
                .scope(releaseScope == null || releaseScope.isBlank() ? "default" : releaseScope.trim())
                .ready(state.isReady())
                .version(state.getVersion())
                .emergencyDisabled(state.isEmergencyDisabled())
                .defaultLocale(state.getDefaultLocale())
                .manifestChecksum(state.getManifestChecksum())
                .shardCount(state.getShardCount())
                .keyCount(state.getKeyCount())
                .ruleCount(state.getRuleCount())
                .mappingSetCount(state.getMappingSetCount())
                .loadedShardCount(state.getLoadedShardCount())
                .lastRefreshAt(state.getLastRefreshAt())
                .lastError(state.getLastError())
                .build();
    }

    @Override
    public void refresh() {
        long start = System.nanoTime();
        SnapshotSyncOptionsVO options = SnapshotSyncOptionsVO.builder()
                .scope(releaseScope == null || releaseScope.isBlank() ? "default" : releaseScope.trim())
                .memoryBudgetBytes(Math.max(1, memoryBudgetMb) * 1024L * 1024L)
                .retentionVersions(retentionVersions)
                .preloadNamespaces(preloadList("wrench.i18n.sidecar.index.preload-namespaces"))
                .preloadLocales(preloadList("wrench.i18n.sidecar.index.preload-locales"))
                .build();
        try {
            snapshotManageService.refresh(options);
            if (meterRegistry != null) {
                meterRegistry.counter("wrench.i18n.snapshot.refresh", "result", "success").increment();
                meterRegistry.timer("wrench.i18n.snapshot.refresh.duration")
                        .record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
            }
        } catch (RuntimeException e) {
            if (meterRegistry != null) {
                meterRegistry.counter("wrench.i18n.snapshot.refresh", "result", "failure").increment();
            }
            log.warn("snapshot refresh failed, keep current version: {}", e.getMessage());
        }
    }

    @Override
    public void afterPropertiesSet() {
        if (meterRegistry == null) {
            return;
        }
        Gauge.builder("wrench.i18n.snapshot.ready", snapshotManageService,
                service -> service.state().isReady() ? 1 : 0).register(meterRegistry);
        Gauge.builder("wrench.i18n.snapshot.version", snapshotManageService,
                service -> service.state().getVersion()).register(meterRegistry);
        Gauge.builder("wrench.i18n.snapshot.emergency", snapshotManageService,
                service -> service.state().isEmergencyDisabled() ? 1 : 0).register(meterRegistry);
        Gauge.builder("wrench.i18n.snapshot.loaded_shards", snapshotManageService,
                service -> service.state().getLoadedShardCount()).register(meterRegistry);
    }

    private List<String> preloadList(String key) {
        return Binder.get(environment).bind(key, Bindable.listOf(String.class)).orElse(List.of())
                .stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }
}
