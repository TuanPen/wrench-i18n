package vip.changpeng.myi18n.domain.runtime.service.rule;

import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RuleDecisionVO;

public interface IRuleDecisionService {

    RuleDecisionVO decide(CompiledSnapshotAggregate snapshot, TransformCommandEntity command, boolean markerPresent);
}
