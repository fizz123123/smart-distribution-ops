package com.smartdistribution.ai.assistant.entity;

public enum AssistantTurnStatus {
    COMPLETED,
    FAILED  //呼叫失敗、輸出不完整或來源不合法；回答不顯示，對話可以繼續問
}
