package com.smartdistribution.ai.assistant.repository;

import com.smartdistribution.ai.assistant.entity.AssistantTurn;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AssistantTurnRepository extends JpaRepository<AssistantTurn, Long> {

    //對話裡的每一輪，依提問順序
    List<AssistantTurn> findAllByConversationIdOrderByIdAsc(Long conversationId);
}
