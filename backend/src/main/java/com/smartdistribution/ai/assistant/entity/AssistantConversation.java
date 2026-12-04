package com.smartdistribution.ai.assistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 一段對話；每一輪的問答存在 AssistantTurn
 * 只有建立者看得到，連營運主管也看不到別人的對話
 */
@Getter
@Entity
@Table(
        name = "ai_assistant_conversation",
        indexes = @Index(name = "idx_ai_assistant_conversation_user", columnList = "user_id, last_asked_at")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssistantConversation {

    private static final int TITLE_LENGTH = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    //建立者的 ID；不建立 JPA 關聯，和營運摘要相同
    @Column(name = "user_id", nullable = false)
    private Long userId;

    //第一個問題的前 50 個字，清單用
    @Column(nullable = false, length = TITLE_LENGTH)
    private String title;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    //清單依這個欄位新到舊排列
    @Column(name = "last_asked_at", nullable = false)
    private Instant lastAskedAt;

    /**
     * @param userId        建立者
     * @param firstQuestion 第一個問題，取前 50 個字當標題
     * @param createdAt     建立時間
     */
    public AssistantConversation(Long userId, String firstQuestion, Instant createdAt) {
        this.userId = userId;
        this.title = firstQuestion.length() > TITLE_LENGTH
                ? firstQuestion.substring(0, TITLE_LENGTH)
                : firstQuestion;
        this.createdAt = createdAt;
        this.lastAskedAt = createdAt;
    }

    /**
     * @param askedAt 這一輪結束的時間
     */
    public void asked(Instant askedAt) {
        this.lastAskedAt = askedAt;
    }
}
