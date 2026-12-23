package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 语言协商结果：请求标签、实际生效语言、回退链、文字方向。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LocaleContextVO {

    private String requested;
    private String resolved;
    /** 命中查找顺序：resolved → 各级回退 → 默认语言 */
    private List<String> chain;
    private String direction;

    public boolean isRtl() {
        return "rtl".equalsIgnoreCase(direction);
    }
}
