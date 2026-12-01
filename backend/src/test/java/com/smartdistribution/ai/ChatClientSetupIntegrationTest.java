package com.smartdistribution.ai;

import com.smartdistribution.support.ScriptedChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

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

    @Test
    void toolsRequestedByTheModelRunAndStopAtTheLimit() {
        EchoTool echoTool = new EchoTool();
        //一輪最多 5 次工具呼叫：前 5 次真的執行，第 6 次模型收到已達上限，再由模型直接回答
        for (int i = 1; i <= 6; i++) {
            chatModel.replyWithToolCall("echo", "{\"text\": \"第 %d 次\"}".formatted(i));
        }
        chatModel.replyWith("查完了");

        String content = chatClientBuilder.build()
                .prompt()
                .user("你好")
                .tools(echoTool)
                .call()
                .content();

        assertThat(content).isEqualTo("查完了");
        assertThat(echoTool.calls).hasValue(5);

        //工具結果接回對話：最後一次送給模型的提示詞裡，有每一次工具呼叫的回應
        List<ToolResponseMessage.ToolResponse> responses = chatModel.prompts().getLast().getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast)
                .flatMap(message -> message.getResponses().stream())
                .toList();
        assertThat(responses).hasSize(6);
        assertThat(responses.getFirst().responseData()).contains("第 1 次");
        assertThat(responses.getLast().responseData()).doesNotContain("第 6 次");
    }

    public static class EchoTool {

        private final AtomicInteger calls = new AtomicInteger();

        @Tool(description = "原樣回傳收到的文字")
        public String echo(@ToolParam(description = "任意文字") String text) {
            calls.incrementAndGet();
            return text;
        }
    }
}
