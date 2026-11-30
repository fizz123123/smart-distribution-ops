package com.smartdistribution.ai.assistant.tool;

import com.smartdistribution.ai.common.source.SourceCatalog;
import org.springframework.ai.chat.model.ToolContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 一輪提問裡工具共用的狀態：這一輪可以引用的來源清單，以及每次工具呼叫的紀錄
 * 工具 bean 是單例，每一輪的狀態透過 Spring AI 的 ToolContext 傳進來；ToolContext 的內容不會送給模型
 */
public class AssistantTurnContext {

    private static final String KEY = "assistantTurn";

    private final SourceCatalog catalog;
    private final List<ToolCallRecord> toolCalls = new ArrayList<>();

    /**
     * @param catalog 這一輪的來源清單；同一段對話前幾輪引用過的來源要先登記進去
     */
    public AssistantTurnContext(SourceCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * 工具從 ToolContext 取回這一輪的狀態
     *
     * @param toolContext Spring AI 傳給工具方法的 ToolContext
     * @return 這一輪的狀態
     */
    public static AssistantTurnContext of(ToolContext toolContext) {
        return (AssistantTurnContext) toolContext.getContext().get(KEY);
    }

    /**
     * @return 放進 ChatClient 的 toolContext(...)
     */
    public Map<String, Object> toToolContext() {
        return Map.of(KEY, this);
    }

    /**
     * @return 這一輪的來源清單；工具查到的對象都登記在這裡
     */
    public SourceCatalog catalog() {
        return catalog;
    }

    /**
     * @return 這一輪依序呼叫過的工具
     */
    public List<ToolCallRecord> toolCalls() {
        return List.copyOf(toolCalls);
    }

    //工具查完資料後呼叫；同一輪的工具都在同一個執行緒依序執行
    void record(String tool, Map<String, String> arguments, Object result) {
        toolCalls.add(new ToolCallRecord(tool, arguments, result));
    }

    /**
     * 一次工具呼叫：存進這一輪的紀錄，回應也用它列出「AI 查了哪些資料」
     *
     * @param tool      給人看的工具名稱，例如「應收與逾期」
     * @param arguments 參數名稱（中文）→ 模型帶的值；沒帶的不列
     * @param result    工具回傳給模型的內容
     */
    public record ToolCallRecord(
            String tool,
            Map<String, String> arguments,
            Object result
    ) {
    }
}
