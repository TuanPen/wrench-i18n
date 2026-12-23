package vip.changpeng.myi18n.domain.release.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 快照清单（schemaVersion=1）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotManifestVO {

    @Builder.Default
    private Integer schemaVersion = 1;
    private Long version;
    private String createdAt;
    private String defaultLocale;
    private Boolean materializeFallback;
    @Builder.Default
    private List<String> locales = new ArrayList<>();
    @Builder.Default
    private List<String> namespaces = new ArrayList<>();
    @Builder.Default
    private Map<String, Integer> bucketCounts = new LinkedHashMap<>();
    /** 命名空间缺词策略（DEFAULT_LOCALE / EMPTY / READABLE_KEY） */
    @Builder.Default
    private Map<String, String> namespaceMissingPolicies = new LinkedHashMap<>();
    /** 允许字符串内嵌入标记的命名空间 */
    @Builder.Default
    private Map<String, Boolean> embeddedMarkerNamespaces = new LinkedHashMap<>();
    private ArtifactRefVO rules;
    @Builder.Default
    private Map<String, ArtifactRefVO> mappings = new LinkedHashMap<>();
    /** 旧标记兼容索引：module.label -> fullKey；无旧标记时为 null */
    private ArtifactRefVO legacyAliases;
    @Builder.Default
    private List<ShardRefVO> shards = new ArrayList<>();
}
