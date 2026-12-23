package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 响应头改写下发说明：代理壳/网关钩子据此调整响应头。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HeaderDeltaVO {

    @Builder.Default
    private Map<String, String> setHeaders = new LinkedHashMap<>();
    @Builder.Default
    private List<String> addVary = new ArrayList<>();
    @Builder.Default
    private List<String> removeHeaders = new ArrayList<>();

    public static HeaderDeltaVO empty() {
        return HeaderDeltaVO.builder().build();
    }

    public boolean isEmpty() {
        return setHeaders.isEmpty() && addVary.isEmpty() && removeHeaders.isEmpty();
    }
}
