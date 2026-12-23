package vip.changpeng.myi18n.domain.runtime.service.rule;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.domain.catalog.model.valobj.MissingPolicyEnumVO;
import vip.changpeng.myi18n.domain.policy.model.entity.RuleEntity;
import vip.changpeng.myi18n.domain.policy.model.valobj.FieldFormatVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.FieldMappingVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleActionVO;
import vip.changpeng.myi18n.domain.policy.model.valobj.RuleMatchContextVO;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RuleDecisionVO;

import java.util.ArrayList;

/**
 * 按优先级取第一条命中的规则，生成转换指令。
 */
@Service
@RequiredArgsConstructor
public class RuleDecisionServiceImpl implements IRuleDecisionService {

    @Override
    public RuleDecisionVO decide(CompiledSnapshotAggregate snapshot, TransformCommandEntity command,
                                 boolean markerPresent) {
        if (snapshot == null || command == null) {
            return RuleDecisionVO.skipDecision();
        }
        RuleMatchContextVO ctx = RuleMatchContextVO.builder()
                .route(command.getRoute())
                .tenant(command.getTenant())
                .channel(command.getChannel())
                .userKey(command.getUserKey())
                .responseStatus(command.getResponseStatus())
                .contentType(stripContentTypeParams(command.getContentType()))
                .bodyBytes(command.getBody() == null ? 0L : (long) command.getBody().length)
                .markerPresent(markerPresent)
                .build();
        for (RuleEntity rule : snapshot.orderedRules()) {
            if (!rule.matches(ctx)) {
                continue;
            }
            RuleActionVO action = rule.getAction();
            if (action == null) {
                continue;
            }
            MissingPolicyEnumVO missingPolicy = action.getMissingPolicy();
            if (missingPolicy == null) {
                String ns = action.getNamespaces() != null && !action.getNamespaces().isEmpty()
                        ? action.getNamespaces().get(0) : "default";
                missingPolicy = snapshot.missingPolicyOf(ns);
            }
            return RuleDecisionVO.builder()
                    .matched(true)
                    .ruleId(rule.getId())
                    .ruleName(rule.getName())
                    .mode(action.getMode())
                    .namespaces(action.getNamespaces() == null ? new ArrayList<>() : new ArrayList<>(action.getNamespaces()))
                    .mappingSetIds(action.getMappingSetIds() == null ? new ArrayList<>() : new ArrayList<>(action.getMappingSetIds()))
                    .fieldMappings(action.getFieldMappings() == null ? new ArrayList<>() : new ArrayList<>(action.getFieldMappings()))
                    .fieldFormats(action.getFieldFormats() == null ? new ArrayList<>() : new ArrayList<>(action.getFieldFormats()))
                    .missingPolicy(missingPolicy)
                    .build();
        }
        return RuleDecisionVO.skipDecision();
    }

    private static String stripContentTypeParams(String contentType) {
        if (contentType == null) {
            return "";
        }
        int idx = contentType.indexOf(';');
        return (idx >= 0 ? contentType.substring(0, idx) : contentType).trim().toLowerCase(java.util.Locale.ROOT);
    }
}
