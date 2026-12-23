package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 标记解析结果：key + 参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MarkerTokenVO {

    private String key;
    private Map<String, Object> args;
    private String raw;
}
