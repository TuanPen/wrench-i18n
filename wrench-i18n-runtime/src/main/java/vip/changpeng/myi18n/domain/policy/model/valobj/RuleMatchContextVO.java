package vip.changpeng.myi18n.domain.policy.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 规则匹配上下文（运行时由请求/响应元数据构造）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RuleMatchContextVO {

    private String route;
    private String tenant;
    private String channel;
    private String userKey;
    private Integer responseStatus;
    private String contentType;
    private Long bodyBytes;
    private Boolean markerPresent;
}
