package com.smartdistribution.identity.config;

import com.smartdistribution.identity.entity.AppUser;
import com.smartdistribution.identity.entity.Permission;
import com.smartdistribution.identity.entity.Role;
import com.smartdistribution.identity.entity.RolePermission;
import com.smartdistribution.identity.entity.UserRole;
import com.smartdistribution.identity.repository.AppUserRepository;
import com.smartdistribution.identity.repository.PermissionRepository;
import com.smartdistribution.identity.repository.RolePermissionRepository;
import com.smartdistribution.identity.repository.RoleRepository;
import com.smartdistribution.identity.repository.UserPermissionGrantRepository;
import com.smartdistribution.identity.repository.UserRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class IdentityDataInitializer implements ApplicationRunner {

    private static final String ADMIN_EMAIL = "admin@smartdistribution.local";
    private static final String ADMIN_NAME = "系統管理員";
    private static final String ADMIN_PASSWORD = "Admin1234";

    private static final Map<String, String> ROLES = Map.ofEntries(
            Map.entry("SALES", "業務"),
            Map.entry("SALES_MANAGER", "業務主管"),
            Map.entry("PURCHASING", "採購"),
            Map.entry("PURCHASING_MANAGER", "採購主管"),
            Map.entry("WAREHOUSE", "倉管"),
            Map.entry("WAREHOUSE_MANAGER", "倉管主管"),
            Map.entry("FINANCE", "財務"),
            Map.entry("FINANCE_MANAGER", "財務主管"),
            Map.entry("MANAGER", "營運主管"),
            Map.entry("APP_ADMIN", "系統管理員")
    );

    private static final List<PermissionSeed> PERMISSIONS = List.of(
            new PermissionSeed("USER", "MANAGE"),
            new PermissionSeed("USER_ROLE", "MANAGE"),
            new PermissionSeed("USER_PERMISSION", "MANAGE"),
            new PermissionSeed("SO", "VIEW"),
            new PermissionSeed("SO", "CREATE"),
            new PermissionSeed("SO", "UPDATE"),
            new PermissionSeed("SO", "SUBMIT"),
            new PermissionSeed("SO", "APPROVE"),
            new PermissionSeed("SO_CANCELLATION", "CREATE"),
            new PermissionSeed("SO_CANCELLATION", "SUBMIT"),
            new PermissionSeed("SO_CANCELLATION", "APPROVE"),
            new PermissionSeed("CUSTOMER", "VIEW"),
            new PermissionSeed("CUSTOMER", "CREATE"),
            new PermissionSeed("CUSTOMER", "UPDATE"),
            new PermissionSeed("CUSTOMER", "SUBMIT"),
            new PermissionSeed("CUSTOMER", "APPROVE"),
            new PermissionSeed("CUSTOMER", "STATUS_MANAGE"),
            new PermissionSeed("CUSTOMER", "PAYMENT_TERM_MANAGE"),
            new PermissionSeed("SUPPLIER", "VIEW"),
            new PermissionSeed("SUPPLIER", "CREATE"),
            new PermissionSeed("SUPPLIER", "UPDATE"),
            new PermissionSeed("SUPPLIER", "SUBMIT"),
            new PermissionSeed("SUPPLIER", "APPROVE"),
            new PermissionSeed("SUPPLIER", "STATUS_MANAGE"),
            new PermissionSeed("COMPANY_ITEM", "VIEW"),
            new PermissionSeed("COMPANY_ITEM", "CREATE"),
            new PermissionSeed("COMPANY_ITEM", "UPDATE"),
            new PermissionSeed("COMPANY_ITEM", "SUBMIT"),
            new PermissionSeed("COMPANY_ITEM", "APPROVE"),
            new PermissionSeed("COMPANY_ITEM", "STATUS_MANAGE"),
            new PermissionSeed("INVENTORY_POLICY", "MANAGE"),
            new PermissionSeed("CUSTOMER_ITEM_MAPPING", "VIEW"),
            new PermissionSeed("CUSTOMER_ITEM_MAPPING", "CREATE"),
            new PermissionSeed("CUSTOMER_ITEM_MAPPING", "UPDATE"),
            new PermissionSeed("CUSTOMER_ITEM_MAPPING", "SUBMIT"),
            new PermissionSeed("CUSTOMER_ITEM_MAPPING", "APPROVE"),
            new PermissionSeed("CUSTOMER_ITEM_MAPPING", "STATUS_MANAGE"),
            new PermissionSeed("CUSTOMER_PRICE", "VIEW"),
            new PermissionSeed("CUSTOMER_PRICE", "CREATE"),
            new PermissionSeed("CUSTOMER_PRICE", "APPROVE"),
            new PermissionSeed("CUSTOMER_PRICE", "REVOKE"),
            new PermissionSeed("STANDARD_PRICE", "VIEW"),
            new PermissionSeed("STANDARD_PRICE", "CREATE"),
            new PermissionSeed("STANDARD_PRICE", "APPROVE"),
            new PermissionSeed("STANDARD_PRICE", "REVOKE"),
            new PermissionSeed("INVENTORY", "VIEW"),
            new PermissionSeed("INVENTORY_TRANSACTION", "VIEW"),
            new PermissionSeed("INVENTORY_RESERVATION", "VIEW"),
            new PermissionSeed("INVENTORY_ADJUSTMENT", "POST"),
            new PermissionSeed("PO", "VIEW"),
            new PermissionSeed("PO", "CREATE"),
            new PermissionSeed("PO", "UPDATE"),
            new PermissionSeed("PO", "SUBMIT"),
            new PermissionSeed("PO", "APPROVE"),
            new PermissionSeed("PO", "CLOSE"),
            new PermissionSeed("PO_DOCUMENT", "VIEW"),
            new PermissionSeed("GOODS_RECEIPT", "VIEW"),
            new PermissionSeed("GOODS_RECEIPT", "POST"),
            new PermissionSeed("DO", "VIEW"),
            new PermissionSeed("DO", "CREATE"),
            new PermissionSeed("DO", "VOID"),
            new PermissionSeed("DO", "READY"),
            new PermissionSeed("DO", "POST"),
            new PermissionSeed("DO_DOCUMENT", "VIEW"),
            new PermissionSeed("RECEIVABLE", "VIEW"),
            new PermissionSeed("RECEIVABLE", "CONFIRM"),
            new PermissionSeed("RECEIVABLE", "INVOICE_CORRECT"),
            new PermissionSeed("PAYMENT", "VIEW"),
            new PermissionSeed("PAYMENT", "CONFIRM"),
            new PermissionSeed("PAYMENT", "VOID"),
            new PermissionSeed("DASHBOARD", "VIEW_ALL"),
            new PermissionSeed("ANALYTICS_SALES", "VIEW"),
            new PermissionSeed("ANALYTICS_SALES", "VIEW_ALL"),
            new PermissionSeed("ANALYTICS_SHORTAGE", "VIEW"),
            new PermissionSeed("ANALYTICS_RECEIVABLE", "VIEW"),
            new PermissionSeed("AI_SUMMARY", "GENERATE"),
            new PermissionSeed("AI_SUMMARY", "VIEW_ALL"),
            new PermissionSeed("AI_ASSISTANT", "USE")
    );

    private static final List<String> APP_ADMIN_PERMISSIONS = List.of(
            "USER_MANAGE",
            "USER_ROLE_MANAGE",
            "USER_PERMISSION_MANAGE"
    );

    private static final List<String> SALES_PERMISSIONS = List.of(
            "CUSTOMER_VIEW",
            "CUSTOMER_CREATE",
            "CUSTOMER_UPDATE",
            "CUSTOMER_SUBMIT",
            //公司料號由採購維護，業務建立客戶料號對應、填 SO 時需要查看
            "COMPANY_ITEM_VIEW",
            "CUSTOMER_ITEM_MAPPING_VIEW",
            "CUSTOMER_ITEM_MAPPING_CREATE",
            "CUSTOMER_ITEM_MAPPING_UPDATE",
            "CUSTOMER_ITEM_MAPPING_SUBMIT",
            "CUSTOMER_PRICE_VIEW",
            "CUSTOMER_PRICE_CREATE",
            "STANDARD_PRICE_VIEW",
            "STANDARD_PRICE_CREATE",
            "INVENTORY_VIEW",
            "SO_VIEW",
            "SO_CREATE",
            "SO_UPDATE",
            "SO_SUBMIT",
            "SO_CANCELLATION_CREATE",
            "SO_CANCELLATION_SUBMIT",
            "DO_VIEW",
            "DO_CREATE",
            "DO_DOCUMENT_VIEW",
            //接單營收與交易降溫，只看自己負責的 SO
            "ANALYTICS_SALES_VIEW"
    );

    //業務主管包含業務的全部權限（啟動時一併指派，對照見 RoleInclusions），這裡只列主管額外的權限
    private static final List<String> SALES_MANAGER_PERMISSIONS = List.of(
            "CUSTOMER_APPROVE",
            "CUSTOMER_STATUS_MANAGE",
            "CUSTOMER_ITEM_MAPPING_APPROVE",
            "CUSTOMER_ITEM_MAPPING_STATUS_MANAGE",
            "CUSTOMER_PRICE_APPROVE",
            "CUSTOMER_PRICE_REVOKE",
            "STANDARD_PRICE_APPROVE",
            "STANDARD_PRICE_REVOKE",
            "INVENTORY_RESERVATION_VIEW",
            "SO_APPROVE",
            "SO_CANCELLATION_APPROVE",
            //接單營收與交易降溫看全部業務；和業務的 ANALYTICS_SALES_VIEW 同時存在時以這個為準
            "ANALYTICS_SALES_VIEW_ALL",
            "ANALYTICS_SHORTAGE_VIEW",
            //AI 營運摘要：主管才能產生，包含的區塊依分析權限決定
            "AI_SUMMARY_GENERATE",
            //AI 營運助理：和營運摘要相同的主管能用，查得到的資料依分析權限決定
            "AI_ASSISTANT_USE"
    );

    private static final List<String> PURCHASING_PERMISSIONS = List.of(
            "SUPPLIER_VIEW",
            "SUPPLIER_CREATE",
            "SUPPLIER_UPDATE",
            "SUPPLIER_SUBMIT",
            //公司料號由採購維護：採購最了解料號規格與供應商的單位
            "COMPANY_ITEM_VIEW",
            "COMPANY_ITEM_CREATE",
            "COMPANY_ITEM_UPDATE",
            "COMPANY_ITEM_SUBMIT",
            "INVENTORY_VIEW",
            "INVENTORY_RESERVATION_VIEW",
            //由 SO 缺料建立 PO 時需要查看 SO
            "SO_VIEW",
            "PO_VIEW",
            "PO_CREATE",
            "PO_UPDATE",
            "PO_SUBMIT",
            "PO_DOCUMENT_VIEW",
            "GOODS_RECEIPT_VIEW",
            "ANALYTICS_SHORTAGE_VIEW"
    );

    //採購主管包含採購的全部權限，這裡只列主管額外的權限
    private static final List<String> PURCHASING_MANAGER_PERMISSIONS = List.of(
            "SUPPLIER_APPROVE",
            "SUPPLIER_STATUS_MANAGE",
            "COMPANY_ITEM_APPROVE",
            "COMPANY_ITEM_STATUS_MANAGE",
            "INVENTORY_POLICY_MANAGE",
            "PO_APPROVE",
            "PO_CLOSE",
            "AI_SUMMARY_GENERATE",
            "AI_ASSISTANT_USE"
    );

    private static final List<String> WAREHOUSE_PERMISSIONS = List.of(
            "INVENTORY_VIEW",
            "INVENTORY_TRANSACTION_VIEW",
            "INVENTORY_RESERVATION_VIEW",
            "GOODS_RECEIPT_VIEW",
            "GOODS_RECEIPT_POST",
            "DO_VIEW",
            "DO_VOID",
            "DO_READY",
            "DO_POST",
            "DO_DOCUMENT_VIEW",
            "ANALYTICS_SHORTAGE_VIEW"
    );

    //倉管主管包含倉管的全部權限，這裡只列主管額外的權限
    private static final List<String> WAREHOUSE_MANAGER_PERMISSIONS = List.of(
            "INVENTORY_ADJUSTMENT_POST"
    );

    private static final List<String> FINANCE_PERMISSIONS = List.of(
            //登錄收款時要選客戶
            "CUSTOMER_VIEW",
            "RECEIVABLE_VIEW",
            "RECEIVABLE_CONFIRM",
            "PAYMENT_VIEW",
            "PAYMENT_CONFIRM",
            "ANALYTICS_RECEIVABLE_VIEW"
    );

    //財務主管包含財務的全部權限，這裡只列主管額外的權限
    private static final List<String> FINANCE_MANAGER_PERMISSIONS = List.of(
            "CUSTOMER_PAYMENT_TERM_MANAGE",
            "RECEIVABLE_INVOICE_CORRECT",
            "PAYMENT_VOID",
            "AI_SUMMARY_GENERATE",
            "AI_ASSISTANT_USE"
    );

    //營運主管可以替代核准所有類型，主管自己建立的資料由營運主管核准
    private static final List<String> MANAGER_PERMISSIONS = List.of(
            "CUSTOMER_VIEW",
            "COMPANY_ITEM_VIEW",
            "CUSTOMER_ITEM_MAPPING_VIEW",
            "CUSTOMER_PRICE_VIEW",
            "STANDARD_PRICE_VIEW",
            "SUPPLIER_VIEW",
            "INVENTORY_VIEW",
            "INVENTORY_TRANSACTION_VIEW",
            "INVENTORY_RESERVATION_VIEW",
            "SO_VIEW",
            "CUSTOMER_APPROVE",
            "SUPPLIER_APPROVE",
            "COMPANY_ITEM_APPROVE",
            "CUSTOMER_ITEM_MAPPING_APPROVE",
            "CUSTOMER_PRICE_APPROVE",
            "STANDARD_PRICE_APPROVE",
            "SO_APPROVE",
            "SO_CANCELLATION_APPROVE",
            "PO_VIEW",
            "PO_DOCUMENT_VIEW",
            "PO_APPROVE",
            "GOODS_RECEIPT_VIEW",
            "DO_VIEW",
            "DO_DOCUMENT_VIEW",
            "RECEIVABLE_VIEW",
            "PAYMENT_VIEW",
            //儀表板總覽與所有分析，全公司
            "DASHBOARD_VIEW_ALL",
            //AI 營運摘要：可以產生，也看得到所有人產生的
            "AI_SUMMARY_GENERATE",
            "AI_SUMMARY_VIEW_ALL",
            //AI 營運助理：對話只有自己看得到，營運主管也一樣
            "AI_ASSISTANT_USE"
    );

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final AppUserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserPermissionGrantRepository userPermissionGrantRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Map<String, Role> rolesByCode = initializeRoles();
        Map<String, Permission> permissionsByCode = initializePermissions();

        assignPermissions(
                rolesByCode.get("APP_ADMIN"),
                permissionsByCode,
                APP_ADMIN_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("SALES"),
                permissionsByCode,
                SALES_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("SALES_MANAGER"),
                permissionsByCode,
                SALES_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("SALES_MANAGER"),
                permissionsByCode,
                SALES_MANAGER_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("PURCHASING"),
                permissionsByCode,
                PURCHASING_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("PURCHASING_MANAGER"),
                permissionsByCode,
                PURCHASING_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("PURCHASING_MANAGER"),
                permissionsByCode,
                PURCHASING_MANAGER_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("WAREHOUSE"),
                permissionsByCode,
                WAREHOUSE_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("WAREHOUSE_MANAGER"),
                permissionsByCode,
                WAREHOUSE_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("WAREHOUSE_MANAGER"),
                permissionsByCode,
                WAREHOUSE_MANAGER_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("FINANCE"),
                permissionsByCode,
                FINANCE_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("FINANCE_MANAGER"),
                permissionsByCode,
                FINANCE_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("FINANCE_MANAGER"),
                permissionsByCode,
                FINANCE_MANAGER_PERMISSIONS
        );

        assignPermissions(
                rolesByCode.get("MANAGER"),
                permissionsByCode,
                MANAGER_PERMISSIONS
        );

        removePermissions(
                rolesByCode.get("MANAGER"),
                permissionsByCode,
                APP_ADMIN_PERMISSIONS
        );

        initializeAdmin(rolesByCode.get("APP_ADMIN"));
    }

    private Map<String, Role> initializeRoles() {
        Map<String, Role> rolesByCode = new LinkedHashMap<>();

        ROLES.forEach((roleCode, name) -> {
            Role role = roleRepository.findByRoleCode(roleCode)
                    .orElseGet(() -> roleRepository.save(new Role(roleCode, name)));

            rolesByCode.put(roleCode, role);
        });

        return rolesByCode;
    }

    private Map<String, Permission> initializePermissions() {
        Map<String, Permission> permissionsByCode = new LinkedHashMap<>();

        for (PermissionSeed seed : PERMISSIONS) {
            String permissionCode = seed.permissionCode();

            Permission permission = permissionRepository
                    .findByPermissionCode(permissionCode)
                    .orElseGet(() -> permissionRepository.save(
                            new Permission(seed.resource(), seed.action())
                    ));

            permissionsByCode.put(permissionCode, permission);
        }

        return permissionsByCode;
    }

    private void assignPermissions(
            Role role,
            Map<String, Permission> permissionsByCode,
            List<String> permissionCodes
    ) {
        for (String permissionCode : permissionCodes) {
            Permission permission = permissionsByCode.get(permissionCode);

            if (!rolePermissionRepository.existsByRoleIdAndPermissionId(
                    role.getId(),
                    permission.getId()
            )) {
                rolePermissionRepository.save(new RolePermission(role, permission));
            }
        }
    }

    private void removePermissions(
            Role role,
            Map<String, Permission> permissionsByCode,
            List<String> permissionCodes
    ) {
        for (String permissionCode : permissionCodes) {
            Permission permission = permissionsByCode.get(permissionCode);

            rolePermissionRepository.deleteByRoleIdAndPermissionId(
                    role.getId(),
                    permission.getId()
            );
        }
    }

    private void initializeAdmin(Role appAdminRole) {
        AppUser admin = userRepository.findByEmail(ADMIN_EMAIL)
                .orElseGet(() -> userRepository.save(
                        new AppUser(
                                ADMIN_EMAIL,
                                ADMIN_NAME,
                                passwordEncoder.encode(ADMIN_PASSWORD)
                        )
                ));

        if (!userRoleRepository.existsByUserIdAndRoleId(
                admin.getId(),
                appAdminRole.getId()
        )) {
            userRoleRepository.save(new UserRole(admin, appAdminRole));
        }

        List<UserRole> unauthorizedAppAdminAssignments = userRoleRepository
                .findAllByRoleId(appAdminRole.getId())
                .stream()
                .filter(userRole -> !userRole.getUser().getId().equals(admin.getId()))
                .toList();

        userRoleRepository.deleteAll(unauthorizedAppAdminAssignments);

        List<UserRole> additionalRoles = userRoleRepository.findAllByUserId(admin.getId())
                .stream()
                .filter(userRole -> !userRole.getRole().getId().equals(appAdminRole.getId()))
                .toList();

        userRoleRepository.deleteAll(additionalRoles);
        userPermissionGrantRepository.deleteAll(
                userPermissionGrantRepository.findAllByUserId(admin.getId())
        );

        log.info("Local administrator is ready: {}", ADMIN_EMAIL);
    }

    private record PermissionSeed(String resource, String action) {

        private String permissionCode() {
            return resource + "_" + action;
        }
    }
}
