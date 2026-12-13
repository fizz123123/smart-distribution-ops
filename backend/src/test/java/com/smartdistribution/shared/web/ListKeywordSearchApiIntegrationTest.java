package com.smartdistribution.shared.web;

import com.jayway.jsonpath.JsonPath;
import com.smartdistribution.identity.entity.AppUser;
import com.smartdistribution.identity.entity.Role;
import com.smartdistribution.identity.entity.UserRole;
import com.smartdistribution.identity.repository.AppUserRepository;
import com.smartdistribution.identity.repository.RoleRepository;
import com.smartdistribution.identity.repository.UserRoleRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 各清單的關鍵字：沒帶、只有空白都等於不篩選；有內容時去掉前後空白再搜尋
 * <p>
 * 測試設計：關鍵字分成三個等價類（沒帶、空白、有內容），每個清單各測一次；
 * 只確認查詢成功並回傳分頁格式，篩選結果的正確性由各模組自己的測試負責
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ListKeywordSearchApiIntegrationTest {

    private static final String TEST_EMAIL_SUFFIX = "@list-keyword.integration.test";
    private static final String PASSWORD = "Test1234";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String managerToken;

    @BeforeEach
    void loginAsManager() throws Exception {
        cleanTestUsers();
        managerToken = login(createUser("list-keyword", "MANAGER"));
    }

    @AfterEach
    void cleanTestUsers() {
        List<Long> userIds = jdbcTemplate.queryForList(
                "SELECT id FROM app_user WHERE email LIKE ?",
                Long.class,
                "%" + TEST_EMAIL_SUFFIX
        );

        for (Long userId : userIds) {
            jdbcTemplate.update("DELETE FROM user_role WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM app_user WHERE id = ?", userId);
        }
    }

    static Stream<Arguments> listsAndKeywords() {
        List<String> lists = List.of(
                "/api/v1/sales-orders",
                "/api/v1/purchase-orders",
                "/api/v1/delivery-orders",
                "/api/v1/receivables",
                "/api/v1/payments",
                "/api/v1/inventory/balances"
        );
        //null 代表不帶 keyword 參數
        List<String> keywords = Arrays.asList(null, "   ", "  -000001  ");

        return lists.stream().flatMap(path -> keywords.stream().map(keyword -> arguments(path, keyword)));
    }

    @ParameterizedTest(name = "{0} 關鍵字 [{1}]")
    @MethodSource("listsAndKeywords")
    void listAcceptsMissingBlankAndPaddedKeyword(String path, String keyword) throws Exception {
        MockHttpServletRequestBuilder request = get(path).header("Authorization", "Bearer " + managerToken);
        if (keyword != null) {
            request.param("keyword", keyword);
        }

        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").isNumber());
    }

    private AppUser createUser(String prefix, String roleCode) {
        AppUser user = userRepository.save(new AppUser(
                prefix + "-" + UUID.randomUUID() + TEST_EMAIL_SUFFIX,
                prefix,
                passwordEncoder.encode(PASSWORD)
        ));
        Role role = roleRepository.findByRoleCode(roleCode).orElseThrow();
        userRoleRepository.save(new UserRole(user, role));

        return user;
    }

    private String login(AppUser user) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s"
                                }
                                """.formatted(user.getEmail(), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();

        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }
}
