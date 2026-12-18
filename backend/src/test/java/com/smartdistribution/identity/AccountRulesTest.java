package com.smartdistribution.identity;

import com.smartdistribution.identity.dto.request.PermissionGrantItemRequest;
import com.smartdistribution.identity.entity.AppUser;
import com.smartdistribution.identity.entity.AppUserStatus;
import com.smartdistribution.identity.entity.UserPermissionGrant;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 帳號狀態與個別授權期間
 * <p>
 * 測試設計：授權期間用邊界值分析，開始時間「包含」、結束時間「不包含」，
 * 各測邊界前一刻、邊界當下、邊界後一刻
 */
class AccountRulesTest {

    private static final Instant FROM = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-31T00:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

    @ParameterizedTest(name = "{0} → 授權有效 {1}")
    @CsvSource({
            "2026-11-30T23:59:59Z, false",
            "2026-12-01T00:00:00Z, true",
            "2026-12-15T00:00:00Z, true",
            "2026-12-30T23:59:59Z, true",
            "2026-12-31T00:00:00Z, false"
    })
    void grantIsEffectiveFromStartUntilBeforeEnd(Instant at, boolean expected) {
        UserPermissionGrant grant = new UserPermissionGrant(null, null, "專案支援", FROM, TO);

        assertThat(grant.isEffectiveAt(at)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "沒有結束時間，{0} → 授權有效 {1}")
    @CsvSource({
            "2026-11-30T23:59:59Z, false",
            "2026-12-01T00:00:00Z, true",
            "2099-01-01T00:00:00Z, true"
    })
    void grantWithoutEndNeverExpires(Instant at, boolean expected) {
        UserPermissionGrant grant = new UserPermissionGrant(null, null, "長期代理", FROM, null);

        assertThat(grant.isEffectiveAt(at)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "開始 {0}、結束 {1} → 期間合法 {2}")
    @CsvSource(nullValues = "NULL", value = {
            "2026-12-01T00:00:00Z, 2026-12-31T00:00:00Z, true",
            "2026-12-01T00:00:00Z, 2026-12-01T00:00:00Z, false",
            "2026-12-31T00:00:00Z, 2026-12-01T00:00:00Z, false",
            "2026-12-01T00:00:00Z, NULL, true",
            "NULL, 2026-12-31T00:00:00Z, true"
    })
    void grantRequestNeedsStartBeforeEnd(Instant validFrom, Instant validTo, boolean expected) {
        //開始時間沒填交給 @NotNull 檢查，這裡不重複判斷
        PermissionGrantItemRequest request =
                new PermissionGrantItemRequest("SO_CREATE", "專案支援", validFrom, validTo);

        assertThat(request.isPeriodValid()).isEqualTo(expected);
    }

    @Test
    void pendingUserCompletesSetupOnlyOnce() {
        AppUser user = AppUser.pending("New.User@Example.com ", " 新同事 ");
        assertThat(user.getEmail()).isEqualTo("new.user@example.com");
        assertThat(user.getStatus()).isEqualTo(AppUserStatus.PENDING);

        //待啟用時還沒有密碼，不能改密碼
        assertStatusConflict(() -> user.changePassword("hash"));

        user.completeSetup("hash", NOW);
        assertThat(user.getStatus()).isEqualTo(AppUserStatus.ACTIVE);

        assertStatusConflict(() -> user.completeSetup("hash-2", NOW));
    }

    @Test
    void reactivationDependsOnWhetherPasswordWasEverSet() {
        AppUser neverSetUp = AppUser.pending("pending@example.com", "待啟用");
        neverSetUp.disable();
        neverSetUp.activate(NOW);
        assertThat(neverSetUp.getStatus()).isEqualTo(AppUserStatus.PENDING);

        AppUser setUp = new AppUser("active@example.com", "已啟用", "hash");
        setUp.disable();
        assertStatusConflict(() -> setUp.changePassword("hash-2"));
        setUp.activate(NOW);
        assertThat(setUp.getStatus()).isEqualTo(AppUserStatus.ACTIVE);
        assertThat(setUp.getLastActivityAt()).isEqualTo(NOW);
    }

    private static void assertStatusConflict(Runnable operation) {
        assertThatThrownBy(operation::run)
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(ErrorCode.USER_STATUS_CONFLICT);
    }
}
