package vip.changpeng.myi18n.cases.runtime.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.changpeng.myi18n.api.dto.inner.ProxyRouteDTO;
import vip.changpeng.myi18n.api.dto.inner.ProxySettingsDTO;
import vip.changpeng.myi18n.cases.runtime.IProxyRouteCase;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IProxyConfigPort;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ProxyRouteVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ProxySettingsVO;

import java.util.ArrayList;
import java.util.List;

/**
 * 代理路由用例：读取配置并按最长前缀匹配。
 */
@Service
@RequiredArgsConstructor
public class ProxyRouteCaseImpl implements IProxyRouteCase {

    private final IProxyConfigPort proxyConfigPort;

    private volatile ProxySettingsDTO cached;

    @Override
    public ProxySettingsDTO settings() {
        ProxySettingsDTO local = cached;
        if (local == null) {
            local = toDto(proxyConfigPort.load());
            cached = local;
        }
        return local;
    }

    @Override
    public ProxyRouteDTO resolve(String path) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        ProxyRouteDTO best = null;
        int bestLength = -1;
        for (ProxyRouteDTO route : settings().getRoutes()) {
            String prefix = normalizePrefix(route.getMatchPrefix());
            if (prefix != null && path.startsWith(prefix) && prefix.length() > bestLength) {
                best = route;
                bestLength = prefix.length();
            }
        }
        return best;
    }

    private static ProxySettingsDTO toDto(ProxySettingsVO vo) {
        List<ProxyRouteDTO> routes = new ArrayList<>();
        if (vo.getRoutes() != null) {
            for (ProxyRouteVO route : vo.getRoutes()) {
                routes.add(ProxyRouteDTO.builder()
                        .id(route.getId())
                        .matchPrefix(route.getMatchPrefix())
                        .upstream(route.getUpstream())
                        .defaultLocale(route.getDefaultLocale())
                        .build());
            }
        }
        return ProxySettingsDTO.builder()
                .enabled(vo.isEnabled())
                .connectTimeoutMs(vo.getConnectTimeoutMs())
                .readTimeoutMs(vo.getReadTimeoutMs())
                .maxRequestBytes(vo.getMaxRequestBytes())
                .maxResponseBytes(vo.getMaxResponseBytes())
                .routes(routes)
                .build();
    }

    private static String normalizePrefix(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String prefix = raw.trim();
        return prefix.startsWith("/") ? prefix : "/" + prefix;
    }
}
