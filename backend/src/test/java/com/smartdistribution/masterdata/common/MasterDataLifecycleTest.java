package com.smartdistribution.masterdata.common;

import com.smartdistribution.masterdata.companyitem.entity.CompanyItem;
import com.smartdistribution.masterdata.customer.entity.Customer;
import com.smartdistribution.masterdata.customeritemmapping.entity.CustomerItemMapping;
import com.smartdistribution.masterdata.supplier.entity.Supplier;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * 主檔狀態轉換測試：客戶、供應商、公司料號、客戶料號對照共用同一套狀態規則。
 * <p>
 * 測試設計：每個操作把五種狀態分成「允許」與「不允許」兩個等價類，
 * 每種狀態各測一次（狀態只有五種，等於窮舉），允許時檢查轉換後的狀態，不允許時一律回 MASTER_DATA_STATUS_CONFLICT。
 */
class MasterDataLifecycleTest {

    private static final Long CREATOR_ID = 1L;

    private enum Operation {
        SUBMIT, APPROVE, RETURN_FOR_REVISION, DEACTIVATE, ACTIVATE, UPDATE_DRAFT
    }

    //狀態轉換表：每個操作允許的來源狀態，以及成功後的狀態（null 代表狀態不變）
    private static final Map<Operation, Set<MasterDataStatus>> ALLOWED_FROM = Map.of(
            Operation.SUBMIT, EnumSet.of(MasterDataStatus.DRAFT, MasterDataStatus.RETURNED),
            Operation.APPROVE, EnumSet.of(MasterDataStatus.PENDING_APPROVAL),
            Operation.RETURN_FOR_REVISION, EnumSet.of(MasterDataStatus.PENDING_APPROVAL),
            Operation.DEACTIVATE, EnumSet.of(MasterDataStatus.ACTIVE),
            Operation.ACTIVATE, EnumSet.of(MasterDataStatus.INACTIVE),
            Operation.UPDATE_DRAFT, EnumSet.of(MasterDataStatus.DRAFT, MasterDataStatus.RETURNED)
    );

    private static final Map<Operation, MasterDataStatus> RESULT = Map.of(
            Operation.SUBMIT, MasterDataStatus.PENDING_APPROVAL,
            Operation.APPROVE, MasterDataStatus.ACTIVE,
            Operation.RETURN_FOR_REVISION, MasterDataStatus.RETURNED,
            Operation.DEACTIVATE, MasterDataStatus.INACTIVE,
            Operation.ACTIVATE, MasterDataStatus.ACTIVE
    );

    /**
     * 把四種主檔包成相同的操作介面，讓同一張狀態轉換表套用到每一種主檔
     */
    private interface MasterData {
        MasterDataStatus status();

        void submit();

        void approve();

        void returnForRevision();

        void deactivate();

        void activate();

        void updateDraft();
    }

    private record Kind(String name, java.util.function.Supplier<MasterData> factory) {
        @Override
        public String toString() {
            return name;
        }
    }

    private static final List<Kind> KINDS = List.of(
            new Kind("客戶", () -> customer(newCustomer())),
            new Kind("供應商", () -> supplier(newSupplier())),
            new Kind("公司料號", () -> companyItem(newCompanyItem())),
            new Kind("客戶料號對照", () -> mapping(new CustomerItemMapping(
                    newCustomer(), "C-01", newCompanyItem(), CREATOR_ID)))
    );

    static Stream<Arguments> everyKindOperationAndStatus() {
        return KINDS.stream().flatMap(kind -> Arrays.stream(Operation.values()).flatMap(operation ->
                Arrays.stream(MasterDataStatus.values()).map(status -> arguments(kind, operation, status))));
    }

    @ParameterizedTest(name = "{0} 在 {2} 狀態執行 {1}")
    @MethodSource("everyKindOperationAndStatus")
    void operationFollowsTheTransitionTable(Kind kind, Operation operation, MasterDataStatus from) {
        MasterData data = kind.factory().get();
        moveTo(data, from);

        if (ALLOWED_FROM.get(operation).contains(from)) {
            run(data, operation);
            assertThat(data.status()).isEqualTo(RESULT.getOrDefault(operation, from));
        } else {
            assertStatusConflict(() -> run(data, operation));
            assertThat(data.status()).isEqualTo(from);
        }
    }

    @ParameterizedTest(name = "客戶在 {0} 狀態修改聯絡資料")
    @EnumSource(MasterDataStatus.class)
    void customerContactCanOnlyChangeWhenActive(MasterDataStatus from) {
        Customer customer = newCustomer();
        moveTo(customer(customer), from);

        assertOnlyAllowedWhenActive(from, () -> customer.updateContact("王小明", " 02-1234 ", "", null));
        if (from == MasterDataStatus.ACTIVE) {
            assertThat(customer.getContactName()).isEqualTo("王小明");
            assertThat(customer.getPhone()).isEqualTo("02-1234");
            assertThat(customer.getEmail()).isNull();
        }
    }

    @ParameterizedTest(name = "供應商在 {0} 狀態修改聯絡資料")
    @EnumSource(MasterDataStatus.class)
    void supplierContactCanOnlyChangeWhenActive(MasterDataStatus from) {
        Supplier supplier = newSupplier();
        moveTo(supplier(supplier), from);

        assertOnlyAllowedWhenActive(from, () -> supplier.updateContact("陳小姐", null, "a@b.tw", " "));
        if (from == MasterDataStatus.ACTIVE) {
            assertThat(supplier.getContactName()).isEqualTo("陳小姐");
            assertThat(supplier.getAddress()).isNull();
        }
    }

    @ParameterizedTest(name = "公司料號在 {0} 狀態更換主要供應商")
    @EnumSource(MasterDataStatus.class)
    void preferredSupplierCanOnlyChangeWhenActive(MasterDataStatus from) {
        CompanyItem item = newCompanyItem();
        moveTo(companyItem(item), from);

        assertOnlyAllowedWhenActive(from, () -> item.changePreferredSupplier(9L));
        if (from == MasterDataStatus.ACTIVE) {
            assertThat(item.getPreferredSupplierId()).isEqualTo(9L);
        }
    }

    @ParameterizedTest(name = "公司料號在 {0} 狀態修改單位換算")
    @EnumSource(MasterDataStatus.class)
    void unitConversionsCanChangeInDraftReturnedOrActive(MasterDataStatus from) {
        CompanyItem item = newCompanyItem();
        moveTo(companyItem(item), from);
        Instant changedAt = Instant.parse("2026-12-14T00:00:00Z");

        //待核准與停用期間不能改，其他三種狀態可以
        if (from == MasterDataStatus.PENDING_APPROVAL || from == MasterDataStatus.INACTIVE) {
            assertStatusConflict(() -> item.markUnitConversionsChanged(changedAt));
        } else {
            item.markUnitConversionsChanged(changedAt);
            assertThat(item.getUnitConversionsUpdatedAt()).isEqualTo(changedAt);
        }
    }

    private static void assertOnlyAllowedWhenActive(MasterDataStatus from, Executable operation) {
        if (from == MasterDataStatus.ACTIVE) {
            assertThatCode(operation::execute).doesNotThrowAnyException();
        } else {
            assertStatusConflict(operation);
        }
    }

    private static void assertStatusConflict(Executable operation) {
        assertThatThrownBy(operation::execute)
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(ErrorCode.MASTER_DATA_STATUS_CONFLICT);
    }

    //從草稿走正常流程到指定狀態，不用反射直接改欄位
    private static void moveTo(MasterData data, MasterDataStatus target) {
        switch (target) {
            case DRAFT -> {
            }
            case PENDING_APPROVAL -> data.submit();
            case RETURNED -> {
                data.submit();
                data.returnForRevision();
            }
            case ACTIVE -> {
                data.submit();
                data.approve();
            }
            case INACTIVE -> {
                data.submit();
                data.approve();
                data.deactivate();
            }
        }
        assertThat(data.status()).isEqualTo(target);
    }

    private static void run(MasterData data, Operation operation) {
        switch (operation) {
            case SUBMIT -> data.submit();
            case APPROVE -> data.approve();
            case RETURN_FOR_REVISION -> data.returnForRevision();
            case DEACTIVATE -> data.deactivate();
            case ACTIVATE -> data.activate();
            case UPDATE_DRAFT -> data.updateDraft();
        }
    }

    static Customer newCustomer() {
        return new Customer("測試客戶", "12345678", null, null, null, null, CREATOR_ID);
    }

    static Supplier newSupplier() {
        return new Supplier("測試供應商", "87654321", null, null, null, null, CREATOR_ID);
    }

    static CompanyItem newCompanyItem() {
        return new CompanyItem("pe-12", "PE 保溫管 4 分", UnitOfMeasure.STICK, null, CREATOR_ID);
    }

    private static MasterData customer(Customer customer) {
        return adapter(customer::getStatus, customer::submit, customer::approve, customer::returnForRevision,
                customer::deactivate, customer::activate,
                () -> customer.updateDraft("改名客戶", null, null, null, null, null));
    }

    private static MasterData supplier(Supplier supplier) {
        return adapter(supplier::getStatus, supplier::submit, supplier::approve, supplier::returnForRevision,
                supplier::deactivate, supplier::activate,
                () -> supplier.updateDraft("改名供應商", null, null, null, null, null));
    }

    private static MasterData companyItem(CompanyItem item) {
        return adapter(item::getStatus, item::submit, item::approve, item::returnForRevision,
                item::deactivate, item::activate,
                () -> item.updateDraft("pe-13", "PE 保溫管 6 分", UnitOfMeasure.STICK, null));
    }

    private static MasterData mapping(CustomerItemMapping mapping) {
        return adapter(mapping::getStatus, mapping::submit, mapping::approve, mapping::returnForRevision,
                mapping::deactivate, mapping::activate,
                () -> mapping.updateDraft(mapping.getCustomer(), "C-02", mapping.getCompanyItem()));
    }

    private static MasterData adapter(
            java.util.function.Supplier<MasterDataStatus> status,
            Runnable submit,
            Runnable approve,
            Runnable returnForRevision,
            Runnable deactivate,
            Runnable activate,
            Runnable updateDraft
    ) {
        return new MasterData() {
            @Override
            public MasterDataStatus status() {
                return status.get();
            }

            @Override
            public void submit() {
                submit.run();
            }

            @Override
            public void approve() {
                approve.run();
            }

            @Override
            public void returnForRevision() {
                returnForRevision.run();
            }

            @Override
            public void deactivate() {
                deactivate.run();
            }

            @Override
            public void activate() {
                activate.run();
            }

            @Override
            public void updateDraft() {
                updateDraft.run();
            }
        };
    }
}
