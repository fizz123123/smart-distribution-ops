package com.smartdistribution.demo.seed;

import com.smartdistribution.demo.plan.DemoPlan;
import com.smartdistribution.identity.dto.request.CreateUserRequest;
import com.smartdistribution.identity.dto.request.ReplaceUserRolesRequest;
import com.smartdistribution.identity.dto.response.UserDetailResponse;
import com.smartdistribution.identity.entity.AppUser;
import com.smartdistribution.identity.repository.AppUserRepository;
import com.smartdistribution.identity.service.UserManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * 建立展示帳號：管理員建立並指派角色，再直接設好密碼、啟用，不經過設定密碼信
 */
@Component
@Profile("demo-seed")
@RequiredArgsConstructor
public class AccountSeeder {

    static final String ADMIN = "admin";
    private static final String ADMIN_EMAIL = "admin@smartdistribution.local";
    //上線前先開好帳號，每 3 分鐘建一個
    private static final LocalDateTime CREATED_FROM = LocalDateTime.of(2026, 5, 20, 9, 0);

    private final DemoActors actors;
    private final DemoTimeline timeline;
    private final UserManagementService userManagementService;
    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;

    /**
     * 建立計畫裡的所有帳號
     *
     * @param plan demo 計畫
     */
    public void seed(DemoPlan plan) {
        actors.register(ADMIN, userRepository.findByEmail(ADMIN_EMAIL).orElseThrow().getId());

        LocalDateTime time = CREATED_FROM;
        for (DemoPlan.User user : plan.users()) {
            UserDetailResponse created = timeline.at(time, () -> actors.as(ADMIN, () -> {
                UserDetailResponse response = userManagementService.createUser(
                        new CreateUserRequest(user.email(), user.name())
                );
                return userManagementService.replaceRoles(
                        response.id(),
                        new ReplaceUserRolesRequest(user.roles(), "demo 展示帳號", response.version())
                );
            }));
            timeline.run(time.plusMinutes(1), () -> activate(created.id(), plan.meta().password()));
            actors.register(user.key(), created.id());
            time = time.plusMinutes(3);
        }
    }

    //等同使用者用設定密碼連結完成設定：待啟用 → 啟用
    private void activate(Long userId, String password) {
        transactionTemplate.executeWithoutResult(status -> {
            AppUser user = userRepository.findById(userId).orElseThrow();
            user.completeSetup(passwordEncoder.encode(password), Instant.now());
        });
    }
}
