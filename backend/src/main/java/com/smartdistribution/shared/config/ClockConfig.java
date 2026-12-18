package com.smartdistribution.shared.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * 系統所有的「現在」都由這個時鐘提供：業務上的「今天」、核准時間、JWT 簽發與到期、資料的建立時間
 * 時區只在這裡設定一次；測試換成固定起點的時鐘，日期與時間戳記才會一致
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of("Asia/Taipei"));
    }
}
