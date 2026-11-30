package com.smartdistribution.ai;

import com.smartdistribution.support.ScriptedChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 測試環境的 AI 設定：ChatClient 用的是 ScriptedChatModel，不會連線 OpenAI
 */
@SpringBootTest
@ActiveProfiles("test")
class ChatClientSetupIntegrationTest {

    @Autowired
    private ChatClient.Builder chatClientBuilder;

    @Autowired
    private ScriptedChatModel chatModel;

    @BeforeEach
    void clearChatModel() {
        chatModel.clear();
    }

    @Test
    void chatClientUsesScriptedModelInTests() {
        chatModel.replyWith("測試回應");

        String content = chatClientBuilder.build()
                .prompt()
                .user("你好")
                .call()
                .content();

        assertThat(content).isEqualTo("測試回應");
        assertThat(chatModel.prompts()).hasSize(1);
        assertThat(chatModel.prompts().getFirst().getUserMessage().getText()).isEqualTo("你好");
    }
}
