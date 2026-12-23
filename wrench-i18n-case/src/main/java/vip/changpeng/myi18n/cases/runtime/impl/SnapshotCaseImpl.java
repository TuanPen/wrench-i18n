package vip.changpeng.myi18n.cases.runtime.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.api.dto.inner.SidecarStatusDTO;
import vip.changpeng.myi18n.cases.runtime.ISnapshotCase;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotStateVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotSyncOptionsVO;
import vip.changpeng.myi18n.domain.runtime.service.snapshot.ISnapshotManageService;

/**
 * 快照同步用例：从配置读取内存预算与保留版本数，驱动数据面同步并向上暴露状态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SnapshotCaseImpl implements ISnapshotCase {

    private final ISnapshotManageService snapshotManageService;

    @Value("${wrench.i18n.sidecar.instance-id:local}")
    private String instanceId;
    @Value("${wrench.i18n.sidecar.index.memory-budget-mb:512}")
    private int memoryBudgetMb;
    @Value("${wrench.i18n.sidecar.index.retention-versions:5}")
    private int retentionVersions;

    @Override
    public SidecarStatusDTO status() {
        SnapshotStateVO state = snapshotManageService.state();
        return SidecarStatusDTO.builder()
                .instanceId(instanceId)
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
        SnapshotSyncOptionsVO options = SnapshotSyncOptionsVO.builder()
                .memoryBudgetBytes(Math.max(1, memoryBudgetMb) * 1024L * 1024L)
                .retentionVersions(retentionVersions)
                .build();
        try {
            snapshotManageService.refresh(options);
        } catch (RuntimeException e) {
            log.warn("snapshot refresh failed, keep current version: {}", e.getMessage());
        }
    }
}
