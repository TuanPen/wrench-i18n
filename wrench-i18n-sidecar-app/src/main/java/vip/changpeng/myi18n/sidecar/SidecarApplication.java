package vip.changpeng.myi18n.sidecar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 数据面启动壳：语言协商 + 规则判定 + 转换管线 + 快照缓存；
 * 同时提供代理入口（网关把需国际化的路由指向本服务，回程转换）。
 * <p>M0 阶段仅骨架；M1/M2 起限定包扫描边界并排除数据源自动配置。
 */
@SpringBootApplication(scanBasePackages = "vip.changpeng.myi18n")
public class SidecarApplication {

    public static void main(String[] args) {
        SpringApplication.run(SidecarApplication.class, args);
    }
}
