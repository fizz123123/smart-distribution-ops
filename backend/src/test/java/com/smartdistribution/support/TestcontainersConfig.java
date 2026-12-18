package com.smartdistribution.support;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 整合測試的資料庫：用 Testcontainers 啟動全新的 MySQL 8.4，不連開發與 demo 用的資料庫
 * 放在測試程式的套件底下，只有跑測試時會被掃描到；@ServiceConnection 讓 Spring Boot 自動接上連線設定
 */
@Configuration(proxyBeanMethods = false)
public class TestcontainersConfig {

    //整個 JVM 共用一個容器：用了 @MockitoBean、@MockitoSpyBean 的測試會另外建 Spring context，不必各自再起一個
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    /**
     * 提供測試用的 MySQL 容器，由 Spring 負責啟動
     *
     * @return 全部測試共用的 MySQL 容器
     */
    @Bean
    @ServiceConnection
    public MySQLContainer mysqlContainer() {
        return MYSQL;
    }
}
