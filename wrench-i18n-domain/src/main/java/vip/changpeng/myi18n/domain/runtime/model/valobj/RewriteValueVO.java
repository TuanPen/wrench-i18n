package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单个字符串值的改写结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RewriteValueVO {

    private String value;
    private boolean changed;

    public static RewriteValueVO unchanged(String value) {
        return RewriteValueVO.builder().value(value).changed(false).build();
    }

    public static RewriteValueVO changed(String value) {
        return RewriteValueVO.builder().value(value).changed(true).build();
    }
}
