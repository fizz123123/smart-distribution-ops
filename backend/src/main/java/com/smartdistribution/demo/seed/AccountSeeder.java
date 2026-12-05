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

/**
 * 建立展示帳號：管理員建立並指派角色，再直接設好密碼、啟用，不經過設定密碼信
 */
@Component
@Profile("demo-seed")
@RequiredArgsConstructor
public class AccountSeeder {

    static final String ADMIN = "admin";
    private static final String ADMIN_EMAIL = "admin@smartdistribution.local";

    private final DemoActors actors;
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

        for (DemoPlan.User user : plan.users()) {
            UserDetailResponse created = actors.as(ADMIN, () -> {
                UserDetailResponse response = userManagementService.createUser(
                        new CreateUserRequest(user.email(), user.name())
                );
                return userManagementService.replaceRoles(
                        response.id(),
                        new ReplaceUserRolesRequest(user.roles(), "demo 展示帳號", response.version())
                );
            });
            activate(created.id(), plan.meta().password());
            actors.register(user.key(), created.id());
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
