package vip.changpeng.myi18n.control;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 控制面启动壳：在线配置 + 发布/回滚 + 快照分发接口。
 * 只扫描控制面相关包，不加载数据面 runtime 与代理 Bean。
 */
@SpringBootApplication(scanBasePackages = {
        "vip.changpeng.myi18n.control",
        "vip.changpeng.myi18n.trigger.http.admin",
        "vip.changpeng.myi18n.trigger.http.distribution",
        "vip.changpeng.myi18n.trigger.http.common",
        "vip.changpeng.myi18n.cases.catalog",
        "vip.changpeng.myi18n.cases.policy",
        "vip.changpeng.myi18n.cases.release",
        "vip.changpeng.myi18n.domain.catalog",
        "vip.changpeng.myi18n.domain.policy",
        "vip.changpeng.myi18n.domain.release",
        "vip.changpeng.myi18n.domain.shared",
        "vip.changpeng.myi18n.infrastructure.adapter.port.control",
        "vip.changpeng.myi18n.infrastructure.adapter.repository.control",
        "vip.changpeng.myi18n.infrastructure.gateway.control",
        "vip.changpeng.myi18n.infrastructure.config"
})
@MapperScan("vip.changpeng.myi18n.infrastructure.dao")
public class ControlApplication {

    public static void main(String[] args) {
        SpringApplication.run(ControlApplication.class, args);
    }
}
