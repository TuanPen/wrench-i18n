package vip.changpeng.myi18n.domain.shared.exception;

/**
 * 模板渲染期异常（缺参、类型不匹配、格式化失败）。
 * 解析期错误使用 {@link IllegalArgumentException}（在发布门禁阶段被拦截）。
 */
public class TemplateRenderException extends RuntimeException {

    public TemplateRenderException(String message) {
        super(message);
    }

    public TemplateRenderException(String message, Throwable cause) {
        super(message, cause);
    }
}
