package vip.changpeng.myi18n.sidecar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 数据面启动壳：代理入口 + 转换服务，不接数据库。
 * M2 起扫描范围加入 inner/proxy Trigger、runtime 用例与领域、数据面适配器。
 */
@SpringBootApplication(
        scanBasePackages = "vip.changpeng.myi18n.sidecar",
        excludeName = {
                "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
                "org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration",
                "org.mybatis.spring.boot.autoconfigure.MybatisAutoConfiguration"
        })
public class SidecarApplication {

    public static void main(String[] args) {
        SpringApplication.run(SidecarApplication.class, args);
    }
}
