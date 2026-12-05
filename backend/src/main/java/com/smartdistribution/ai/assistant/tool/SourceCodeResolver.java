package com.smartdistribution.ai.assistant.tool;

import com.smartdistribution.ai.common.source.SourceCatalog;
import com.smartdistribution.ai.common.source.SourceReference;
import com.smartdistribution.ai.common.source.SourceType;
import com.smartdistribution.masterdata.companyitem.dto.response.CompanyItemSummaryResponse;
import com.smartdistribution.masterdata.companyitem.service.CompanyItemService;
import com.smartdistribution.masterdata.customer.dto.response.CustomerResponse;
import com.smartdistribution.masterdata.customer.service.CustomerService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * 模型帶來的客戶代碼、料號代碼 → 服務要的 ID
 * 先查這一輪的來源清單：正常流程是先用找客戶、找料號的工具拿到代碼，或沿用前幾輪引用過的；
 * 清單裡沒有時（例如使用者直接打代碼），用主檔的搜尋找代碼完全相同的那一筆，找到就登記成可以引用的來源
 * 找不到時丟 IllegalArgumentException，訊息由 ToolErrorProcessor 交回模型，讓它改用名稱找
 */
@Component
@RequiredArgsConstructor
class SourceCodeResolver {

    //代碼完全相同的只會有一筆，多取幾筆是因為搜尋是部分比對
    private static final Pageable FIRST_5_MATCHES = PageRequest.of(0, 5);

    private final CustomerService customerService;
    private final CompanyItemService companyItemService;

    /**
     * @param code 客戶代碼，例如 CUS-000012；沒帶就是不篩選
     * @param catalog 這一輪的來源清單
     * @return 客戶的 ID；沒帶時是 null
     */
    Long customerIdOf(String code, SourceCatalog catalog) {
        if (code == null || code.isBlank()) {
            return null;
        }

        String value = code.strip();
        return catalog.find(value, SourceType.CUSTOMER)
                .map(SourceReference::id)
                .orElseGet(() -> searchCustomer(value, catalog));
    }

    /**
     * @param code 料號代碼，例如 PUS-34；沒帶就是不篩選
     * @param catalog 這一輪的來源清單
     * @return 料號的 ID；沒帶時是 null
     */
    Long itemIdOf(String code, SourceCatalog catalog) {
        if (code == null || code.isBlank()) {
            return null;
        }

        String value = code.strip();
        return catalog.find(value, SourceType.ITEM)
                .map(SourceReference::id)
                .orElseGet(() -> searchItem(value, catalog));
    }

    //不限狀態：停用的客戶也可能有應收要查
    private Long searchCustomer(String code, SourceCatalog catalog) {
        CustomerResponse customer = customerService.findCustomers(code, null, FIRST_5_MATCHES).content().stream()
                .filter(found -> code.equalsIgnoreCase(found.customerCode()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("找不到代碼「" + code + "」的客戶，請先依名稱找客戶"));

        catalog.register(SourceType.CUSTOMER, customer.id(), customer.customerCode(), customer.name());
        return customer.id();
    }

    private Long searchItem(String code, SourceCatalog catalog) {
        CompanyItemSummaryResponse item = companyItemService.findCompanyItems(code, null, FIRST_5_MATCHES).content()
                .stream()
                .filter(found -> code.equalsIgnoreCase(found.itemCode()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("找不到料號代碼「" + code + "」，請先依名稱找料號"));

        catalog.register(SourceType.ITEM, item.id(), item.itemCode(), item.name());
        return item.id();
    }
}
