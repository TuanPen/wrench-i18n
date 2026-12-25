package vip.changpeng.myi18n.infrastructure.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据面配置。前缀 wrench.i18n.sidecar。
 */
@Data
@Component
@ConfigurationProperties(prefix = "wrench.i18n.sidecar")
public class SidecarProperties {

    private String instanceId = "local";
    private String dataDir = "./data/i18n";
    private String internalToken = "";
    /** 数据面绑定的发布作用域（品牌/租户），默认 default */
    private String releaseScope = "default";
    private Distribution distribution = new Distribution();
    private Poll poll = new Poll();
    private Body body = new Body();
    private Index index = new Index();
    private Transform transform = new Transform();
    private Proxy proxy = new Proxy();

    @Data
    public static class Distribution {
        private String baseUrl = "http://127.0.0.1:8080";
        private Integer connectTimeoutMs = 200;
        private Integer readTimeoutMs = 3000;
        private Integer maxConcurrency = 4;
    }

    @Data
    public static class Poll {
        private Boolean enabled = true;
        private Long intervalMs = 10_000L;
        private Long jitterMs = 3_000L;
    }

    @Data
    public static class Body {
        private Integer maxBytes = 262_144;
        private List<String> markerPrefixes = new ArrayList<>(List.of("$i18n{"));
    }

    @Data
    public static class Index {
        private Integer memoryBudgetMb = 512;
        private List<String> preloadNamespaces = new ArrayList<>();
        private List<String> preloadLocales = new ArrayList<>();
        private Integer retentionVersions = 5;
    }

    @Data
    public static class Transform {
        private String defaultLocale = "zh-CN";
        private String emergencyLocale = "en-US";
        private Integer jobTimeoutMs = 30;
        private Integer workerThreads = 0;
    }

    @Data
    public static class Proxy {
        private Boolean enabled = true;
        private Integer connectTimeoutMs = 1000;
        private Integer readTimeoutMs = 5000;
        private Integer maxRequestBytes = 1_048_576;
        private List<Route> routes = new ArrayList<>();
    }

    @Data
    public static class Route {
        private String id;
        private String matchPrefix;
        private String upstream;
        private String defaultLocale;
    }
}
