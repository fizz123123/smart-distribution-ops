package com.smartdistribution.demo.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * 只在 demo-seed profile 生效的設定（D-103）
 */
@Configuration
@Profile("demo-seed")
public class DemoSeedConfig {

    /**
     * 歷史單據的送審、核准通知有幾百封，建資料時一封都不寄
     *
     * @return 只寫 log 的寄信元件
     */
    @Bean
    @Primary
    public JavaMailSender demoSeedMailSender() {
        return new LoggingMailSender();
    }
}
