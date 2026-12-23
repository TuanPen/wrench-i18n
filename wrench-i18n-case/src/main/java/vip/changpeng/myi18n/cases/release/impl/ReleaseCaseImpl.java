package vip.changpeng.myi18n.cases.release.impl;

import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.api.dto.admin.AuditResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.PointerResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ValidationReportDTO;
import vip.changpeng.myi18n.cases.release.IReleaseCase;
import vip.changpeng.myi18n.domain.catalog.adapter.repository.IKeyRepository;
import vip.changpeng.myi18n.domain.catalog.adapter.repository.ILocaleRegistryRepository;
import vip.changpeng.myi18n.domain.catalog.adapter.repository.INamespaceRepository;
import vip.changpeng.myi18n.domain.policy.adapter.repository.IMappingSetRepository;
import vip.changpeng.myi18n.domain.policy.adapter.repository.IRuleSetRepository;
import vip.changpeng.myi18n.domain.release.adapter.port.ISnapshotArtifactPort;
import vip.changpeng.myi18n.domain.release.adapter.repository.IActivePointerRepository;
import vip.changpeng.myi18n.domain.release.adapter.repository.IAuditRepository;
import vip.changpeng.myi18n.domain.release.adapter.repository.IReleaseRepository;
import vip.changpeng.myi18n.domain.release.model.aggregate.ActivePointerAggregate;
import vip.changpeng.myi18n.domain.release.model.aggregate.ReleaseAggregate;
import vip.changpeng.myi18n.domain.release.model.entity.AuditRecordEntity;
import vip.changpeng.myi18n.domain.release.model.entity.ReleaseValidateBackEntity;
import vip.changpeng.myi18n.domain.release.model.entity.ReleaseValidateCommandEntity;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotBuildResultVO;
import vip.changpeng.myi18n.domain.release.service.IReleaseValidateService;
import vip.changpeng.myi18n.domain.release.service.ISnapshotBuildService;
import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class ReleaseCaseImpl implements IReleaseCase {

    private static final String DEFAULT_OPERATOR = "admin";

    @Resource
    private IKeyRepository keyRepository;
    @Resource
    private ILocaleRegistryRepository localeRegistryRepository;
    @Resource
    private INamespaceRepository namespaceRepository;
    @Resource
    private IRuleSetRepository ruleSetRepository;
    @Resource
    private IMappingSetRepository mappingSetRepository;
    @Resource
    private IReleaseRepository releaseRepository;
    @Resource
    private IActivePointerRepository activePointerRepository;
    @Resource
    private IAuditRepository auditRepository;
    @Resource
    private ISnapshotArtifactPort snapshotArtifactPort;
    @Resource
    private IReleaseValidateService releaseValidateService;
    @Resource
    private ISnapshotBuildService snapshotBuildService;

    @Value("${wrench.i18n.control.release.scope:default}")
    private String scope;
    @Value("${wrench.i18n.control.release.default-locale:zh-CN}")
    private String defaultLocale;
    @Value("${wrench.i18n.control.release.max-shard-keys:5000}")
    private int maxShardKeys;
    @Value("${wrench.i18n.control.release.max-shard-bytes:524288}")
    private long maxShardBytes;
    @Value("${wrench.i18n.control.release.materialize-fallback:true}")
    private boolean materializeFallback;
    @Value("${wrench.i18n.control.release.require-reviewed:false}")
    private boolean requireReviewed;

    @Override
    public ValidationReportDTO validate() {
        ReleaseValidateBackEntity back = releaseValidateService.validate(collect());
        return ValidationReportDTO.builder()
                .passed(!back.hasErrors())
                .errors(new ArrayList<>(back.getErrors()))
                .warnings(new ArrayList<>(back.getWarnings()))
                .build();
    }

    @Override
    public ReleaseResponseDTO publish(String operator, String note) {
        String op = operatorOf(operator);
        ReleaseValidateCommandEntity command = collect();
        ReleaseValidateBackEntity report = releaseValidateService.validate(command);
        if (report.hasErrors()) {
            throw new AppException(ResponseCode.RELEASE_VALIDATION_FAILED, String.join("; ", report.getErrors()));
        }
        long version = releaseRepository.createBuilding(op, note);
        try {
            SnapshotBuildResultVO result = snapshotBuildService.build(command, version);
            releaseRepository.markReady(version, result.getManifestChecksum(), result.getShardCount(),
                    result.getKeyCount(), result.getSummaryJson());
            releaseRepository.saveShards(version, result.getShards());
            long expectedActive = activePointerRepository.find(scope)
                    .map(ActivePointerAggregate::getActiveVersion).orElse(0L);
            if (!activePointerRepository.compareAndSet(scope, expectedActive, version, op)) {
                throw new AppException(ResponseCode.POINTER_CAS_CONFLICT,
                        "active pointer changed concurrently, built version " + version + " was not activated");
            }
        } catch (RuntimeException e) {
            try {
                releaseRepository.markFailed(version, e.getMessage());
            } catch (RuntimeException ignored) {
                // 保留 BUILDING 状态即可，下次发布继续递增版本
            }
            throw e;
        }
        audit("RELEASE", String.valueOf(version), "PUBLISH", null, "{\"version\":" + version + "}", op);
        return detail(version);
    }

    @Override
    public ReleaseResponseDTO rollback(Long targetVersion, String operator) {
        String op = operatorOf(operator);
        if (targetVersion == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "targetVersion is required");
        }
        ReleaseAggregate target = releaseRepository.findByVersion(targetVersion)
                .orElseThrow(() -> new AppException(ResponseCode.RELEASE_NOT_FOUND, "release not found: " + targetVersion));
        if (!target.isReady()) {
            throw new AppException(ResponseCode.RELEASE_VALIDATION_FAILED, "release is not READY: " + targetVersion);
        }
        if (!snapshotArtifactPort.manifestExists(targetVersion)) {
            throw new AppException(ResponseCode.RELEASE_NOT_FOUND, "manifest missing for release: " + targetVersion);
        }
        long expectedActive = activePointerRepository.find(scope)
                .map(ActivePointerAggregate::getActiveVersion).orElse(0L);
        if (!activePointerRepository.compareAndSet(scope, expectedActive, targetVersion, op)) {
            throw new AppException(ResponseCode.POINTER_CAS_CONFLICT, "active pointer changed concurrently");
        }
        audit("POINTER", scope, "ROLLBACK",
                "{\"activeVersion\":" + expectedActive + "}", "{\"activeVersion\":" + targetVersion + "}", op);
        return detail(targetVersion);
    }

    @Override
    public List<ReleaseResponseDTO> list() {
        return releaseRepository.list().stream().map(this::toReleaseResponse).toList();
    }

    @Override
    public ReleaseResponseDTO detail(Long version) {
        if (version == null) {
            throw new AppException(ResponseCode.RELEASE_NOT_FOUND, "version is required");
        }
        ReleaseAggregate aggregate = releaseRepository.findByVersion(version)
                .orElseThrow(() -> new AppException(ResponseCode.RELEASE_NOT_FOUND, "release not found: " + version));
        return toReleaseResponse(aggregate);
    }

    @Override
    public PointerResponseDTO pointer() {
        ActivePointerAggregate pointer = activePointerRepository.find(scope)
                .orElseGet(() -> ActivePointerAggregate.builder()
                        .scope(scope).activeVersion(0L).emergencyDisabled(false).rowVersion(0).build());
        return toPointerResponse(pointer);
    }

    @Override
    public void emergency(boolean disabled, String operator) {
        String op = operatorOf(operator);
        if (!activePointerRepository.setEmergency(scope, disabled, op)) {
            throw new AppException(ResponseCode.NOT_FOUND, "active pointer not found: " + scope);
        }
        audit("POINTER", scope, disabled ? "EMERGENCY_DISABLE" : "EMERGENCY_ENABLE",
                null, "{\"emergencyDisabled\":" + disabled + "}", op);
    }

    @Override
    public List<AuditResponseDTO> audits(int limit) {
        return auditRepository.listRecent(limit).stream().map(a -> AuditResponseDTO.builder()
                .id(a.getId())
                .targetType(a.getTargetType())
                .targetId(a.getTargetId())
                .action(a.getAction())
                .beforeJson(a.getBeforeJson())
                .afterJson(a.getAfterJson())
                .operator(a.getOperator())
                .traceId(a.getTraceId())
                .createTime(a.getCreateTime())
                .build()).toList();
    }

    private ReleaseValidateCommandEntity collect() {
        return ReleaseValidateCommandEntity.builder()
                .scope(scope)
                .defaultLocale(LocaleTagVO.parse(defaultLocale).getTag())
                .materializeFallback(materializeFallback)
                .requireReviewed(requireReviewed)
                .maxShardKeys(maxShardKeys)
                .maxShardBytes(maxShardBytes)
                .keys(keyRepository.listForSnapshot())
                .localeRegistry(localeRegistryRepository.load())
                .namespaces(namespaceRepository.listAll())
                .ruleSet(ruleSetRepository.loadByScope(scope))
                .mappingSets(mappingSetRepository.listAll())
                .build();
    }

    private void audit(String targetType, String targetId, String action, String before, String after, String operator) {
        auditRepository.save(AuditRecordEntity.builder()
                .targetType(targetType)
                .targetId(targetId)
                .action(action)
                .beforeJson(before)
                .afterJson(after)
                .operator(operator)
                .createTime(LocalDateTime.now())
                .build());
    }

    private ReleaseResponseDTO toReleaseResponse(ReleaseAggregate a) {
        return ReleaseResponseDTO.builder()
                .version(a.getVersion())
                .status(a.getStatus() == null ? null : a.getStatus().name())
                .manifestChecksum(a.getManifestChecksum())
                .shardCount(a.getShardCount())
                .keyCount(a.getKeyCount())
                .summaryJson(a.getSummaryJson())
                .createdBy(a.getCreatedBy())
                .createTime(a.getCreateTime())
                .note(a.getNote())
                .build();
    }

    private PointerResponseDTO toPointerResponse(ActivePointerAggregate p) {
        return PointerResponseDTO.builder()
                .scope(p.getScope())
                .activeVersion(p.getActiveVersion())
                .previousVersion(p.getPreviousVersion())
                .emergencyDisabled(p.getEmergencyDisabled())
                .rowVersion(p.getRowVersion())
                .updatedBy(p.getUpdatedBy())
                .updateTime(p.getUpdateTime())
                .build();
    }

    private static String operatorOf(String operator) {
        return operator == null || operator.isBlank() ? DEFAULT_OPERATOR : operator.trim();
    }
}
