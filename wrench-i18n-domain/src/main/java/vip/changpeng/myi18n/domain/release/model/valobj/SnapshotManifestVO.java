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
    private ArtifactRefVO rules;
    @Builder.Default
    private Map<String, ArtifactRefVO> mappings = new LinkedHashMap<>();
    @Builder.Default
    private List<ShardRefVO> shards = new ArrayList<>();
}
