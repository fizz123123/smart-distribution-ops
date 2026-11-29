package com.smartdistribution.ai.summary.entity;

/**
 * 營運摘要的狀態；只會從 GENERATING 變成另外兩種，之後不再改變
 */
public enum OperationalSummaryStatus {
    GENERATING, //已送出，背景正在呼叫 AI
    COMPLETED,  //AI 輸出通過檢查
    FAILED      //呼叫失敗、輸出不合格或中途中斷，原因看 failureReason
}
