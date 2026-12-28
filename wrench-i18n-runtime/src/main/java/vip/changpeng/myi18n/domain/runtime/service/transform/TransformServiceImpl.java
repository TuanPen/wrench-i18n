package vip.changpeng.myi18n.domain.runtime.service.transform;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.LocaleContextVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RuleDecisionVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.TransformResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.VerdictVO;
import vip.changpeng.myi18n.domain.runtime.service.ITransformService;
import vip.changpeng.myi18n.domain.runtime.service.emergency.EmergencyFallbackPolicy;
import vip.changpeng.myi18n.domain.runtime.service.filter.AdmissionFilter;
import vip.changpeng.myi18n.domain.runtime.service.filter.DegradedFallbackFilter;
import vip.changpeng.myi18n.domain.runtime.service.filter.MarkerScanFilter;
import vip.changpeng.myi18n.domain.runtime.service.filter.RenderFilter;
import vip.changpeng.myi18n.domain.runtime.service.filter.RewriteFilter;
import vip.changpeng.myi18n.domain.runtime.service.locale.ILocaleResolveService;
import vip.changpeng.myi18n.domain.runtime.service.rule.IRuleDecisionService;
import vip.changpeng.myi18n.domain.runtime.service.snapshot.ISnapshotManageService;

/**
 * 转换编排：语言协商 → 规则判定 → 准入 → 标记扫描 → 渲染/映射/格式化 → 头改写说明。
 * 任一阶段失败都按原文透传，绝不改写为错误响应。
 */
@Service
@RequiredArgsConstructor
public class TransformServiceImpl implements ITransformService {

    private final ISnapshotManageService snapshotManageService;
    private final ILocaleResolveService localeResolveService;
    private final IRuleDecisionService ruleDecisionService;
    private final AdmissionFilter admissionFilter;
    private final DegradedFallbackFilter degradedFallbackFilter;
    private final MarkerScanFilter markerScanFilter;
    private final RenderFilter renderFilter;
    private final RewriteFilter rewriteFilter;

    @Override
    public TransformResultVO transform(TransformCommandEntity command) {
        long startNanos = System.nanoTime();
        CompiledSnapshotAggregate snapshot = snapshotManageService.current();
        boolean emergency = snapshotManageService.emergencyDisabled();
        if (command == null) {
            return TransformResultVO.builder()
                    .changed(false).verdict(VerdictVO.SKIP).body(new byte[0])
                    .delta(vip.changpeng.myi18n.domain.runtime.model.valobj.HeaderDeltaVO.empty())
                    .elapsedMs((System.nanoTime() - startNanos) / 1_000_000L)
                    .build();
        }
        if (snapshot == null) {
            // 无快照：不翻译，但清洗原始标记为可读 key，避免降级时泄露给用户
            TransformSessionEntity degradedSession = TransformSessionEntity.builder()
                    .command(command)
                    .build();
            degradedFallbackFilter.filter(degradedSession);
            return rewriteFilter.filter(degradedSession, startNanos);
        }
        boolean markerHint = MarkerScanFilter.containsPrefix(command.getBody());
        LocaleContextVO localeContext = localeResolveService.resolve(command, snapshot);
        RuleDecisionVO decision = ruleDecisionService.decide(snapshot, command, markerHint);
        if (emergency) {
            // 应急总闸：忽略请求语言与规则门禁，统一按应急语言（默认 en-US）渲染
            localeContext = EmergencyFallbackPolicy.overrideLocale(localeContext, command);
            decision = EmergencyFallbackPolicy.allowMarkers(decision);
        }
        TransformSessionEntity session = TransformSessionEntity.builder()
                .command(command)
                .snapshot(snapshot)
                .emergencyDisabled(emergency)
                .localeContext(localeContext)
                .decision(decision)
                .build();
        admissionFilter.filter(session);
        if (session.active()) {
            markerScanFilter.filter(session);
        }
        if (session.active()) {
            renderFilter.filter(session);
        } else if (session.getCommand() != null
                && MarkerScanFilter.containsPrefix(session.getCommand().getBody())) {
            // 规则未命中/准入拒绝等未进入渲染的响应：只把裸标记兜底为可读 key，避免前端显示替换符
            degradedFallbackFilter.sanitize(session);
        }
        return rewriteFilter.filter(session, startNanos);
    }
}
