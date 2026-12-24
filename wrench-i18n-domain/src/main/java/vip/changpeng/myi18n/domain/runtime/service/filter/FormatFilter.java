package vip.changpeng.myi18n.domain.runtime.service.filter;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformSessionEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RewriteValueVO;
import vip.changpeng.myi18n.domain.runtime.service.format.IFormatService;
import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;

/**
 * 字段格式化：按选择器把 ISO 时间/数字串转成本地化文本，失败保持原值。
 */
@Component
@RequiredArgsConstructor
public class FormatFilter {

    private final IFormatService formatService;

    public RewriteValueVO rewriteValue(TransformSessionEntity session, String path, String value) {
        if (value == null || session.getDecision() == null || session.getLocaleContext() == null) {
            return RewriteValueVO.unchanged(value);
        }
        var fieldFormats = session.getDecision().getFieldFormats();
        if (fieldFormats == null || fieldFormats.isEmpty()) {
            return RewriteValueVO.unchanged(value);
        }
        LocaleTagVO locale;
        try {
            locale = LocaleTagVO.parse(session.getLocaleContext().getResolved());
        } catch (RuntimeException e) {
            return RewriteValueVO.unchanged(value);
        }
        for (var fieldFormat : fieldFormats) {
            if (!SelectorMatcher.matches(fieldFormat.getSelector(), path)) {
                continue;
            }
            try {
                String formatted = formatService.format(value, fieldFormat.getFormatKey(),
                        fieldFormat.getTimezone(), locale);
                if (formatted != null && !formatted.equals(value)) {
                    session.setFormatHits(session.getFormatHits() + 1);
                    return RewriteValueVO.changed(formatted);
                }
            } catch (RuntimeException ignored) {
                // 值无法按配置格式化时保持原样，不阻断其他字段
            }
        }
        return RewriteValueVO.unchanged(value);
    }
}
