package com.smartdistribution.ai.assistant.repository;

import com.smartdistribution.ai.assistant.entity.AssistantConversation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AssistantConversationRepository extends JpaRepository<AssistantConversation, Long> {

    //只看得到自己的對話
    Page<AssistantConversation> findAllByUserId(Long userId, Pageable pageable);

    //別人的對話查不到，回 404，不透露那段對話存在
    Optional<AssistantConversation> findByIdAndUserId(Long id, Long userId);
}
