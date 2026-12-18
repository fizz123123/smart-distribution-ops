package com.smartdistribution.masterdata.common;

import com.smartdistribution.masterdata.companyitem.entity.CompanyItem;
import com.smartdistribution.masterdata.customer.entity.Customer;
import com.smartdistribution.masterdata.customeritemmapping.entity.CustomerItemMapping;
import com.smartdistribution.masterdata.supplier.entity.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 主檔的輸入正規化與「識別資料是否變更」的判斷。
 * <p>
 * 識別資料（名稱、統編、料號、基準單位）變更時要重新核准，所以判斷要分清楚「真的改了」與「只差空白或大小寫」。
 */
class MasterDataRulesTest {

    private static final Long CREATOR_ID = 1L;

    @ParameterizedTest(name = "選填欄位 [{0}] 視為未填")
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void blankOptionalValueBecomesNull(String value) {
        assertThat(Customer.normalizeOptional(value)).isNull();
        assertThat(Supplier.normalizeOptional(value)).isNull();
    }

    @Test
    void optionalValueIsStripped() {
        assertThat(Customer.normalizeOptional("  02-1234 ")).isEqualTo("02-1234");
        assertThat(Supplier.normalizeOptional("a@b.tw ")).isEqualTo("a@b.tw");
    }

    @ParameterizedTest(name = "客戶名稱 [{0}]、統編 [{1}] → 識別資料變更 {2}")
    @CsvSource(nullValues = "NULL", value = {
            "測試客戶, 12345678, false",
            "' 測試客戶 ', ' 12345678 ', false",
            "改名客戶, 12345678, true",
            "測試客戶, 11111111, true",
            "測試客戶, NULL, true",
            "測試客戶, ' ', true"
    })
    void customerIdentityChangesOnlyWithNameOrTaxId(String name, String taxId, boolean changed) {
        Customer customer = new Customer("測試客戶", "12345678", null, null, null, null, CREATOR_ID);

        assertThat(customer.isIdentityChanged(name, taxId)).isEqualTo(changed);
    }

    @ParameterizedTest(name = "供應商名稱 [{0}]、統編 [{1}] → 識別資料變更 {2}")
    @CsvSource(nullValues = "NULL", value = {
            "測試供應商, NULL, false",
            "測試供應商, '', false",
            "改名供應商, NULL, true",
            "測試供應商, 87654321, true"
    })
    void supplierWithoutTaxIdTreatsBlankAsUnchanged(String name, String taxId, boolean changed) {
        Supplier supplier = new Supplier("測試供應商", null, null, null, null, null, CREATOR_ID);

        assertThat(supplier.isIdentityChanged(name, taxId)).isEqualTo(changed);
    }

    @ParameterizedTest(name = "料號 [{0}]、品名 [{1}]、單位 {2} → 識別資料變更 {3}")
    @CsvSource({
            "PE-12, PE 保溫管 4 分, STICK, false",
            "' pe-12 ', ' PE 保溫管 4 分 ', STICK, false",
            "PE-13, PE 保溫管 4 分, STICK, true",
            "PE-12, PE 保溫管 6 分, STICK, true",
            "PE-12, PE 保溫管 4 分, PCS, true"
    })
    void companyItemIdentityIgnoresCaseAndSpaces(String itemCode, String name, UnitOfMeasure unit, boolean changed) {
        CompanyItem item = new CompanyItem("pe-12", "PE 保溫管 4 分", UnitOfMeasure.STICK, null, CREATOR_ID);

        assertThat(item.getItemCode()).isEqualTo("PE-12");
        assertThat(item.isIdentityChanged(itemCode, name, unit)).isEqualTo(changed);
    }

    @ParameterizedTest(name = "客戶料號 [{0}] → {1}")
    @CsvSource(nullValues = "NULL", value = {
            "NULL, PE-12",
            "'', PE-12",
            "'  ', PE-12",
            "' C-01 ', C-01"
    })
    void blankCustomerItemCodeFallsBackToCompanyItemCode(String customerItemCode, String expected) {
        CompanyItem item = new CompanyItem("PE-12", "PE 保溫管 4 分", UnitOfMeasure.STICK, null, CREATOR_ID);

        assertThat(CustomerItemMapping.resolveCustomerItemCode(customerItemCode, item)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "客戶啟用 {0}、料號啟用 {1} → 參照都有效 {2}")
    @CsvSource({
            "true, true, true",
            "false, true, false",
            "true, false, false",
            "false, false, false"
    })
    void mappingNeedsBothCustomerAndItemActive(boolean customerActive, boolean itemActive, boolean expected) {
        Customer customer = new Customer("測試客戶", null, null, null, null, null, CREATOR_ID);
        CompanyItem item = new CompanyItem("PE-12", "PE 保溫管 4 分", UnitOfMeasure.STICK, null, CREATOR_ID);
        if (customerActive) {
            customer.submit();
            customer.approve();
        }
        if (itemActive) {
            item.submit();
            item.approve();
        }

        CustomerItemMapping mapping = new CustomerItemMapping(customer, null, item, CREATOR_ID);

        assertThat(mapping.hasActiveReferences()).isEqualTo(expected);
    }
}
