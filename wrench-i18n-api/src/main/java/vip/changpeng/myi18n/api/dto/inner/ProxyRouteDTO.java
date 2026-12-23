package vip.changpeng.myi18n.api.dto.inner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 代理路由配置。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProxyRouteDTO {

    private String id;
    private String matchPrefix;
    private String upstream;
    private String defaultLocale;
}
