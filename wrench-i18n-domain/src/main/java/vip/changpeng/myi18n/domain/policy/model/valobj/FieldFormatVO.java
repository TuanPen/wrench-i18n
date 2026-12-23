package vip.changpeng.myi18n.domain.policy.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FieldFormatVO {

    /** 字段选择器 */
    private String selector;
    /** 格式键：date.medium / date.short / date.<pattern> / time.* / number.* */
    private String formatKey;
    /** 可选时区，如 Asia/Shanghai */
    private String timezone;
}
