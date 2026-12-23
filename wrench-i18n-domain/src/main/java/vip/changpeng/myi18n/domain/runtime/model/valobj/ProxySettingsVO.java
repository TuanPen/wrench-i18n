package vip.changpeng.myi18n.domain.runtime.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 代理运行配置（由基础设施从 sidecar 配置绑定后传入用例）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProxySettingsVO {

    private boolean enabled;
    private int connectTimeoutMs;
    private int readTimeoutMs;
    private int maxRequestBytes;
    private int maxResponseBytes;
    @Builder.Default
    private List<ProxyRouteVO> routes = new ArrayList<>();
}
