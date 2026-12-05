package com.smartdistribution.demo.seed;

import com.smartdistribution.approval.entity.ApprovalTargetType;
import com.smartdistribution.demo.plan.DemoPlan;
import com.smartdistribution.masterdata.companyitem.dto.request.CreateCompanyItemRequest;
import com.smartdistribution.masterdata.companyitem.dto.request.ReplaceUnitConversionsRequest;
import com.smartdistribution.masterdata.companyitem.dto.request.UnitConversionRequest;
import com.smartdistribution.masterdata.companyitem.dto.request.UpdateInventoryPolicyRequest;
import com.smartdistribution.masterdata.companyitem.dto.response.CompanyItemDetailResponse;
import com.smartdistribution.masterdata.companyitem.service.CompanyItemService;
import com.smartdistribution.masterdata.companyitem.service.InventoryPolicyService;
import com.smartdistribution.masterdata.customer.dto.request.ChangeCustomerPaymentTermRequest;
import com.smartdistribution.masterdata.customer.dto.request.CreateCustomerRequest;
import com.smartdistribution.masterdata.customer.dto.response.CustomerResponse;
import com.smartdistribution.masterdata.customer.entity.PaymentTerm;
import com.smartdistribution.masterdata.customer.service.CustomerService;
import com.smartdistribution.masterdata.customeritemmapping.dto.request.CreateCustomerItemMappingRequest;
import com.smartdistribution.masterdata.customeritemmapping.dto.response.CustomerItemMappingResponse;
import com.smartdistribution.masterdata.customeritemmapping.service.CustomerItemMappingService;
import com.smartdistribution.masterdata.supplier.dto.request.CreateSupplierRequest;
import com.smartdistribution.masterdata.supplier.dto.response.SupplierResponse;
import com.smartdistribution.masterdata.supplier.service.SupplierService;
import com.smartdistribution.pricing.dto.request.CreateCustomerPriceRequest;
import com.smartdistribution.pricing.dto.request.CreateStandardPriceRequest;
import com.smartdistribution.pricing.service.CustomerPriceService;
import com.smartdistribution.pricing.service.StandardPriceService;
import com.smartdistribution.shared.web.request.VersionRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 建立主檔：每一筆都照正常流程建立、送審，再由主管核准
 */
@Slf4j
@Component
@Profile("demo-seed")
@RequiredArgsConstructor
public class MasterDataSeeder {

    //主檔在上線前一週建立：從 5/25 早上開始，每一步隔 2 分鐘，下班後接到隔天
    private static final LocalDateTime START = LocalDateTime.of(2026, 5, 25, 9, 30);
    private static final LocalTime OPEN = LocalTime.of(9, 30);
    private static final LocalTime CLOSE = LocalTime.of(17, 30);

    private final DemoActors actors;
    private final DemoTimeline timeline;
    private final DemoRefs refs;
    private final SupplierService supplierService;
    private final CompanyItemService companyItemService;
    private final InventoryPolicyService inventoryPolicyService;
    private final CustomerService customerService;
    private final CustomerItemMappingService mappingService;
    private final StandardPriceService standardPriceService;
    private final CustomerPriceService customerPriceService;
    private final JdbcTemplate jdbcTemplate;

    private LocalDateTime cursor;

    /**
     * 依序建立供應商、料號、標準售價、客戶、客戶料號與客戶價格
     *
     * @param plan demo 計畫
     */
    public void seed(DemoPlan plan) {
        cursor = START;
        plan.suppliers().forEach(this::createSupplier);
        plan.items().forEach(this::createItem);
        plan.standardPrices().forEach(this::createStandardPrice);
        plan.customers().forEach(this::createCustomer);
        plan.mappings().forEach(this::createMapping);
        backdatePrices(plan);
    }

    private void createSupplier(DemoPlan.Supplier supplier) {
        SupplierResponse created = timeline.at(next(), () -> actors.as(supplier.createdBy(), () -> {
            SupplierResponse response = supplierService.createSupplier(new CreateSupplierRequest(
                    supplier.name(), null, supplier.contactName(),
                    supplier.phone(), supplier.email(), supplier.address()
            ));
            return supplierService.submitSupplier(response.id(), new VersionRequest(response.version()));
        }));
        timeline.run(next(), () -> actors.approve(supplier.approvedBy(), ApprovalTargetType.SUPPLIER, created.id()));
        refs.putSupplier(supplier.key(), created.id());
    }

    private void createItem(DemoPlan.Item item) {
        CompanyItemDetailResponse created = timeline.at(next(), () -> actors.as(item.createdBy(), () -> {
            CompanyItemDetailResponse response = companyItemService.createCompanyItem(new CreateCompanyItemRequest(
                    item.code(), item.name(), item.baseUnit(), refs.supplier(item.preferredSupplier())
            ));
            if (!item.conversions().isEmpty()) {
                List<UnitConversionRequest> conversions = item.conversions().stream()
                        .map(conversion -> new UnitConversionRequest(conversion.unit(), conversion.factor()))
                        .toList();
                response = companyItemService.replaceUnitConversions(
                        response.id(), new ReplaceUnitConversionsRequest(conversions, response.version())
                );
            }
            return companyItemService.submitCompanyItem(response.id(), new VersionRequest(response.version()));
        }));
        timeline.run(next(), () -> actors.approve(item.approvedBy(), ApprovalTargetType.COMPANY_ITEM, created.id()));
        refs.putItem(item.code(), created.id());

        timeline.at(next(), () -> actors.as(item.policyBy(), () -> {
            Long version = inventoryPolicyService.findInventoryPolicy(created.id()).version();
            return inventoryPolicyService.updateInventoryPolicy(created.id(), new UpdateInventoryPolicyRequest(
                    item.safetyStock(), "約一週的出貨量", version
            ));
        }));
    }

    //建立價格時就會送審
    private void createStandardPrice(DemoPlan.StandardPrice price) {
        Long priceId = timeline.at(next(), () -> actors.as(price.createdBy(), () -> standardPriceService.createPrice(
                new CreateStandardPriceRequest(refs.item(price.item()), price.unit(), price.price(), null, null)
        ).id()));
        timeline.run(next(), () -> actors.approve(price.approvedBy(), ApprovalTargetType.STANDARD_PRICE, priceId));
    }

    private void createCustomer(DemoPlan.Customer customer) {
        CustomerResponse created = timeline.at(next(), () -> actors.as(customer.createdBy(), () -> {
            CustomerResponse response = customerService.createCustomer(new CreateCustomerRequest(
                    customer.name(), null, customer.contactName(),
                    customer.phone(), customer.email(), customer.address()
            ));
            return customerService.submitCustomer(response.id(), new VersionRequest(response.version()));
        }));
        timeline.run(next(), () -> actors.approve(customer.approvedBy(), ApprovalTargetType.CUSTOMER, created.id()));
        refs.putCustomer(customer.key(), created.id());

        //新客戶預設現結，其他付款條件由財務主管設定
        if (customer.paymentTerm() != PaymentTerm.DUE_0) {
            timeline.at(next(), () -> actors.as(customer.paymentTermBy(), () -> {
                Long version = customerService.findCustomer(created.id()).version();
                return customerService.changePaymentTerm(created.id(), new ChangeCustomerPaymentTermRequest(
                        customer.paymentTerm(), "依合約約定的付款條件", version
                ));
            }));
        }
    }

    private void createMapping(DemoPlan.Mapping mapping) {
        CustomerItemMappingResponse created = timeline.at(next(), () -> actors.as(mapping.createdBy(), () -> {
            CustomerItemMappingResponse response = mappingService.createMapping(new CreateCustomerItemMappingRequest(
                    refs.customer(mapping.customer()), mapping.customerItemCode(), refs.item(mapping.item())
            ));
            return mappingService.submitMapping(response.id(), new VersionRequest(response.version()));
        }));
        timeline.run(next(), () -> actors.approve(
                mapping.approvedBy(), ApprovalTargetType.CUSTOMER_ITEM_MAPPING, created.id()
        ));
        refs.putMapping(mapping.customer(), mapping.customerItemCode(), created.id());

        for (DemoPlan.Price price : mapping.prices()) {
            Long priceId = timeline.at(next(), () -> actors.as(mapping.createdBy(), () ->
                    customerPriceService.createPrice(
                            new CreateCustomerPriceRequest(created.id(), price.unit(), price.price(), null, null)
                    ).id()
            ));
            timeline.run(next(), () -> actors.approve(
                    mapping.approvedBy(), ApprovalTargetType.CUSTOMER_PRICE, priceId
            ));
        }
    }

    //下一步的時間：每步隔 2 分鐘，過了下班時間就接到隔天早上
    private LocalDateTime next() {
        LocalDateTime time = cursor;
        cursor = cursor.plusMinutes(2);
        if (cursor.toLocalTime().isAfter(CLOSE)) {
            cursor = cursor.toLocalDate().plusDays(1).atTime(OPEN);
        }
        return time;
    }

    //API 只能建今天以後生效的價格；改成計畫的生效日（上線前），6 月的訂單才找得到有效價格
    private void backdatePrices(DemoPlan plan) {
        int standard = jdbcTemplate.update(
                "UPDATE standard_price SET effective_from = ?", plan.meta().priceEffectiveFrom()
        );
        int customer = jdbcTemplate.update(
                "UPDATE customer_price SET effective_from = ?", plan.meta().priceEffectiveFrom()
        );
        log.info("價格生效日改為 {}：標準售價 {} 筆、客戶價格 {} 筆", plan.meta().priceEffectiveFrom(), standard, customer);
    }
}
