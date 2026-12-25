package vip.changpeng.myi18n.domain.runtime.service.snapshot;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.domain.policy.model.aggregate.MappingSetAggregate;
import vip.changpeng.myi18n.domain.policy.model.aggregate.RuleSetAggregate;
import vip.changpeng.myi18n.domain.release.model.valobj.ArtifactRefVO;
import vip.changpeng.myi18n.domain.release.model.valobj.ShardRefVO;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IShardLoaderPort;
import vip.changpeng.myi18n.domain.runtime.adapter.port.ISnapshotDecodePort;
import vip.changpeng.myi18n.domain.runtime.adapter.port.ISnapshotDistributionPort;
import vip.changpeng.myi18n.domain.runtime.adapter.repository.ISnapshotCacheRepository;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotPointerVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotStateVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.SnapshotSyncOptionsVO;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 快照同步管理：指针比对 → 按 sha256 补拉缺失 blob → 校验 → 编译索引 → 原子替换。
 * 失败保留旧快照；只有指针与内容都就绪才切换。
 */
@Service
@RequiredArgsConstructor
public class SnapshotManageServiceImpl implements ISnapshotManageService {

    private static final long DEFAULT_MEMORY_BUDGET = 512L * 1024 * 1024;

    private final ISnapshotDistributionPort distributionPort;
    private final ISnapshotCacheRepository cacheRepository;
    private final ISnapshotDecodePort decodePort;
    private final ISnapshotCompileService compileService;

    private final Object lock = new Object();
    private volatile CompiledSnapshotAggregate current;
    private volatile boolean emergencyDisabled;
    private volatile String manifestChecksum = "";
    private volatile String lastRefreshAt = "";
    private volatile String lastError = "";

    @Override
    public CompiledSnapshotAggregate current() {
        return current;
    }

    @Override
    public boolean emergencyDisabled() {
        return emergencyDisabled;
    }

    @Override
    public SnapshotStateVO state() {
        CompiledSnapshotAggregate snapshot = current;
        if (snapshot == null) {
            return SnapshotStateVO.builder()
                    .ready(false)
                    .version(0)
                    .emergencyDisabled(emergencyDisabled)
                    .lastRefreshAt(lastRefreshAt)
                    .lastError(lastError)
                    .build();
        }
        SnapshotManifestVO manifest = snapshot.getManifest();
        int shardCount = manifest == null || manifest.getShards() == null ? 0 : manifest.getShards().size();
        int keyCount = 0;
        if (manifest != null && manifest.getShards() != null) {
            for (ShardRefVO ref : manifest.getShards()) {
                keyCount += ref.getKeyCount() == null ? 0 : ref.getKeyCount();
            }
        }
        return SnapshotStateVO.builder()
                .ready(true)
                .version(snapshot.getVersion())
                .emergencyDisabled(emergencyDisabled)
                .defaultLocale(snapshot.getDefaultLocale())
                .manifestChecksum(manifestChecksum)
                .shardCount(shardCount)
                .keyCount(keyCount)
                .ruleCount(snapshot.ruleCount())
                .mappingSetCount(snapshot.mappingSetCount())
                .loadedShardCount(snapshot.loadedShardCount())
                .lastRefreshAt(lastRefreshAt)
                .lastError(lastError)
                .build();
    }

    @Override
    public void refresh(SnapshotSyncOptionsVO options) {
        long memoryBudget = options == null || options.getMemoryBudgetBytes() <= 0
                ? DEFAULT_MEMORY_BUDGET : options.getMemoryBudgetBytes();
        int retention = options == null || options.getRetentionVersions() <= 0
                ? 5 : options.getRetentionVersions();
        synchronized (lock) {
            try {
                if (current == null) {
                    tryLoadFromCache(memoryBudget, options);
                }
                String targetScope = options == null || options.getScope() == null || options.getScope().isBlank()
                        ? "default" : options.getScope().trim();
                SnapshotPointerVO pointer = distributionPort.fetchPointer(targetScope);
                if (pointer.getScope() != null && !pointer.getScope().isBlank()
                        && !targetScope.equals(pointer.getScope())) {
                    throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED,
                            "pointer scope mismatch: expected " + targetScope + " but was " + pointer.getScope());
                }
                if (pointer == null) {
                    throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "pointer not found");
                }
                long version = pointer.activeVersionOrZero();
                boolean emergency = pointer.isEmergency();
                if (version <= 0) {
                    this.emergencyDisabled = emergency;
                    cacheRepository.writePointer(pointer);
                    touchSuccess(null);
                    return;
                }
                if (sameSnapshot(current, manifestChecksum, version, pointer.getManifestChecksum())) {
                    this.emergencyDisabled = emergency;
                    cacheRepository.writePointer(pointer);
                    touchSuccess(pointer.getManifestChecksum());
                    return;
                }
                byte[] manifestBytes = distributionPort.fetchManifest(version);
                if (manifestBytes == null || manifestBytes.length == 0) {
                    throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED,
                            "manifest not found for version " + version);
                }
                if (pointer.getManifestChecksum() != null && !pointer.getManifestChecksum().isBlank()) {
                    String expected = stripPrefix(pointer.getManifestChecksum());
                    String actual = sha256Hex(manifestBytes);
                    if (!actual.equalsIgnoreCase(expected)) {
                        throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED,
                                "manifest checksum mismatch for version " + version);
                    }
                }
                SnapshotManifestVO manifest = decodePort.decodeManifest(manifestBytes);
                if (manifest == null) {
                    throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "manifest decode failed");
                }
                if (manifest.getVersion() != null && manifest.getVersion() != version) {
                    throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED,
                            "manifest version mismatch: expected " + version + " but was " + manifest.getVersion());
                }
                for (String sha : collectShas(manifest)) {
                    ensureBlob(sha);
                }
                cacheRepository.writeManifest(version, manifestBytes);
                RuleSetAggregate rules = readRules(manifest);
                List<MappingSetAggregate> mappings = readMappings(manifest);
                CompiledSnapshotAggregate snapshot = compileService.compile(version, manifest, rules, mappings,
                        new CacheFirstShardLoader(), memoryBudget);
                preload(snapshot, options);
                this.current = snapshot;
                this.emergencyDisabled = emergency;
                cacheRepository.writePointer(pointer);
                touchSuccess(pointer.getManifestChecksum());
                try {
                    cacheRepository.cleanup(retention, version);
                } catch (RuntimeException ignored) {
                    // 清理失败不影响当前快照生效
                }
            } catch (RuntimeException e) {
                this.lastError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                throw e;
            }
        }
    }

    private void tryLoadFromCache(long memoryBudget, SnapshotSyncOptionsVO options) {
        try {
            SnapshotPointerVO pointer = cacheRepository.readPointer();
            if (pointer == null || pointer.activeVersionOrZero() <= 0) {
                return;
            }
            String targetScope = options == null || options.getScope() == null || options.getScope().isBlank()
                    ? "default" : options.getScope().trim();
            if (pointer.getScope() != null && !pointer.getScope().isBlank()
                    && !targetScope.equals(pointer.getScope())) {
                return;
            }
            long version = pointer.activeVersionOrZero();
            byte[] manifestBytes = cacheRepository.readManifest(version);
            if (manifestBytes == null || manifestBytes.length == 0) {
                return;
            }
            SnapshotManifestVO manifest = decodePort.decodeManifest(manifestBytes);
            if (manifest == null) {
                return;
            }
            for (String sha : collectShas(manifest)) {
                if (!cacheRepository.hasBlob(sha)) {
                    return;
                }
            }
            RuleSetAggregate rules = readRules(manifest);
            List<MappingSetAggregate> mappings = readMappings(manifest);
            CompiledSnapshotAggregate snapshot = compileService.compile(version, manifest, rules, mappings,
                    new CacheFirstShardLoader(), memoryBudget);
            preload(snapshot, options);
            this.current = snapshot;
            this.emergencyDisabled = pointer.isEmergency();
            this.manifestChecksum = pointer.getManifestChecksum() == null ? "" : pointer.getManifestChecksum();
            this.lastRefreshAt = LocalDateTime.now().toString();
        } catch (RuntimeException ignored) {
            // 本地缓存不完整时交给后续从分发接口补齐
        }
    }

    private static void preload(CompiledSnapshotAggregate snapshot, SnapshotSyncOptionsVO options) {
        if (snapshot == null || options == null) {
            return;
        }
        snapshot.preload(options.getPreloadNamespaces(), options.getPreloadLocales());
    }

    private static Set<String> collectShas(SnapshotManifestVO manifest) {
        Set<String> shas = new LinkedHashSet<>();
        if (manifest.getRules() != null) {
            addSha(shas, manifest.getRules());
        }
        if (manifest.getMappings() != null) {
            for (ArtifactRefVO ref : manifest.getMappings().values()) {
                addSha(shas, ref);
            }
        }
        if (manifest.getShards() != null) {
            for (ShardRefVO ref : manifest.getShards()) {
                if (ref.getSha256() != null && !ref.getSha256().isBlank()) {
                    shas.add(ref.getSha256());
                }
            }
        }
        return shas;
    }

    private static void addSha(Set<String> shas, ArtifactRefVO ref) {
        if (ref != null && ref.getSha256() != null && !ref.getSha256().isBlank()) {
            shas.add(ref.getSha256());
        }
    }

    private void ensureBlob(String sha) {
        if (cacheRepository.hasBlob(sha)) {
            return;
        }
        byte[] gz = distributionPort.fetchBlob(sha);
        if (gz == null || gz.length == 0) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "blob not found: " + sha);
        }
        String actual = sha256Hex(gz);
        if (!actual.equalsIgnoreCase(sha)) {
            throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "blob checksum mismatch: " + sha);
        }
        cacheRepository.writeBlob(sha, gz);
    }

    private RuleSetAggregate readRules(SnapshotManifestVO manifest) {
        ArtifactRefVO rulesRef = manifest.getRules();
        if (rulesRef == null || rulesRef.getSha256() == null || rulesRef.getSha256().isBlank()) {
            return RuleSetAggregate.builder().scope("default").build();
        }
        byte[] gz = readBlobOrThrow(rulesRef.getSha256());
        RuleSetAggregate rules = decodePort.decodeRules(gz);
        return rules == null ? RuleSetAggregate.builder().scope("default").build() : rules;
    }

    private List<MappingSetAggregate> readMappings(SnapshotManifestVO manifest) {
        List<MappingSetAggregate> result = new ArrayList<>();
        if (manifest.getMappings() == null || manifest.getMappings().isEmpty()) {
            return result;
        }
        for (Map.Entry<String, ArtifactRefVO> entry : manifest.getMappings().entrySet()) {
            ArtifactRefVO ref = entry.getValue();
            if (ref == null || ref.getSha256() == null || ref.getSha256().isBlank()) {
                continue;
            }
            byte[] gz = readBlobOrThrow(ref.getSha256());
            MappingSetAggregate set = decodePort.decodeMappingSet(gz);
            if (set != null) {
                if (set.getId() == null) {
                    set.setId(entry.getKey());
                }
                result.add(set);
            }
        }
        return result;
    }

    private byte[] readBlobOrThrow(String sha) {
        byte[] gz = cacheRepository.readBlob(sha);
        if (gz == null) {
            gz = distributionPort.fetchBlob(sha);
            if (gz == null || gz.length == 0) {
                throw new AppException(ResponseCode.SNAPSHOT_LOAD_FAILED, "blob not found: " + sha);
            }
            cacheRepository.writeBlob(sha, gz);
        }
        return gz;
    }

    private void touchSuccess(String checksum) {
        this.lastRefreshAt = LocalDateTime.now().toString();
        this.lastError = "";
        if (checksum != null) {
            this.manifestChecksum = checksum;
        }
    }

    static boolean sameSnapshot(CompiledSnapshotAggregate current, String currentChecksum, long version,
                                String pointerChecksum) {
        if (current == null || current.getVersion() != version) {
            return false;
        }
        if (pointerChecksum == null || pointerChecksum.isBlank()) {
            return true;
        }
        return currentChecksum != null && !currentChecksum.isBlank()
                && stripPrefix(currentChecksum).equalsIgnoreCase(stripPrefix(pointerChecksum));
    }

    private static String stripPrefix(String checksum) {
        String value = checksum.trim();
        return value.startsWith("sha256:") ? value.substring("sha256:".length()) : value;
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * 分片惰性加载：先读本地磁盘缓存，缺失时才从分发接口补拉一次并落盘。
     */
    private final class CacheFirstShardLoader implements IShardLoaderPort {

        @Override
        public Map<String, String> load(ShardRefVO ref) {
            byte[] gz = ref == null || ref.getSha256() == null ? null : cacheRepository.readBlob(ref.getSha256());
            if (gz == null) {
                gz = readBlobOrThrow(ref.getSha256());
            }
            Map<String, String> entries = decodePort.decodeShardEntries(gz);
            return entries == null ? new LinkedHashMap<>() : entries;
        }
    }
}
