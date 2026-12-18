package com.smartdistribution.shared;

import com.smartdistribution.shared.exception.ApiErrorResponse;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import com.smartdistribution.shared.security.config.SecurityProperties;
import com.smartdistribution.shared.security.currentuser.CurrentUserProvider;
import com.smartdistribution.shared.security.userdetails.CustomUserDetails;
import com.smartdistribution.shared.web.sort.SortWhitelist;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 共用元件的防呆：設定值、錯誤回應、排序白名單與目前登入者
 */
class SharedGuardsTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest(name = "JWT 有效時間 {0} 不合法")
    @ValueSource(strings = {"PT0S", "-PT1S"})
    void jwtExpirationMustBePositive(String expiration) {
        Duration duration = Duration.parse(expiration);

        assertThatThrownBy(() -> new SecurityProperties.Jwt("issuer", "secret", duration))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void smallestPositiveExpirationAndMissingValueAreLeftToValidation() {
        assertThat(new SecurityProperties.Jwt("issuer", "secret", Duration.ofSeconds(1)).accessTokenExpiration())
                .isEqualTo(Duration.ofSeconds(1));
        //沒設定時交給 @NotNull 檢查，這裡不重複擋
        assertThat(new SecurityProperties.Jwt("issuer", "secret", null).accessTokenExpiration()).isNull();
    }

    @Test
    void errorResponseAlwaysHasAFieldErrorList() {
        assertThat(new ApiErrorResponse("CODE", "訊息", null, "trace").fieldErrors()).isEmpty();

        List<ApiErrorResponse.FieldError> errors = new ArrayList<>(
                List.of(new ApiErrorResponse.FieldError("name", "NotBlank", "不可空白")));
        ApiErrorResponse response = new ApiErrorResponse("CODE", "訊息", errors, "trace");
        errors.clear();

        //複製一份，之後改原本的清單不影響回應
        assertThat(response.fieldErrors()).hasSize(1);
    }

    @Test
    void sortWhitelistNeedsADefaultFieldFromTheList() {
        assertThatThrownBy(() -> SortWhitelist.builder().field("orderDate", "orderDate").build())
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> SortWhitelist.builder()
                .field("orderDate", "orderDate")
                .defaultSort(Sort.Direction.DESC, "createdAt")
                .build())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void currentUserIsReadFromTheAuthenticatedPrincipal() {
        CustomUserDetails userDetails = new CustomUserDetails(
                7L, "sales@example.com", "業務", "hash", true, List.of("SALES"), List.of());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(userDetails, null, List.of()));

        assertThat(new CurrentUserProvider().getCurrentUserId()).isEqualTo(7L);
    }

    @Test
    void missingOrAnonymousOrUnauthenticatedUserIsRejected() {
        CurrentUserProvider provider = new CurrentUserProvider();
        assertAuthenticationRequired(provider);

        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        assertAuthenticationRequired(provider);

        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.unauthenticated("sales@example.com", "password"));
        assertAuthenticationRequired(provider);
    }

    private static void assertAuthenticationRequired(CurrentUserProvider provider) {
        assertThatThrownBy(provider::getCurrentUserDetails)
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(ErrorCode.AUTHENTICATION_REQUIRED);
    }
}
