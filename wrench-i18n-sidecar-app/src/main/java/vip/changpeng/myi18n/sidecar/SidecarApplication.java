package vip.changpeng.myi18n.sidecar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 数据面启动壳：内部转换接口 + 快照同步，不接数据库。
 * 依赖仅包含 wrench-i18n-runtime，控制面类不在类路径内。
 */
@SpringBootApplication(scanBasePackages = "vip.changpeng.myi18n")
@EnableScheduling
public class SidecarApplication {

    public static void main(String[] args) {
        SpringApplication.run(SidecarApplication.class, args);
    }
}
