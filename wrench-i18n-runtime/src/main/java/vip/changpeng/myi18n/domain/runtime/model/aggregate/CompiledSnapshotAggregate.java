package vip.changpeng.myi18n.domain.runtime.model.aggregate;

import lombok.Getter;
import vip.changpeng.myi18n.domain.policy.model.aggregate.MappingSetAggregate;
import vip.changpeng.myi18n.domain.policy.model.aggregate.RuleSetAggregate;
import vip.changpeng.myi18n.domain.policy.model.entity.RuleEntity;
import vip.changpeng.myi18n.domain.release.model.valobj.ShardRefVO;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IShardLoaderPort;
import vip.changpeng.myi18n.domain.runtime.model.valobj.CompiledShardVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.CompiledTemplateVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.MappingIndexVO;
import vip.changpeng.myi18n.domain.shared.model.valobj.ShardBucketRule;
import vip.changpeng.myi18n.domain.catalog.model.valobj.MissingPolicyEnumVO;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 只读快照聚合：版本元数据不可变，分片索引按内存预算 LRU 惰性加载。
 */
public final class CompiledSnapshotAggregate {

    private static final long DEFAULT_MEMORY_BUDGET = 512L * 1024 * 1024;

    private final long version;
    private final SnapshotManifestVO manifest;
    private final RuleSetAggregate ruleSet;
    private final Map<String, MappingIndexVO> mappingIndexes;
    private final Set<String> locales;
    private final Map<String, Integer> bucketCounts;
    private final Map<String, String> namespaceMissingPolicies;
    private final Set<String> embeddedMarkerNamespaces;
    private final Map<String, ShardRefVO> shardRefs;
    private final IShardLoaderPort shardLoader;
    private final long memoryBudgetBytes;

    private final Map<String, CompiledShardVO> shardCache = new LinkedHashMap<>(16, 0.75f, true);
    private long cachedBytes;

    private CompiledSnapshotAggregate(long version, SnapshotManifestVO manifest, RuleSetAggregate ruleSet,
                                      List<MappingSetAggregate> mappingSets, IShardLoaderPort shardLoader,
                                      long memoryBudgetBytes) {
        this.version = version;
        this.manifest = manifest;
        this.ruleSet = ruleSet == null ? RuleSetAggregate.builder().scope("default").build() : ruleSet;
        this.locales = Collections.unmodifiableSet(new LinkedHashSet<>(
                manifest == null || manifest.getLocales() == null ? List.of() : manifest.getLocales()));
        this.bucketCounts = Collections.unmodifiableMap(new LinkedHashMap<>(
                manifest == null || manifest.getBucketCounts() == null ? Map.of() : manifest.getBucketCounts()));
        this.namespaceMissingPolicies = Collections.unmodifiableMap(new LinkedHashMap<>(
                manifest == null || manifest.getNamespaceMissingPolicies() == null
                        ? Map.of() : manifest.getNamespaceMissingPolicies()));
        this.embeddedMarkerNamespaces = new LinkedHashSet<>();
        if (manifest != null && manifest.getEmbeddedMarkerNamespaces() != null) {
            manifest.getEmbeddedMarkerNamespaces().forEach((k, v) -> {
                if (Boolean.TRUE.equals(v)) {
                    embeddedMarkerNamespaces.add(k);
                }
            });
        }
        this.shardRefs = new LinkedHashMap<>();
        if (manifest != null && manifest.getShards() != null) {
            for (ShardRefVO ref : manifest.getShards()) {
                shardRefs.put(shardKey(ref.getNamespace(), ref.getLocale(), ref.getBucket()), ref);
            }
        }
        this.shardLoader = shardLoader;
        this.memoryBudgetBytes = memoryBudgetBytes > 0 ? memoryBudgetBytes : DEFAULT_MEMORY_BUDGET;

        Map<String, MappingIndexVO> indexes = new LinkedHashMap<>();
        if (mappingSets != null) {
            for (MappingSetAggregate set : mappingSets) {
                if (set != null && !Boolean.FALSE.equals(set.getEnabled())) {
                    indexes.put(set.getId(), MappingIndexVO.of(set));
                }
            }
        }
        this.mappingIndexes = Collections.unmodifiableMap(indexes);
    }

    public static CompiledSnapshotAggregate compile(long version, SnapshotManifestVO manifest,
                                                    RuleSetAggregate ruleSet,
                                                    List<MappingSetAggregate> mappingSets,
                                                    IShardLoaderPort shardLoader,
                                                    long memoryBudgetBytes) {
        return new CompiledSnapshotAggregate(version, manifest, ruleSet, mappingSets, shardLoader, memoryBudgetBytes);
    }

    public long getVersion() {
        return version;
    }

    public SnapshotManifestVO getManifest() {
        return manifest;
    }

    public RuleSetAggregate getRuleSet() {
        return ruleSet;
    }

    public Set<String> getLocales() {
        return locales;
    }

    public String getDefaultLocale() {
        return manifest == null ? null : manifest.getDefaultLocale();
    }

    public boolean hasLocale(String locale) {
        return locale != null && locales.contains(locale);
    }

    public List<RuleEntity> orderedRules() {
        return ruleSet == null ? List.of() : ruleSet.orderedEnabledRules();
    }

    public MappingIndexVO mappingIndex(String setId) {
        return setId == null ? null : mappingIndexes.get(setId);
    }

    public int mappingSetCount() {
        return mappingIndexes.size();
    }

    public int ruleCount() {
        return ruleSet == null || ruleSet.getRules() == null ? 0 : ruleSet.getRules().size();
    }

    public MissingPolicyEnumVO missingPolicyOf(String namespace) {
        String value = namespaceMissingPolicies.get(namespace);
        if (value == null || value.isBlank()) {
            return MissingPolicyEnumVO.DEFAULT_LOCALE;
        }
        try {
            return MissingPolicyEnumVO.valueOf(value);
        } catch (IllegalArgumentException e) {
            return MissingPolicyEnumVO.DEFAULT_LOCALE;
        }
    }

    public boolean embeddedMarkerEnabled(String namespace) {
        return embeddedMarkerNamespaces.contains(namespace);
    }

    /**
     * 按 (namespace, locale, bucket=hash(module)%bucketCount) 查模板；分片不在内存时按需复载。
     */
    public CompiledTemplateVO findTemplate(String namespace, String module, String fullKey, String locale) {
        if (namespace == null || module == null || fullKey == null || locale == null) {
            return null;
        }
        int bucketCount = bucketCounts.getOrDefault(namespace, 1);
        int bucket = ShardBucketRule.bucketOf(module, bucketCount);
        CompiledShardVO shard = shard(namespace, locale, bucket);
        return shard == null || shard.getTemplates() == null ? null : shard.getTemplates().get(fullKey);
    }

    public int loadedShardCount() {
        synchronized (shardCache) {
            return shardCache.size();
        }
    }

    /**
     * 按配置预热分片：namespace/locale 为空表示不限制对应维度；两个列表都为空时不做预热。
     * 返回本次实际加载成功的分片数。
     */
    public int preload(List<String> preloadNamespaces, List<String> preloadLocales) {
        boolean hasNamespaceFilter = preloadNamespaces != null && preloadNamespaces.stream()
                .anyMatch(value -> value != null && !value.isBlank());
        boolean hasLocaleFilter = preloadLocales != null && preloadLocales.stream()
                .anyMatch(value -> value != null && !value.isBlank());
        if (!hasNamespaceFilter && !hasLocaleFilter) {
            return 0;
        }
        Set<String> namespaces = new LinkedHashSet<>();
        if (preloadNamespaces != null) {
            preloadNamespaces.stream().filter(v -> v != null && !v.isBlank()).map(String::trim)
                    .forEach(namespaces::add);
        }
        Set<String> localesFilter = new LinkedHashSet<>();
        if (preloadLocales != null) {
            preloadLocales.stream().filter(v -> v != null && !v.isBlank()).map(String::trim)
                    .forEach(localesFilter::add);
        }
        int loaded = 0;
        for (ShardRefVO ref : shardRefs.values()) {
            if (!namespaces.isEmpty() && !namespaces.contains(ref.getNamespace())) {
                continue;
            }
            if (!localesFilter.isEmpty() && !localesFilter.contains(ref.getLocale())) {
                continue;
            }
            int bucket = ref.getBucket() == null ? 0 : ref.getBucket();
            if (shard(ref.getNamespace(), ref.getLocale(), bucket) != null) {
                loaded++;
            }
        }
        return loaded;
    }

    private CompiledShardVO shard(String namespace, String locale, int bucket) {
        String key = shardKey(namespace, locale, bucket);
        synchronized (shardCache) {
            CompiledShardVO cached = shardCache.get(key);
            if (cached != null) {
                return cached;
            }
        }
        ShardRefVO ref = shardRefs.get(key);
        if (ref == null || shardLoader == null) {
            return null;
        }
        Map<String, String> entries;
        try {
            entries = shardLoader.load(ref);
        } catch (RuntimeException e) {
            return null;
        }
        if (entries == null) {
            return null;
        }
        Map<String, CompiledTemplateVO> templates = new LinkedHashMap<>(Math.max(16, entries.size() * 2));
        long estimated = 128L;
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            CompiledTemplateVO template = CompiledTemplateVO.of(entry.getKey(), entry.getValue());
            templates.put(entry.getKey(), template);
            estimated += template.getEstimatedBytes();
        }
        CompiledShardVO shard = CompiledShardVO.builder()
                .namespace(namespace).locale(locale).bucket(bucket)
                .templates(Collections.unmodifiableMap(templates))
                .estimatedBytes(estimated)
                .build();
        synchronized (shardCache) {
            CompiledShardVO existing = shardCache.get(key);
            if (existing != null) {
                return existing;
            }
            shardCache.put(key, shard);
            cachedBytes += estimated;
            evictIfNeeded();
        }
        return shard;
    }

    private void evictIfNeeded() {
        if (cachedBytes <= memoryBudgetBytes) {
            return;
        }
        List<String> keys = new ArrayList<>(shardCache.keySet());
        for (String key : keys) {
            if (cachedBytes <= memoryBudgetBytes) {
                break;
            }
            CompiledShardVO removed = shardCache.remove(key);
            if (removed != null) {
                cachedBytes -= removed.getEstimatedBytes();
            }
        }
    }

    private static String shardKey(String namespace, String locale, Integer bucket) {
        return namespace + "|" + locale + "|" + (bucket == null ? 0 : bucket);
    }
}
