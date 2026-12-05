package com.smartdistribution.demo.seed;

import com.smartdistribution.approval.dto.request.ApproveRequest;
import com.smartdistribution.approval.entity.ApprovalTargetType;
import com.smartdistribution.approval.service.ApprovalService;
import com.smartdistribution.shared.security.userdetails.CustomUserDetails;
import com.smartdistribution.shared.security.userdetails.CustomUserDetailsService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 以計畫裡的人執行操作：照登入後的方式放進 SecurityContext，權限檢查、建立者與稽核紀錄都和真人操作一樣
 */
@Component
@Profile("demo-seed")
@RequiredArgsConstructor
public class DemoActors {

    private final CustomUserDetailsService userDetailsService;
    private final ApprovalService approvalService;
    private final JdbcTemplate jdbcTemplate;

    //計畫裡的人（lin、wang…）對應到使用者 ID
    private final Map<String, Long> userIds = new HashMap<>();

    /**
     * 記下計畫代號對應的使用者
     *
     * @param key 計畫裡的代號
     * @param userId 使用者 ID
     */
    public void register(String key, Long userId) {
        userIds.put(key, userId);
    }

    /**
     * 以某個人的身分執行，執行完清掉 SecurityContext
     *
     * @param key 計畫裡的代號
     * @param action 要執行的操作
     * @return 操作的結果
     */
    public <T> T as(String key, Supplier<T> action) {
        Long userId = userIds.get(key);
        if (userId == null) {
            throw new IllegalStateException("計畫裡沒有這個人：" + key);
        }

        CustomUserDetails user = userDetailsService.loadUserById(userId);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities())
        );
        try {
            return action.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 以某個人的身分核准目前待核准的申請
     *
     * @param approver 核准者的代號
     * @param targetType 申請的類型
     * @param targetId 申請的資料 ID
     */
    public void approve(String approver, ApprovalTargetType targetType, Long targetId) {
        //ApprovalService 只能依申請 ID 核准，這裡直接查待核准的那一筆
        Long requestId = jdbcTemplate.queryForObject(
                "SELECT id FROM approval_request WHERE target_type = ? AND target_id = ? AND status = 'PENDING'",
                Long.class,
                targetType.name(),
                targetId
        );
        as(approver, () -> approvalService.approve(requestId, new ApproveRequest(null)));
    }
}
