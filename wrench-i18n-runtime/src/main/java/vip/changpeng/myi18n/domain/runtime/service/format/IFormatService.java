package vip.changpeng.myi18n.domain.runtime.service.format;

import vip.changpeng.myi18n.domain.shared.model.valobj.LocaleTagVO;

public interface IFormatService {

    /**
     * 按 formatKey 格式化字段值：date.* / time.* / number.*。
     * 输入无法解析时抛 IllegalArgumentException，由调用方保持原值。
     */
    String format(String value, String formatKey, String timezone, LocaleTagVO locale);
}
