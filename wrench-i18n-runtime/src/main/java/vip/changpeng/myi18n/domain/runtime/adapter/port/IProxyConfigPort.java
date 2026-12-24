package vip.changpeng.myi18n.domain.runtime.adapter.port;

import vip.changpeng.myi18n.domain.runtime.model.valobj.ProxySettingsVO;

/**
 * 代理配置读取端口。
 */
public interface IProxyConfigPort {

    ProxySettingsVO load();
}
