package vip.changpeng.myi18n.api.dto.inner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 代理运行配置。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProxySettingsDTO {

    private boolean enabled;
    private int connectTimeoutMs;
    private int readTimeoutMs;
    private int maxRequestBytes;
    private int maxResponseBytes;
    @Builder.Default
    private List<ProxyRouteDTO> routes = new ArrayList<>();
}
