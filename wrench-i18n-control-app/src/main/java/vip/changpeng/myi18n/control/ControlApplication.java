package vip.changpeng.myi18n.control;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 控制面启动壳：在线配置台 + 管理 API + 发布/回滚/审计 + 快照分发接口。
 * <p>M0 阶段仅骨架；M1 起补充数据源、MyBatis 与包扫描边界。
 */
@SpringBootApplication(scanBasePackages = "vip.changpeng.myi18n")
public class ControlApplication {

    public static void main(String[] args) {
        SpringApplication.run(ControlApplication.class, args);
    }
}
