package vip.changpeng.myi18n.domain.runtime.service.marker;

import vip.changpeng.myi18n.domain.runtime.model.valobj.ParsedValueVO;

/**
 * 标记方言策略：决定字符串里哪种写法被当作词条引用。
 */
public interface IMarkerDialectStrategy {

    ParsedValueVO parse(String value, boolean embeddedEnabled);
}
