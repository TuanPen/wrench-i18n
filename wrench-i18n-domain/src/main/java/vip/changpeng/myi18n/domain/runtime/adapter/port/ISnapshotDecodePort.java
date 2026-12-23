package vip.changpeng.myi18n.domain.runtime.adapter.port;

import vip.changpeng.myi18n.domain.policy.model.aggregate.MappingSetAggregate;
import vip.changpeng.myi18n.domain.policy.model.aggregate.RuleSetAggregate;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;

import java.util.Map;

/**
 * 快照产物解码端口：gzip blob / manifest JSON -> 领域对象。
 */
public interface ISnapshotDecodePort {

    SnapshotManifestVO decodeManifest(byte[] manifestJson);

    RuleSetAggregate decodeRules(byte[] gzBlob);

    MappingSetAggregate decodeMappingSet(byte[] gzBlob);

    /** 分片 blob -> key -> 模板原文 */
    Map<String, String> decodeShardEntries(byte[] gzBlob);

    /** 旧标记兼容索引 blob -> module.label -> fullKey */
    Map<String, String> decodeLegacyAliases(byte[] gzBlob);
}
