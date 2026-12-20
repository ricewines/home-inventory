package io.github.ricewines.inventory.eureka;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.netflix.eureka.server.EnableEurekaServer;

/** 注册中心：单机模式，关闭自我保护与健康检查告警，适合家庭本地环境。 */
@EnableEurekaServer
@SpringBootApplication
public class InventoryEurekaServerApplication {
    public static void main(String[] args) {
        SpringApplication.run(InventoryEurekaServerApplication.class, args);
    }
}
