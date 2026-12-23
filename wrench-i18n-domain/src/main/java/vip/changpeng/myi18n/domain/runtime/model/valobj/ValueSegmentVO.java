package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 字符串解析片段：text 或 marker 二选一。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ValueSegmentVO {

    private boolean marker;
    private String text;
    private MarkerTokenVO token;
    /** 是否整值就是单个标记 */
    private boolean wholeValue;

    public static ValueSegmentVO text(String text) {
        return ValueSegmentVO.builder().text(text).build();
    }

    public static ValueSegmentVO marker(MarkerTokenVO token, String raw, boolean wholeValue) {
        return ValueSegmentVO.builder().marker(true).token(token).text(raw).wholeValue(wholeValue).build();
    }
}
