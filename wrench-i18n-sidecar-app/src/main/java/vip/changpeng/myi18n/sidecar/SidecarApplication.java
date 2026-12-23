package vip.changpeng.myi18n.sidecar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 数据面启动壳：内部转换接口 + 快照同步，不接数据库。
 * 扫描范围限定为 runtime 相关包，避免加载控制面的 DAO/分发 Bean。
 */
@SpringBootApplication(
        scanBasePackages = {
                "vip.changpeng.myi18n.sidecar",
                "vip.changpeng.myi18n.trigger.http.inner",
                "vip.changpeng.myi18n.trigger.http.proxy",
                "vip.changpeng.myi18n.trigger.http.common",
                "vip.changpeng.myi18n.trigger.job",
                "vip.changpeng.myi18n.cases.runtime",
                "vip.changpeng.myi18n.domain.runtime",
                "vip.changpeng.myi18n.domain.shared",
                "vip.changpeng.myi18n.infrastructure.adapter.port.runtime",
                "vip.changpeng.myi18n.infrastructure.adapter.repository.runtime",
                "vip.changpeng.myi18n.infrastructure.gateway.runtime",
                "vip.changpeng.myi18n.infrastructure.config"
        },
        excludeName = {
                "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
                "org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration",
                "org.mybatis.spring.boot.autoconfigure.MybatisAutoConfiguration"
        })
@EnableScheduling
public class SidecarApplication {

    public static void main(String[] args) {
        SpringApplication.run(SidecarApplication.class, args);
    }
}
