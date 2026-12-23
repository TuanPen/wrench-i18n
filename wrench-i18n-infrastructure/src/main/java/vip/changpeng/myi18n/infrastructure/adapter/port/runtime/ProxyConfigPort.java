package vip.changpeng.myi18n.infrastructure.adapter.port.runtime;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IProxyConfigPort;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ProxyRouteVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ProxySettingsVO;
import vip.changpeng.myi18n.infrastructure.config.SidecarProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 代理配置端口实现：把 sidecar 配置映射为领域配置对象。
 */
@Component
@RequiredArgsConstructor
public class ProxyConfigPort implements IProxyConfigPort {

    private final SidecarProperties properties;

    @Override
    public ProxySettingsVO load() {
        SidecarProperties.Proxy proxy = properties.getProxy() == null
                ? new SidecarProperties.Proxy() : properties.getProxy();
        List<ProxyRouteVO> routes = new ArrayList<>();
        if (proxy.getRoutes() != null) {
            for (SidecarProperties.Route route : proxy.getRoutes()) {
                if (route == null || route.getMatchPrefix() == null || route.getMatchPrefix().isBlank()
                        || route.getUpstream() == null || route.getUpstream().isBlank()) {
                    continue;
                }
                routes.add(ProxyRouteVO.builder()
                        .id(route.getId())
                        .matchPrefix(route.getMatchPrefix().trim())
                        .upstream(route.getUpstream().trim())
                        .defaultLocale(route.getDefaultLocale())
                        .build());
            }
        }
        int maxResponse = properties.getBody() != null && properties.getBody().getMaxBytes() != null
                ? properties.getBody().getMaxBytes() : 262_144;
        return ProxySettingsVO.builder()
                .enabled(!Boolean.FALSE.equals(proxy.getEnabled()))
                .connectTimeoutMs(proxy.getConnectTimeoutMs() == null ? 1000 : proxy.getConnectTimeoutMs())
                .readTimeoutMs(proxy.getReadTimeoutMs() == null ? 5000 : proxy.getReadTimeoutMs())
                .maxRequestBytes(proxy.getMaxRequestBytes() == null ? 1_048_576 : proxy.getMaxRequestBytes())
                .maxResponseBytes(maxResponse)
                .routes(routes)
                .build();
    }
}
