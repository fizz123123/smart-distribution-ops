package com.smartdistribution.approval;

import com.jayway.jsonpath.JsonPath;
import com.smartdistribution.approval.entity.ApprovalTargetType;
import com.smartdistribution.approval.service.ApprovalService;
import com.smartdistribution.identity.entity.AppUser;
import com.smartdistribution.identity.entity.Role;
import com.smartdistribution.identity.entity.UserRole;
import com.smartdistribution.identity.repository.AppUserRepository;
import com.smartdistribution.identity.repository.RoleRepository;
import com.smartdistribution.identity.repository.UserRoleRepository;
import com.smartdistribution.masterdata.common.MasterDataStatus;
import com.smartdistribution.masterdata.supplier.entity.Supplier;
import com.smartdistribution.masterdata.supplier.repository.SupplierRepository;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import com.smartdistribution.support.RecordingMailSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApprovalApiIntegrationTest {

    private static final String TEST_EMAIL_SUFFIX = "@approval.integration.test";
    private static final String PASSWORD = "Test1234";
    private static final String SUPPLIER_NAME_PREFIX = "整合測試供應商-核准-";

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

    @Autowired
    private ApprovalService approvalService;

    @Autowired
    private SupplierRepository supplierRepository;

    @Autowired
    private RecordingMailSender mailSender;

    @BeforeEach
    @AfterEach
    void cleanTestData() {
        mailSender.clear();

        // 只清除測試供應商的核准紀錄，不影響本機開發時建立的資料
        List<Long> supplierIds = jdbcTemplate.queryForList(
                "SELECT id FROM supplier WHERE name LIKE ?",
                Long.class,
                SUPPLIER_NAME_PREFIX + "%"
        );

        for (Long supplierId : supplierIds) {
            jdbcTemplate.update(
                    """
                    DELETE FROM approval_action
                    WHERE approval_request_id IN (
                        SELECT id FROM approval_request
                        WHERE target_type = 'SUPPLIER' AND target_id = ?
                    )
                    """,
                    supplierId
            );
            jdbcTemplate.update(
                    "DELETE FROM approval_request WHERE target_type = 'SUPPLIER' AND target_id = ?",
                    supplierId
            );
            jdbcTemplate.update("DELETE FROM supplier WHERE id = ?", supplierId);
        }

        List<Long> userIds = jdbcTemplate.queryForList(
                "SELECT id FROM app_user WHERE email LIKE ?",
                Long.class,
                "%" + TEST_EMAIL_SUFFIX
        );

        for (Long userId : userIds) {
            jdbcTemplate.update(
                    "DELETE FROM user_permission_grant WHERE user_id = ?",
                    userId
            );
            jdbcTemplate.update("DELETE FROM user_role WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM app_user WHERE id = ?", userId);
        }
    }

    @Test
    void purchasingManagerCanApproveAndReadCompleteHistory() throws Exception {
        AppUser creator = createUser("creator", "PURCHASING");
        AppUser submitter = creator;
        AppUser approver = createUser("approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());

        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        String token = login(approver.getEmail());

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/approve",
                                approvalRequestId
                        )
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment": "資料正確"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.status").value("APPROVED"))
                .andExpect(jsonPath("$.actions.length()").value(2))
                .andExpect(jsonPath("$.actions[1].actionType").value("APPROVE"))
                .andExpect(jsonPath("$.actions[1].actor.id").value(approver.getId()));

        assertThat(supplierStatus(supplier)).isEqualTo(MasterDataStatus.ACTIVE);
    }

    @Test
    void creatorOrSubmitterCannotApproveOwnRequest() throws Exception {
        AppUser approver = createUser("self", "PURCHASING_MANAGER");
        AppUser submitter = createUser("other-submitter", "PURCHASING");
        Supplier supplier = createPendingSupplier(approver.getId());

        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/approve",
                                approvalRequestId
                        )
                        .header("Authorization", bearer(login(approver.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code")
                        .value("APPROVAL_SELF_APPROVAL_FORBIDDEN"));

        Supplier secondSupplier = createPendingSupplier(submitter.getId());
        Long submittedByApproverId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                secondSupplier.getId(),
                approver.getId()
        );

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/approve",
                                submittedByApproverId
                        )
                        .header("Authorization", bearer(login(approver.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code")
                        .value("APPROVAL_SELF_APPROVAL_FORBIDDEN"));
    }

    @Test
    void managerWithApprovePermissionCanApprove() throws Exception {
        AppUser creator = createUser("manager-target-creator", "PURCHASING");
        AppUser submitter = createUser("manager-target-submitter", "PURCHASING");
        AppUser manager = createUser("manager-approver", "MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());

        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/approve",
                                approvalRequestId
                        )
                        .header("Authorization", bearer(login(manager.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment": "   "}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actions[1].actor.id").value(manager.getId()));

        String storedComment = jdbcTemplate.queryForObject(
                """
                SELECT comment
                FROM approval_action
                WHERE approval_request_id = ? AND action_type = 'APPROVE'
                """,
                String.class,
                approvalRequestId
        );
        assertThat(storedComment).isNull();
    }

    @Test
    void returnedTargetCanStartANewRoundWithoutLosingHistory() throws Exception {
        AppUser creator = createUser("round-creator", "PURCHASING");
        AppUser submitter = createUser("round-submitter", "PURCHASING");
        AppUser approver = createUser("round-approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());
        String token = login(approver.getEmail());

        Long firstRoundId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/return",
                                firstRoundId
                        )
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment": "請補齊聯絡資料"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.status").value("RETURNED"));

        prepareResubmission(supplier);
        Long secondRoundId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        mockMvc.perform(get(
                                "/api/v1/approval-requests/{id}",
                                secondRoundId
                        )
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.roundNo").value(2))
                .andExpect(jsonPath("$.request.status").value("PENDING"))
                .andExpect(jsonPath("$.actions.length()").value(3))
                .andExpect(jsonPath("$.actions[1].actionType").value("RETURN"))
                .andExpect(jsonPath("$.actions[2].actionType").value("SUBMIT"));
    }

    @Test
    void requesterCanReadReturnCommentInHistory() throws Exception {
        AppUser creator = createUser("history-creator", "PURCHASING");
        AppUser submitter = createUser("history-submitter", "PURCHASING");
        AppUser approver = createUser("history-approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());

        Long firstRoundId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/return",
                                firstRoundId
                        )
                        .header("Authorization", bearer(login(approver.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment": "請補齊聯絡資料"}
                                """))
                .andExpect(status().isOk());

        prepareResubmission(supplier);
        submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        //建立者沒有核准權限，只有供應商的查看權限
        mockMvc.perform(get("/api/v1/approval-requests/history")
                        .param("targetType", "SUPPLIER")
                        .param("targetId", supplier.getId().toString())
                        .header("Authorization", bearer(login(creator.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetType").value("SUPPLIER"))
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.entries[0].roundNo").value(1))
                .andExpect(jsonPath("$.entries[0].actionType").value("SUBMIT"))
                .andExpect(jsonPath("$.entries[1].actionType").value("RETURN"))
                .andExpect(jsonPath("$.entries[1].comment").value("請補齊聯絡資料"))
                .andExpect(jsonPath("$.entries[1].actor.id").value(approver.getId()))
                .andExpect(jsonPath("$.entries[2].roundNo").value(2))
                .andExpect(jsonPath("$.entries[2].actionType").value("SUBMIT"));
    }

    @Test
    void historyRequiresViewOrApprovePermission() throws Exception {
        AppUser creator = createUser("history-denied-creator", "PURCHASING");
        AppUser warehouse = createUser("history-denied-warehouse", "WAREHOUSE");
        Supplier supplier = createPendingSupplier(creator.getId());

        submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                creator.getId()
        );

        mockMvc.perform(get("/api/v1/approval-requests/history")
                        .param("targetType", "SUPPLIER")
                        .param("targetId", supplier.getId().toString())
                        .header("Authorization", bearer(login(warehouse.getEmail()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void submissionNotifiesApproversExceptCreatorAndSubmitter() {
        AppUser creator = createUser("notify-submit-creator", "PURCHASING_MANAGER");
        AppUser submitter = createUser("notify-submit-submitter", "PURCHASING");
        AppUser approver = createUser("notify-submit-approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());

        approvalService.submit(ApprovalTargetType.SUPPLIER, supplier.getId(), submitter.getId());

        assertThat(mailSender.messagesTo(approver.getEmail()))
                .singleElement()
                .satisfies(mail -> assertThat(mail.subject()).startsWith("【智慧營運系統】待核准："));
        //建立者也有核准權限，但不能核准自己的資料，所以不寄
        assertThat(mailSender.messagesTo(creator.getEmail())).isEmpty();
        assertThat(mailSender.messagesTo(submitter.getEmail())).isEmpty();
    }

    @Test
    void returnNotifiesCreatorAndSubmitterWithReason() throws Exception {
        AppUser creator = createUser("notify-return-creator", "PURCHASING");
        AppUser submitter = createUser("notify-return-submitter", "PURCHASING");
        AppUser approver = createUser("notify-return-approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());
        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );
        mailSender.clear();

        mockMvc.perform(post("/api/v1/approval-requests/{id}/return", approvalRequestId)
                        .header("Authorization", bearer(login(approver.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment": "統編少一碼"}
                                """))
                .andExpect(status().isOk());

        for (AppUser requester : List.of(creator, submitter)) {
            assertThat(mailSender.messagesTo(requester.getEmail()))
                    .singleElement()
                    .satisfies(mail -> {
                        assertThat(mail.subject()).startsWith("【智慧營運系統】已退回：");
                        assertThat(mail.html()).contains("統編少一碼");
                    });
        }
        assertThat(mailSender.messagesTo(approver.getEmail())).isEmpty();
    }

    @Test
    void approvalNotifiesSameCreatorAndSubmitterOnlyOnce() throws Exception {
        AppUser creator = createUser("notify-approve-creator", "PURCHASING");
        AppUser approver = createUser("notify-approve-approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());
        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                creator.getId()
        );
        mailSender.clear();

        mockMvc.perform(post("/api/v1/approval-requests/{id}/approve", approvalRequestId)
                        .header("Authorization", bearer(login(approver.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        assertThat(mailSender.messagesTo(creator.getEmail()))
                .singleElement()
                .satisfies(mail -> assertThat(mail.subject()).startsWith("【智慧營運系統】已核准："));
    }

    //收件人的寄送順序不固定，兩人輪流當失敗的那一位，確保不論誰先寄，失敗都不會擋到另一位
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void mailFailureDoesNotUndoApprovalOrBlockOtherRecipients(boolean creatorUnreachable) throws Exception {
        AppUser creator = createUser("notify-smtp-creator", "PURCHASING");
        AppUser submitter = createUser("notify-smtp-submitter", "PURCHASING");
        AppUser approver = createUser("notify-smtp-approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());
        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );
        mailSender.clear();
        //SMTP 寄給其中一位時失敗：通知信在核准提交後才寄，失敗也不能讓核准回滾
        AppUser unreachable = creatorUnreachable ? creator : submitter;
        AppUser reachable = creatorUnreachable ? submitter : creator;
        mailSender.failFor(unreachable.getEmail());

        mockMvc.perform(post("/api/v1/approval-requests/{id}/approve", approvalRequestId)
                        .header("Authorization", bearer(login(approver.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        assertThat(supplierStatus(supplier)).isEqualTo(MasterDataStatus.ACTIVE);
        assertThat(mailSender.messagesTo(unreachable.getEmail())).isEmpty();
        //一位收件人寄送失敗，不影響其他收件人
        assertThat(mailSender.messagesTo(reachable.getEmail()))
                .singleElement()
                .satisfies(mail -> assertThat(mail.subject()).startsWith("【智慧營運系統】已核准："));
    }

    @Test
    void failedApprovalSendsNoNotification() throws Exception {
        AppUser creator = createUser("notify-failed-creator", "PURCHASING");
        AppUser approver = createUser("notify-failed-approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());
        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                creator.getId()
        );
        //讓供應商不再是待核准，handler 核准時會拋錯，整個核准回滾
        jdbcTemplate.update("UPDATE supplier SET status = 'DRAFT' WHERE id = ?", supplier.getId());
        mailSender.clear();

        mockMvc.perform(post("/api/v1/approval-requests/{id}/approve", approvalRequestId)
                        .header("Authorization", bearer(login(approver.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict());

        assertThat(mailSender.messagesTo(creator.getEmail())).isEmpty();
    }

    @Test
    void processedRequestCannotBeProcessedAgain() throws Exception {
        AppUser creator = createUser("repeat-creator", "PURCHASING");
        AppUser submitter = createUser("repeat-submitter", "PURCHASING");
        AppUser approver = createUser("repeat-approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());
        String token = login(approver.getEmail());

        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/approve",
                                approvalRequestId
                        )
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/return",
                                approvalRequestId
                        )
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment": "已核准後再退回"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code")
                        .value("APPROVAL_ALREADY_PROCESSED"));

        assertThat(supplierStatus(supplier)).isEqualTo(MasterDataStatus.ACTIVE);
    }

    @Test
    void pendingListUsesEffectivePermissionsAndExcludesOwnRequests() throws Exception {
        AppUser creator = createUser("pending-creator", "PURCHASING");
        AppUser submitter = createUser("pending-submitter", "PURCHASING");
        AppUser approver = createUser("pending-approver", "PURCHASING_MANAGER");
        AppUser warehouse = createUser("pending-warehouse", "WAREHOUSE");
        Supplier supplier = createPendingSupplier(creator.getId());

        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        //資料庫可能已有其他待核准的申請（例如 demo 資料），只確認這一筆在不在清單裡
        mockMvc.perform(get("/api/v1/approval-requests/my-pending")
                        .param("size", "100")
                        .header("Authorization", bearer(login(approver.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", hasItem(approvalRequestId.intValue())));

        //送審者不會看到自己送審的申請
        mockMvc.perform(get("/api/v1/approval-requests/my-pending")
                        .param("size", "100")
                        .header("Authorization", bearer(login(submitter.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", not(hasItem(approvalRequestId.intValue()))));

        //倉管沒有任何核准權限，清單一定是空的

        mockMvc.perform(get("/api/v1/approval-requests/my-pending")
                        .header("Authorization", bearer(login(warehouse.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/approve",
                                approvalRequestId
                        )
                        .header("Authorization", bearer(login(warehouse.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void returnRequiresAComment() throws Exception {
        AppUser creator = createUser("comment-creator", "PURCHASING");
        AppUser submitter = createUser("comment-submitter", "PURCHASING");
        AppUser approver = createUser("comment-approver", "PURCHASING_MANAGER");
        Supplier supplier = createPendingSupplier(creator.getId());

        Long approvalRequestId = submitAndGetRequestId(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        mockMvc.perform(post(
                                "/api/v1/approval-requests/{id}/return",
                                approvalRequestId
                        )
                        .header("Authorization", bearer(login(approver.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment": " "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void targetCannotHaveTwoPendingApprovalRequests() {
        AppUser submitter = createUser("duplicate-pending", "PURCHASING");
        Supplier supplier = createPendingSupplier(submitter.getId());

        approvalService.submit(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        );

        assertThatThrownBy(() -> approvalService.submit(
                ApprovalTargetType.SUPPLIER,
                supplier.getId(),
                submitter.getId()
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(ErrorCode.APPROVAL_ALREADY_PENDING);
    }

    private Long submitAndGetRequestId(
            ApprovalTargetType targetType,
            Long targetId,
            Long submitterId
    ) {
        approvalService.submit(targetType, targetId, submitterId);

        return jdbcTemplate.queryForObject(
                """
                SELECT id
                FROM approval_request
                WHERE target_type = ? AND target_id = ?
                ORDER BY round_no DESC
                LIMIT 1
                """,
                Long.class,
                targetType.name(),
                targetId
        );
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

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s"
                                }
                                """.formatted(email, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();

        return JsonPath.read(
                result.getResponse().getContentAsString(),
                "$.accessToken"
        );
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private Supplier createPendingSupplier(Long createdBy) {
        Supplier supplier = supplierRepository.saveAndFlush(new Supplier(
                SUPPLIER_NAME_PREFIX + UUID.randomUUID(),
                null,
                null,
                null,
                null,
                null,
                createdBy
        ));
        supplier.assignCode();
        supplier.submit();

        return supplierRepository.saveAndFlush(supplier);
    }

    private void prepareResubmission(Supplier supplier) {
        Supplier returned = supplierRepository.findById(supplier.getId()).orElseThrow();
        returned.submit();
        supplierRepository.saveAndFlush(returned);
    }

    private MasterDataStatus supplierStatus(Supplier supplier) {
        return supplierRepository.findById(supplier.getId())
                .orElseThrow()
                .getStatus();
    }
}
