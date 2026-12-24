package vip.changpeng.myi18n.cases.runtime;

import vip.changpeng.myi18n.api.dto.inner.ProxyRouteDTO;
import vip.changpeng.myi18n.api.dto.inner.ProxySettingsDTO;

public interface IProxyRouteCase {

    ProxySettingsDTO settings();

    /** 按最长前缀匹配路由；未命中返回 null */
    ProxyRouteDTO resolve(String path);
}
