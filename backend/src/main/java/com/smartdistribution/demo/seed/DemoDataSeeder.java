package com.smartdistribution.demo.seed;

import com.smartdistribution.demo.plan.DemoPlan;
import com.smartdistribution.demo.plan.DemoPlanDates;
import com.smartdistribution.identity.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;

/**
 * 依 demo-plan.json 建立展示資料，建完就結束程式（D-103）
 * <p>
 * 用 ApplicationReadyEvent 而不是 ApplicationRunner：要等建立角色、權限與管理員的初始化跑完才開始
 */
@Slf4j
@Component
@Profile("demo-seed")
@RequiredArgsConstructor
public class DemoDataSeeder {

    private static final String PLAN = "demo/demo-plan.json";

    private final ApplicationContext context;
    private final JsonMapper jsonMapper;
    private final AppUserRepository userRepository;
    private final AccountSeeder accountSeeder;
    private final MasterDataSeeder masterDataSeeder;
    private final TransactionSeeder transactionSeeder;
    private final DemoTimeline timeline;
    private final DemoSelfCheck selfCheck;

    //計畫的日期整體往後平移幾週，配合展示的日期；0 代表照計畫原本的日期
    @Value("${app.demo.shift-weeks:0}")
    private int shiftWeeks;

    /**
     * 建立展示資料後結束程式；資料庫已經有資料時不建立
     */
    @EventListener(ApplicationReadyEvent.class)
    public void seed() {
        int exitCode = 0;
        try {
            //只有初始化建立的管理員，才算空的資料庫
            if (userRepository.count() > 1) {
                log.warn("資料庫已經有資料，不建立 demo 資料；要重建請先清空資料庫");
                exitCode = 1;
            } else {
                run(readPlan());
            }
        } catch (RuntimeException exception) {
            log.error("建立 demo 資料失敗", exception);
            exitCode = 1;
        }

        int code = exitCode;
        System.exit(SpringApplication.exit(context, () -> code));
    }

    private void run(DemoPlan plan) {
        long start = System.currentTimeMillis();

        accountSeeder.seed(plan);
        log.info("帳號：{} 個", plan.users().size());

        masterDataSeeder.seed(plan);
        log.info("主檔：供應商 {}、料號 {}、客戶 {}、客戶料號 {}",
                plan.suppliers().size(), plan.items().size(), plan.customers().size(), plan.mappings().size());

        transactionSeeder.seed(plan);
        log.info("交易：{} 筆事件", plan.events().size());

        timeline.apply();
        selfCheck.check(plan.expected(), shiftWeeks);

        log.info("demo 資料建立完成，花了 {} 秒", (System.currentTimeMillis() - start) / 1000);
    }

    private DemoPlan readPlan() {
        try (InputStream input = new ClassPathResource(PLAN).getInputStream()) {
            JsonNode plan = jsonMapper.readTree(input);
            DemoPlanDates.shift(plan, shiftWeeks);
            log.info("計畫日期平移 {} 週", shiftWeeks);
            return jsonMapper.treeToValue(plan, DemoPlan.class);
        } catch (IOException exception) {
            throw new IllegalStateException("讀不到 " + PLAN, exception);
        }
    }
}
