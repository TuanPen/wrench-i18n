package vip.changpeng.myi18n.sidecar;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * 数据面启动安全检查：生产 profile 必须配置内部接口令牌；未配置时仅允许回环/内网隔离部署。
 */
@Component
public class SidecarSafetyCheck implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SidecarSafetyCheck.class);

    private final Environment environment;
    private final String internalToken;
    private final String serverAddress;

    public SidecarSafetyCheck(Environment environment,
                              @Value("${wrench.i18n.sidecar.internal-token:}") String internalToken,
                              @Value("${server.address:}") String serverAddress) {
        this.environment = environment;
        this.internalToken = internalToken;
        this.serverAddress = serverAddress;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean missing = internalToken == null || internalToken.isBlank();
        if (!missing) {
            return;
        }
        String message = "数据面内部接口令牌未配置（wrench.i18n.sidecar.internal-token / I18N_INTERNAL_TOKEN），"
                + "/inner/v1/{transform,simulate,status,locale/resolve} 无鉴权访问";
        if (environment.acceptsProfiles(Profiles.of("prod", "production"))) {
            throw new IllegalStateException("生产环境必须设置 I18N_INTERNAL_TOKEN；" + message);
        }
        if (serverAddress != null && !serverAddress.isBlank()
                && !"127.0.0.1".equals(serverAddress) && !"localhost".equalsIgnoreCase(serverAddress)) {
            log.warn("{}；当前监听 {}，生产请设置令牌或限制为内网安全组", message, serverAddress);
        } else {
            log.warn("{}（当前仅监听回环地址，适合本地开发）", message);
        }
    }
}
