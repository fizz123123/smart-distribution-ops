package com.smartdistribution.demo.seed;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 把建資料當下寫入的時間改成計畫的時間
 * <p>
 * 每一步執行前先記下現在的時間；建完後，落在某一步執行期間的時間欄位，都改成那一步在計畫裡的台北時間。
 * 不必逐一列出每個操作改了哪些欄位，建立時間、核准時間、核准歷程、稽核紀錄、庫存異動都一起處理。
 */
@Slf4j
@Component
@Profile("demo-seed")
@RequiredArgsConstructor
public class DemoTimeline {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final String WINDOW_TABLE = "demo_seed_window";
    //最後活動時間改回過去，帳號會被閒置停用排程停用；密碼連結的到期時間不是操作時間
    private static final Set<String> KEPT_COLUMNS = Set.of("last_activity_at", "expires_at");

    private final JdbcTemplate jdbcTemplate;

    private final List<Step> steps = new ArrayList<>();

    //資料庫的 Instant 以 UTC 存，這裡的時間都先換成 UTC
    private record Step(LocalDateTime startedAt, LocalDateTime plannedAt) {
    }

    /**
     * 執行一步，記下它在計畫裡的時間
     *
     * @param date 計畫的日期
     * @param time 計畫的台北時間，HH:mm
     * @param action 要執行的操作
     * @return 操作的結果
     */
    public <T> T at(LocalDate date, String time, Supplier<T> action) {
        return at(date.atTime(LocalTime.parse(time)), action);
    }

    /**
     * 執行一步，記下它在計畫裡的時間
     *
     * @param taipeiTime 計畫的台北時間
     * @param action 要執行的操作
     * @return 操作的結果
     */
    public <T> T at(LocalDateTime taipeiTime, Supplier<T> action) {
        steps.add(new Step(utc(Instant.now()), utc(taipeiTime.atZone(TAIPEI).toInstant())));
        return action.get();
    }

    /**
     * 執行一步沒有回傳值的操作，記下它在計畫裡的時間
     *
     * @param date 計畫的日期
     * @param time 計畫的台北時間，HH:mm
     * @param action 要執行的操作
     */
    public void run(LocalDate date, String time, Runnable action) {
        run(date.atTime(LocalTime.parse(time)), action);
    }

    /**
     * 執行一步沒有回傳值的操作，記下它在計畫裡的時間
     *
     * @param taipeiTime 計畫的台北時間
     * @param action 要執行的操作
     */
    public void run(LocalDateTime taipeiTime, Runnable action) {
        at(taipeiTime, () -> {
            action.run();
            return null;
        });
    }

    /**
     * 把每一步執行期間寫入的時間，改成那一步在計畫裡的時間
     */
    public void apply() {
        LocalDateTime finishedAt = utc(Instant.now());
        jdbcTemplate.execute("DROP TABLE IF EXISTS " + WINDOW_TABLE);
        jdbcTemplate.execute("""
                CREATE TABLE %s (
                    started_at DATETIME(6) NOT NULL,
                    ended_at DATETIME(6) NOT NULL,
                    planned_at DATETIME(6) NOT NULL,
                    INDEX (started_at)
                )
                """.formatted(WINDOW_TABLE));

        //每一步的期間到下一步開始為止，期間不重疊
        List<Object[]> rows = new ArrayList<>();
        for (int index = 0; index < steps.size(); index++) {
            Step step = steps.get(index);
            LocalDateTime endedAt = index + 1 < steps.size() ? steps.get(index + 1).startedAt() : finishedAt;
            rows.add(new Object[]{step.startedAt(), endedAt, step.plannedAt()});
        }
        jdbcTemplate.batchUpdate(
                "INSERT INTO " + WINDOW_TABLE + " (started_at, ended_at, planned_at) VALUES (?, ?, ?)", rows
        );

        int updated = 0;
        for (Map<String, Object> column : timeColumns()) {
            String table = (String) column.get("table_name");
            String name = (String) column.get("column_name");
            updated += jdbcTemplate.update("""
                    UPDATE %1$s t
                    JOIN %2$s w ON t.%3$s >= w.started_at AND t.%3$s < w.ended_at
                    SET t.%3$s = w.planned_at
                    """.formatted(table, WINDOW_TABLE, name));
        }

        jdbcTemplate.execute("DROP TABLE " + WINDOW_TABLE);
        log.info("時間改回計畫日期：{} 步、{} 個欄位值", steps.size(), updated);
    }

    //資料庫裡所有的時間欄位；日期欄位（訂單日期、出貨日等）建立時就是計畫的日期，不用改
    private List<Map<String, Object>> timeColumns() {
        return jdbcTemplate.queryForList("""
                        SELECT table_name AS table_name, column_name AS column_name
                        FROM information_schema.columns
                        WHERE table_schema = DATABASE()
                          AND data_type IN ('datetime', 'timestamp')
                          AND table_name <> ?
                        """, WINDOW_TABLE)
                .stream()
                .filter(column -> !KEPT_COLUMNS.contains((String) column.get("column_name")))
                .toList();
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant.truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    }
}
