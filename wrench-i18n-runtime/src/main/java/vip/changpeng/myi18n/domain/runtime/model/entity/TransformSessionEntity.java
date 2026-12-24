package vip.changpeng.myi18n.domain.runtime.model.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.valobj.LocaleContextVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RuleDecisionVO;

import java.util.ArrayList;
import java.util.List;

/**
 * 单次请求的转换上下文；请求内固定一个快照版本。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransformSessionEntity {

    private TransformCommandEntity command;
    private CompiledSnapshotAggregate snapshot;
    private boolean emergencyDisabled;
    private LocaleContextVO localeContext;
    private RuleDecisionVO decision;

    private boolean markerPresent;
    private boolean terminated;
    private String verdict;

    private byte[] rewrittenBody;
    private boolean bodyChanged;
    private int markersResolved;
    private int missingCount;
    @Builder.Default
    private List<String> missingKeys = new ArrayList<>();
    private int mappingHits;
    private int formatHits;
    @Builder.Default
    private List<String> resolvedKeys = new ArrayList<>();

    public boolean active() {
        return !terminated;
    }

    public void terminate(String verdict) {
        this.terminated = true;
        this.verdict = verdict;
    }
}
