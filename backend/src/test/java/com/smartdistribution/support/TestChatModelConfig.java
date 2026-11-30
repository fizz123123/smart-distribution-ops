package com.smartdistribution.support;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 測試不呼叫 OpenAI：application-test.properties 把 spring.ai.model.chat 設成 none，
 * OpenAI 的聊天模型就不會建立，ChatClient 改用這裡的 ScriptedChatModel
 * 手動驗收要用真的 OpenAI 時，把 spring.ai.model.chat 改回 openai，這個設定就不生效
 */
@Configuration
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "none")
public class TestChatModelConfig {

    @Bean
    public ScriptedChatModel scriptedChatModel() {
        return new ScriptedChatModel();
    }
}
