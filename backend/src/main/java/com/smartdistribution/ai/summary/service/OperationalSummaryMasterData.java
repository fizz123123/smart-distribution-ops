package com.smartdistribution.ai.summary.service;

import com.smartdistribution.ai.summary.mapper.OperationalSummaryInputMapper.FilterTarget;
import com.smartdistribution.masterdata.companyitem.repository.CompanyItemRepository;
import com.smartdistribution.masterdata.customer.repository.CustomerRepository;
import com.smartdistribution.shared.exception.BusinessException;
import com.smartdistribution.shared.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 營運摘要唯讀查詢主檔的地方：篩選的客戶與料號要帶代碼與名稱，AI 才能引用
 * 直接讀 repository，不經過主檔的 service：產生摘要的權限已經檢查過，不要求另外有主檔的查看權限
 */
@Component
@RequiredArgsConstructor
public class OperationalSummaryMasterData {

    private final CustomerRepository customerRepository;
    private final CompanyItemRepository companyItemRepository;

    /**
     * @param customerId 篩選的客戶；null 代表不篩選
     * @return 客戶的 ID、代碼與名稱；不篩選時是 null
     * @throws BusinessException 找不到客戶
     */
    public FilterTarget findCustomer(Long customerId) {
        if (customerId == null) {
            return null;
        }

        return customerRepository.findById(customerId)
                .map(customer -> new FilterTarget(customer.getId(), customer.getCustomerCode(), customer.getName()))
                .orElseThrow(() -> new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
    }

    /**
     * @param companyItemId 篩選的公司料號；null 代表不篩選
     * @return 料號的 ID、料號與名稱；不篩選時是 null
     * @throws BusinessException 找不到料號
     */
    public FilterTarget findCompanyItem(Long companyItemId) {
        if (companyItemId == null) {
            return null;
        }

        return companyItemRepository.findById(companyItemId)
                .map(item -> new FilterTarget(item.getId(), item.getItemCode(), item.getName()))
                .orElseThrow(() -> new BusinessException(ErrorCode.COMPANY_ITEM_NOT_FOUND));
    }
}
