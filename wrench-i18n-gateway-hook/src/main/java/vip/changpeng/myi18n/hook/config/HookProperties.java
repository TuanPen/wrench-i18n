package vip.changpeng.myi18n.hook.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 网关薄钩子配置。前缀 wrench.i18n.hook。
 */
@Data
@ConfigurationProperties(prefix = "wrench.i18n.hook")
public class HookProperties {

    private boolean enabled = true;
    /** 数据面地址；同机部署走回环 */
    private String sidecarUrl = "http://127.0.0.1:18080";
    /** 数据面内部接口令牌（数据面配置了 internal-token 时必填） */
    private String internalToken;
    private int connectTimeoutMs = 50;
    /** 单次调用总超时上限（含连接） */
    private int readTimeoutMs = 30;
    private int maxBodyBytes = 262_144;
    /** 允许钩子处理的路由 Ant 模式；为空表示全部路由 */
    private List<String> routePatterns = new ArrayList<>();
    /** 仅当响应体含 $i18n{ 时才调用数据面（映射/格式化-only 规则请保持 false） */
    private boolean markerRequired = false;
    /** 路由默认语言（可选） */
    private String routeDefaultLocale;
    /** 熔断：连续失败次数阈值与熔断时长 */
    private int circuitBreakerThreshold = 5;
    private long circuitBreakerOpenMs = 5_000L;
}
