package vip.changpeng.myi18n.cases.release.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.api.dto.admin.AuditResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.PointerResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseDiffDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.TranslationChangeDTO;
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
import vip.changpeng.myi18n.domain.release.model.valobj.ArtifactRefVO;
import vip.changpeng.myi18n.domain.release.model.valobj.ShardRefVO;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotBuildResultVO;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;
import vip.changpeng.myi18n.domain.release.service.IReleaseValidateService;
import vip.changpeng.myi18n.domain.release.service.ISnapshotBuildService;
import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.GZIPInputStream;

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
    @Resource
    private ObjectMapper objectMapper;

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
    public void emergency(boolean disabled, String reason, String operator) {
        String op = operatorOf(operator);
        if (disabled && (reason == null || reason.isBlank())) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "reason is required when enabling emergency");
        }
        if (!activePointerRepository.setEmergency(scope, disabled, op)) {
            throw new AppException(ResponseCode.NOT_FOUND, "active pointer not found: " + scope);
        }
        String safeReason = reason == null ? "" : reason.trim().replace("\\", "\\\\").replace("\"", "\\\"");
        audit("POINTER", scope, disabled ? "EMERGENCY_DISABLE" : "EMERGENCY_ENABLE",
                null, "{\"emergencyDisabled\":" + disabled + ",\"reason\":\"" + safeReason + "\"}", op);
    }

    @Override
    public ReleaseDiffDTO diff(Long fromVersion, Long toVersion) {
        if (fromVersion == null || toVersion == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "from and to versions are required");
        }
        if (fromVersion.equals(toVersion)) {
            return ReleaseDiffDTO.builder().fromVersion(fromVersion).toVersion(toVersion).build();
        }
        SnapshotContent before = loadContent(fromVersion);
        SnapshotContent after = loadContent(toVersion);

        Set<String> allKeys = new TreeSet<>();
        allKeys.addAll(before.translations.keySet());
        allKeys.addAll(after.translations.keySet());
        List<String> addedKeys = new ArrayList<>();
        List<String> removedKeys = new ArrayList<>();
        List<TranslationChangeDTO> changes = new ArrayList<>();
        for (String key : allKeys) {
            Map<String, String> oldLocales = before.translations.get(key);
            Map<String, String> newLocales = after.translations.get(key);
            if (oldLocales == null) {
                addedKeys.add(key);
            } else if (newLocales == null) {
                removedKeys.add(key);
            }
            Map<String, String> oldMap = oldLocales == null ? Map.of() : oldLocales;
            Map<String, String> newMap = newLocales == null ? Map.of() : newLocales;
            Set<String> locales = new TreeSet<>();
            locales.addAll(oldMap.keySet());
            locales.addAll(newMap.keySet());
            for (String locale : locales) {
                String oldValue = oldMap.get(locale);
                String newValue = newMap.get(locale);
                if (!Objects.equals(oldValue, newValue)) {
                    changes.add(TranslationChangeDTO.builder()
                            .fullKey(key).locale(locale).before(oldValue).after(newValue).build());
                }
            }
        }

        List<String> addedMappings = new ArrayList<>();
        List<String> removedMappings = new ArrayList<>();
        List<String> changedMappings = new ArrayList<>();
        Set<String> mappingIds = new LinkedHashSet<>();
        mappingIds.addAll(before.mappingShas.keySet());
        mappingIds.addAll(after.mappingShas.keySet());
        for (String id : mappingIds) {
            String oldSha = before.mappingShas.get(id);
            String newSha = after.mappingShas.get(id);
            if (oldSha == null) {
                addedMappings.add(id);
            } else if (newSha == null) {
                removedMappings.add(id);
            } else if (!Objects.equals(oldSha, newSha)) {
                changedMappings.add(id);
            }
        }

        return ReleaseDiffDTO.builder()
                .fromVersion(fromVersion)
                .toVersion(toVersion)
                .addedKeys(addedKeys)
                .removedKeys(removedKeys)
                .translationChanges(changes)
                .rulesChanged(!Objects.equals(before.rulesSha, after.rulesSha))
                .addedMappingSets(addedMappings)
                .removedMappingSets(removedMappings)
                .changedMappingSets(changedMappings)
                .build();
    }

    private SnapshotContent loadContent(long version) {
        SnapshotContent content = new SnapshotContent();
        if (version <= 0) {
            return content;
        }
        ReleaseAggregate release = releaseRepository.findByVersion(version)
                .orElseThrow(() -> new AppException(ResponseCode.RELEASE_NOT_FOUND, "release not found: " + version));
        if (!release.isReady()) {
            throw new AppException(ResponseCode.RELEASE_VALIDATION_FAILED, "release is not READY: " + version);
        }
        byte[] manifestBytes = snapshotArtifactPort.getManifest(version);
        if (manifestBytes == null || manifestBytes.length == 0) {
            throw new AppException(ResponseCode.RELEASE_NOT_FOUND, "manifest not found: " + version);
        }
        SnapshotManifestVO manifest;
        try {
            manifest = objectMapper.readValue(manifestBytes, SnapshotManifestVO.class);
        } catch (Exception e) {
            throw new AppException(ResponseCode.RELEASE_BUILD_FAILED, "manifest decode failed: " + e.getMessage());
        }
        content.rulesSha = manifest.getRules() == null ? null : manifest.getRules().getSha256();
        if (manifest.getMappings() != null) {
            for (Map.Entry<String, ArtifactRefVO> entry : manifest.getMappings().entrySet()) {
                content.mappingShas.put(entry.getKey(), entry.getValue() == null ? null : entry.getValue().getSha256());
            }
        }
        if (manifest.getShards() != null) {
            for (ShardRefVO ref : manifest.getShards()) {
                Map<String, String> entries = readShardEntries(ref.getSha256());
                if (entries.isEmpty()) {
                    continue;
                }
                for (Map.Entry<String, String> entry : entries.entrySet()) {
                    content.translations
                            .computeIfAbsent(entry.getKey(), k -> new TreeMap<>())
                            .put(ref.getLocale(), entry.getValue());
                }
            }
        }
        return content;
    }

    private Map<String, String> readShardEntries(String sha) {
        if (sha == null || sha.isBlank()) {
            return Map.of();
        }
        byte[] blob = snapshotArtifactPort.getBlob(sha);
        if (blob == null || blob.length == 0) {
            return Map.of();
        }
        try {
            byte[] json = gunzip(blob);
            Map<String, String> entries = new LinkedHashMap<>();
            var node = objectMapper.readTree(json).path("entries");
            if (node.isObject()) {
                node.fields().forEachRemaining(entry -> entries.put(entry.getKey(), entry.getValue().asText()));
            }
            return entries;
        } catch (Exception e) {
            throw new AppException(ResponseCode.RELEASE_BUILD_FAILED, "shard decode failed: " + sha + " " + e.getMessage());
        }
    }

    private static byte[] gunzip(byte[] gz) throws Exception {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(gz));
             ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, gz.length * 2))) {
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) >= 0) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } catch (Exception e) {
            String text = new String(gz, StandardCharsets.UTF_8);
            if (text.trim().startsWith("{")) {
                return gz;
            }
            throw e;
        }
    }

    private static final class SnapshotContent {
        private final Map<String, Map<String, String>> translations = new LinkedHashMap<>();
        private final Map<String, String> mappingShas = new LinkedHashMap<>();
        private String rulesSha;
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
