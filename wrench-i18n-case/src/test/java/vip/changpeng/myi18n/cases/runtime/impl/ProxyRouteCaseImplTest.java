package vip.changpeng.myi18n.cases.runtime.impl;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.api.dto.inner.ProxyRouteDTO;
import vip.changpeng.myi18n.domain.runtime.adapter.port.IProxyConfigPort;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ProxyRouteVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.ProxySettingsVO;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ProxyRouteCaseImplTest {

    private ProxyRouteCaseImpl build(boolean enabled) {
        IProxyConfigPort port = () -> ProxySettingsVO.builder()
                .enabled(enabled)
                .connectTimeoutMs(500)
                .readTimeoutMs(1000)
                .maxRequestBytes(1024)
                .maxResponseBytes(2048)
                .routes(List.of(
                        ProxyRouteVO.builder().id("api").matchPrefix("/api/").upstream("http://api").build(),
                        ProxyRouteVO.builder().id("order").matchPrefix("/api/order/").upstream("http://order").build(),
                        ProxyRouteVO.builder().id("detail").matchPrefix("api/order/detail").upstream("http://detail").build()))
                .build();
        return new ProxyRouteCaseImpl(port);
    }

    @Test
    void resolvesLongestPrefix() {
        ProxyRouteCaseImpl impl = build(true);
        assertEquals("http://detail", impl.resolve("/api/order/detail").getUpstream());
        assertEquals("http://order", impl.resolve("/api/order/list").getUpstream());
        assertEquals("http://api", impl.resolve("/api/other").getUpstream());
        assertNull(impl.resolve("/other/path"));
    }

    @Test
    void returnsSettingsWithRouteFields() {
        ProxyRouteCaseImpl impl = build(false);
        assertEquals(false, impl.settings().isEnabled());
        assertEquals(1024, impl.settings().getMaxRequestBytes());
        ProxyRouteDTO route = impl.resolve("/api/order/list");
        assertNotNull(route);
        assertEquals("order", route.getId());
    }
}
