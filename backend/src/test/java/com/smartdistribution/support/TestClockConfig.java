package com.smartdistribution.support;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 測試用的時鐘：起點固定，之後隨真實時間往前走
 * 「今天」固定不變，測試不會因為剛好跨日、跨月執行而失敗；事件之間仍有先後，依時間排序的檢查照樣成立
 * 預設起點是台北時間 2026-11-18（週三）10:00；要驗證邊界時用 -Dtest.clock.start=2026-11-30T23:59 改起點
 */
@Configuration(proxyBeanMethods = false)
public class TestClockConfig {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final String DEFAULT_START = "2026-11-18T10:00";

    /**
     * 取代正式的系統時鐘，正式程式與測試都從這裡取得「現在」
     *
     * @return 從固定起點開始走動的時鐘
     */
    @Bean
    @Primary
    public Clock testClock() {
        LocalDateTime start = LocalDateTime.parse(System.getProperty("test.clock.start", DEFAULT_START));
        Clock system = Clock.system(TAIPEI);
        Duration offset = Duration.between(system.instant(), start.atZone(TAIPEI).toInstant());
        return Clock.offset(system, offset);
    }
}
