package com.smartdistribution.demo.plan;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.smartdistribution.masterdata.common.UnitOfMeasure;
import com.smartdistribution.masterdata.customer.entity.PaymentTerm;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * demo-plan.json 的內容：由規劃程式產生，欄位裡的 key 都是計畫裡的代號，不是資料庫 ID
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DemoPlan(
        Meta meta,
        List<User> users,
        List<Supplier> suppliers,
        List<Item> items,
        List<StandardPrice> standardPrices,
        List<Customer> customers,
        List<Mapping> mappings
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Meta(LocalDate dataStart, LocalDate dataEnd, LocalDate priceEffectiveFrom, String password) {
    }

    public record User(String key, String name, String email, Set<String> roles) {
    }

    public record Supplier(
            String key,
            String name,
            String contactName,
            String phone,
            String email,
            String address,
            String createdBy,
            String approvedBy
    ) {
    }

    public record Item(
            String code,
            String name,
            UnitOfMeasure baseUnit,
            List<Conversion> conversions,
            String preferredSupplier,
            BigDecimal safetyStock,
            String createdBy,
            String approvedBy,
            String policyBy
    ) {
    }

    public record Conversion(UnitOfMeasure unit, BigDecimal factor) {
    }

    public record StandardPrice(
            String item,
            UnitOfMeasure unit,
            BigDecimal price,
            String createdBy,
            String approvedBy
    ) {
    }

    public record Customer(
            String key,
            String name,
            String contactName,
            String phone,
            String email,
            String address,
            PaymentTerm paymentTerm,
            String sales,
            String deliveryMethod,
            String createdBy,
            String approvedBy,
            String paymentTermBy
    ) {
    }

    public record Mapping(
            String customer,
            String customerItemCode,
            String item,
            List<Price> prices,
            String createdBy,
            String approvedBy
    ) {
    }

    public record Price(UnitOfMeasure unit, BigDecimal price) {
    }
}
