package com.smartdistribution.masterdata.companyitem;

import com.jayway.jsonpath.JsonPath;
import com.smartdistribution.identity.entity.AppUser;
import com.smartdistribution.identity.entity.Role;
import com.smartdistribution.identity.entity.UserRole;
import com.smartdistribution.identity.repository.AppUserRepository;
import com.smartdistribution.identity.repository.RoleRepository;
import com.smartdistribution.identity.repository.UserRoleRepository;
import com.smartdistribution.masterdata.common.UnitOfMeasure;
import com.smartdistribution.masterdata.supplier.entity.Supplier;
import com.smartdistribution.masterdata.supplier.repository.SupplierRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CompanyItemApiIntegrationTest {

    private static final String TEST_EMAIL_SUFFIX = "@company-item.integration.test";
    private static final String ITEM_CODE_PREFIX = "ITTEST-";
    private static final String SUPPLIER_NAME_PREFIX = "整合測試供應商-料號-";
    private static final String ITEM_NAME = "整合測試 PE 保溫管 1/2 吋 × 10mm";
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
    private SupplierRepository supplierRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    @AfterEach
    void cleanTestData() {
        List<Long> itemIds = jdbcTemplate.queryForList(
                "SELECT id FROM company_item WHERE item_code LIKE ?",
                Long.class,
                ITEM_CODE_PREFIX + "%"
        );

        for (Long itemId : itemIds) {
            jdbcTemplate.update(
                    """
                    DELETE FROM approval_action
                    WHERE approval_request_id IN (
                        SELECT id FROM approval_request
                        WHERE target_type = 'COMPANY_ITEM' AND target_id = ?
                    )
                    """,
                    itemId
            );
            jdbcTemplate.update(
                    "DELETE FROM approval_request WHERE target_type = 'COMPANY_ITEM' AND target_id = ?",
                    itemId
            );
            jdbcTemplate.update(
                    "DELETE FROM audit_log WHERE target_type = 'COMPANY_ITEM' AND target_id = ?",
                    itemId
            );
            jdbcTemplate.update("DELETE FROM item_unit_conversion WHERE company_item_id = ?", itemId);
            jdbcTemplate.update("DELETE FROM inventory_policy WHERE company_item_id = ?", itemId);
            jdbcTemplate.update("DELETE FROM inventory_balance WHERE company_item_id = ?", itemId);
            jdbcTemplate.update("DELETE FROM company_item WHERE id = ?", itemId);
        }

        jdbcTemplate.update("DELETE FROM supplier WHERE name LIKE ?", SUPPLIER_NAME_PREFIX + "%");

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

    @Test
    void createNormalizesCodeAndInitializesInventory() throws Exception {
        String purchasing = login(createUser("create", "PURCHASING"));
        String code = randomCode();

        MvcResult result = mockMvc.perform(post("/api/v1/company-items")
                        .header("Authorization", bearer(purchasing))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("  " + code.toLowerCase(Locale.ROOT) + "  ", "STICK")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.itemCode").value(code))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.unitConversions.length()").value(1))
                .andExpect(jsonPath("$.unitConversions[0].unit").value("STICK"))
                .andExpect(jsonPath("$.unitConversions[0].factor").value(1))
                .andExpect(jsonPath("$.unitConversions[0].baseUnit").value(true))
                .andExpect(jsonPath("$.inventoryPolicy.safetyStockBaseQty").value(0))
                .andReturn();

        Integer balanceCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inventory_balance WHERE company_item_id = ?",
                Integer.class,
                readLong(result, "$.id")
        );
        assertThat(balanceCount).isEqualTo(1);
    }

    @Test
    void duplicateCodeIsRejectedRegardlessOfCase() throws Exception {
        String purchasing = login(createUser("duplicate", "PURCHASING"));
        String code = randomCode();

        createItem(purchasing, code, "STICK");

        mockMvc.perform(post("/api/v1/company-items")
                        .header("Authorization", bearer(purchasing))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(code.toLowerCase(Locale.ROOT), "STICK")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPANY_ITEM_CODE_ALREADY_EXISTS"));
    }

    @Test
    void managerCanApproveButWarehouseCannot() throws Exception {
        String purchasing = login(createUser("approve-creator", "PURCHASING"));
        String warehouse = login(createUser("approve-warehouse", "WAREHOUSE"));
        String manager = login(createUser("approve-manager", "MANAGER"));

        ItemVersion item = submit(purchasing, createItem(purchasing, randomCode(), "STICK"));
        Long approvalRequestId = findPendingApprovalId(item.id());

        mockMvc.perform(post("/api/v1/approval-requests/{id}/approve", approvalRequestId)
                        .header("Authorization", bearer(warehouse))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // 營運主管可以替代核准所有類型，包含公司料號
        mockMvc.perform(post("/api/v1/approval-requests/{id}/approve", approvalRequestId)
                        .header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/company-items/{id}", item.id())
                        .header("Authorization", bearer(purchasing)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void draftUnitConversionsAreReplacedAndBaseUnitIsRejected() throws Exception {
        String purchasing = login(createUser("conversion", "PURCHASING"));

        ItemVersion item = createItem(purchasing, randomCode(), "STICK");

        MvcResult result = mockMvc.perform(
                        put("/api/v1/company-items/{id}/unit-conversions", item.id())
                                .header("Authorization", bearer(purchasing))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(conversionsBody(
                                        "{\"unit\": \"PKG\", \"factor\": 5}, {\"unit\": \"BOX\", \"factor\": 10}",
                                        item.version()
                                )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unitConversions.length()").value(3))
                .andExpect(jsonPath("$.unitConversions[1].unit").value("BOX"))
                .andExpect(jsonPath("$.unitConversions[2].unit").value("PKG"))
                .andReturn();

        assertThat(readLong(result, "$.version")).isGreaterThan(item.version());

        mockMvc.perform(put("/api/v1/company-items/{id}/unit-conversions", item.id())
                        .header("Authorization", bearer(purchasing))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(conversionsBody(
                                "{\"unit\": \"STICK\", \"factor\": 2}",
                                readLong(result, "$.version")
                        )))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPANY_ITEM_UNIT_CONVERSION_INVALID"));

        // 已有換算時，草稿也不能改基準單位
        mockMvc.perform(put("/api/v1/company-items/{id}", item.id())
                        .header("Authorization", bearer(purchasing))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody(item.code(), ITEM_NAME, "PCS", null, readLong(result, "$.version"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPANY_ITEM_UNIT_CONVERSIONS_EXIST"));
    }

    @Test
    void activeItemLocksIdentityButAllowsSupplierAndConversionChanges() throws Exception {
        String purchasing = login(createUser("active-creator", "PURCHASING"));
        String purchasingManager = login(createUser("active-approver", "PURCHASING_MANAGER"));
        Supplier supplier = createActiveSupplier();

        ItemVersion item = createActiveItem(purchasing, purchasingManager);

        mockMvc.perform(put("/api/v1/company-items/{id}", item.id())
                        .header("Authorization", bearer(purchasing))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody(item.code(), ITEM_NAME + " 改名", "STICK", null, item.version())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MASTER_DATA_IDENTITY_LOCKED"));

        MvcResult updated = mockMvc.perform(put("/api/v1/company-items/{id}", item.id())
                        .header("Authorization", bearer(purchasing))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody(item.code(), ITEM_NAME, "STICK", supplier.getId(), item.version())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferredSupplier.id").value(supplier.getId()))
                .andReturn();

        mockMvc.perform(put("/api/v1/company-items/{id}/unit-conversions", item.id())
                        .header("Authorization", bearer(purchasing))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(conversionsBody(
                                "{\"unit\": \"BOX\", \"factor\": 20}",
                                readLong(updated, "$.version")
                        )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(countAudit(item.id(), "COMPANY_ITEM_UPDATE")).isEqualTo(1);
        assertThat(countAudit(item.id(), "COMPANY_ITEM_UNIT_CONVERSIONS_REPLACE")).isEqualTo(1);
    }

    @Test
    void onlyPurchasingManagerCanChangeSafetyStock() throws Exception {
        String purchasing = login(createUser("policy-purchasing", "PURCHASING"));
        String purchasingManager = login(createUser("policy-manager", "PURCHASING_MANAGER"));

        ItemVersion item = createItem(purchasing, randomCode(), "STICK");

        MvcResult policy = mockMvc.perform(
                        get("/api/v1/company-items/{id}/inventory-policy", item.id())
                                .header("Authorization", bearer(purchasingManager)))
                .andExpect(status().isOk())
                .andReturn();
        Long policyVersion = readLong(policy, "$.version");

        mockMvc.perform(put("/api/v1/company-items/{id}/inventory-policy", item.id())
                        .header("Authorization", bearer(purchasing))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(policyBody("50", policyVersion)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(put("/api/v1/company-items/{id}/inventory-policy", item.id())
                        .header("Authorization", bearer(purchasingManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(policyBody("50", policyVersion)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.safetyStockBaseQty").value(50));

        assertThat(countAudit(item.id(), "INVENTORY_POLICY_UPDATE")).isEqualTo(1);
    }

    @Test
    void salesCanOnlyViewCompanyItemsAndPurchasingManagerApproves() throws Exception {
        String purchasing = login(createUser("owner-purchasing", "PURCHASING"));
        String purchasingManager = login(createUser("owner-purchasing-manager", "PURCHASING_MANAGER"));
        String sales = login(createUser("owner-sales", "SALES"));
        String salesManager = login(createUser("owner-sales-manager", "SALES_MANAGER"));

        //業務只能查看，不能建立
        mockMvc.perform(post("/api/v1/company-items")
                        .header("Authorization", bearer(sales))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(randomCode(), "STICK")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        ItemVersion item = submit(purchasing, createItem(purchasing, randomCode(), "STICK"));
        Long approvalRequestId = findPendingApprovalId(item.id());

        mockMvc.perform(get("/api/v1/company-items/{id}", item.id())
                        .header("Authorization", bearer(sales)))
                .andExpect(status().isOk());

        //業務主管不再核准公司料號
        mockMvc.perform(post("/api/v1/approval-requests/{id}/approve", approvalRequestId)
                        .header("Authorization", bearer(salesManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/approval-requests/{id}/approve", approvalRequestId)
                        .header("Authorization", bearer(purchasingManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        Long version = readLong(mockMvc.perform(get("/api/v1/company-items/{id}", item.id())
                        .header("Authorization", bearer(purchasingManager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn(), "$.version");

        //停用也改由採購主管負責
        mockMvc.perform(post("/api/v1/company-items/{id}/deactivate", item.id())
                        .header("Authorization", bearer(salesManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reasonBody(version)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/company-items/{id}/deactivate", item.id())
                        .header("Authorization", bearer(purchasingManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reasonBody(version)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
    }

    @Test
    void draftUpdateChecksCodeBaseUnitAndPreferredSupplier() throws Exception {
        String purchasing = login(createUser("draft-update", "PURCHASING"));
        ItemVersion other = createItem(purchasing, randomCode(), "STICK");
        ItemVersion item = createItem(purchasing, randomCode(), "STICK");
        Supplier activeSupplier = createActiveSupplier();
        Supplier draftSupplier = supplierRepository.saveAndFlush(new Supplier(
                SUPPLIER_NAME_PREFIX + UUID.randomUUID(), null, null, null, null, null, 1L));

        //改成其他料號已使用的代碼；大小寫不同也算重複
        updateItem(purchasing, item.id(), updateBody(
                other.code().toLowerCase(Locale.ROOT), ITEM_NAME, "STICK", null, item.version()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPANY_ITEM_CODE_ALREADY_EXISTS"));

        //偏好供應商不存在，或還沒啟用
        updateItem(purchasing, item.id(), updateBody(item.code(), ITEM_NAME, "STICK", Long.MAX_VALUE, item.version()))
                .andExpect(jsonPath("$.code").value("COMPANY_ITEM_PREFERRED_SUPPLIER_INVALID"));
        updateItem(purchasing, item.id(), updateBody(
                item.code(), ITEM_NAME, "STICK", draftSupplier.getId(), item.version()))
                .andExpect(jsonPath("$.code").value("COMPANY_ITEM_PREFERRED_SUPPLIER_INVALID"));

        //還沒有單位換算時可以改基準單位；同時改成新代碼與啟用中的供應商
        String newCode = randomCode();
        MvcResult updated = updateItem(purchasing, item.id(), updateBody(
                newCode, ITEM_NAME, "PCS", activeSupplier.getId(), item.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCode").value(newCode))
                .andExpect(jsonPath("$.preferredSupplier.id").value(activeSupplier.getId()))
                .andReturn();
        assertThat(readLong(updated, "$.version")).isGreaterThan(item.version());

        //用舊版本再改一次
        updateItem(purchasing, item.id(), updateBody(newCode, ITEM_NAME, "PCS", null, item.version()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
    }

    @Test
    void pendingItemCannotBeUpdatedAndActiveItemCanKeepItsSupplier() throws Exception {
        String purchasing = login(createUser("status-update", "PURCHASING"));
        String purchasingManager = login(createUser("status-approver", "PURCHASING_MANAGER"));

        ItemVersion pending = submit(purchasing, createItem(purchasing, randomCode(), "STICK"));
        updateItem(purchasing, pending.id(), updateBody(pending.code(), ITEM_NAME, "STICK", null, pending.version()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MASTER_DATA_STATUS_CONFLICT"));

        //啟用中送出相同內容：偏好供應商沒變，不必檢查供應商
        ItemVersion active = createActiveItem(purchasing, purchasingManager);
        updateItem(purchasing, active.id(), updateBody(active.code(), ITEM_NAME, "STICK", null, active.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void duplicateConversionUnitIsRejected() throws Exception {
        String purchasing = login(createUser("conversion-duplicate", "PURCHASING"));
        ItemVersion item = createItem(purchasing, randomCode(), "STICK");

        mockMvc.perform(put("/api/v1/company-items/{id}/unit-conversions", item.id())
                        .header("Authorization", bearer(purchasing))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(conversionsBody(
                                "{\"unit\": \"BOX\", \"factor\": 10}, {\"unit\": \"BOX\", \"factor\": 20}",
                                item.version()
                        )))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPANY_ITEM_UNIT_CONVERSION_INVALID"));
    }

    @Test
    void stalePolicyVersionIsRejected() throws Exception {
        String purchasing = login(createUser("policy-stale", "PURCHASING"));
        String purchasingManager = login(createUser("policy-stale-manager", "PURCHASING_MANAGER"));
        ItemVersion item = createItem(purchasing, randomCode(), "STICK");

        MvcResult policy = mockMvc.perform(
                        get("/api/v1/company-items/{id}/inventory-policy", item.id())
                                .header("Authorization", bearer(purchasingManager)))
                .andExpect(status().isOk())
                .andReturn();

        mockMvc.perform(put("/api/v1/company-items/{id}/inventory-policy", item.id())
                        .header("Authorization", bearer(purchasingManager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(policyBody("50", readLong(policy, "$.version") + 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
    }

    @Test
    void listSearchesByTrimmedKeyword() throws Exception {
        String purchasing = login(createUser("search", "PURCHASING"));
        ItemVersion item = createItem(purchasing, randomCode(), "STICK");

        mockMvc.perform(get("/api/v1/company-items")
                        .header("Authorization", bearer(purchasing))
                        .param("keyword", "  " + item.code() + "  ")
                        .param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem(item.id().intValue())));

        //空白關鍵字等於不篩選
        mockMvc.perform(get("/api/v1/company-items")
                        .header("Authorization", bearer(purchasing))
                        .param("keyword", " "))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/company-items")
                        .header("Authorization", bearer(purchasing)))
                .andExpect(status().isOk());
    }

    @Test
    void unitsListEveryUnitOfMeasure() throws Exception {
        String purchasing = login(createUser("units", "PURCHASING"));

        mockMvc.perform(get("/api/v1/units")
                        .header("Authorization", bearer(purchasing)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(UnitOfMeasure.values().length));
    }

    private ResultActions updateItem(
            String token,
            Long itemId,
            String body
    ) throws Exception {
        return mockMvc.perform(put("/api/v1/company-items/{id}", itemId)
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ItemVersion createActiveItem(String creatorToken, String approverToken) throws Exception {
        ItemVersion item = submit(creatorToken, createItem(creatorToken, randomCode(), "STICK"));

        mockMvc.perform(post("/api/v1/approval-requests/{id}/approve", findPendingApprovalId(item.id()))
                        .header("Authorization", bearer(approverToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        MvcResult result = mockMvc.perform(get("/api/v1/company-items/{id}", item.id())
                        .header("Authorization", bearer(creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();

        return new ItemVersion(item.id(), item.code(), readLong(result, "$.version"));
    }

    private ItemVersion createItem(String token, String code, String baseUnit) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/company-items")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(code, baseUnit)))
                .andExpect(status().isCreated())
                .andReturn();

        return new ItemVersion(readLong(result, "$.id"), code, readLong(result, "$.version"));
    }

    private ItemVersion submit(String token, ItemVersion item) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/company-items/{id}/submit", item.id())
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": %d}
                                """.formatted(item.version())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn();

        return new ItemVersion(item.id(), item.code(), readLong(result, "$.version"));
    }

    private Long findPendingApprovalId(Long itemId) {
        return jdbcTemplate.queryForObject(
                """
                SELECT id FROM approval_request
                WHERE target_type = 'COMPANY_ITEM' AND target_id = ? AND status = 'PENDING'
                """,
                Long.class,
                itemId
        );
    }

    // 偏好供應商必須已啟用；直接透過 entity 建立，不經過供應商的核准流程
    private Supplier createActiveSupplier() {
        Supplier supplier = supplierRepository.saveAndFlush(new Supplier(
                SUPPLIER_NAME_PREFIX + UUID.randomUUID(),
                null,
                null,
                null,
                null,
                null,
                1L
        ));
        supplier.assignCode();
        supplier.submit();
        supplier.approve();

        return supplierRepository.saveAndFlush(supplier);
    }

    private int countAudit(Long itemId, String actionType) {
        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM audit_log
                WHERE target_type = 'COMPANY_ITEM' AND target_id = ? AND action_type = ?
                """,
                Integer.class,
                itemId,
                actionType
        );

        return count == null ? 0 : count;
    }

    private String createBody(String code, String baseUnit) {
        return """
                {
                  "itemCode": "%s",
                  "name": "%s",
                  "baseUnit": "%s"
                }
                """.formatted(code, ITEM_NAME, baseUnit);
    }

    private String updateBody(
            String code,
            String name,
            String baseUnit,
            Long preferredSupplierId,
            Long version
    ) {
        return """
                {
                  "itemCode": "%s",
                  "name": "%s",
                  "baseUnit": "%s",
                  "preferredSupplierId": %s,
                  "version": %d
                }
                """.formatted(code, name, baseUnit, preferredSupplierId, version);
    }

    private String conversionsBody(String conversions, Long version) {
        return """
                {
                  "unitConversions": [%s],
                  "version": %d
                }
                """.formatted(conversions, version);
    }

    private String policyBody(String safetyStock, Long version) {
        return """
                {
                  "safetyStockBaseQty": %s,
                  "reason": "旺季前提高安全庫存",
                  "version": %d
                }
                """.formatted(safetyStock, version);
    }

    private String reasonBody(Long version) {
        return """
                {
                  "reason": "停產",
                  "version": %d
                }
                """.formatted(version);
    }

    private String randomCode() {
        return ITEM_CODE_PREFIX + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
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

    private Long readLong(MvcResult result, String path) throws Exception {
        Number value = JsonPath.read(result.getResponse().getContentAsString(), path);
        return value.longValue();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private record ItemVersion(Long id, String code, Long version) {
    }
}
