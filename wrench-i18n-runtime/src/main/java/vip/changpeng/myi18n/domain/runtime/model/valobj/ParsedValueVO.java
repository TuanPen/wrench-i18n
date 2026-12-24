package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 一个字符串值的解析结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParsedValueVO {

    private boolean hasMarker;
    /** 整值是单个标记时，无标记也可直接渲染 */
    private boolean wholeMarker;
    private List<ValueSegmentVO> segments;
}
