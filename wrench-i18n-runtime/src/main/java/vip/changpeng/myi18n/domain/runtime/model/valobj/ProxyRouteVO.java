package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 代理路由：路径前缀 -> 原上游地址。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProxyRouteVO {

    private String id;
    private String matchPrefix;
    private String upstream;
    private String defaultLocale;
}
