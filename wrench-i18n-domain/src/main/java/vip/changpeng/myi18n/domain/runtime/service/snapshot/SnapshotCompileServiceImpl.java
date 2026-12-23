package vip.changpeng.myi18n.domain.runtime.service.snapshot;

import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.domain.policy.model.aggregate.MappingSetAggregate;
import vip.changpeng.myi18n.domain.policy.model.aggregate.RuleSetAggregate;
import vip.changpeng.myi18n.domain.release.model.valobj.SnapshotManifestVO;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IShardLoaderPort;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;

import java.util.List;

@Service
public class SnapshotCompileServiceImpl implements ISnapshotCompileService {

    @Override
    public CompiledSnapshotAggregate compile(long version, SnapshotManifestVO manifest, RuleSetAggregate ruleSet,
                                             List<MappingSetAggregate> mappingSets,
                                             java.util.Map<String, String> legacyAliases,
                                             IShardLoaderPort shardLoader, long memoryBudgetBytes) {
        return CompiledSnapshotAggregate.compile(version, manifest, ruleSet, mappingSets, legacyAliases,
                shardLoader, memoryBudgetBytes);
    }
}
