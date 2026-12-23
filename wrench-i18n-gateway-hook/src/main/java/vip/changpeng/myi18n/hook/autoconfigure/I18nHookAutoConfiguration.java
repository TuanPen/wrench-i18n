package vip.changpeng.myi18n.hook.autoconfigure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import vip.changpeng.myi18n.hook.config.HookProperties;
import vip.changpeng.myi18n.hook.core.HookClient;
import vip.changpeng.myi18n.hook.core.HookSkipDecider;
import vip.changpeng.myi18n.hook.gateway.I18nGatewayHookFilter;

/**
 * 自动装配：网关项目只需引入本模块并配置 wrench.i18n.hook.*。
 */
@AutoConfiguration
@ConditionalOnClass(name = "org.springframework.cloud.gateway.filter.GlobalFilter")
@ConditionalOnProperty(prefix = "wrench.i18n.hook", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(HookProperties.class)
public class I18nHookAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public HookSkipDecider hookSkipDecider(HookProperties properties) {
        return new HookSkipDecider(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public HookClient hookClient(HookProperties properties) {
        return new HookClient(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public I18nGatewayHookFilter i18nGatewayHookFilter(HookProperties properties,
                                                       HookSkipDecider skipDecider,
                                                       HookClient hookClient) {
        return new I18nGatewayHookFilter(properties, skipDecider, hookClient);
    }
}
