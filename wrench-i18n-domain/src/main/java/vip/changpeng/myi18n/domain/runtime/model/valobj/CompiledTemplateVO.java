package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;
import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;
import vip.changpeng.myi18n.domain.shared.model.valobj.MessageTemplateVO;

/**
 * 编译后的词条模板：首次使用时才解析（惰性编译），解析失败按错误标记保留原文。
 */
@Getter
public final class CompiledTemplateVO {

    private final String key;
    private final String raw;
    private final long estimatedBytes;
    private volatile MessageTemplateVO parsed;
    private volatile boolean compileFailed;
    private volatile boolean compileAttempted;

    private CompiledTemplateVO(String key, String raw) {
        this.key = key;
        this.raw = raw == null ? "" : raw;
        this.estimatedBytes = 160L + this.raw.length() * 4L;
    }

    public static CompiledTemplateVO of(String key, String raw) {
        return new CompiledTemplateVO(key, raw);
    }

    public String render(java.util.Map<String, ?> args, LocaleTagVO locale) {
        MessageTemplateVO template = template();
        if (template == null) {
            return null;
        }
        return template.render(args, locale);
    }

    public boolean isCompileFailed() {
        return compileFailed;
    }

    private MessageTemplateVO template() {
        if (!compileAttempted) {
            synchronized (this) {
                if (!compileAttempted) {
                    try {
                        parsed = MessageTemplateVO.parse(raw);
                    } catch (RuntimeException e) {
                        compileFailed = true;
                    } finally {
                        compileAttempted = true;
                    }
                }
            }
        }
        return compileFailed ? null : parsed;
    }
}
