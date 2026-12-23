package vip.changpeng.myi18n.control;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 控制面启动壳：在线配置 + 发布/回滚 + 快照分发接口。
 */
@SpringBootApplication(scanBasePackages = {
        "vip.changpeng.myi18n.control",
        "vip.changpeng.myi18n.trigger.http",
        "vip.changpeng.myi18n.cases",
        "vip.changpeng.myi18n.domain",
        "vip.changpeng.myi18n.infrastructure"
})
@MapperScan("vip.changpeng.myi18n.infrastructure.dao")
public class ControlApplication {

    public static void main(String[] args) {
        SpringApplication.run(ControlApplication.class, args);
    }
}
