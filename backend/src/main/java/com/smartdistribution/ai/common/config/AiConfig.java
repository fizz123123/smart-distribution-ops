package com.smartdistribution.ai.common.config;

import org.springframework.ai.chat.client.ChatClientBuilderCustomizer;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 所有 AI 功能共用的 ChatClient 設定
 * 各功能注入 ChatClient.Builder 建自己的 ChatClient，Spring AI 會先套用這裡的 customizer；
 * 各功能自己的系統提示詞與選項，放在各功能的類別裡
 */
@Configuration
public class AiConfig {

    /**
     * 每次呼叫 AI 都記錄完整的提示詞與回應，開發時調整提示詞用
     * SimpleLoggerAdvisor 用 DEBUG 等級輸出，預設看不到；要看時在 .env 加上
     * logging.level.org.springframework.ai.chat.client.advisor=DEBUG。內容有客戶名稱與金額，正式環境不開
     *
     * @return 套用 SimpleLoggerAdvisor 的 customizer
     */
    @Bean
    public ChatClientBuilderCustomizer loggingCustomizer() {
        return builder -> builder.defaultAdvisors(new SimpleLoggerAdvisor());
    }
}
